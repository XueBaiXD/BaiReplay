package com.xuebaixd.bairplay.recording;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.config.MapEntry;
import com.xuebaixd.bairplay.recording.serializer.ReplaySerializer;
import com.xuebaixd.bairplay.storage.ReplayMetadata;
import com.xuebaixd.bairplay.storage.ReplayRepository;
import com.xuebaixd.bairplay.storage.RoomIdGenerator;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.bai.baireplay.ReplayIntegrity;

public final class RecordingManager {

    private final BaiReplayPlugin plugin;
    private final ReplayRepository repository;
    private final RoomIdGenerator roomIdGenerator;
    // 插件禁用时 Bukkit 不再接受调度任务。独立的写入队列可以先排空再关闭连接池。
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "BaiReplay-save");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean closing;

    private final Map<String, ReplayRecorder> recorders = new ConcurrentHashMap<>();
    private final Map<String, BukkitTask> sampleTasks = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerToGame = new ConcurrentHashMap<>();

    /** 每个录制连续"所有参局玩家都不在线"的 tick 数，用于空局自动停录 */
    private final Map<String, Integer> emptyTicks = new ConcurrentHashMap<>();

    /** gameId -> (实体 UUID -> 追踪状态) */
    private final Map<String, Map<UUID, TrackedEntity>> trackedEntities = new ConcurrentHashMap<>();

    public RecordingManager(BaiReplayPlugin plugin,
                            ReplayRepository repository,
                            RoomIdGenerator roomIdGenerator) {
        this.plugin = plugin;
        this.repository = repository;
        this.roomIdGenerator = roomIdGenerator;
    }

    public String startRecording(String gameId, String mapId, Collection<UUID> players) {
        if (closing) throw new IllegalStateException("录制模块正在关闭");
        if (gameId == null || gameId.trim().isEmpty() || gameId.length() > 32) {
            throw new IllegalArgumentException("gameId 长度须为 1 至 32 个字符");
        }
        if (recorders.containsKey(gameId)) {
            throw new IllegalStateException("该 gameId 已在录制中: " + gameId);
        }
        MapEntry mapEntry = plugin.config().replay().find(mapId);
        if (mapEntry == null) {
            throw new IllegalArgumentException("地图未在 replay.yml 登记: " + mapId);
        }

        // 从异步预生成池取号，主线程不查库
        String roomId = roomIdGenerator.next();

        Map<UUID, String> names = new HashMap<>();
        List<Player> onlinePlayers = new ArrayList<>();

        for (UUID uuid : players) {
            Player p = Bukkit.getPlayer(uuid);
            names.put(uuid, p != null ? p.getName() : "unknown");
            if (p != null) onlinePlayers.add(p);
        }

        ReplayRecorder recorder = new ReplayRecorder(
                gameId, roomId, mapId, mapEntry.version(),
                plugin.config().serverId(),
                System.currentTimeMillis(),
                players, names
        );

        long retentionMinutes = plugin.config().retention().resolveFor(onlinePlayers);
        recorder.setRetentionMinutes(retentionMinutes);

        int skinCount = 0;
        for (UUID uuid : players) {
            String name = names.get(uuid);
            String[] skin = plugin.skinProvider().getSkin(uuid, name);
            if (skin != null) {
                recorder.setSkin(uuid, skin[0], skin[1]);
                skinCount++;
            }
        }

        recorders.put(gameId, recorder);
        emptyTicks.put(gameId, 0);
        for (UUID uuid : players) {
            playerToGame.put(uuid, gameId);
        }

        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(
                plugin, () -> sampleTick(recorder), 1L, 1L);
        sampleTasks.put(gameId, task);

        String retentionText = retentionMinutes < 0 ? "永久" : retentionMinutes + " 分钟";
        plugin.getLogger().info("[录制] 开始 gameId=" + gameId + " roomId=" + roomId
                + " map=" + mapId + " 玩家数=" + players.size()
                + " 皮肤数=" + skinCount
                + " 保留=" + retentionText);
        return roomId;
    }

    private void sampleTick(ReplayRecorder recorder) {
        int tick = recorder.incrementTick();

        int remaining = RecordingConstants.sampleLimit(plugin.config().recording().maxSamples())
                - recorder.playerStateCount();
        boolean anyOnline = false;
        for (UUID uuid : recorder.playerUuids()) {
            if (remaining <= 0) break;
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;

            anyOnline = true;
            PlayerState state = captureState(p);
            if (recorder.shouldSample(uuid, state, tick)) {
                recorder.pushPlayerState(tick, state);
                remaining--;
            }
        }

        if (!checkLimits(recorder, anyOnline)) return;

        sampleEntities(recorder, tick);
    }

    /**
     * 采样被追踪的非玩家实体。移动/转向超过阈值才落一条样本。
     */
    private void sampleEntities(ReplayRecorder recorder, int tick) {
        Map<UUID, TrackedEntity> tracked = trackedEntities.get(recorder.gameId());
        if (tracked == null || tracked.isEmpty()) return;

        Iterator<Map.Entry<UUID, TrackedEntity>> it = tracked.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, TrackedEntity> entry = it.next();
            TrackedEntity track = entry.getValue();

            Entity entity = track.entity.get();
            if (entity == null || !entity.isValid() || entity.isDead()) {
                recorder.pushEntityDespawn(new EntityDespawn(tick, entry.getKey()));
                it.remove();
                continue;
            }

            if (track.samples >= RecordingConstants.MAX_MOTION_PER_ENTITY) continue;

            Location loc = entity.getLocation();
            if (!track.moved(loc)) continue;

            track.update(loc);
            recorder.pushEntityMotion(new EntityMotion(tick, entry.getKey(),
                    loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch()));
        }
    }

    // =====================================================
    // 非玩家实体追踪
    // =====================================================

    /** 实体生成时调用。只追踪怪物、弹射物和点燃的 TNT。 */
    public void handleEntitySpawn(Entity entity) {
        if (entity == null || !isTrackable(entity)) return;
        if (!plugin.config().recording().recordEntities()) return;

        String worldName = entity.getWorld().getName();

        for (ReplayRecorder recorder : recorders.values()) {
            MapEntry map = plugin.config().replay().find(recorder.mapId());
            if (map == null || !map.world().equals(worldName)) continue;

            Map<UUID, TrackedEntity> tracked =
                    trackedEntities.computeIfAbsent(recorder.gameId(), k -> new ConcurrentHashMap<>());
            if (tracked.size() >= RecordingConstants.MAX_TRACKED_ENTITIES) continue;
            if (tracked.containsKey(entity.getUniqueId())) continue;

            Location loc = entity.getLocation();
            tracked.put(entity.getUniqueId(), new TrackedEntity(entity, loc));
            recorder.pushEntitySpawn(new EntitySpawn(
                    recorder.currentTick(),
                    entity.getUniqueId(),
                    entity.getType().name(),
                    loc.getX(), loc.getY(), loc.getZ(),
                    loc.getYaw(), loc.getPitch()
            ));
        }
    }

    /** 实体消失时调用（死亡、拾取、被清除等）。 */
    public void handleEntityRemove(Entity entity) {
        if (entity == null) return;

        for (Map.Entry<String, Map<UUID, TrackedEntity>> e : trackedEntities.entrySet()) {
            Map<UUID, TrackedEntity> tracked = e.getValue();
            if (tracked.remove(entity.getUniqueId()) == null) continue;

            ReplayRecorder recorder = recorders.get(e.getKey());
            if (recorder != null) {
                recorder.pushEntityDespawn(new EntityDespawn(
                        recorder.currentTick(), entity.getUniqueId()));
            }
        }
    }

    private static boolean isTrackable(Entity entity) {
        if (entity instanceof Player) return false;
        if (entity instanceof ArmorStand) return false;
        return entity instanceof LivingEntity
                || entity instanceof Projectile
                || entity instanceof TNTPrimed;
    }

    private static final class TrackedEntity {
        private double x, y, z;
        private float yaw, pitch;
        private int samples;

        private final java.lang.ref.WeakReference<Entity> entity;

        private TrackedEntity(Entity entity, Location loc) {
            this.entity = new java.lang.ref.WeakReference<>(entity);
            update(loc);
        }

        private void update(Location loc) {
            this.x = loc.getX();
            this.y = loc.getY();
            this.z = loc.getZ();
            this.yaw = loc.getYaw();
            this.pitch = loc.getPitch();
            this.samples++;
        }

        private boolean moved(Location loc) {
            double dx = loc.getX() - x;
            double dy = loc.getY() - y;
            double dz = loc.getZ() - z;
            if (dx * dx + dy * dy + dz * dz > 0.0025) return true; // > 0.05 格
            return Math.abs(loc.getYaw() - yaw) > 2.0f
                    || Math.abs(loc.getPitch() - pitch) > 2.0f;
        }
    }

    /**
     * 空局 / 超时 / 采样超量保护。
     *
     * @return 是否继续录制
     */
    private boolean checkLimits(ReplayRecorder recorder, boolean anyOnline) {
        String gameId = recorder.gameId();

        // 1. 所有参局玩家都不在线 -> 自动停录
        int autoStopSeconds = plugin.config().recording().autoStopEmptySeconds();
        if (autoStopSeconds > 0) {
            int empty = anyOnline ? 0 : (emptyTicks.getOrDefault(gameId, 0) + 1);
            emptyTicks.put(gameId, empty);
            if (!anyOnline && empty >= autoStopSeconds * 20) {
                plugin.getLogger().info("[录制] 参局玩家全部离线 " + autoStopSeconds
                        + " 秒，自动停止 gameId=" + gameId);
                stopRecording(gameId);
                return false;
            }
        }

        // 2. 超时保护
        int maxMinutes = plugin.config().recording().maxDurationMinutes();
        if (maxMinutes > 0 && recorder.currentTick() > maxMinutes * 1200) {
            plugin.getLogger().warning("[录制] 超过最大时长 " + maxMinutes
                    + " 分钟，自动停止 gameId=" + gameId);
            stopRecording(gameId);
            return false;
        }

        // 3. 采样超量保护（防内存打爆）
        int maxSamples = RecordingConstants.sampleLimit(plugin.config().recording().maxSamples());
        if (recorder.formatLimitReached() || recorder.playerStateCount() >= maxSamples) {
            plugin.getLogger().warning("[录制] 已达到采样或回放格式上限"
                    + "，自动停止 gameId=" + gameId);
            stopRecording(gameId);
            return false;
        }

        return true;
    }

    private PlayerState captureState(Player p) {
        Location loc = p.getLocation();
        ItemStack main = BukkitCompat.hand(p.getInventory(), false);
        ItemStack off = BukkitCompat.hand(p.getInventory(), true);

        ItemStack[] armor = p.getInventory().getArmorContents();
        // 顺序固定：boots, leggings, chestplate, helmet
        String boots = armor.length > 0 ? materialName(armor[0]) : null;
        String leggings = armor.length > 1 ? materialName(armor[1]) : null;
        String chestplate = armor.length > 2 ? materialName(armor[2]) : null;
        String helmet = armor.length > 3 ? materialName(armor[3]) : null;

        return new PlayerState(
                p.getUniqueId(),
                loc.getX(), loc.getY(), loc.getZ(),
                loc.getYaw(), loc.getPitch(),
                (float) p.getHealth(),
                BukkitCompat.absorption(p),
                p.isSneaking(), p.isSprinting(), p.isOnGround(),
                materialName(main), materialName(off),
                helmet, chestplate, leggings, boots
        );
    }

    private static String materialName(ItemStack item) {
        if (item == null) return null;
        Material type = item.getType();
        if (type == Material.AIR) return null;
        return type.name();
    }

    public boolean stopRecording(String gameId) {
        ReplayRecorder recorder = recorders.remove(gameId);
        if (recorder == null) return false;

        BukkitTask task = sampleTasks.remove(gameId);
        if (task != null) task.cancel();
        emptyTicks.remove(gameId);
        trackedEntities.remove(gameId);

        for (UUID uuid : recorder.playerUuids()) {
            playerToGame.remove(uuid, gameId);
        }

        long endTime = System.currentTimeMillis();
        int chunkSize = plugin.config().database().chunkSizeKb();
        writer.execute(() -> {
            try {
                byte[] data = ReplaySerializer.serialize(recorder, endTime);

                ReplayMetadata meta = new ReplayMetadata(
                        recorder.gameId(), recorder.roomId(), recorder.serverId(),
                        recorder.mapId(), recorder.mapVersion(),
                        recorder.startTime(), endTime,
                        (int) (endTime - recorder.startTime()),
                        recorder.players().size(), recorder.players(),
                        RecordingConstants.FORMAT_VERSION,
                        data.length, ReplayIntegrity.sha256(data),
                        System.currentTimeMillis(), 0L
                );

                repository.saveReplay(meta, data,
                        recorder.retentionMinutes(),
                        chunkSize);

                plugin.getLogger().info("[录制] 已保存 gameId=" + gameId
                        + " roomId=" + recorder.roomId()
                        + " 大小=" + data.length + " 字节");

                // 给参局玩家发送回放保存提示
                if (closing || !plugin.isEnabled()) return;
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    for (UUID uuid : recorder.playerUuids()) {
                        Player p = Bukkit.getPlayer(uuid);
                        if (p != null && p.isOnline()) {
                            p.sendMessage("§7本局回放已保存 §8(/replay " + recorder.roomId() + ")");
                        }
                    }
                });

            } catch (Exception e) {
                plugin.getLogger().severe("[录制] 保存失败 gameId=" + gameId + ": " + e.getMessage());
                e.printStackTrace();
            }
        });
        return true;
    }

    // =====================================================
    // 动作 / 聊天
    // =====================================================

    /** 记录一次玩家动作（挥手/受击/死亡）。不在录制中时静默忽略。 */
    public void pushAction(Player player, PlayerActionType type) {
        if (player == null) return;
        String gameId = playerToGame.get(player.getUniqueId());
        if (gameId == null) return;
        ReplayRecorder recorder = recorders.get(gameId);
        if (recorder == null) return;
        recorder.pushAction(recorder.currentTick(), type, player.getUniqueId());
    }

    /** 记录一条聊天消息。不在录制中时静默忽略。 */
    public void pushChat(Player player, String message) {
        if (player == null || message == null || message.trim().isEmpty()) return;
        String gameId = playerToGame.get(player.getUniqueId());
        if (gameId == null) return;
        ReplayRecorder recorder = recorders.get(gameId);
        if (recorder == null) return;
        recorder.pushChat(recorder.currentTick(), player.getUniqueId(), message);
    }

    /**
     * 把方块变化推送给所有使用该世界的地图录制。
     * 用于爆炸等没有归属玩家的事件。
     */
    public void broadcastBlockChangeToWorld(String worldName, BlockChange change) {
        for (ReplayRecorder r : recorders.values()) {
            MapEntry map = plugin.config().replay().find(r.mapId());
            if (map != null && map.world().equals(worldName)) {
                r.pushBlockChange(r.currentTick(), change);
            }
        }
    }

    /**
     * 广播事件给包含该玩家的录制。
     * player 为 null 时推送给所有录制。
     */
    public void broadcastEvent(UUID player, GameEventType type, String data) {
        for (ReplayRecorder r : recorders.values()) {
            if (player != null && !r.playerUuids().contains(player)) continue;
            r.pushEvent(new GameEvent(r.currentTick(), type, player, data));
        }
    }

    public ReplayRecorder getRecorder(String gameId) { return recorders.get(gameId); }

    public Map<String, ReplayRecorder> activeRecorders() {
        return Collections.unmodifiableMap(recorders);
    }

    public String getGameId(Player player) {
        if (player == null) return null;
        return playerToGame.get(player.getUniqueId());
    }

    public String getRoomId(Player player) {
        if (player == null) return null;
        String gameId = playerToGame.get(player.getUniqueId());
        if (gameId == null) return null;
        ReplayRecorder r = recorders.get(gameId);
        return r != null ? r.roomId() : null;
    }

    public void shutdown() {
        closing = true;
        for (String gameId : new ArrayList<>(recorders.keySet())) {
            stopRecording(gameId);
        }
        writer.shutdown();
        try {
            if (!writer.awaitTermination(30, TimeUnit.SECONDS)) {
                plugin.getLogger().severe("[录制] 等待写入超时，部分回放可能未保存");
                writer.shutdownNow();
            }
        } catch (InterruptedException ex) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
            plugin.getLogger().warning("[录制] 等待写入被中断");
        }
    }
}
