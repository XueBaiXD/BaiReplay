package com.xuebaixd.bairplay.playback;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.playback.data.ReplayData;
import com.xuebaixd.bairplay.storage.ReplayRepository;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 回放会话管理。
 *
 * 同一房间被多个玩家观看时，反序列化后的 ReplayData 只保留一份（引用计数缓存），
 * 避免十个人看同一个回放就吃十份内存。
 */
public final class PlaybackManager {

    /** 没人观看后缓存保留多久 */
    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;
    /** 最多缓存多少个回放 */
    private static final int MAX_CACHED = 8;

    private final BaiReplayPlugin plugin;
    private final ReplayRepository repository;
    private final FakePlayerManager fakePlayers;
    private final FakeEntityManager fakeEntities;
    private final PlaybackIsolation isolation;
    private final Map<UUID, ReplaySession> sessions = new ConcurrentHashMap<>();

    /** roomId(小写) -> 缓存中的回放数据 */
    private final Map<String, CachedReplay> cache = new ConcurrentHashMap<>();
    private BukkitTask cacheTask;

    public PlaybackManager(BaiReplayPlugin plugin, ReplayRepository repository,
                           PlaybackIsolation isolation) {
        this.plugin = plugin;
        this.repository = repository;
        this.isolation = isolation;
        this.fakePlayers = new FakePlayerManager(plugin);
        this.fakeEntities = new FakeEntityManager(plugin);

        this.cacheTask = plugin.getServer().getScheduler().runTaskTimerAsynchronously(
                plugin, this::evictCache, 20L * 60L, 20L * 60L);
    }

    public void startPlayback(Player viewer, String roomId) {
        startPlayback(viewer, roomId, null, 0);
    }

    public void startPlayback(Player viewer, String roomId, String returnServer) {
        startPlayback(viewer, roomId, returnServer, 0);
    }

    /**
     * @param startTick 进入时直接跳到的时间点（高光跳转用），0 表示从头播放
     */
    public void startPlayback(Player viewer, String roomId, String returnServer, int startTick) {
        if (viewer == null || !viewer.isOnline()) return;
        if (roomId == null || roomId.isEmpty()) return;

        UUID viewerUuid = viewer.getUniqueId();

        if (sessions.containsKey(viewerUuid)) {
            viewer.sendMessage("§7你已经在回放中");
            return;
        }

        String key = roomId.toLowerCase(Locale.ROOT);

        // 1. 命中缓存：直接起会话
        ReplayData cached = acquire(key);
        if (cached != null) {
            startSession(viewerUuid, cached, returnServer, startTick);
            return;
        }

        viewer.sendMessage("§7正在加载回放 §f" + roomId + " §7...");

        // 2. 未命中：异步读库 + 反序列化
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            byte[] data;
            try {
                data = repository.loadReplayByRoomId(roomId);
            } catch (Exception e) {
                plugin.getLogger().warning("加载回放失败: " + e.getMessage());
                sendMessage(viewerUuid, "§7加载回放失败");
                return;
            }

            if (data == null) {
                sendMessage(viewerUuid, "§7未找到回放: " + roomId);
                return;
            }

            ReplayData replay;
            try {
                replay = ReplayDeserializer.deserialize(data);
            } catch (Exception e) {
                plugin.getLogger().warning("反序列化失败 (房间 " + roomId + "): " + e.getMessage());
                sendMessage(viewerUuid, "§7无法加载回放: §f" + e.getMessage());
                return;
            }

            ReplayData shared = store(key, replay);
            startSession(viewerUuid, shared, returnServer, startTick);
        });
    }

    /**
     * 在主线程创建会话。失败或玩家已离线时必须归还缓存引用，否则缓存永远不会过期。
     */
    private void startSession(UUID viewerUuid, ReplayData replay,
                              String returnServer, int startTick) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player p = plugin.getServer().getPlayer(viewerUuid);
            if (p == null || !p.isOnline()) {
                release(replay.roomId());
                return;
            }

            if (sessions.containsKey(viewerUuid)) {
                release(replay.roomId());
                p.sendMessage("§7你已经在回放中");
                return;
            }

            try {
                ReplaySession session = new ReplaySession(
                        plugin, p, replay, fakePlayers, fakeEntities, isolation,
                        returnServer, startTick);
                sessions.put(viewerUuid, session);
                p.sendMessage("§7回放已开始。右键下界之星打开回放菜单。");
            } catch (Exception e) {
                release(replay.roomId());
                p.sendMessage("§7回放启动失败: " + e.getMessage());
                plugin.getLogger().warning("回放启动失败: " + e.getMessage());
            }
        });
    }

    private void sendMessage(UUID uuid, String msg) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player p = plugin.getServer().getPlayer(uuid);
            if (p != null && p.isOnline()) p.sendMessage(msg);
        });
    }

    public void stopSession(Player viewer) {
        if (viewer == null) return;
        ReplaySession session = sessions.remove(viewer.getUniqueId());
        if (session == null) return;

        String roomId = session.data().roomId();
        try {
            session.cleanup();
        } catch (Exception e) {
            plugin.getLogger().warning("清理回放会话失败: " + e.getMessage());
        } finally {
            release(roomId);
        }
    }

    public ReplaySession getSession(Player viewer) {
        if (viewer == null) return null;
        return sessions.get(viewer.getUniqueId());
    }

    public boolean isInReplay(Player viewer) {
        if (viewer == null) return false;
        return sessions.containsKey(viewer.getUniqueId());
    }

    public FakePlayerManager fakePlayers() { return fakePlayers; }

    public FakeEntityManager fakeEntities() { return fakeEntities; }

    // =====================================================
    // 缓存
    // =====================================================

    private ReplayData acquire(String key) {
        CachedReplay entry = cache.get(key);
        if (entry == null) return null;

        entry.refs.incrementAndGet();
        entry.lastAccess = System.currentTimeMillis();
        return entry.data;
    }

    /** 存入缓存并占用一个引用；如果别人已经先存了，就用别人的。 */
    private ReplayData store(String key, ReplayData data) {
        CachedReplay entry = cache.get(key);
        if (entry != null) {
            entry.refs.incrementAndGet();
            entry.lastAccess = System.currentTimeMillis();
            return entry.data;
        }

        CachedReplay created = new CachedReplay(data);
        created.refs.set(1);
        CachedReplay previous = cache.putIfAbsent(key, created);
        if (previous != null) {
            previous.refs.incrementAndGet();
            previous.lastAccess = System.currentTimeMillis();
            return previous.data;
        }
        return data;
    }

    private void release(String roomId) {
        if (roomId == null || roomId.isEmpty()) return;

        CachedReplay entry = cache.get(roomId.toLowerCase(Locale.ROOT));
        if (entry == null) return;

        if (entry.refs.decrementAndGet() < 0) {
            entry.refs.set(0);
        }
        entry.lastAccess = System.currentTimeMillis();
    }

    private void evictCache() {
        try {
            long now = System.currentTimeMillis();
            cache.entrySet().removeIf(e ->
                    e.getValue().refs.get() <= 0
                            && now - e.getValue().lastAccess > CACHE_TTL_MS);

            int overflow = cache.size() - MAX_CACHED;
            if (overflow <= 0) return;

            List<String> idleKeys = cache.entrySet().stream()
                    .filter(e -> e.getValue().refs.get() <= 0)
                    .sorted(Comparator.comparingLong(e -> e.getValue().lastAccess))
                    .limit(overflow)
                    .map(Map.Entry::getKey)
                    .toList();

            idleKeys.forEach(cache::remove);
        } catch (Exception e) {
            plugin.getLogger().warning("回放缓存清理异常: " + e.getMessage());
        }
    }

    public int cachedCount() {
        return cache.size();
    }

    public void shutdown() {
        if (cacheTask != null) {
            try { cacheTask.cancel(); } catch (Exception ignored) {}
            cacheTask = null;
        }

        for (ReplaySession s : sessions.values()) {
            try { s.cleanup(); } catch (Exception ignored) {}
        }
        sessions.clear();
        cache.clear();
    }

    private static final class CachedReplay {
        private final ReplayData data;
        private final AtomicInteger refs = new AtomicInteger(0);
        private volatile long lastAccess = System.currentTimeMillis();

        private CachedReplay(ReplayData data) {
            this.data = data;
        }
    }
}
