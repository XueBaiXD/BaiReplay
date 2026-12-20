package com.xuebaixd.bairplay.playback.data;

import com.xuebaixd.bairplay.recording.BlockChange;
import com.xuebaixd.bairplay.recording.ChatMessage;
import com.xuebaixd.bairplay.recording.EntityDespawn;
import com.xuebaixd.bairplay.recording.EntityMotion;
import com.xuebaixd.bairplay.recording.EntitySpawn;
import com.xuebaixd.bairplay.recording.GameEvent;
import com.xuebaixd.bairplay.recording.PlayerAction;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ReplayData {

    private final String gameId;
    private final String roomId;
    private final String mapId;
    private final String serverId;
    private final int mapVersion;
    private final long startTime;
    private final long endTime;
    private final int totalTick;

    private final Map<UUID, String> players;
    private final Map<UUID, String[]> skins;
    private final Map<UUID, PlayerTimeline> timelines;
    private final List<TimedBlockChange> blockChanges;
    private final List<GameEvent> events;
    private final List<PlayerAction> actions;
    private final List<ChatMessage> chats;
    private final List<EntitySpawn> entitySpawns;
    private final List<EntityMotion> entityMotions;
    private final List<EntityDespawn> entityDespawns;

    public ReplayData(String gameId, String roomId, String mapId, String serverId,
                      int mapVersion, long startTime, long endTime, int totalTick,
                      Map<UUID, String> players,
                      Map<UUID, String[]> skins,
                      Map<UUID, PlayerTimeline> timelines,
                      List<TimedBlockChange> blockChanges,
                      List<GameEvent> events,
                      List<PlayerAction> actions,
                      List<ChatMessage> chats,
                      List<EntitySpawn> entitySpawns,
                      List<EntityMotion> entityMotions,
                      List<EntityDespawn> entityDespawns) {
        this.gameId = gameId;
        this.roomId = roomId;
        this.mapId = mapId;
        this.serverId = serverId;
        this.mapVersion = mapVersion;
        this.startTime = startTime;
        this.endTime = endTime;
        this.totalTick = totalTick;
        this.players = players;
        this.skins = skins;
        this.timelines = timelines;
        this.blockChanges = blockChanges;
        this.events = events;
        this.actions = actions;
        this.chats = chats;
        this.entitySpawns = entitySpawns;
        this.entityMotions = entityMotions;
        this.entityDespawns = entityDespawns;
    }

    public String gameId() { return gameId; }
    public String roomId() { return roomId; }
    public String mapId() { return mapId; }
    public String serverId() { return serverId; }
    public int mapVersion() { return mapVersion; }
    public long startTime() { return startTime; }
    public long endTime() { return endTime; }
    public int totalTick() { return totalTick; }
    public Map<UUID, String> players() { return players; }
    public Map<UUID, String[]> skins() { return skins; }
    public Map<UUID, PlayerTimeline> timelines() { return timelines; }
    public List<TimedBlockChange> blockChanges() { return blockChanges; }
    public List<GameEvent> events() { return events; }
    public List<PlayerAction> actions() { return actions; }
    public List<ChatMessage> chats() { return chats; }
    public List<EntitySpawn> entitySpawns() { return entitySpawns; }
    public List<EntityMotion> entityMotions() { return entityMotions; }
    public List<EntityDespawn> entityDespawns() { return entityDespawns; }

    public static final class TimedBlockChange {
        private final int tick;
        private final BlockChange change;

        public TimedBlockChange(int tick, BlockChange change) {
            this.tick = tick;
            this.change = change;
        }

        public int tick() { return tick; }
        public BlockChange change() { return change; }

        @Override
        public boolean equals(Object obj) {
            if (obj == this) return true;
            if (!(obj instanceof TimedBlockChange)) return false;
            TimedBlockChange other = (TimedBlockChange) obj;
            return tick == other.tick
                    && java.util.Objects.equals(change, other.change);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(tick, change);
        }
    }
}
