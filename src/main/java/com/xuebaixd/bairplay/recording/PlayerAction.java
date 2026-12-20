package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/**
 * 一次瞬时玩家动作（挥手、受击、死亡）。
 *
 * 这类数据量小、频率高，单独存一条流，不混进书签事件里。
 *
 * @param tick   发生的 tick
 * @param type   动作类型
 * @param player 动作所属玩家（伪装前的原始 UUID）
 */
public final class PlayerAction {
    private final int tick;
    private final PlayerActionType type;
    private final UUID player;

    public PlayerAction(int tick, PlayerActionType type, UUID player) {
        this.tick = tick;
        this.type = type;
        this.player = player;
    }

    public int tick() { return tick; }
    public PlayerActionType type() { return type; }
    public UUID player() { return player; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof PlayerAction)) return false;
        PlayerAction other = (PlayerAction) obj;
        return tick == other.tick
                && java.util.Objects.equals(type, other.type)
                && java.util.Objects.equals(player, other.player);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(tick, type, player);
    }
}
