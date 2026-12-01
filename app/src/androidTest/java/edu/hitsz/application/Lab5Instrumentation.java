package edu.hitsz.application;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.SystemClock;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import edu.hitsz.account.LoginActivity;
import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.battle.BattleLobbyActivity;
import edu.hitsz.cloud.CloudRankActivity;
import edu.hitsz.cloud.CloudRankAdapter;
import edu.hitsz.net.*;
import edu.hitsz.rank.*;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.*;
import okhttp3.mockwebserver.*;
import org.json.JSONObject;

/** Real HTTP/WebSocket connections to an isolated local test server; no backend account is created. */
public final class Lab5Instrumentation extends Lab4Instrumentation {
    private interface Condition { boolean test(); }
    private void await(Condition test, String label) {
        boolean[] done = {false};
        long end = SystemClock.uptimeMillis() + 6000;
        while (!done[0] && SystemClock.uptimeMillis() < end) {
            runOnMainSync(() -> done[0] = test.test());
            if (!done[0]) SystemClock.sleep(40);
        }
        check(done[0], label);
    }
    private static class Listener implements BattleClient.Listener {
        int lists, closed;
        @Override public void onOnlineList(List<OnlineUser> users) { lists++; }
        @Override public void onInvited(long id, long from, String name) { }
        @Override public void onStart(long id, long opponent, String name) { }
        @Override public void onRivalScore(long id, int score) { }
        @Override public void onRivalDead(long id, int score) { }
        @Override public void onResult(long id, int mine, int rival, String result, String reason) { }
        @Override public void onInviteRejected(long id) { }
        @Override public void onError(int code, String message) { }
        @Override public void onClosed(String reason) { closed++; }
    }
    private final AtomicReference<WebSocket> peer = new AtomicReference<>();
    private void enqueueSocket(MockWebServer server) {
        server.enqueue(new MockResponse().withWebSocketUpgrade(new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response response) { peer.set(ws); }
            @Override public void onClosing(WebSocket ws, int code, String reason) { ws.close(code, reason); }
        }));
    }
    private Field clientField(String name) throws Exception {
        Field field = BattleClient.class.getDeclaredField(name); field.setAccessible(true); return field;
    }
    @Override protected void runAdditionalChecks() throws Exception {
        String oldUrl = ServerConfig.getBaseUrl(getTargetContext());
        long oldUser = Session.getUserId(getTargetContext());
        String oldAccount = Session.getUsername(getTargetContext()), oldNick = Session.getNickname(getTargetContext());
        BattleClient client = BattleClient.get();
        MockWebServer server = new MockWebServer();
        server.start();
        try {
            Session.clear(getTargetContext());
            super.runAdditionalChecks();
            ServerConfig.setBaseUrl(getTargetContext(), server.url("/api/v1").toString());
            CountDownLatch response = new CountDownLatch(1);
            boolean[] mainCallback = {false};
            AtomicReference<String> outcome = new AtomicReference<>("no callback");
            server.enqueue(new MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("{\"code\":0,\"data\":{\"nickname\":\"张三\"}}"));
            JSONObject body = new JSONObject().put("nickname", "张三");
            ApiClient.get().post(getTargetContext(), "/auth/register", body, new ApiClient.Callback() {
                @Override public void onSuccess(JSONObject data) {
                    outcome.set(data.toString());
                    mainCallback[0] = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
                            && "张三".equals(data.optString("nickname"));
                    response.countDown();
                }
                @Override public void onError(ApiException error) { outcome.set(error.getCode() + ": " + error.getMessage()); response.countDown(); }
            });
            check(response.await(15, TimeUnit.SECONDS) && mainCallback[0],
                    "HTTP decodes Chinese JSON and returns on main Looper (" + outcome.get() + ", requests=" + server.getRequestCount() + ")");
            RecordedRequest request = server.takeRequest(2, TimeUnit.SECONDS);
            check(request != null && "/api/v1/auth/register".equals(request.getPath())
                    && request.getBody().readUtf8().contains("张三"), "HTTP request uses configured URL and UTF-8 payload");

            server.enqueue(new MockResponse().setBody("{\"code\":0,\"data\":{\"userId\":1,\"username\":\"review\",\"nickname\":\"张三\"}}"));
            LoginActivity login = (LoginActivity)startActivitySync(new Intent(getTargetContext(), LoginActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            runOnMainSync(() -> {
                ((EditText)login.findViewById(R.id.login_username)).setText("review");
                ((EditText)login.findViewById(R.id.login_password)).setText("review-only");
                login.findViewById(R.id.login_submit).performClick();
            });
            await(login::isDestroyed, "login page completes successful HTTP login");
            check(Session.getUserId(getTargetContext()) == 1 && "张三".equals(Session.getNickname(getTargetContext())),
                    "login persists account and Chinese nickname");
            check("/api/v1/auth/login".equals(server.takeRequest(2, TimeUnit.SECONDS).getPath()), "login uses auth endpoint");

            server.enqueue(new MockResponse().setBody("{\"code\":0,\"data\":{\"list\":[{\"rank\":1,\"nickname\":\"张三\",\"score\":200,\"gameTime\":\"2026-12-01T10:00:00\"}]}}"));
            CloudRankActivity cloud = (CloudRankActivity)startActivitySync(new Intent(getTargetContext(), CloudRankActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            ListView cloudList = cloud.findViewById(R.id.cloud_list);
            await(() -> cloudList.getAdapter().getCount() == 1, "cloud leaderboard renders returned records");
            check(((CloudRankAdapter)cloudList.getAdapter()).getItem(0).getNickname().equals("张三"),
                    "cloud leaderboard preserves Chinese nickname");
            server.takeRequest(2, TimeUnit.SECONDS);
            server.enqueue(new MockResponse().setBody("{\"code\":0,\"data\":{\"list\":[]}}"));
            runOnMainSync(() -> ((Spinner)cloud.findViewById(R.id.cloud_difficulty)).setSelection(2));
            RecordedRequest filtered = server.takeRequest(2, TimeUnit.SECONDS);
            check(filtered != null && filtered.getPath().contains("level=level3"), "cloud filter requests selected difficulty");
            await(() -> cloudList.getAdapter().getCount() == 0, "cloud empty response clears old difficulty rows");
            server.enqueue(new MockResponse().setResponseCode(503).setBody("unavailable"));
            runOnMainSync(() -> cloud.findViewById(R.id.cloud_refresh).performClick());
            await(() -> ((TextView)cloud.findViewById(R.id.cloud_status)).getText().toString().contains("格式"),
                    "malformed HTTP error displays failure without crashing");
            server.takeRequest(2, TimeUnit.SECONDS);
            runOnMainSync(cloud::finish);
            await(cloud::isDestroyed, "cloud leaderboard closes");

            server.enqueue(new MockResponse().setBody("{\"code\":50000,\"message\":\"upload failed\",\"data\":null}"));
            RankSubmitActivity upload = (RankSubmitActivity)startActivitySync(new Intent(getTargetContext(), RankSubmitActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            runOnMainSync(() -> {
                ((EditText)upload.findViewById(R.id.entry_name)).setText("云端失败测试");
                ((EditText)upload.findViewById(R.id.entry_score)).setText("88");
                upload.findViewById(R.id.entry_save).performClick();
            });
            await(upload::isDestroyed, "cloud upload failure still returns to local leaderboard");
            check(RankDaoFactory.get(getTargetContext()).listByDifficulty(0).stream()
                    .anyMatch(row -> row.getName().equals("云端失败测试") && row.getScore() == 88),
                    "cloud failure never rolls back saved local score");
            check("/api/v1/scores".equals(server.takeRequest(2, TimeUnit.SECONDS).getPath()), "cloud upload uses score endpoint");

            Listener observer = new Listener();
            enqueueSocket(server);
            runOnMainSync(() -> { client.setListener(observer); client.connect(getTargetContext(), 1); });
            await(client::isConnected, "WebSocket handshake establishes connection");
            server.takeRequest(2, TimeUnit.SECONDS);
            WebSocket oldSocket = (WebSocket) clientField("socket").get(client);
            long oldGeneration = clientField("generation").getLong(client);
            enqueueSocket(server);
            runOnMainSync(() -> { client.disconnect(); client.connect(getTargetContext(), 1); });
            await(client::isConnected, "WebSocket reconnect establishes a new session");
            server.takeRequest(2, TimeUnit.SECONDS);
            Class<?> listenerClass = Class.forName("edu.hitsz.net.BattleClient$SocketListener");
            Constructor<?> constructor = listenerClass.getDeclaredConstructor(BattleClient.class, long.class);
            constructor.setAccessible(true);
            WebSocketListener obsolete = (WebSocketListener)constructor.newInstance(client, oldGeneration);
            obsolete.onFailure(oldSocket, new IOException("late failure"), null);
            obsolete.onClosed(oldSocket, 1000, "late close");
            obsolete.onMessage(oldSocket, "{\"type\":\"ONLINE_LIST\",\"users\":[]}");
            waitForIdleSync();
            check(client.isConnected() && observer.closed == 0 && observer.lists == 0,
                    "obsolete socket failure, close and messages cannot affect a new connection");
            peer.get().send("{\"type\":\"ONLINE_LIST\",\"users\":[]}");
            await(() -> observer.lists == 1, "current WebSocket message is delivered to foreground listener");
            Listener newer = new Listener();
            runOnMainSync(() -> { client.setListener(newer); client.clearListener(observer); });
            check(clientField("listener").get(client) == newer, "old page cannot clear the new page listener");

            Intent battleIntent = new Intent(getTargetContext(), GameActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(GameActivity.EXTRA_BATTLE_ID, 7L)
                    .putExtra(GameActivity.EXTRA_OPPONENT, "测试对手");
            GameActivity game = (GameActivity)startActivitySync(battleIntent);
            await(() -> game.getGame().isRenderThreadAlive(), "connected battle starts game worker");
            runOnMainSync(() -> game.onGameOver(50));
            await(game::hasResultDialog, "battle death shows waiting result");
            peer.get().close(1000, "test server stopped");
            await(() -> {
                try {
                    Field finished = GameActivity.class.getDeclaredField("battleFinished"); finished.setAccessible(true);
                    return finished.getBoolean(game) && game.hasResultDialog();
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            }, "disconnect replaces waiting dialog with a recoverable outcome");
            Field dialogField = GameActivity.class.getDeclaredField("resultDialog"); dialogField.setAccessible(true);
            AlertDialog dialog = (AlertDialog)dialogField.get(game);
            check(dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null && !game.getGame().isRenderThreadAlive()
                    && !game.getAudio().isMusicPlaying(), "disconnected battle offers exit and stops game and music");
            runOnMainSync(() -> { game.onPause(); game.onResume(); });
            check(!game.getGame().isRenderThreadAlive(), "finished battle cannot restart on foreground resume");
            runOnMainSync(game::finish);
            await(game::isDestroyed, "battle Activity destroys");
            check(clientField("listener").get(client) == null, "destroyed battle releases its listener");

            enqueueSocket(server);
            runOnMainSync(() -> client.connect(getTargetContext(), 1));
            await(client::isConnected, "next battle reconnects after disconnect outcome");
            server.takeRequest(2, TimeUnit.SECONDS);
            GameActivity winner = (GameActivity)startActivitySync(battleIntent);
            await(() -> winner.getGame().isRenderThreadAlive(), "next battle starts worker");
            runOnMainSync(winner::onPause);
            peer.get().send("{\"type\":\"RESULT\",\"battleId\":7,\"myScore\":50,\"rivalScore\":0,\"result\":\"WIN\",\"reason\":\"OPPONENT_LEFT\"}");
            await(() -> !client.isConnected(), "server RESULT closes completed battle connection");
            check(!winner.hasResultDialog() && !winner.getGame().isRenderThreadAlive(),
                    "background result is retained without opening a background dialog");
            runOnMainSync(winner::onResume);
            await(winner::hasResultDialog, "foreground restores completed battle result");
            check(!winner.getGame().isRenderThreadAlive() && !winner.getAudio().isMusicPlaying(),
                    "restored result keeps game and BGM stopped");
            runOnMainSync(winner::finish);
            await(winner::isDestroyed, "completed battle Activity destroys");

            Session.save(getTargetContext(), 1, "review", "测试玩家");
            enqueueSocket(server);
            BattleLobbyActivity lobby = (BattleLobbyActivity)startActivitySync(new Intent(getTargetContext(), BattleLobbyActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(client::isConnected, "lobby opens a fresh socket");
            server.takeRequest(2, TimeUnit.SECONDS);
            runOnMainSync(lobby::onBackPressed);
            await(lobby::isDestroyed, "system Back destroys lobby");
            check(!client.isConnected() && clientField("listener").get(client) == null,
                    "system Back disconnects lobby and releases Activity listener");

            ServerConfig.setBaseUrl(getTargetContext(), "http://[");
            Listener badAddress = new Listener();
            runOnMainSync(() -> { client.setListener(badAddress); client.connect(getTargetContext(), 1); });
            await(() -> badAddress.closed == 1, "invalid server URL reports error without crashing UI");
        } finally {
            runOnMainSync(() -> { client.setListener(null); client.disconnect(); });
            ServerConfig.setBaseUrl(getTargetContext(), oldUrl);
            if (oldUser > 0) Session.save(getTargetContext(), oldUser, oldAccount, oldNick);
            else Session.clear(getTargetContext());
            server.shutdown();
        }
    }
}
