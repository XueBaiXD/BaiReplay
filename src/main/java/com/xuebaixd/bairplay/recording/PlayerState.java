package com.xuebaixd.bairplay.recording;

import java.util.Objects;
import java.util.UUID;

/**
 * 一次玩家状态快照。
 *
 * 护甲字段顺序固定为 helmet / chestplate / leggings / boots，
 * 序列化时按此顺序写入，修改顺序等同于修改二进制格式。
 */
public record PlayerState(
        UUID uuid,
        double x, double y, double z,
        float yaw, float pitch,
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
        String boots
) {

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
