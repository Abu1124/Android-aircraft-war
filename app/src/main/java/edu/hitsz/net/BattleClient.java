package edu.hitsz.net;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * 联机对战的 WebSocket 客户端。
 * 连接在进程内共享（大厅建立、对局继续使用），回调统一投递到主线程。
 */
public final class BattleClient {
    public interface Listener {
        void onOnlineList(List<OnlineUser> users);
        void onInvited(long battleId, long fromUserId, String fromNickname);
        void onStart(long battleId, long opponentUserId, String opponentNickname);
        void onRivalScore(long battleId, int score);
        void onRivalDead(long battleId, int score);
        void onResult(long battleId, int myScore, int rivalScore, String result, String reason);
        void onInviteRejected(long battleId);
        void onError(int code, String message);
        void onClosed(String reason);
    }

    private interface Action {
        void run(Listener listener);
    }

    private static final String TAG = "AircraftWarBattle";
    private static final BattleClient INSTANCE = new BattleClient();

    private final OkHttpClient http = new OkHttpClient.Builder()
            .pingInterval(30, TimeUnit.SECONDS)
            .build();
    private final Handler main = new Handler(Looper.getMainLooper());

    private volatile WebSocket socket;
    private volatile boolean connected;
    private volatile long generation;
    private Listener listener;

    private BattleClient() { }

    public static BattleClient get() { return INSTANCE; }

    public boolean isConnected() { return connected; }

    public void setListener(Listener listener) { this.listener = listener; }
    public void clearListener(Listener owner) {
        if (listener == owner) listener = null;
    }

    public synchronized void connect(Context context, long userId) {
        if (socket != null) return;
        long connection = ++generation;
        try {
            String url = webSocketUrl(context, userId);
            socket = http.newWebSocket(new Request.Builder().url(url).build(), new SocketListener(connection));
        } catch (IllegalArgumentException error) {
            post(connection, listener -> listener.onClosed("服务器地址无效，请在登录页检查地址"));
        }
    }

    public synchronized void disconnect() {
        WebSocket current = socket;
        ++generation; // Invalidates both late socket callbacks and already queued UI callbacks.
        socket = null;
        connected = false;
        if (current != null) current.close(1000, "bye");
    }

    public boolean invite(long targetUserId) {
        JSONObject payload = base("INVITE");
        try {
            payload.put("targetUserId", targetUserId);
        } catch (JSONException error) {
            return false;
        }
        return send(payload);
    }

    public boolean accept(long battleId) { return send(withBattle("ACCEPT", battleId)); }

    public boolean reject(long battleId) { return send(withBattle("REJECT", battleId)); }

    public boolean score(long battleId, int score) {
        JSONObject payload = withBattle("SCORE", battleId);
        try {
            payload.put("score", score);
        } catch (JSONException error) {
            return false;
        }
        return send(payload);
    }

    public boolean dead(long battleId, int finalScore) {
        JSONObject payload = withBattle("DEAD", battleId);
        try {
            payload.put("finalScore", finalScore);
        } catch (JSONException error) {
            return false;
        }
        return send(payload);
    }

    private static JSONObject base(String type) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("type", type);
        } catch (JSONException ignored) {
            // JSONObject.put 对 String 不会真的抛
        }
        return payload;
    }

    private static JSONObject withBattle(String type, long battleId) {
        JSONObject payload = base(type);
        try {
            payload.put("battleId", battleId);
        } catch (JSONException ignored) {
            // 同上
        }
        return payload;
    }

    private boolean send(JSONObject payload) {
        WebSocket current = socket;
        if (current == null) return false;
        return current.send(payload.toString());
    }

    private void post(long connection, Action action) {
        main.post(() -> {
            if (connection != generation) return;
            Listener current = listener;
            if (current != null) action.run(current);
        });
    }

    private void dispatch(long connection, String text) {
        JSONObject message;
        try {
            message = new JSONObject(text);
        } catch (JSONException error) {
            return;
        }
        String type = message.optString("type");
        switch (type) {
            case "ONLINE_LIST": {
                List<OnlineUser> users = new ArrayList<>();
                JSONArray array = message.optJSONArray("users");
                if (array != null) {
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject row = array.optJSONObject(i);
                        if (row != null) users.add(new OnlineUser(row.optLong("userId"), row.optString("nickname")));
                    }
                }
                post(connection, listener -> listener.onOnlineList(users));
                break;
            }
            case "INVITED": {
                long battleId = message.optLong("battleId");
                long fromId = message.optLong("fromUserId");
                String fromName = message.optString("fromNickname");
                post(connection, listener -> listener.onInvited(battleId, fromId, fromName));
                break;
            }
            case "START": {
                long battleId = message.optLong("battleId");
                long opponentId = message.optLong("opponentUserId");
                String opponentName = message.optString("opponentNickname");
                post(connection, listener -> listener.onStart(battleId, opponentId, opponentName));
                break;
            }
            case "RIVAL_SCORE": {
                long battleId = message.optLong("battleId");
                int score = message.optInt("score");
                post(connection, listener -> listener.onRivalScore(battleId, score));
                break;
            }
            case "RIVAL_DEAD": {
                long battleId = message.optLong("battleId");
                int score = message.optInt("score");
                post(connection, listener -> listener.onRivalDead(battleId, score));
                break;
            }
            case "RESULT": {
                long battleId = message.optLong("battleId");
                int myScore = message.optInt("myScore");
                int rivalScore = message.optInt("rivalScore");
                String result = message.optString("result");
                String reason = message.optString("reason", "NORMAL");
                post(connection, listener -> listener.onResult(battleId, myScore, rivalScore, result, reason));
                break;
            }
            case "INVITE_REJECTED": {
                long battleId = message.optLong("battleId");
                post(connection, listener -> listener.onInviteRejected(battleId));
                break;
            }
            case "ERROR": {
                int code = message.optInt("code");
                String text2 = message.optString("message");
                post(connection, listener -> listener.onError(code, text2));
                break;
            }
            default:
                break;
        }
    }

    private static String webSocketUrl(Context context, long userId) {
        HttpUrl base = HttpUrl.parse(ServerConfig.getBaseUrl(context));
        if (base == null) throw new IllegalArgumentException("Invalid HTTP server URL");
        String url = base.newBuilder().encodedPath("/ws").query(null)
                .addQueryParameter("userId", String.valueOf(userId)).build().toString();
        return url.replaceFirst("^http", "ws");
    }

    private final class SocketListener extends WebSocketListener {
        private final long connection;
        SocketListener(long connection) { this.connection = connection; }
        @Override public void onOpen(WebSocket webSocket, Response response) {
            synchronized (BattleClient.this) {
                if (connection != generation) { webSocket.close(1000, "stale"); return; }
                connected = true;
            }
            Log.d(TAG, "ws open");
        }

        @Override public void onMessage(WebSocket webSocket, String text) {
            if (connection == generation) dispatch(connection, text);
        }

        @Override public void onFailure(WebSocket webSocket, Throwable error, Response response) {
            synchronized (BattleClient.this) {
                if (connection != generation) return;
                connected = false;
                if (socket == webSocket) socket = null;
            }
            Log.w(TAG, "ws failure: " + error.getMessage());
            post(connection, listener -> listener.onClosed("连接失败：" + error.getMessage()));
        }

        @Override public void onClosing(WebSocket webSocket, int code, String reason) {
            webSocket.close(code, reason);
        }

        @Override public void onClosed(WebSocket webSocket, int code, String reason) {
            synchronized (BattleClient.this) {
                if (connection != generation) return;
                connected = false;
                if (socket == webSocket) socket = null;
            }
            post(connection, listener -> listener.onClosed(reason));
        }
    }
}
