package edu.hitsz.rank;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Integration stub only: no file, database, network or pre-filled fake scores. */
public final class MemoryRankDao implements RankDao {
    private final List<RankRecord> records = new ArrayList<>();
    private long nextId = 1;
    @Override public synchronized long insert(RankRecord record) {
        Objects.requireNonNull(record, "record");
        if (record.getId() != 0) throw new IllegalArgumentException("insert requires draft id=0");
        for (RankRecord existing : records) {
            if (existing.getSubmissionId().equals(record.getSubmissionId())) {
                if (!existing.samePayload(record)) throw new RankStorageException("Submission payload conflict");
                return existing.getId();
            }
        }
        long id = nextId++;
        records.add(record.withId(id));
        return id;
    }
    @Override public synchronized List<RankRecord> listByDifficulty(int difficulty) {
        RankRecord.requireDifficulty(difficulty);
        List<RankRecord> result = new ArrayList<>();
        for (RankRecord record : records) if (record.getDifficulty() == difficulty) result.add(record);
        result.sort(RankRecord.ORDER);
        return result;
    }
    @Override public synchronized boolean deleteById(long id) {
        if (id <= 0) throw new IllegalArgumentException("id must be positive");
        return records.removeIf(record -> record.getId() == id);
    }
}
