package edu.hitsz.net;

import org.json.JSONObject;

/** One row of the server-side leaderboard. */
public final class CloudScore {
    private final int rank;
    private final long userId;
    private final String nickname;
    private final int score;
    private final String gameTime;

    public CloudScore(int rank, long userId, String nickname, int score, String gameTime) {
        this.rank = rank;
        this.userId = userId;
        this.nickname = nickname;
        this.score = score;
        this.gameTime = gameTime;
    }

    public static CloudScore from(JSONObject json) {
        return new CloudScore(
                json.optInt("rank", 0),
                json.optLong("userId", 0L),
                json.optString("nickname", ""),
                json.optInt("score", 0),
                json.optString("gameTime", ""));
    }

    public int getRank() { return rank; }

    public long getUserId() { return userId; }

    public String getNickname() { return nickname; }

    public int getScore() { return score; }

    /** Server sends yyyy-MM-ddTHH:mm:ss; the list shows it with a space instead. */
    public String getDisplayTime() { return gameTime.replace('T', ' '); }
}
