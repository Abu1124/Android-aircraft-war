package edu.hitsz.net;

import android.content.Context;
import android.content.SharedPreferences;

/** The backend issues no token, so a logged-in user is just the returned id plus display name. */
public final class Session {
    private static final String PREFS = "aircraftwar_session";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_NICKNAME = "nickname";

    private Session() { }

    public static boolean isLoggedIn(Context context) {
        return getUserId(context) > 0;
    }

    public static long getUserId(Context context) {
        return prefs(context).getLong(KEY_USER_ID, 0L);
    }

    public static String getUsername(Context context) {
        return prefs(context).getString(KEY_USERNAME, "");
    }

    public static String getNickname(Context context) {
        return prefs(context).getString(KEY_NICKNAME, "");
    }

    public static void save(Context context, long userId, String username, String nickname) {
        prefs(context).edit()
                .putLong(KEY_USER_ID, userId)
                .putString(KEY_USERNAME, username)
                .putString(KEY_NICKNAME, nickname)
                .apply();
    }

    public static void clear(Context context) {
        prefs(context).edit().clear().apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
