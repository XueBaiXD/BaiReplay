package com.xuebaixd.bairplay.storage;

/**
 * 记录玩家进入回放前的位置，退出时用于恢复。
 */
public record ReturnLocation(
        String server,
        String world,
        double x, double y, double z,
        float yaw, float pitch
) {}