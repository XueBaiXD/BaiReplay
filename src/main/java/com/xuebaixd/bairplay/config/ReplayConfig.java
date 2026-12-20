package com.xuebaixd.bairplay.config;

public final class ReplayConfig {
    private final String serverName;
    private final java.util.Map<String, MapEntry> maps;
    private final double defaultSpeed;
    private final int fastForwardInterval;
    private final boolean showEntities;

    public ReplayConfig(String serverName, java.util.Map<String, MapEntry> maps, double defaultSpeed, int fastForwardInterval, boolean showEntities) {
        this.serverName = serverName;
        this.maps = maps;
        this.defaultSpeed = defaultSpeed;
        this.fastForwardInterval = fastForwardInterval;
        this.showEntities = showEntities;
    }

    public String serverName() { return serverName; }
    public java.util.Map<String, MapEntry> maps() { return maps; }
    public double defaultSpeed() { return defaultSpeed; }
    public int fastForwardInterval() { return fastForwardInterval; }
    public boolean showEntities() { return showEntities; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof ReplayConfig)) return false;
        ReplayConfig other = (ReplayConfig) obj;
        return java.util.Objects.equals(serverName, other.serverName)
                && java.util.Objects.equals(maps, other.maps)
                && Double.compare(defaultSpeed, other.defaultSpeed) == 0
                && fastForwardInterval == other.fastForwardInterval
                && showEntities == other.showEntities;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(serverName, maps, defaultSpeed, fastForwardInterval, showEntities);
    }
    public MapEntry find(String mapId) {
        return maps.get(mapId);
    }
}
