package com.xuebaixd.bairplay.recording;

import java.util.Objects;
import java.util.UUID;

/**
 * 一次玩家状态快照。
 *
 * 护甲字段顺序固定为 helmet / chestplate / leggings / boots，
 * 序列化时按此顺序写入，修改顺序等同于修改二进制格式。
 */
public final class PlayerState {
    private final UUID uuid;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;
    private final float health;
    private final float absorption;
    private final boolean sneaking;
    private final boolean sprinting;
    private final boolean onGround;
    private final String mainHand;
    private final String offHand;
    private final String helmet;
    private final String chestplate;
    private final String leggings;
    private final String boots;

    public PlayerState(UUID uuid,
                       double x,
                       double y,
                       double z,
                       float yaw,
                       float pitch,
                       float health,
                       float absorption,
                       boolean sneaking,
                       boolean sprinting,
                       boolean onGround,
                       String mainHand,
                       String offHand,
                       String helmet,
                       String chestplate,
                       String leggings,
                       String boots) {
        this.uuid = uuid;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.health = health;
        this.absorption = absorption;
        this.sneaking = sneaking;
        this.sprinting = sprinting;
        this.onGround = onGround;
        this.mainHand = mainHand;
        this.offHand = offHand;
        this.helmet = helmet;
        this.chestplate = chestplate;
        this.leggings = leggings;
        this.boots = boots;
    }

    public UUID uuid() { return uuid; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public float health() { return health; }
    public float absorption() { return absorption; }
    public boolean sneaking() { return sneaking; }
    public boolean sprinting() { return sprinting; }
    public boolean onGround() { return onGround; }
    public String mainHand() { return mainHand; }
    public String offHand() { return offHand; }
    public String helmet() { return helmet; }
    public String chestplate() { return chestplate; }
    public String leggings() { return leggings; }
    public String boots() { return boots; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof PlayerState)) return false;
        PlayerState other = (PlayerState) obj;
        return java.util.Objects.equals(uuid, other.uuid)
                && Double.compare(x, other.x) == 0
                && Double.compare(y, other.y) == 0
                && Double.compare(z, other.z) == 0
                && Float.compare(yaw, other.yaw) == 0
                && Float.compare(pitch, other.pitch) == 0
                && Float.compare(health, other.health) == 0
                && Float.compare(absorption, other.absorption) == 0
                && sneaking == other.sneaking
                && sprinting == other.sprinting
                && onGround == other.onGround
                && java.util.Objects.equals(mainHand, other.mainHand)
                && java.util.Objects.equals(offHand, other.offHand)
                && java.util.Objects.equals(helmet, other.helmet)
                && java.util.Objects.equals(chestplate, other.chestplate)
                && java.util.Objects.equals(leggings, other.leggings)
                && java.util.Objects.equals(boots, other.boots);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(uuid, x, y, z, yaw, pitch, health, absorption, sneaking, sprinting, onGround, mainHand, offHand, helmet, chestplate, leggings, boots);
    }

    public boolean differs(PlayerState other, double moveThreshold, float rotThreshold) {
        if (other == null) return true;

        if (other.sneaking != sneaking) return true;
        if (other.sprinting != sprinting) return true;
        if (Math.abs(other.health - health) > 0.01f) return true;
        if (Math.abs(other.absorption - absorption) > 0.01f) return true;

        if (!Objects.equals(other.mainHand, mainHand)) return true;
        if (!Objects.equals(other.offHand, offHand)) return true;
        if (!Objects.equals(other.helmet, helmet)) return true;
        if (!Objects.equals(other.chestplate, chestplate)) return true;
        if (!Objects.equals(other.leggings, leggings)) return true;
        if (!Objects.equals(other.boots, boots)) return true;

        double dx = other.x - x;
        double dy = other.y - y;
        double dz = other.z - z;
        if (dx * dx + dy * dy + dz * dz > moveThreshold * moveThreshold) return true;

        if (Math.abs(other.yaw - yaw) > rotThreshold) return true;
        if (Math.abs(other.pitch - pitch) > rotThreshold) return true;

        return false;
    }
}
