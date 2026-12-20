package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/** 一次非玩家实体消失（死亡、拾取、超时等）。 */
public final class EntityDespawn {
    private final int tick;
    private final UUID uuid;

    public EntityDespawn(int tick, UUID uuid) {
        this.tick = tick;
        this.uuid = uuid;
    }

    public int tick() { return tick; }
    public UUID uuid() { return uuid; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof EntityDespawn)) return false;
        EntityDespawn other = (EntityDespawn) obj;
        return tick == other.tick
                && java.util.Objects.equals(uuid, other.uuid);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(tick, uuid);
    }
}
