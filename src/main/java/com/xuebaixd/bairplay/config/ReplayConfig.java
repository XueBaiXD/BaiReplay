package com.xuebaixd.bairplay.config;

public record ReplayConfig(
        String serverName,
        java.util.Map<String, MapEntry> maps,
        double defaultSpeed,
        int fastForwardInterval,
        boolean showEntities
) {
    public MapEntry find(String mapId) {
        return maps.get(mapId);
    }
}
