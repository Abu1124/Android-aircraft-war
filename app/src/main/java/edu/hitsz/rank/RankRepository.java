package edu.hitsz.rank;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** UI-owned async bridge. DAO implementations remain synchronous and Android-UI independent. */
public final class RankRepository {
    public interface Callback<T> {
        void onSuccess(T value);
        void onError(RuntimeException error);
    }
    private interface Work<T> { T run(); }
    private static RankRepository instance;
    private final RankDao dao;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "rank-storage"));
    private final Handler main = new Handler(Looper.getMainLooper());
    private RankRepository(Context context) { dao = RankDaoFactory.get(context); }
    public static synchronized RankRepository get(Context context) {
        if (instance == null) instance = new RankRepository(context.getApplicationContext());
        return instance;
    }
    private <T> void execute(Work<T> work, Callback<T> callback) {
        worker.execute(() -> {
            try {
                T value = work.run();
                main.post(() -> callback.onSuccess(value));
            } catch (RuntimeException error) {
                Log.e("AircraftWarRank", "Rank storage operation failed", error);
                main.post(() -> callback.onError(error));
            }
        });
    }
    public void insert(RankRecord record, Callback<Long> callback) {
        execute(() -> {
            long id = dao.insert(record);
            if (id <= 0) throw new RankStorageException("DAO returned invalid id");
            return id;
        }, callback);
    }
    public void listByDifficulty(int difficulty, Callback<List<RankRecord>> callback) {
        execute(() -> {
            List<RankRecord> records = dao.listByDifficulty(difficulty);
            if (records == null) throw new RankStorageException("DAO returned null list");
            return records;
        }, callback);
    }
    public void deleteById(long id, Callback<Boolean> callback) {
        execute(() -> dao.deleteById(id), callback);
    }
}
