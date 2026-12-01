package edu.hitsz.net;

/** 大厅里的一位在线玩家。 */
public final class OnlineUser {
    private final long userId;
    private final String nickname;

    public OnlineUser(long userId, String nickname) {
        this.userId = userId;
        this.nickname = nickname;
    }

    public long getUserId() { return userId; }

    public String getNickname() { return nickname; }
}
