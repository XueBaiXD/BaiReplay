package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/**
 * 一次非玩家实体生成（怪物、弹射物、TNT）。
 *
 * @param type Bukkit EntityType 名字，例如 ZOMBIE / ARROW / PRIMED_TNT
 */
public final class EntitySpawn {
    private final int tick;
    private final UUID uuid;
    private final String type;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;

    public EntitySpawn(int tick,
                       UUID uuid,
                       String type,
                       double x,
                       double y,
                       double z,
                       float yaw,
                       float pitch) {
        this.tick = tick;
        this.uuid = uuid;
        this.type = type;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public int tick() { return tick; }
    public UUID uuid() { return uuid; }
    public String type() { return type; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof EntitySpawn)) return false;
        EntitySpawn other = (EntitySpawn) obj;
        return tick == other.tick
                && java.util.Objects.equals(uuid, other.uuid)
                && java.util.Objects.equals(type, other.type)
                && Double.compare(x, other.x) == 0
                && Double.compare(y, other.y) == 0
                && Double.compare(z, other.z) == 0
                && Float.compare(yaw, other.yaw) == 0
                && Float.compare(pitch, other.pitch) == 0;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(tick, uuid, type, x, y, z, yaw, pitch);
    }
}
