package com.xuebaixd.bairplay.storage;

import java.util.Map;
import java.util.UUID;

public final class ReplayMetadata {
    private final String gameId;
    private final String roomId;
    private final String serverId;
    private final String mapId;
    private final int mapVersion;
    private final long startTime;
    private final long endTime;
    private final int durationMs;
    private final int playerCount;
    private final Map<UUID, String> players;
    private final int formatVersion;
    private final long sizeBytes;
    private final String checksum;
    private final long createdAt;
    private final long expiresAt;

    public ReplayMetadata(String gameId,
                          String roomId,
                          String serverId,
                          String mapId,
                          int mapVersion,
                          long startTime,
                          long endTime,
                          int durationMs,
                          int playerCount,
                          Map<UUID, String> players,
                          int formatVersion,
                          long sizeBytes,
                          String checksum,
                          long createdAt,
                          long expiresAt) {
        this.gameId = gameId;
        this.roomId = roomId;
        this.serverId = serverId;
        this.mapId = mapId;
        this.mapVersion = mapVersion;
        this.startTime = startTime;
        this.endTime = endTime;
        this.durationMs = durationMs;
        this.playerCount = playerCount;
        this.players = players;
        this.formatVersion = formatVersion;
        this.sizeBytes = sizeBytes;
        this.checksum = checksum;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public String gameId() { return gameId; }
    public String roomId() { return roomId; }
    public String serverId() { return serverId; }
    public String mapId() { return mapId; }
    public int mapVersion() { return mapVersion; }
    public long startTime() { return startTime; }
    public long endTime() { return endTime; }
    public int durationMs() { return durationMs; }
    public int playerCount() { return playerCount; }
    public Map<UUID, String> players() { return players; }
    public int formatVersion() { return formatVersion; }
    public long sizeBytes() { return sizeBytes; }
    public String checksum() { return checksum; }
    public long createdAt() { return createdAt; }
    public long expiresAt() { return expiresAt; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof ReplayMetadata)) return false;
        ReplayMetadata other = (ReplayMetadata) obj;
        return java.util.Objects.equals(gameId, other.gameId)
                && java.util.Objects.equals(roomId, other.roomId)
                && java.util.Objects.equals(serverId, other.serverId)
                && java.util.Objects.equals(mapId, other.mapId)
                && mapVersion == other.mapVersion
                && startTime == other.startTime
                && endTime == other.endTime
                && durationMs == other.durationMs
                && playerCount == other.playerCount
                && java.util.Objects.equals(players, other.players)
                && formatVersion == other.formatVersion
                && sizeBytes == other.sizeBytes
                && java.util.Objects.equals(checksum, other.checksum)
                && createdAt == other.createdAt
                && expiresAt == other.expiresAt;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(gameId, roomId, serverId, mapId, mapVersion, startTime, endTime, durationMs, playerCount, players, formatVersion, sizeBytes, checksum, createdAt, expiresAt);
    }
}
