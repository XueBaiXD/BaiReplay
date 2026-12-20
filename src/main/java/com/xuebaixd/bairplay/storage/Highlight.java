package com.xuebaixd.bairplay.storage;

import java.util.UUID;

/**
 * 一条玩家提交的高光。
 *
 * @param status 0 = 待审核，1 = 通过，2 = 驳回
 */
public final class Highlight {
    private final long id;
    private final String roomId;
    private final UUID playerUuid;
    private final String playerName;
    private final int tick;
    private final String note;
    private final int status;
    private final long createdAt;

    public Highlight(long id,
                     String roomId,
                     UUID playerUuid,
                     String playerName,
                     int tick,
                     String note,
                     int status,
                     long createdAt) {
        this.id = id;
        this.roomId = roomId;
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.tick = tick;
        this.note = note;
        this.status = status;
        this.createdAt = createdAt;
    }

    public long id() { return id; }
    public String roomId() { return roomId; }
    public UUID playerUuid() { return playerUuid; }
    public String playerName() { return playerName; }
    public int tick() { return tick; }
    public String note() { return note; }
    public int status() { return status; }
    public long createdAt() { return createdAt; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof Highlight)) return false;
        Highlight other = (Highlight) obj;
        return id == other.id
                && java.util.Objects.equals(roomId, other.roomId)
                && java.util.Objects.equals(playerUuid, other.playerUuid)
                && java.util.Objects.equals(playerName, other.playerName)
                && tick == other.tick
                && java.util.Objects.equals(note, other.note)
                && status == other.status
                && createdAt == other.createdAt;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(id, roomId, playerUuid, playerName, tick, note, status, createdAt);
    }
    public static final int STATUS_PENDING = 0;
    public static final int STATUS_APPROVED = 1;
    public static final int STATUS_REJECTED = 2;

    public String statusText() {
        switch (status) {
            case STATUS_APPROVED: return "§a已通过";
            case STATUS_REJECTED: return "§c已驳回";
            default: return "§e待审核";
        }
    }
}
