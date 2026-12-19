package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/**
 * 一次非玩家实体生成（怪物、弹射物、TNT）。
 *
 * @param type Bukkit EntityType 名字，例如 ZOMBIE / ARROW / PRIMED_TNT
 */
public record EntitySpawn(
        int tick,
        UUID uuid,
        String type,
        double x, double y, double z,
        float yaw, float pitch
) {}
