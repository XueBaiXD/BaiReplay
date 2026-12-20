package com.xuebaixd.bairplay.recording;

public final class RecordingConstants {

    /**
     * 回放格式版本。
     * v1：初版
     * v2：装备字段（主手/副手）
     * v3：皮肤字段
     * v4：absorption 字段 + BED_DESTROYED 事件
     * v5：护甲四件套 + 动作流（挥手/受击/死亡）+ 聊天流
     * v6：非玩家实体流（生成/移动/消失）
     */
    public static final int FORMAT_VERSION = 6;

    public static final int MAGIC = 0x42414952;

    /** 录制与解析共用格式上限，不能写出本版本无法读取的流。 */
    public static final int MAX_UNCOMPRESSED_BYTES = 512 * 1024 * 1024;
    public static final int MAX_PLAYERS = 512;
    public static final int MAX_SKINS = 512;
    public static final int MAX_STATES = 2_000_000;
    public static final int MAX_BLOCKS = 5_000_000;
    public static final int MAX_EVENTS = 100_000;
    public static final int MAX_ACTIONS = 5_000_000;
    public static final int MAX_CHATS = 200_000;
    public static final int MAX_ENTITY_SPAWNS = 4096;
    public static final int MAX_ENTITY_MOTIONS = 2_000_000;
    public static final int MAX_ENTITY_DESPAWNS = 4096;

    public static int sampleLimit(int configured) {
        return configured <= 0 ? MAX_STATES : Math.min(configured, MAX_STATES);
    }

    public static final int IDLE_SAMPLE_INTERVAL = 20;

    public static final int MIN_SAMPLE_INTERVAL = 2;

    public static final double MOVE_THRESHOLD = 0.03;

    public static final float ROTATION_THRESHOLD = 2.0f;

    /** 单局最多追踪的非玩家实体数量 */
    public static final int MAX_TRACKED_ENTITIES = 512;

    /** 单个实体最多记录多少个移动样本 */
    public static final int MAX_MOTION_PER_ENTITY = 20_000;

    private RecordingConstants() {}
}
