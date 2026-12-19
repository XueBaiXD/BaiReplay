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
public record PlayerAction(
        int tick,
        PlayerActionType type,
        UUID player
) {}
