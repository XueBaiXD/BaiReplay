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
    private volatile boolean formatLimitReached;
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
        if (players.size() > RecordingConstants.MAX_PLAYERS) {
            throw new IllegalArgumentException("单局最多支持 " + RecordingConstants.MAX_PLAYERS + " 名玩家");
        }
    }

    public int incrementTick() { return ++currentTick; }
    public int currentTick() { return currentTick; }
    public Set<UUID> playerUuids() { return players.keySet(); }

    public void setSkin(UUID uuid, String value, String signature) {
        if (players.containsKey(uuid) && value != null && signature != null) {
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

    /** 在锁内限制各流长度，尤其要防止同一 tick 内多个事件越界。 */
    private <T> void append(List<T> stream, T value, int limit) {
        if (stream.size() < limit) stream.add(value);
        if (stream.size() >= limit) formatLimitReached = true;
    }

    public boolean formatLimitReached() { return formatLimitReached; }

    public void pushPlayerState(int tick, PlayerState state) {
        synchronized (stateLock) {
            append(playerStates, new TimedPlayerState(tick, state), RecordingConstants.MAX_STATES);
        }
        lastSampled.put(state.uuid(), state);
        lastSampleTick.put(state.uuid(), tick);
    }

    public void pushBlockChange(int tick, BlockChange change) {
        synchronized (stateLock) {
            append(blockChanges, new TimedBlockChange(tick, change), RecordingConstants.MAX_BLOCKS);
        }
    }

    public void pushEvent(GameEvent event) {
        synchronized (stateLock) {
            append(events, event, RecordingConstants.MAX_EVENTS);
        }
    }

    public void pushAction(int tick, PlayerActionType type, UUID player) {
        synchronized (stateLock) {
            append(actions, new PlayerAction(tick, type, player), RecordingConstants.MAX_ACTIONS);
        }
    }

    public void pushChat(int tick, UUID player, String message) {
        if (message == null || message.isEmpty()) return;
        synchronized (stateLock) {
            append(chats, new ChatMessage(tick, player, message), RecordingConstants.MAX_CHATS);
        }
    }

    public void pushEntitySpawn(EntitySpawn spawn) {
        synchronized (stateLock) {
            append(entitySpawns, spawn, RecordingConstants.MAX_ENTITY_SPAWNS);
        }
    }

    public void pushEntityMotion(EntityMotion motion) {
        synchronized (stateLock) {
            append(entityMotions, motion, RecordingConstants.MAX_ENTITY_MOTIONS);
        }
    }

    public void pushEntityDespawn(EntityDespawn despawn) {
        synchronized (stateLock) {
            append(entityDespawns, despawn, RecordingConstants.MAX_ENTITY_DESPAWNS);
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

    public static final class TimedPlayerState {
        private final int tick;
        private final PlayerState state;

        public TimedPlayerState(int tick, PlayerState state) {
            this.tick = tick;
            this.state = state;
        }

        public int tick() { return tick; }
        public PlayerState state() { return state; }

        @Override
        public boolean equals(Object obj) {
            if (obj == this) return true;
            if (!(obj instanceof TimedPlayerState)) return false;
            TimedPlayerState other = (TimedPlayerState) obj;
            return tick == other.tick
                    && java.util.Objects.equals(state, other.state);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(tick, state);
        }
    }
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
