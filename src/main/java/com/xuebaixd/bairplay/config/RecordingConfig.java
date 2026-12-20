package com.xuebaixd.bairplay.config;

import java.util.Set;

public final class RecordingConfig {
    private final int bufferSizeMb;
    private final int flushIntervalSeconds;
    private final Set<String> packetBlacklist;
    private final int autoStopEmptySeconds;
    private final int maxDurationMinutes;
    private final int maxSamples;
    private final boolean recordEntities;

    public RecordingConfig(int bufferSizeMb,
                           int flushIntervalSeconds,
                           Set<String> packetBlacklist,
                           int autoStopEmptySeconds,
                           int maxDurationMinutes,
                           int maxSamples,
                           boolean recordEntities) {
        this.bufferSizeMb = bufferSizeMb;
        this.flushIntervalSeconds = flushIntervalSeconds;
        this.packetBlacklist = packetBlacklist;
        this.autoStopEmptySeconds = autoStopEmptySeconds;
        this.maxDurationMinutes = maxDurationMinutes;
        this.maxSamples = maxSamples;
        this.recordEntities = recordEntities;
    }

    public int bufferSizeMb() { return bufferSizeMb; }
    public int flushIntervalSeconds() { return flushIntervalSeconds; }
    public Set<String> packetBlacklist() { return packetBlacklist; }
    public int autoStopEmptySeconds() { return autoStopEmptySeconds; }
    public int maxDurationMinutes() { return maxDurationMinutes; }
    public int maxSamples() { return maxSamples; }
    public boolean recordEntities() { return recordEntities; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof RecordingConfig)) return false;
        RecordingConfig other = (RecordingConfig) obj;
        return bufferSizeMb == other.bufferSizeMb
                && flushIntervalSeconds == other.flushIntervalSeconds
                && java.util.Objects.equals(packetBlacklist, other.packetBlacklist)
                && autoStopEmptySeconds == other.autoStopEmptySeconds
                && maxDurationMinutes == other.maxDurationMinutes
                && maxSamples == other.maxSamples
                && recordEntities == other.recordEntities;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(bufferSizeMb, flushIntervalSeconds, packetBlacklist, autoStopEmptySeconds, maxDurationMinutes, maxSamples, recordEntities);
    }
}
