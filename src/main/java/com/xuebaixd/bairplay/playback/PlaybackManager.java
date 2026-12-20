package com.xuebaixd.bairplay.playback;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.playback.data.ReplayData;
import com.xuebaixd.bairplay.storage.ReplayRepository;
import com.xuebaixd.bairplay.storage.ReplayMetadata;
import net.bai.baireplay.ReplayAccess;
import net.bai.baireplay.ReplayIntegrity;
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

    /** 每次入场先检查数据库，避免已删除、过期或复用房间号的回放绕过校验。 */
    private final Map<String, CachedReplay> cache = new ConcurrentHashMap<>();
    private final Map<UUID, Player> loading = new ConcurrentHashMap<>();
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

        if (!ReplayAccess.requireView(viewer)) return;
        UUID viewerUuid = viewer.getUniqueId();
        if (sessions.containsKey(viewerUuid) || loading.putIfAbsent(viewerUuid, viewer) != null) {
            viewer.sendMessage("§7你已经在回放中或正在加载回放");
            return;
        }

        String room = roomId.toLowerCase(Locale.ROOT);
        viewer.sendMessage("§7正在加载回放 §f" + room + " §7...");
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                ReplayMetadata meta = repository.loadMetadataByRoomId(room);
                if (meta == null) {
                    loading.remove(viewerUuid, viewer);
                    sendMessage(viewerUuid, "§7回放不存在或已过期: " + room);
                    return;
                }
                CachedReplay entry = acquire(meta);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!loading.remove(viewerUuid, viewer) || !viewer.isOnline()
                            || !ReplayAccess.requireView(viewer) || sessions.containsKey(viewerUuid)
                            || meta.expiresAt() <= System.currentTimeMillis()) {
                        entry.release();
                        return;
                    }
                    try {
                        ReplaySession session = new ReplaySession(plugin, viewer, entry.data,
                                fakePlayers, fakeEntities, isolation, returnServer, startTick);
                        sessions.put(viewerUuid, session);
                        viewer.sendMessage("§7回放已开始。右键下界之星打开回放菜单。");
                    } catch (Exception e) {
                        entry.release();
                        viewer.sendMessage("§c回放启动失败，请联系管理员检查地图配置");
                        plugin.getLogger().warning("回放启动失败: " + e.getMessage());
                    }
                });
            } catch (Exception ex) {
                loading.remove(viewerUuid, viewer);
                plugin.getLogger().warning("加载回放失败 (" + room + "): " + ex.getMessage());
                if (plugin.isEnabled()) sendMessage(viewerUuid, "§c加载回放失败，请联系管理员");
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
        loading.remove(viewer.getUniqueId(), viewer);
        ReplaySession session = sessions.remove(viewer.getUniqueId());
        if (session == null) return;

        CachedReplay entry = cache.get(session.data().gameId());
        try {
            session.cleanup();
        } catch (Exception e) {
            plugin.getLogger().warning("清理回放会话失败: " + e.getMessage());
        } finally {
            if (entry != null && entry.data == session.data()) entry.release();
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

    private CachedReplay acquire(ReplayMetadata meta) {
        // 同一场次只在首个请求时合并分块和解压。只在工作线程里执行。
        return cache.compute(meta.gameId(), (id, entry) -> {
            if (entry == null || !entry.matches(meta)) {
                try {
                    byte[] data = repository.loadReplayByGameId(id);
                    ReplayIntegrity.verify(data, meta.sizeBytes(), meta.checksum());
                    ReplayData replay = ReplayDeserializer.deserialize(data);
                    if (!id.equals(replay.gameId()) || !meta.roomId().equalsIgnoreCase(replay.roomId())) {
                        throw new java.io.IOException("回放标识与元数据不一致");
                    }
                    entry = new CachedReplay(replay, meta);
                } catch (Exception ex) {
                    throw new IllegalStateException("回放读取失败: " + ex.getMessage(), ex);
                }
            }
            entry.refs.incrementAndGet();
            return entry;
        });
    }

    private void evictCache() {
        try {
            long now = System.currentTimeMillis();
            cache.keySet().forEach(key -> cache.computeIfPresent(key, (id, entry) ->
                    entry.refs.get() == 0 && now - entry.lastAccess > CACHE_TTL_MS ? null : entry));

            int overflow = cache.size() - MAX_CACHED;
            if (overflow <= 0) return;

            List<String> idleKeys = cache.entrySet().stream()
                    .filter(e -> e.getValue().refs.get() <= 0)
                    .sorted(Comparator.comparingLong(e -> e.getValue().lastAccess))
                    .limit(overflow)
                    .map(Map.Entry::getKey)
                    .collect(java.util.stream.Collectors.toList());

            idleKeys.forEach(key -> cache.computeIfPresent(key, (id, entry) ->
                    entry.refs.get() == 0 ? null : entry));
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
        loading.clear();
        cache.clear();
    }

    private static final class CachedReplay {
        private final ReplayData data;
        private final AtomicInteger refs = new AtomicInteger(0);
        private volatile long lastAccess = System.currentTimeMillis();

        private final String checksum;
        private final long createdAt;

        private CachedReplay(ReplayData data, ReplayMetadata meta) {
            this.data = data;
            checksum = meta.checksum();
            createdAt = meta.createdAt();
        }

        private boolean matches(ReplayMetadata meta) {
            return createdAt == meta.createdAt() && data.roomId().equalsIgnoreCase(meta.roomId())
                    && java.util.Objects.equals(checksum, meta.checksum());
        }

        private void release() {
            lastAccess = System.currentTimeMillis();
            refs.decrementAndGet();
        }
    }
}
