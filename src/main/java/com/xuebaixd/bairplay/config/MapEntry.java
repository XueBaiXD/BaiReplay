package com.xuebaixd.bairplay.config;

/**
 * 一张回放地图的注册信息。
 *
 * @param displayName GUI 里显示的地图名，留空时回退到 mapId
 */
public final class MapEntry {
    private final String mapId;
    private final String world;
    private final int version;
    private final String displayName;

    public MapEntry(String mapId, String world, int version, String displayName) {
        this.mapId = mapId;
        this.world = world;
        this.version = version;
        this.displayName = displayName;
    }

    public String mapId() { return mapId; }
    public String world() { return world; }
    public int version() { return version; }
    public String displayName() { return displayName; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof MapEntry)) return false;
        MapEntry other = (MapEntry) obj;
        return java.util.Objects.equals(mapId, other.mapId)
                && java.util.Objects.equals(world, other.world)
                && version == other.version
                && java.util.Objects.equals(displayName, other.displayName);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(mapId, world, version, displayName);
    }

    /** 用于界面展示的名字。 */
    public String name() {
        return (displayName == null || displayName.trim().isEmpty()) ? mapId : displayName;
    }
}
