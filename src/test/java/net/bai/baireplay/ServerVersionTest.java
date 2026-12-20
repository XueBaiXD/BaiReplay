package net.bai.baireplay;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static net.bai.baireplay.ServerVersion.parse;
import static org.junit.jupiter.api.Assertions.*;

class ServerVersionTest {
    @ParameterizedTest
    @CsvSource({
            "1.8-R0.1-SNAPSHOT,10", "1.8.8,10", "1.9.4,12", "1.10,13", "1.13.2,13",
            "1.14.4,15", "1.15,16", "1.16.5,16", "1.17,17", "1.21.8,17", "1.21.9,16",
            "1.21.11-R0.1-SNAPSHOT,16", "26.1,16", "26.1.2-R0.1-SNAPSHOT,16", "26.4,16"
    })
    void skinLayersFollowProtocol(String version, int index) {
        assertEquals(index, parse(version).skinLayerIndex());
    }

    @Test
    void playerListAndEntityPacketsHaveIndependentBoundaries() {
        assertFalse(parse("1.18.2").genericMobSpawn());
        assertTrue(parse("1.19").genericMobSpawn());
        assertFalse(parse("1.19.2").splitPlayerInfo());
        assertTrue(parse("1.19.3").splitPlayerInfo());
        assertFalse(parse("1.19.3").hurtAnimation());
        assertTrue(parse("1.19.4").hurtAnimation());
        assertFalse(parse("1.20.1").genericPlayerSpawn());
        assertTrue(parse("1.20.2").genericPlayerSpawn());
        assertTrue(parse("26.1.2").genericPlayerSpawn());
    }

    @Test
    void legacyEquipmentAndPose() {
        assertFalse(parse("1.8.8").offHand());
        assertTrue(parse("1.9").offHand());
        assertFalse(parse("1.13.2").poseMetadata());
        assertTrue(parse("1.14").poseMetadata());
        assertFalse(parse("1.15.2").equipmentList());
        assertTrue(parse("1.16").equipmentList());
        assertFalse(parse("1.16.5").singleDestroy());
        assertTrue(parse("1.17-R0.1-SNAPSHOT").singleDestroy());
        assertFalse(parse("1.17.1").singleDestroy());
    }

    @Test
    void malformedOrAncientVersionsDoNotPassStartupCheck() {
        for (String value : new String[]{null, "", "unknown", "1.7.10", "9999999999999.1"}) {
            assertFalse(parse(value).atLeast(1, 8, 0));
        }
        assertTrue(parse("1.8").atLeast(1, 8, 0));
    }

    @Test
    void gearUsesProtocolNames() {
        assertEquals("wooden_sword", ServerVersion.itemName("WOOD_SWORD"));
        assertEquals("golden_shovel", ServerVersion.itemName("LEGACY_GOLD_SPADE"));
        assertEquals("golden_helmet", ServerVersion.itemName("GOLD_HELMET"));
        assertEquals("gold_ingot", ServerVersion.itemName("GOLD_INGOT"));
        assertEquals("diamond_shovel", ServerVersion.itemName("minecraft:diamond_shovel"));
    }

    @Test
    void legacyBlocksSurviveV6RoundTrip() throws Exception {
        com.xuebaixd.bairplay.recording.ReplayRecorder recorder = new com.xuebaixd.bairplay.recording.ReplayRecorder(
                "game", "abc123", "arena", 1, "recorder", 1000L,
                java.util.Collections.emptyList(), java.util.Collections.emptyMap());
        recorder.pushBlockChange(0, new com.xuebaixd.bairplay.recording.BlockChange(3, 64, -4, "legacy:WOOL:14"));
        byte[] data = com.xuebaixd.bairplay.recording.serializer.ReplaySerializer.serialize(recorder, 2000L);
        assertEquals("legacy:WOOL:14", com.xuebaixd.bairplay.playback.ReplayDeserializer.deserialize(data)
                .blockChanges().get(0).change().blockData());
    }
}
