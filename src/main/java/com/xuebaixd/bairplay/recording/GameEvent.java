package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/**
 * 带 tick 的游戏事件，用于回放书签和事件时间轴。
 *
 * @param tick   事件发生的 tick
 * @param type   事件类型
 * @param player 相关玩家（可为 null，例如爆炸）
 * @param data   附加数据（自由文本，由搜打撤插件决定）
 */
public record GameEvent(
        int tick,
        GameEventType type,
        UUID player,
        String data
) {}