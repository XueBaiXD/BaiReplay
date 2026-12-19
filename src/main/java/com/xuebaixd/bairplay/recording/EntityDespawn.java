package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/** 一次非玩家实体消失（死亡、拾取、超时等）。 */
public record EntityDespawn(
        int tick,
        UUID uuid
) {}
