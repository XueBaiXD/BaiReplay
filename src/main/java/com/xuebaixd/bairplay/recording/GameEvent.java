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
public final class GameEvent {
    private final int tick;
    private final GameEventType type;
    private final UUID player;
    private final String data;

    public GameEvent(int tick, GameEventType type, UUID player, String data) {
        this.tick = tick;
        this.type = type;
        this.player = player;
        this.data = data;
    }

    public int tick() { return tick; }
    public GameEventType type() { return type; }
    public UUID player() { return player; }
    public String data() { return data; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof GameEvent)) return false;
        GameEvent other = (GameEvent) obj;
        return tick == other.tick
                && java.util.Objects.equals(type, other.type)
                && java.util.Objects.equals(player, other.player)
                && java.util.Objects.equals(data, other.data);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(tick, type, player, data);
    }
}
