package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/** 一次非玩家实体的位置样本。 */
public final class EntityMotion {
    private final int tick;
    private final UUID uuid;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;

    public EntityMotion(int tick,
                        UUID uuid,
                        double x,
                        double y,
                        double z,
                        float yaw,
                        float pitch) {
        this.tick = tick;
        this.uuid = uuid;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public int tick() { return tick; }
    public UUID uuid() { return uuid; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof EntityMotion)) return false;
        EntityMotion other = (EntityMotion) obj;
        return tick == other.tick
                && java.util.Objects.equals(uuid, other.uuid)
                && Double.compare(x, other.x) == 0
                && Double.compare(y, other.y) == 0
                && Double.compare(z, other.z) == 0
                && Float.compare(yaw, other.yaw) == 0
                && Float.compare(pitch, other.pitch) == 0;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(tick, uuid, x, y, z, yaw, pitch);
    }
}
