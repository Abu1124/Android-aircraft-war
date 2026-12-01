package edu.hitsz.rank;

import android.content.Context;

/** Teammate integration point: replace create() and the two backend description methods only. */
public final class RankDaoFactory {
    private static RankDao instance;
    private RankDaoFactory() { }
    public static synchronized RankDao get(Context context) {
        if (instance == null) instance = create(context.getApplicationContext());
        return instance;
    }
    private static RankDao create(Context applicationContext) {
        return new SqliteRankDao(applicationContext);
    }
    public static boolean isPersistent() { return true; }
    public static String backendName() { return "SQLite"; }
}
