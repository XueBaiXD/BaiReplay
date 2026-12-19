package com.xuebaixd.bairplay.config;

import java.util.Set;

public record RecordingConfig(
        int bufferSizeMb,
        int flushIntervalSeconds,
        Set<String> packetBlacklist,
        int autoStopEmptySeconds,
        int maxDurationMinutes,
        int maxSamples,
        boolean recordEntities
) {}
