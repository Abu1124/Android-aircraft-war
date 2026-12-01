package edu.hitsz.rank;

import java.util.Comparator;
import java.util.Objects;

/** Immutable shared contract. id=0 is a draft; persisted/query records have id>0. */
public final class RankRecord {
    public static final int EASY = 0, NORMAL = 1, HARD = 2;
    public static final int MAX_NAME_LENGTH = 20;
    public static final Comparator<RankRecord> ORDER = Comparator
            .comparingInt(RankRecord::getScore).reversed()
            .thenComparing(Comparator.comparingLong(RankRecord::getTime).reversed())
            .thenComparing(Comparator.comparingLong(RankRecord::getId).reversed());
    private final long id, time;
    private final String name, submissionId;
    private final int score, difficulty;

    public RankRecord(long id, String name, int score, long time, int difficulty, String submissionId) {
        if (id < 0 || score < 0 || time <= 0) throw new IllegalArgumentException("Invalid id, score or time");
        requireDifficulty(difficulty);
        String trimmed = Objects.requireNonNull(name, "name").trim();
        if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > MAX_NAME_LENGTH
                || trimmed.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Name must contain 1-20 visible characters");
        }
        if (submissionId == null || !submissionId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("Invalid submissionId");
        }
        this.id = id; this.name = trimmed; this.score = score;
        this.time = time; this.difficulty = difficulty; this.submissionId = submissionId;
    }
    public static void requireDifficulty(int difficulty) {
        if (difficulty < EASY || difficulty > HARD) throw new IllegalArgumentException("Invalid difficulty");
    }
    public long getId() { return id; }
    public String getName() { return name; }
    public int getScore() { return score; }
    public long getTime() { return time; }
    public int getDifficulty() { return difficulty; }
    public String getSubmissionId() { return submissionId; }
    public RankRecord withId(long value) {
        return new RankRecord(value, name, score, time, difficulty, submissionId);
    }
    public boolean samePayload(RankRecord other) {
        return name.equals(other.name) && score == other.score && time == other.time
                && difficulty == other.difficulty && submissionId.equals(other.submissionId);
    }
}
