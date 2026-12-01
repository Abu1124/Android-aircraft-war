package edu.hitsz.rank;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** SQLite-backed leaderboard: same contract as MemoryRankDao, records outlive the process. */
public final class SqliteRankDao implements RankDao, AutoCloseable {
    private static final String[] COLUMNS =
            {"_id", "name", "score", "time", "difficulty", "submission_id"};

    private final RankDbHelper helper;

    public SqliteRankDao(Context context) {
        this(new RankDbHelper(context));
    }

    /** Isolated database for tests; production goes through the single-argument constructor. */
    public SqliteRankDao(Context context, String databaseName) {
        this(new RankDbHelper(context, databaseName));
    }

    private SqliteRankDao(RankDbHelper helper) {
        this.helper = helper;
    }

    @Override public synchronized void close() { helper.close(); }

    @Override public synchronized long insert(RankRecord record) {
        Objects.requireNonNull(record, "record");
        if (record.getId() != 0) throw new IllegalArgumentException("insert requires draft id=0");
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            RankRecord existing = findBySubmission(db, record.getSubmissionId());
            if (existing != null) {
                if (!existing.samePayload(record)) {
                    throw new RankStorageException("Submission payload conflict");
                }
                db.setTransactionSuccessful();
                return existing.getId();
            }
            ContentValues values = new ContentValues();
            values.put("name", record.getName());
            values.put("score", record.getScore());
            values.put("time", record.getTime());
            values.put("difficulty", record.getDifficulty());
            values.put("submission_id", record.getSubmissionId());
            long id = db.insertOrThrow(RankDbHelper.TABLE, null, values);
            if (id <= 0) throw new RankStorageException("SQLite returned invalid id");
            db.setTransactionSuccessful();
            return id;
        } catch (SQLiteException error) {
            throw new RankStorageException("insert failed", error);
        } finally {
            db.endTransaction();
        }
    }

    @Override public synchronized List<RankRecord> listByDifficulty(int difficulty) {
        RankRecord.requireDifficulty(difficulty);
        List<RankRecord> result = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor cursor = db.query(RankDbHelper.TABLE, COLUMNS, "difficulty=?",
                new String[]{String.valueOf(difficulty)}, null, null,
                "score DESC, time DESC, _id DESC")) {
            while (cursor.moveToNext()) result.add(read(cursor));
        } catch (SQLiteException error) {
            throw new RankStorageException("query failed", error);
        }
        return result;
    }

    @Override public synchronized boolean deleteById(long id) {
        if (id <= 0) throw new IllegalArgumentException("id must be positive");
        SQLiteDatabase db = helper.getWritableDatabase();
        try {
            return db.delete(RankDbHelper.TABLE, "_id=?", new String[]{String.valueOf(id)}) == 1;
        } catch (SQLiteException error) {
            throw new RankStorageException("delete failed", error);
        }
    }

    private static RankRecord findBySubmission(SQLiteDatabase db, String submissionId) {
        try (Cursor cursor = db.query(RankDbHelper.TABLE, COLUMNS, "submission_id=?",
                new String[]{submissionId}, null, null, null)) {
            return cursor.moveToFirst() ? read(cursor) : null;
        }
    }

    private static RankRecord read(Cursor cursor) {
        return new RankRecord(
                cursor.getLong(cursor.getColumnIndexOrThrow("_id")),
                cursor.getString(cursor.getColumnIndexOrThrow("name")),
                cursor.getInt(cursor.getColumnIndexOrThrow("score")),
                cursor.getLong(cursor.getColumnIndexOrThrow("time")),
                cursor.getInt(cursor.getColumnIndexOrThrow("difficulty")),
                cursor.getString(cursor.getColumnIndexOrThrow("submission_id")));
    }
}
