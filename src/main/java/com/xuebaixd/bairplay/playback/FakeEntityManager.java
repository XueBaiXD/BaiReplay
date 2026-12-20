package com.xuebaixd.bairplay.playback;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnLivingEntity;
import static net.bai.baireplay.BukkitCompat.VERSION;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 回放里的非玩家实体（怪物、弹射物、TNT）伪造。
 *
 * 视距管理：
 *   - 实体先登记位置，只有进入生成半径才真正发包
 *   - 超出销毁半径后收回（不删数据），再靠近会重新生成
 * 这样既避免"远处实体在区块未加载时发包被客户端丢弃"，也避免一次性生成几百个实体。
 */
public final class FakeEntityManager {

    /** 与玩家 NPC 的实体 ID 段错开，避免冲突 */
    private final AtomicInteger entityIdCounter = new AtomicInteger(20_000_000);

    /** 进入这个距离才生成 */
    private static final double SPAWN_DISTANCE = 48.0;
    /** 超出这个距离就销毁（留滞回区间，避免边界抖动） */
    private static final double DESPAWN_DISTANCE = 80.0;

    private static final double SPAWN_DISTANCE_SQ = SPAWN_DISTANCE * SPAWN_DISTANCE;
    private static final double DESPAWN_DISTANCE_SQ = DESPAWN_DISTANCE * DESPAWN_DISTANCE;

    /** sessionId -> (录制实体 UUID -> 客户端实体状态) */
    private final Map<UUID, Map<UUID, EntityState>> sessionEntities = new ConcurrentHashMap<>();

    private final BaiReplayPlugin plugin;

    public FakeEntityManager(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    // =====================================================
    // 对外接口
    // =====================================================

    public void spawn(Player viewer, UUID sessionId, UUID uuid, String typeName,
                      double x, double y, double z, float yaw, float pitch) {
        Map<UUID, EntityState> entities =
                sessionEntities.computeIfAbsent(sessionId, k -> new ConcurrentHashMap<>());

        EntityState state = entities.get(uuid);
        if (state != null) {
            state.update(x, y, z, yaw, pitch);
            return;
        }

        EntityType type = resolveType(typeName);
        if (type == null) return;

        state = new EntityState(uuid, type, x, y, z, yaw, pitch);
        entities.put(uuid, state);

        // 注意：生成半径要按"观看者位置"算，不是按实体自己位置算
        maybeSpawn(viewer, state, viewer.getLocation().getX(), viewer.getLocation().getZ());
    }

    public void move(Player viewer, UUID sessionId, UUID uuid,
                     double x, double y, double z, float yaw, float pitch) {
        EntityState state = state(sessionId, uuid);
        if (state == null) return;

        state.update(x, y, z, yaw, pitch);

        // 未生成的实体不在这里抢跑，交给 refreshView 按观看者距离决定
        if (!state.spawned) return;

        try {
            sendPacket(viewer, new WrapperPlayServerEntityTeleport(
                    state.entityId, new Vector3d(x, y, z), yaw, pitch, true));
        } catch (Exception ignored) {}
    }

    /** 按观看者当前位置刷新一遍生成/销毁状态，建议每 5 tick 调一次。 */
    public void refreshView(Player viewer, UUID sessionId, double centerX, double centerZ) {
        Map<UUID, EntityState> entities = sessionEntities.get(sessionId);
        if (entities == null || entities.isEmpty()) return;

        for (EntityState state : entities.values()) {
            maybeSpawn(viewer, state, centerX, centerZ);
        }
    }

    public void despawn(Player viewer, UUID sessionId, UUID uuid) {
        Map<UUID, EntityState> entities = sessionEntities.get(sessionId);
        if (entities == null) return;

        EntityState state = entities.remove(uuid);
        if (state == null || !state.spawned) return;

        try {
            sendPacket(viewer, new WrapperPlayServerDestroyEntities(state.entityId));
        } catch (Exception ignored) {}
    }

    public void despawnAll(Player viewer, UUID sessionId) {
        Map<UUID, EntityState> entities = sessionEntities.remove(sessionId);
        if (entities == null || entities.isEmpty()) return;
        if (viewer == null || !viewer.isOnline()) return;

        int[] ids = entities.values().stream()
                .filter(s -> s.spawned)
                .mapToInt(s -> s.entityId)
                .toArray();
        if (ids.length == 0) return;

        try {
            FakePlayerManager.destroy(viewer, ids);
        } catch (Exception ignored) {}
    }

    public void clear(UUID sessionId) {
        sessionEntities.remove(sessionId);
    }

    // =====================================================
    // 内部实现
    // =====================================================

    private void maybeSpawn(Player viewer, EntityState state, double centerX, double centerZ) {
        double dx = state.x - centerX;
        double dz = state.z - centerZ;
        double distanceSq = dx * dx + dz * dz;

        if (!state.spawned && distanceSq <= SPAWN_DISTANCE_SQ) {
            if (sendSpawn(viewer, state)) {
                state.spawned = true;
            }
        } else if (state.spawned && distanceSq > DESPAWN_DISTANCE_SQ) {
            try {
                sendPacket(viewer, new WrapperPlayServerDestroyEntities(state.entityId));
            } catch (Exception ignored) {}
            state.spawned = false;
        }
    }

    private boolean sendSpawn(Player viewer, EntityState state) {
        try {
            state.entityId = entityIdCounter.incrementAndGet();
            Vector3d position = new Vector3d(state.x, state.y, state.z);
            if (!VERSION.genericMobSpawn() && EntityTypes.isTypeInstanceOf(state.type, EntityTypes.LIVINGENTITY)) {
                sendPacket(viewer, new WrapperPlayServerSpawnLivingEntity(
                        state.entityId, state.uuid, state.type, position, state.yaw, state.pitch, state.yaw,
                        new Vector3d(0, 0, 0), Collections.emptyList()));
            } else {
                sendPacket(viewer, new WrapperPlayServerSpawnEntity(
                        state.entityId, Optional.of(state.uuid), state.type, position,
                        state.pitch, state.yaw, state.yaw, 0, Optional.empty()));
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private EntityState state(UUID sessionId, UUID uuid) {
        Map<UUID, EntityState> entities = sessionEntities.get(sessionId);
        return entities == null ? null : entities.get(uuid);
    }

    /**
     * Bukkit EntityType 名字 -> PacketEvents 实体类型。
     * 个别实体在协议里的名字和 Bukkit 不一致，这里做别名兜底。
     */
    private EntityType resolveType(String bukkitName) {
        if (bukkitName == null || bukkitName.isEmpty()) return null;

        String name = bukkitName.toLowerCase(Locale.ROOT);

        try {
            EntityType type = EntityTypes.getByName("minecraft:" + name);
            if (type != null) return type;

            switch (name) {
                case "primed_tnt": type = EntityTypes.getByName("minecraft:tnt"); break;
                case "fishing_hook": name = "fishing_bobber"; break;
                case "thrown_exp_bottle": name = "experience_bottle"; break;
                case "ender_signal": name = "eye_of_ender"; break;
                case "firework": name = "firework_rocket"; break;
                case "snowman": name = "snow_golem"; break;
                case "mushroom_cow": name = "mooshroom"; break;
                case "splash_potion": name = "potion"; break;
                case "pig_zombie": name = "zombified_piglin"; break;
                default: return null;
            }
            if (type == null) type = EntityTypes.getByName("minecraft:" + name);
            return type;
        } catch (Exception e) {
            plugin.getLogger().fine("[回放] 未知实体类型: " + bukkitName);
            return null;
        }
    }

    private static void sendPacket(Player viewer, PacketWrapper<?> packet) {
        PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, packet);
    }

    /** 单个回放实体的客户端状态 */
    private static final class EntityState {
        private final UUID uuid;
        private final EntityType type;
        private double x, y, z;
        private float yaw, pitch;
        private int entityId;
        private boolean spawned;

        private EntityState(UUID uuid, EntityType type, double x, double y, double z,
                            float yaw, float pitch) {
            this.uuid = uuid;
            this.type = type;
            update(x, y, z, yaw, pitch);
        }

        private void update(double x, double y, double z, float yaw, float pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }
}
