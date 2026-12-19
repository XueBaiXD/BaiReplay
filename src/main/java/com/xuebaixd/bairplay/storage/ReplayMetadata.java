package com.xuebaixd.bairplay.storage;

import java.util.Map;
import java.util.UUID;

public record ReplayMetadata(
        String gameId,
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
        long expiresAt
) {}