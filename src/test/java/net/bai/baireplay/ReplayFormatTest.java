package net.bai.baireplay;

import com.xuebaixd.bairplay.playback.ReplayDeserializer;
import com.xuebaixd.bairplay.recording.*;
import com.xuebaixd.bairplay.recording.serializer.ReplaySerializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ReplayFormatTest {
    private final UUID player = UUID.randomUUID();
    private final ReplayRecorder recorder = new ReplayRecorder("game", "abc123", "arena", 2,
            "recorder", 1000L, Collections.singletonList(player), Collections.singletonMap(player, "Alex"));

    @Test
    void v6RoundTripKeepsEquipmentEventsAndEntities() throws Exception {
        assertEquals(6, RecordingConstants.FORMAT_VERSION);
        int tick = recorder.incrementTick();
        PlayerState state = new PlayerState(player, 1, 2, 3, 4, 5, 20, 6, true, false, true,
                "STONE", null, "IRON_HELMET", null, null, null);
        recorder.pushPlayerState(tick, state);
        recorder.pushAction(tick, PlayerActionType.SWING, player);
        recorder.pushEvent(new GameEvent(tick, GameEventType.PLAYER_KILL, player, "击杀"));
        recorder.pushBlockChange(tick, new BlockChange(1, 2, 3, "minecraft:stone"));
        recorder.pushChat(tick, player, "你好 👋");
        UUID entity = UUID.randomUUID();
        recorder.pushEntitySpawn(new EntitySpawn(tick, entity, "ARROW", 1, 2, 3, 0, 0));
        recorder.pushEntityMotion(new EntityMotion(tick, entity, 3, 2, 1, 0, 0));
        recorder.pushEntityDespawn(new EntityDespawn(tick, entity));
        com.xuebaixd.bairplay.playback.data.ReplayData data = ReplayDeserializer.deserialize(ReplaySerializer.serialize(recorder, 1050L));
        assertEquals(state, data.timelines().get(player).stateAt(tick));
        assertEquals(recorder.actionsSnapshot(), data.actions());
        assertEquals(recorder.chatsSnapshot(), data.chats());
        assertEquals(recorder.eventsSnapshot(), data.events());
        assertEquals(recorder.blockChangesSnapshot().get(0).change(), data.blockChanges().get(0).change());
        assertEquals(recorder.entitySpawnsSnapshot(), data.entitySpawns());
        assertEquals(recorder.entityMotionsSnapshot(), data.entityMotions());
        assertEquals(recorder.entityDespawnsSnapshot(), data.entityDespawns());
    }

    @Test
    void configuredLimitsCannotExceedFormat() {
        assertEquals(2_000_000, RecordingConstants.sampleLimit(0));
        assertEquals(2_000_000, RecordingConstants.sampleLimit(Integer.MAX_VALUE));
        assertEquals(5, RecordingConstants.sampleLimit(5));
    }

    @Test
    void burstOfSpawnsStillProducesReadableReplay() throws IOException {
        for (int i = 0; i < RecordingConstants.MAX_ENTITY_SPAWNS + 2; i++) {
            recorder.pushEntitySpawn(new EntitySpawn(i, UUID.randomUUID(), "ARROW", 0, 0, 0, 0, 0));
        }
        assertTrue(recorder.formatLimitReached());
        com.xuebaixd.bairplay.playback.data.ReplayData data = ReplayDeserializer.deserialize(ReplaySerializer.serialize(recorder, 2000));
        assertEquals(RecordingConstants.MAX_ENTITY_SPAWNS, data.entitySpawns().size());
    }

    @Test
    void multiByteChatTruncatesAtCharacterBoundary() throws IOException {
        recorder.pushChat(0, player, "a" + String.join("", Collections.nCopies(10001, "雪")));
        com.xuebaixd.bairplay.playback.data.ReplayData data = ReplayDeserializer.deserialize(ReplaySerializer.serialize(recorder, 2000));
        assertEquals("a" + String.join("", Collections.nCopies(9999, "雪")), data.chats().get(0).message());
    }

    @Test
    void corruptOrIncompleteDataIsRejected() throws IOException {
        byte[] data = ReplaySerializer.serialize(recorder, 2000);
        String hash = ReplayIntegrity.sha256(data);
        ReplayIntegrity.verify(data, data.length, hash);
        assertThrows(IOException.class, () -> ReplayIntegrity.verify(data, data.length + 1, hash));
        data[3]++;
        assertThrows(IOException.class, () -> ReplayIntegrity.verify(data, data.length, hash));
        assertThrows(IOException.class, () -> ReplayDeserializer.deserialize(data));
    }
}
