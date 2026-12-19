package com.xuebaixd.bairplay.recording;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class ReplayRecorder {

    private final String gameId;
    private final String roomId;
    private final String mapId;
    private final int mapVersion;
    private final String serverId;
    private final long startTime;

    private final Map<UUID, String> players = new ConcurrentHashMap<>();
    private final Map<UUID, String[]> playerSkins = new ConcurrentHashMap<>();

    private final Object stateLock = new Object();
    private final List<TimedPlayerState> playerStates = new ArrayList<>();
    private final List<TimedBlockChange> blockChanges = new ArrayList<>();
    private final List<GameEvent> events = new ArrayList<>();
    private final List<PlayerAction> actions = new ArrayList<>();
    private final List<ChatMessage> chats = new ArrayList<>();
    private final List<EntitySpawn> entitySpawns = new ArrayList<>();
    private final List<EntityMotion> entityMotions = new ArrayList<>();
    private final List<EntityDespawn> entityDespawns = new ArrayList<>();

    private final Map<UUID, PlayerState> lastSampled = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lastSampleTick = new ConcurrentHashMap<>();

    private volatile int currentTick = 0;
    private volatile long retentionMinutes = 30L;

    public ReplayRecorder(String gameId, String roomId, String mapId, int mapVersion,
                          String serverId, long startTime, Collection<UUID> playerUuids,
                          Map<UUID, String> playerNames) {
        this.gameId = gameId;
        this.roomId = roomId;
        this.mapId = mapId;
        this.mapVersion = mapVersion;
        this.serverId = serverId;
        this.startTime = startTime;
        for (UUID uuid : playerUuids) {
            this.players.put(uuid, playerNames.getOrDefault(uuid, "unknown"));
        }
    }

    public int incrementTick() { return ++currentTick; }
    public int currentTick() { return currentTick; }
    public Set<UUID> playerUuids() { return players.keySet(); }

    public void setSkin(UUID uuid, String value, String signature) {
        if (value != null && signature != null) {
            playerSkins.put(uuid, new String[]{value, signature});
        }
    }

    public long retentionMinutes() { return retentionMinutes; }
    public void setRetentionMinutes(long m) { this.retentionMinutes = m; }

    public boolean shouldSample(UUID uuid, PlayerState state, int tick) {
        PlayerState last = lastSampled.get(uuid);
        Integer lastTick = lastSampleTick.get(uuid);
        if (last == null || lastTick == null) return true;

        if (state.differs(last,
                RecordingConstants.MOVE_THRESHOLD,
                RecordingConstants.ROTATION_THRESHOLD)) {
            return true;
        }
        return (tick - lastTick) >= RecordingConstants.IDLE_SAMPLE_INTERVAL;
    }

    public void pushPlayerState(int tick, PlayerState state) {
        synchronized (stateLock) {
            playerStates.add(new TimedPlayerState(tick, state));
        }
        lastSampled.put(state.uuid(), state);
        lastSampleTick.put(state.uuid(), tick);
    }

    public void pushBlockChange(int tick, BlockChange change) {
        synchronized (stateLock) {
            blockChanges.add(new TimedBlockChange(tick, change));
        }
    }

    public void pushEvent(GameEvent event) {
        synchronized (stateLock) {
            events.add(event);
        }
    }

    public void pushAction(int tick, PlayerActionType type, UUID player) {
        synchronized (stateLock) {
            actions.add(new PlayerAction(tick, type, player));
        }
    }

    public void pushChat(int tick, UUID player, String message) {
        if (message == null || message.isEmpty()) return;
        synchronized (stateLock) {
            chats.add(new ChatMessage(tick, player, message));
        }
    }

    public void pushEntitySpawn(EntitySpawn spawn) {
        synchronized (stateLock) {
            entitySpawns.add(spawn);
        }
    }

    public void pushEntityMotion(EntityMotion motion) {
        synchronized (stateLock) {
            entityMotions.add(motion);
        }
    }

    public void pushEntityDespawn(EntityDespawn despawn) {
        synchronized (stateLock) {
            entityDespawns.add(despawn);
        }
    }

    /** 序列化前取一份快照，避免并发修改 */
    public List<TimedPlayerState> playerStatesSnapshot() {
        synchronized (stateLock) {
            return new ArrayList<>(playerStates);
        }
    }

    public List<TimedBlockChange> blockChangesSnapshot() {
        synchronized (stateLock) {
            return new ArrayList<>(blockChanges);
        }
    }

    public List<GameEvent> eventsSnapshot() {
        synchronized (stateLock) {
            return new ArrayList<>(events);
        }
    }

    public List<PlayerAction> actionsSnapshot() {
        synchronized (stateLock) {
            return new ArrayList<>(actions);
        }
    }

    public List<ChatMessage> chatsSnapshot() {
        synchronized (stateLock) {
            return new ArrayList<>(chats);
        }
    }

    public List<EntitySpawn> entitySpawnsSnapshot() {
        synchronized (stateLock) {
            return new ArrayList<>(entitySpawns);
        }
    }

    public List<EntityMotion> entityMotionsSnapshot() {
        synchronized (stateLock) {
            return new ArrayList<>(entityMotions);
        }
    }

    public List<EntityDespawn> entityDespawnsSnapshot() {
        synchronized (stateLock) {
            return new ArrayList<>(entityDespawns);
        }
    }

    public int trackedEntityCount() {
        synchronized (stateLock) {
            return entitySpawns.size();
        }
    }

    /** 当前已采样的状态条数，用于录制上限保护 */
    public int playerStateCount() {
        synchronized (stateLock) {
            return playerStates.size();
        }
    }

    public String gameId() { return gameId; }
    public String roomId() { return roomId; }
    public String mapId() { return mapId; }
    public int mapVersion() { return mapVersion; }
    public String serverId() { return serverId; }
    public long startTime() { return startTime; }
    public Map<UUID, String> players() { return players; }
    public Map<UUID, String[]> playerSkins() { return playerSkins; }

    public record TimedPlayerState(int tick, PlayerState state) {}
    public record TimedBlockChange(int tick, BlockChange change) {}
}
