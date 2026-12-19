package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/** 一次非玩家实体的位置样本。 */
public record EntityMotion(
        int tick,
        UUID uuid,
        double x, double y, double z,
        float yaw, float pitch
) {}
