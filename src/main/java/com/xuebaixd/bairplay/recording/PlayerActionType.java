package com.xuebaixd.bairplay.recording;

/**
 * 玩家动作类型。回放时按 tick 逐条回放到客户端。
 *
 * 序列化使用 ordinal，只允许在末尾追加，不允许插入或调序。
 */
public enum PlayerActionType {

    /** 挥手（左键 / 攻击） */
    SWING,

    /** 受击闪红 */
    HURT,

    /** 死亡倒地 */
    DEATH
}
