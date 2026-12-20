package com.xuebaixd.bairplay.storage;

public final class ReplaySummary {
    private final String gameId;
    private final String roomId;
    private final String mapId;
    private final int mapVersion;
    private final long startTime;
    private final int durationMs;
    private final int playerCount;
    private final long expiresAt;

    public ReplaySummary(String gameId,
                         String roomId,
                         String mapId,
                         int mapVersion,
                         long startTime,
                         int durationMs,
                         int playerCount,
                         long expiresAt) {
        this.gameId = gameId;
        this.roomId = roomId;
        this.mapId = mapId;
        this.mapVersion = mapVersion;
        this.startTime = startTime;
        this.durationMs = durationMs;
        this.playerCount = playerCount;
        this.expiresAt = expiresAt;
    }

    public String gameId() { return gameId; }
    public String roomId() { return roomId; }
    public String mapId() { return mapId; }
    public int mapVersion() { return mapVersion; }
    public long startTime() { return startTime; }
    public int durationMs() { return durationMs; }
    public int playerCount() { return playerCount; }
    public long expiresAt() { return expiresAt; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof ReplaySummary)) return false;
        ReplaySummary other = (ReplaySummary) obj;
        return java.util.Objects.equals(gameId, other.gameId)
                && java.util.Objects.equals(roomId, other.roomId)
                && java.util.Objects.equals(mapId, other.mapId)
                && mapVersion == other.mapVersion
                && startTime == other.startTime
                && durationMs == other.durationMs
                && playerCount == other.playerCount
                && expiresAt == other.expiresAt;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(gameId, roomId, mapId, mapVersion, startTime, durationMs, playerCount, expiresAt);
    }
}
