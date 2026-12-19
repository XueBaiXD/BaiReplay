package com.xuebaixd.bairplay.storage;

public record ReplaySummary(
        String gameId,
        String roomId,
        String mapId,
        int mapVersion,
        long startTime,
        int durationMs,
        int playerCount,
        long expiresAt
) {}