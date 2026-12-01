package edu.hitsz.rank;

import java.util.List;

/** Synchronous storage boundary. Call off the UI thread. Implementations must be thread-safe. */
public interface RankDao {
    /** Draft id must be 0. Return positive id; retrying the same submission returns its original id. */
    long insert(RankRecord record);
    /** Return a detached, non-null list ordered by score DESC, time DESC, id DESC. */
    List<RankRecord> listByDifficulty(int difficulty);
    /** Delete by stable id, never display position. Missing id returns false. */
    boolean deleteById(long id);
}
