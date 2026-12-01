package edu.hitsz.net;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shared HTTP client for the whole app.
 * Requests run on a worker thread (the main thread may not touch the network) and every
 * callback is posted back to the main thread (other threads may not touch views).
 */
public final class ApiClient {
    public interface Callback {
        void onSuccess(JSONObject data);

        void onError(ApiException error);
    }

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static volatile ApiClient instance;

    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "api-http"));
    private final Handler main = new Handler(Looper.getMainLooper());

    private ApiClient() { }

    public static ApiClient get() {
        if (instance == null) {
            synchronized (ApiClient.class) {
                if (instance == null) instance = new ApiClient();
            }
        }
        return instance;
    }

    public void get(Context context, String path, Callback callback) {
        send(context, "GET", path, null, callback);
    }

    public void post(Context context, String path, JSONObject body, Callback callback) {
        send(context, "POST", path, body, callback);
    }

    private void send(Context context, String method, String path, JSONObject body, Callback callback) {
        String url = ServerConfig.getBaseUrl(context) + path;
        worker.execute(() -> {
            try {
                JSONObject data = execute(method, url, body);
                main.post(() -> callback.onSuccess(data));
            } catch (ApiException error) {
                main.post(() -> callback.onError(error));
            }
        });
    }

    private static JSONObject execute(String method, String url, JSONObject body) throws ApiException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "application/json");
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            JSONObject envelope = new JSONObject(readAll(stream));
            int code = envelope.optInt("code", ApiException.BAD_RESPONSE);
            if (code != 0) {
                throw new ApiException(code, envelope.optString("message", "请求失败"));
            }
            JSONObject data = envelope.optJSONObject("data");
            return data == null ? new JSONObject() : data;
        } catch (IOException error) {
            throw new ApiException(ApiException.NETWORK, "连接服务器失败，请检查地址、网络与防火墙");
        } catch (JSONException error) {
            throw new ApiException(ApiException.BAD_RESPONSE, "服务器返回格式不正确");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readAll(InputStream stream) throws IOException {
        if (stream == null) return "";
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader =
                     new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) text.append(line);
        }
        return text.toString();
    }
}
