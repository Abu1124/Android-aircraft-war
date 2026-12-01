package edu.hitsz.net;

import android.content.Context;
import android.content.SharedPreferences;

/** Server address is stored locally so it can change on site without rebuilding the APK. */
public final class ServerConfig {
    public static final String DEFAULT_BASE_URL = "http://10.0.2.2:8080/api/v1";
    private static final String PREFS = "aircraftwar_net";
    private static final String KEY_BASE_URL = "server_base_url";

    private ServerConfig() { }

    public static String getBaseUrl(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return normalize(prefs.getString(KEY_BASE_URL, DEFAULT_BASE_URL));
    }

    public static void setBaseUrl(Context context, String value) {
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_BASE_URL, normalize(value)).apply();
    }

    private static String normalize(String value) {
        if (value == null) return DEFAULT_BASE_URL;
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        return trimmed.isEmpty() ? DEFAULT_BASE_URL : trimmed;
    }
}
