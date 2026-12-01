package edu.hitsz.rank;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * SQLite schema for the local leaderboard.
 * The database file lives in the app's private databases/ folder, so it survives restarts
 * and is removed together with the app on uninstall.
 */
public final class RankDbHelper extends SQLiteOpenHelper {
    public static final String DATABASE_NAME = "rank.db";
    public static final String TABLE = "`rank`";
    private static final int VERSION = 1;

    public RankDbHelper(Context context) {
        this(context, DATABASE_NAME);
    }

    /** Extra database name for isolated tests; production always uses {@link #DATABASE_NAME}. */
    public RankDbHelper(Context context, String databaseName) {
        super(context.getApplicationContext(), databaseName, null, VERSION);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL,"
                + "score INTEGER NOT NULL CHECK(score >= 0 AND score <= 2147483647),"
                + "time INTEGER NOT NULL CHECK(time > 0),"
                + "difficulty INTEGER NOT NULL CHECK(difficulty BETWEEN 0 AND 2),"
                + "submission_id TEXT NOT NULL UNIQUE)");
        db.execSQL("CREATE INDEX idx_rank_order ON " + TABLE
                + "(difficulty, score DESC, time DESC, _id DESC)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // 版本 1 尚无升级路径。以后加字段要写迁移，不能直接 DROP TABLE 把用户成绩清空。
    }
}
