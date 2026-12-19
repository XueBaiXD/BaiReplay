package com.xuebaixd.bairplay.recording;

/**
 * 游戏事件类型，用于回放书签跳转。
 * 仿照 Hypixel，记录游戏过程中的关键事件。
 */
public enum GameEventType {

    /** 玩家死亡 */
    PLAYER_DEATH,

    /** 玩家击杀 */
    PLAYER_KILL,

    /** 床被破坏 (BedWars) */
    BED_DESTROYED,

    /** 拾取重要物品 */
    ITEM_PICKUP,

    /** 爆炸发生 */
    EXPLOSION,

    /** 自定义事件（由外部插件自由定义） */
    CUSTOM
}