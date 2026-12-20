package com.xuebaixd.bairplay.recording.serializer;

import com.xuebaixd.bairplay.recording.ChatMessage;
import com.xuebaixd.bairplay.recording.EntityDespawn;
import com.xuebaixd.bairplay.recording.EntityMotion;
import com.xuebaixd.bairplay.recording.EntitySpawn;
import com.xuebaixd.bairplay.recording.GameEvent;
import com.xuebaixd.bairplay.recording.PlayerAction;
import com.xuebaixd.bairplay.recording.PlayerState;
import com.xuebaixd.bairplay.recording.RecordingConstants;
import com.xuebaixd.bairplay.recording.ReplayRecorder;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 回放序列化。格式版本见 {@link RecordingConstants#FORMAT_VERSION}。
 *
 * 总体结构：
 *   [4字节原长][LZ4 压缩体]
 * 压缩体内的头部前置 4 字节 MAGIC，然后是格式版本号。
 */
public final class ReplaySerializer {

    /** Java modified UTF-8 单字段最大字节数（65535 字节），保险起见留一半 */
    private static final int MAX_UTF_BYTES = 30000;

    private ReplaySerializer() {}

    public static byte[] serialize(ReplayRecorder recorder, long endTime) throws IOException {
        List<ReplayRecorder.TimedPlayerState> states = recorder.playerStatesSnapshot();
        List<ReplayRecorder.TimedBlockChange> blocks = recorder.blockChangesSnapshot();
        List<GameEvent> events = recorder.eventsSnapshot();
        List<PlayerAction> actions = recorder.actionsSnapshot();
        List<ChatMessage> chats = recorder.chatsSnapshot();

        ByteArrayOutputStream baos = new ByteArrayOutputStream(1 << 16);
        DataOutputStream out = new DataOutputStream(baos);

        out.writeInt(RecordingConstants.MAGIC);
        out.writeByte(RecordingConstants.FORMAT_VERSION);
        writeUtf(out, recorder.gameId());
        writeUtf(out, recorder.roomId());
        writeUtf(out, recorder.mapId());
        writeUtf(out, recorder.serverId());
        out.writeInt(recorder.mapVersion());
        out.writeLong(recorder.startTime());
        out.writeLong(endTime);

        out.writeInt(recorder.players().size());
        for (Map.Entry<UUID, String> e : recorder.players().entrySet()) {
            writeUuid(out, e.getKey());
            writeUtf(out, e.getValue());
        }

        Map<UUID, String[]> skins = recorder.playerSkins();
        out.writeInt(skins.size());
        for (Map.Entry<UUID, String[]> e : skins.entrySet()) {
            writeUuid(out, e.getKey());
            writeUtf(out, e.getValue()[0]);
            writeUtf(out, e.getValue()[1]);
        }

        out.writeInt(states.size());
        for (ReplayRecorder.TimedPlayerState tps : states) {
            out.writeInt(tps.tick());
            writePlayerState(out, tps.state());
        }

        out.writeInt(blocks.size());
        for (ReplayRecorder.TimedBlockChange tbc : blocks) {
            out.writeInt(tbc.tick());
            out.writeInt(tbc.change().x());
            out.writeInt(tbc.change().y());
            out.writeInt(tbc.change().z());
            writeUtf(out, tbc.change().blockData());
        }

        out.writeInt(events.size());
        for (GameEvent ev : events) {
            out.writeInt(ev.tick());
            out.writeByte(ev.type().ordinal());
            UUID p = ev.player();
            out.writeLong(p == null ? 0L : p.getMostSignificantBits());
            out.writeLong(p == null ? 0L : p.getLeastSignificantBits());
            writeUtf(out, ev.data() == null ? "" : ev.data());
        }

        // ===== v5：动作流 =====
        out.writeInt(actions.size());
        for (PlayerAction action : actions) {
            out.writeInt(action.tick());
            out.writeByte(action.type().ordinal());
            writeUuid(out, action.player());
        }

        // ===== v5：聊天流 =====
        out.writeInt(chats.size());
        for (ChatMessage chat : chats) {
            out.writeInt(chat.tick());
            UUID p = chat.player();
            out.writeLong(p == null ? 0L : p.getMostSignificantBits());
            out.writeLong(p == null ? 0L : p.getLeastSignificantBits());
            writeUtf(out, chat.message());
        }

        // ===== v6：非玩家实体流 =====
        List<EntitySpawn> entitySpawns = recorder.entitySpawnsSnapshot();
        out.writeInt(entitySpawns.size());
        for (EntitySpawn spawn : entitySpawns) {
            out.writeInt(spawn.tick());
            writeUuid(out, spawn.uuid());
            writeUtf(out, spawn.type());
            out.writeDouble(spawn.x());
            out.writeDouble(spawn.y());
            out.writeDouble(spawn.z());
            out.writeFloat(spawn.yaw());
            out.writeFloat(spawn.pitch());
        }

        List<EntityMotion> entityMotions = recorder.entityMotionsSnapshot();
        out.writeInt(entityMotions.size());
        for (EntityMotion motion : entityMotions) {
            out.writeInt(motion.tick());
            writeUuid(out, motion.uuid());
            out.writeDouble(motion.x());
            out.writeDouble(motion.y());
            out.writeDouble(motion.z());
            out.writeFloat(motion.yaw());
            out.writeFloat(motion.pitch());
        }

        List<EntityDespawn> entityDespawns = recorder.entityDespawnsSnapshot();
        out.writeInt(entityDespawns.size());
        for (EntityDespawn despawn : entityDespawns) {
            out.writeInt(despawn.tick());
            writeUuid(out, despawn.uuid());
        }

        out.writeInt(recorder.currentTick());
        out.flush();

        if (baos.size() > RecordingConstants.MAX_UNCOMPRESSED_BYTES) {
            throw new IOException("回放数据超过格式大小上限，请调低 max-samples 或缩短录制时间");
        }
        byte[] raw = baos.toByteArray();
        byte[] compressed = LZ4Util.compress(raw);

        ByteArrayOutputStream finalOut = new ByteArrayOutputStream(compressed.length + 4);
        DataOutputStream finalData = new DataOutputStream(finalOut);
        finalData.writeInt(raw.length);
        finalData.write(compressed);
        finalData.flush();
        return finalOut.toByteArray();
    }

    /**
     * 安全的 UTF 写入。超长字段会被截断，避免 writeUTF 抛 UTFDataFormatException。
     */
    private static void writeUtf(DataOutputStream out, String s) throws IOException {
        if (s == null) {
            out.writeUTF("");
            return;
        }
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_UTF_BYTES) {
            out.writeUTF(s);
            return;
        }
        // 截断到安全的字符边界
        int len = MAX_UTF_BYTES;
        while (len > 0 && (bytes[len] & 0xC0) == 0x80) {
            len--;
        }
        out.writeUTF(new String(bytes, 0, len, StandardCharsets.UTF_8));
    }

    private static void writeUuid(DataOutputStream out, UUID uuid) throws IOException {
        out.writeLong(uuid.getMostSignificantBits());
        out.writeLong(uuid.getLeastSignificantBits());
    }

    private static void writePlayerState(DataOutputStream out, PlayerState s) throws IOException {
        writeUuid(out, s.uuid());
        out.writeDouble(s.x());
        out.writeDouble(s.y());
        out.writeDouble(s.z());
        out.writeFloat(s.yaw());
        out.writeFloat(s.pitch());
        out.writeFloat(s.health());
        out.writeFloat(s.absorption());

        int flags = 0;
        if (s.sneaking()) flags |= 1;
        if (s.sprinting()) flags |= 2;
        if (s.onGround()) flags |= 4;
        out.writeByte(flags);

        writeNullableUtf(out, s.mainHand());
        writeNullableUtf(out, s.offHand());

        // v5：护甲四件套（helmet / chestplate / leggings / boots）
        writeNullableUtf(out, s.helmet());
        writeNullableUtf(out, s.chestplate());
        writeNullableUtf(out, s.leggings());
        writeNullableUtf(out, s.boots());
    }

    private static void writeNullableUtf(DataOutputStream out, String value) throws IOException {
        out.writeBoolean(value != null);
        if (value != null) writeUtf(out, value);
    }
}
