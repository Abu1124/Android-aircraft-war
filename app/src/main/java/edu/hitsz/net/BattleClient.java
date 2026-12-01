package edu.hitsz.net;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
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
    private Listener listener;

    private BattleClient() { }

    public static BattleClient get() { return INSTANCE; }

    public boolean isConnected() { return connected; }

    public void setListener(Listener listener) { this.listener = listener; }

    public void connect(Context context, long userId) {
        if (socket != null) return;
        String url = webSocketUrl(context, userId);
        Log.d(TAG, "connecting " + url);
        socket = http.newWebSocket(new Request.Builder().url(url).build(), new SocketListener());
    }

    public void disconnect() {
        WebSocket current = socket;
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

    private void post(Action action) {
        main.post(() -> {
            Listener current = listener;
            if (current != null) action.run(current);
        });
    }

    private void dispatch(String text) {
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
                post(listener -> listener.onOnlineList(users));
                break;
            }
            case "INVITED": {
                long battleId = message.optLong("battleId");
                long fromId = message.optLong("fromUserId");
                String fromName = message.optString("fromNickname");
                post(listener -> listener.onInvited(battleId, fromId, fromName));
                break;
            }
            case "START": {
                long battleId = message.optLong("battleId");
                long opponentId = message.optLong("opponentUserId");
                String opponentName = message.optString("opponentNickname");
                post(listener -> listener.onStart(battleId, opponentId, opponentName));
                break;
            }
            case "RIVAL_SCORE": {
                long battleId = message.optLong("battleId");
                int score = message.optInt("score");
                post(listener -> listener.onRivalScore(battleId, score));
                break;
            }
            case "RIVAL_DEAD": {
                long battleId = message.optLong("battleId");
                int score = message.optInt("score");
                post(listener -> listener.onRivalDead(battleId, score));
                break;
            }
            case "RESULT": {
                long battleId = message.optLong("battleId");
                int myScore = message.optInt("myScore");
                int rivalScore = message.optInt("rivalScore");
                String result = message.optString("result");
                String reason = message.optString("reason", "NORMAL");
                post(listener -> listener.onResult(battleId, myScore, rivalScore, result, reason));
                break;
            }
            case "INVITE_REJECTED": {
                long battleId = message.optLong("battleId");
                post(listener -> listener.onInviteRejected(battleId));
                break;
            }
            case "ERROR": {
                int code = message.optInt("code");
                String text2 = message.optString("message");
                post(listener -> listener.onError(code, text2));
                break;
            }
            default:
                break;
        }
    }

    private static String webSocketUrl(Context context, long userId) {
        String base = ServerConfig.getBaseUrl(context);
        URI uri = URI.create(base);
        boolean secure = "https".equalsIgnoreCase(uri.getScheme());
        int port = uri.getPort() > 0 ? uri.getPort() : (secure ? 443 : 80);
        return (secure ? "wss" : "ws") + "://" + uri.getHost() + ":" + port + "/ws?userId=" + userId;
    }

    private final class SocketListener extends WebSocketListener {
        @Override public void onOpen(WebSocket webSocket, Response response) {
            connected = true;
            Log.d(TAG, "ws open");
        }

        @Override public void onMessage(WebSocket webSocket, String text) {
            dispatch(text);
        }

        @Override public void onFailure(WebSocket webSocket, Throwable error, Response response) {
            connected = false;
            if (socket == webSocket) socket = null;
            Log.w(TAG, "ws failure: " + error.getMessage());
            post(listener -> listener.onClosed("连接失败：" + error.getMessage()));
        }

        @Override public void onClosed(WebSocket webSocket, int code, String reason) {
            connected = false;
            if (socket == webSocket) socket = null;
            post(listener -> listener.onClosed(reason));
        }
    }
}
