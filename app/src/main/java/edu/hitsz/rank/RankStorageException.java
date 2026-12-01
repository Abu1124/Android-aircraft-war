package edu.hitsz.rank;

/** Storage failure, not an empty result or a successful write. */
public final class RankStorageException extends RuntimeException {
    public RankStorageException(String message) { super(message); }
    public RankStorageException(String message, Throwable cause) { super(message, cause); }
}
