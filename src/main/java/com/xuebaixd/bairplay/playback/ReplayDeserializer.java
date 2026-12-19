package com.xuebaixd.bairplay.playback;

import com.xuebaixd.bairplay.playback.data.PlayerTimeline;
import com.xuebaixd.bairplay.playback.data.ReplayData;
import com.xuebaixd.bairplay.recording.*;
import com.xuebaixd.bairplay.recording.serializer.LZ4Util;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.*;

/**
 * 回放数据反序列化。
 *
 * 格式版本演进（serializer 只写当前版本，这里负责向下兼容读取）：
 *   v1：玩家状态（无吸收、无装备），无皮肤段
 *   v2：玩家状态新增主手/副手物品
 *   v3：新增皮肤段
 *   v4：玩家状态新增 absorption；事件枚举插入 BED_DESTROYED
 *   v5：玩家状态新增护甲四件套；新增动作流与聊天流
 *
 * 所有计数字段都做了上限 + 剩余字节校验，损坏数据会得到明确的 IOException，
 * 而不是 OutOfMemoryError。
 */
public final class ReplayDeserializer {

    private static final int MIN_VERSION = 1;

    private static final int MAX_PLAYERS = 512;
    private static final int MAX_SKINS = 512;
    private static final int MAX_STATES = 2_000_000;
    private static final int MAX_BLOCKS = 5_000_000;
    private static final int MAX_EVENTS = 100_000;
    private static final int MAX_ACTIONS = 5_000_000;
    private static final int MAX_CHATS = 200_000;
    private static final int MAX_ENTITY_SPAWNS = 4096;
    private static final int MAX_ENTITY_MOTIONS = 2_000_000;
    private static final int MAX_ENTITY_DESPAWNS = 4096;

    /** 单条记录的最小字节数，用来反推"剩余字节够不够装下这么多条" */
    private static final int MIN_BYTES_PLAYER = 18;
    private static final int MIN_BYTES_SKIN = 20;
    private static final int MIN_BYTES_STATE = 44;
    private static final int MIN_BYTES_BLOCK = 18;
    private static final int MIN_BYTES_EVENT = 23;
    private static final int MIN_BYTES_ACTION = 21;
    private static final int MIN_BYTES_CHAT = 22;
    private static final int MIN_BYTES_ENTITY_SPAWN = 45;
    private static final int MIN_BYTES_ENTITY_MOTION = 42;
    private static final int MIN_BYTES_ENTITY_DESPAWN = 20;

    private ReplayDeserializer() {}

    public static ReplayData deserialize(byte[] data) throws IOException {
        if (data == null || data.length < 8) {
            throw new IOException("回放数据过短");
        }

        int originalLength = ((data[0] & 0xFF) << 24)
                | ((data[1] & 0xFF) << 16)
                | ((data[2] & 0xFF) << 8)
                | (data[3] & 0xFF);

        if (originalLength <= 0 || originalLength > 512 * 1024 * 1024) {
            throw new IOException("回放原始长度异常: " + originalLength);
        }

        byte[] compressed = new byte[data.length - 4];
        System.arraycopy(data, 4, compressed, 0, compressed.length);

        byte[] raw;
        try {
            raw = LZ4Util.decompress(compressed, originalLength);
        } catch (Exception e) {
            throw new IOException("LZ4 解压失败: " + e.getMessage(), e);
        }

        DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw));

        int magic = in.readInt();
        if (magic != RecordingConstants.MAGIC) {
            throw new IOException("非法回放数据: magic=0x" + Integer.toHexString(magic));
        }

        int format = in.readByte() & 0xFF;
        if (format < MIN_VERSION || format > RecordingConstants.FORMAT_VERSION) {
            throw new IOException("回放格式版本不匹配: " + format
                    + "（当前支持 " + MIN_VERSION + "~" + RecordingConstants.FORMAT_VERSION
                    + "）。如果该回放由更新版本的插件录制，请升级 BaiReplay 后再观看");
        }

        try {
            return readBody(in, format);
        } catch (IOException e) {
            throw new IOException("回放数据损坏（格式 v" + format + "）: " + e.getMessage(), e);
        } catch (RuntimeException e) {
            throw new IOException("回放数据损坏（格式 v" + format + "）: "
                    + e.getClass().getSimpleName() + " - " + e.getMessage(), e);
        }
    }

    private static ReplayData readBody(DataInputStream in, int format) throws IOException {
        String gameId = in.readUTF();
        String roomId = in.readUTF();
        String mapId = in.readUTF();
        String serverId = in.readUTF();
        int mapVersion = in.readInt();
        long startTime = in.readLong();
        long endTime = in.readLong();

        // ===== 玩家 =====
        int pc = readCount(in, MAX_PLAYERS, MIN_BYTES_PLAYER, "玩家数");
        Map<UUID, String> players = new LinkedHashMap<>();
        for (int i = 0; i < pc; i++) {
            UUID uuid = readUuid(in);
            players.put(uuid, in.readUTF());
        }

        // ===== 皮肤（v3+） =====
        Map<UUID, String[]> skins = new LinkedHashMap<>();
        if (format >= 3) {
            int sc = readCount(in, MAX_SKINS, MIN_BYTES_SKIN, "皮肤数");
            for (int i = 0; i < sc; i++) {
                UUID uuid = readUuid(in);
                String value = in.readUTF();
                String signature = in.readUTF();
                skins.put(uuid, new String[]{value, signature});
            }
        }

        // ===== 玩家状态 =====
        Map<UUID, PlayerTimeline> timelines = new HashMap<>();
        players.forEach((uuid, name) -> timelines.put(uuid, new PlayerTimeline(uuid, name)));

        int psCount = readCount(in, MAX_STATES, MIN_BYTES_STATE, "玩家状态数");
        for (int i = 0; i < psCount; i++) {
            int tick = in.readInt();
            PlayerState state = readPlayerState(in, format);
            PlayerTimeline tl = timelines.get(state.uuid());
            if (tl != null) tl.add(tick, state);
        }

        // ===== 方块变化 =====
        int bcCount = readCount(in, MAX_BLOCKS, MIN_BYTES_BLOCK, "方块变化数");
        List<ReplayData.TimedBlockChange> blockChanges = new ArrayList<>(bcCount);
        for (int i = 0; i < bcCount; i++) {
            int tick = in.readInt();
            int x = in.readInt();
            int y = in.readInt();
            int z = in.readInt();
            String blockData = in.readUTF();
            blockChanges.add(new ReplayData.TimedBlockChange(
                    tick, new BlockChange(x, y, z, blockData)));
        }

        // ===== 事件 =====
        int evCount = readCount(in, MAX_EVENTS, MIN_BYTES_EVENT, "事件数");
        List<GameEvent> events = new ArrayList<>(evCount);
        for (int i = 0; i < evCount; i++) {
            int tick = in.readInt();
            int ordinal = in.readByte() & 0xFF;
            GameEventType type = resolveEventType(format, ordinal);

            long hi = in.readLong();
            long lo = in.readLong();
            UUID player = (hi == 0L && lo == 0L) ? null : new UUID(hi, lo);

            String evData = in.readUTF();
            events.add(new GameEvent(tick, type, player, evData));
        }

        // ===== 动作流（v5+） =====
        List<PlayerAction> actions = new ArrayList<>();
        List<ChatMessage> chats = new ArrayList<>();
        List<EntitySpawn> entitySpawns = new ArrayList<>();
        List<EntityMotion> entityMotions = new ArrayList<>();
        List<EntityDespawn> entityDespawns = new ArrayList<>();
        if (format >= 5) {
            PlayerActionType[] actionTypes = PlayerActionType.values();

            int actionCount = readCount(in, MAX_ACTIONS, MIN_BYTES_ACTION, "动作数");
            actions = new ArrayList<>(Math.min(actionCount, 4096));
            for (int i = 0; i < actionCount; i++) {
                int tick = in.readInt();
                int ordinal = in.readByte() & 0xFF;
                PlayerActionType type = ordinal < actionTypes.length
                        ? actionTypes[ordinal] : PlayerActionType.SWING;
                UUID player = readUuid(in);
                actions.add(new PlayerAction(tick, type, player));
            }

            int chatCount = readCount(in, MAX_CHATS, MIN_BYTES_CHAT, "聊天数");
            chats = new ArrayList<>(Math.min(chatCount, 1024));
            for (int i = 0; i < chatCount; i++) {
                int tick = in.readInt();
                long hi = in.readLong();
                long lo = in.readLong();
                UUID player = (hi == 0L && lo == 0L) ? null : new UUID(hi, lo);
                String message = in.readUTF();
                chats.add(new ChatMessage(tick, player, message));
            }
        }

        // ===== 非玩家实体流（v6+） =====
        if (format >= 6) {
            int spawnCount = readCount(in, MAX_ENTITY_SPAWNS, MIN_BYTES_ENTITY_SPAWN, "实体生成数");
            entitySpawns = new ArrayList<>(spawnCount);
            for (int i = 0; i < spawnCount; i++) {
                int tick = in.readInt();
                UUID uuid = readUuid(in);
                String type = in.readUTF();
                double x = in.readDouble();
                double y = in.readDouble();
                double z = in.readDouble();
                float yaw = in.readFloat();
                float pitch = in.readFloat();
                entitySpawns.add(new EntitySpawn(tick, uuid, type, x, y, z, yaw, pitch));
            }

            int motionCount = readCount(in, MAX_ENTITY_MOTIONS, MIN_BYTES_ENTITY_MOTION, "实体移动数");
            entityMotions = new ArrayList<>(Math.min(motionCount, 8192));
            for (int i = 0; i < motionCount; i++) {
                int tick = in.readInt();
                UUID uuid = readUuid(in);
                double x = in.readDouble();
                double y = in.readDouble();
                double z = in.readDouble();
                float yaw = in.readFloat();
                float pitch = in.readFloat();
                entityMotions.add(new EntityMotion(tick, uuid, x, y, z, yaw, pitch));
            }

            int despawnCount = readCount(in, MAX_ENTITY_DESPAWNS, MIN_BYTES_ENTITY_DESPAWN, "实体消失数");
            entityDespawns = new ArrayList<>(despawnCount);
            for (int i = 0; i < despawnCount; i++) {
                int tick = in.readInt();
                UUID uuid = readUuid(in);
                entityDespawns.add(new EntityDespawn(tick, uuid));
            }
        }

        int totalTick = in.readInt();

        return new ReplayData(gameId, roomId, mapId, serverId, mapVersion,
                startTime, endTime, totalTick, players, skins,
                timelines, blockChanges, events, actions, chats,
                entitySpawns, entityMotions, entityDespawns);
    }

    private static PlayerState readPlayerState(DataInputStream in, int format) throws IOException {
        UUID uuid = readUuid(in);
        double x = in.readDouble();
        double y = in.readDouble();
        double z = in.readDouble();
        float yaw = in.readFloat();
        float pitch = in.readFloat();
        float health = in.readFloat();

        // v4 起在 health 之后插入 absorption
        float absorption = format >= 4 ? in.readFloat() : 0.0f;

        int flags = in.readByte();

        String mainHand = null;
        String offHand = null;
        if (format >= 2) {
            if (in.readBoolean()) mainHand = in.readUTF();
            if (in.readBoolean()) offHand = in.readUTF();
        }

        String helmet = null;
        String chestplate = null;
        String leggings = null;
        String boots = null;
        if (format >= 5) {
            if (in.readBoolean()) helmet = in.readUTF();
            if (in.readBoolean()) chestplate = in.readUTF();
            if (in.readBoolean()) leggings = in.readUTF();
            if (in.readBoolean()) boots = in.readUTF();
        }

        return new PlayerState(uuid, x, y, z, yaw, pitch, health, absorption,
                (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                mainHand, offHand, helmet, chestplate, leggings, boots);
    }

    /**
     * v4 在枚举中间插入了 BED_DESTROYED，旧数据的 ordinal 需要重映射，
     * 否则 v1~v3 的 ITEM_PICKUP / EXPLOSION / CUSTOM 会整体错位。
     */
    private static GameEventType resolveEventType(int format, int ordinal) {
        if (format >= 4) {
            GameEventType[] all = GameEventType.values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : GameEventType.CUSTOM;
        }
        return switch (ordinal) {
            case 0 -> GameEventType.PLAYER_DEATH;
            case 1 -> GameEventType.PLAYER_KILL;
            case 2 -> GameEventType.ITEM_PICKUP;
            case 3 -> GameEventType.EXPLOSION;
            default -> GameEventType.CUSTOM;
        };
    }

    private static UUID readUuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }

    /**
     * 读取一个计数字段并做双重校验：硬上限 + 剩余字节是否够。
     */
    private static int readCount(DataInputStream in, int hardCap,
                                 int minBytesPerEntry, String label) throws IOException {
        int count = in.readInt();
        if (count < 0) {
            throw new IOException(label + "为负数: " + count);
        }
        if (count > hardCap) {
            throw new IOException(label + "超过上限: " + count + " > " + hardCap);
        }
        if (minBytesPerEntry > 0) {
            long remaining = in.available();
            long maxByBytes = remaining / minBytesPerEntry;
            if (count > maxByBytes) {
                throw new IOException(label + "异常: " + count
                        + "（剩余 " + remaining + " 字节，不足以承载）");
            }
        }
        return count;
    }
}
