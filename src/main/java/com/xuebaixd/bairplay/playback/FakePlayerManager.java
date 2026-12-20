package com.xuebaixd.bairplay.playback;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.player.*;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import static net.bai.baireplay.BukkitCompat.VERSION;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 基于 PacketEvents 的伪造玩家管理器。
 *
 * 先发送玩家档案，再按服务端原生协议生成实体，最后应用皮肤层。
 */
public final class FakePlayerManager {

    private static final String TAB_PREFIX = "§7[§8SPEC§7] §f";

    private static final int ENTITY_FLAGS_INDEX = 0;

    private static final byte FLAG_SNEAKING = 0x02;
    private static final byte FLAG_SPRINTING = 0x08;

    /** 位置/朝向变化的判定阈值，小于阈值视为没动，不发包 */
    private static final double POS_EPSILON = 1.0E-4;
    private static final double ROT_EPSILON = 0.05;

    private final BaiReplayPlugin plugin;
    private final AtomicInteger entityIdCounter = new AtomicInteger(10_000_000);

    /** sessionId -> (playbackUuid -> entityId) */
    private final Map<UUID, Map<UUID, Integer>> sessionEntities = new ConcurrentHashMap<>();
    /** sessionId -> 已加入 Tab 的伪造 UUID，退出时用来清理 PlayerInfo */
    private final Map<UUID, Set<UUID>> sessionProfiles = new ConcurrentHashMap<>();
    /** sessionId -> (playbackUuid -> [x, y, z, yaw, pitch])，用于跳过重复传送包 */
    private final Map<UUID, Map<UUID, double[]>> lastPositions = new ConcurrentHashMap<>();
    /** sessionId -> (playbackUuid -> 上次发送的实体状态位) */
    private final Map<UUID, Map<UUID, Byte>> lastFlags = new ConcurrentHashMap<>();

    public FakePlayerManager(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    // =====================================================
    // 生成
    // =====================================================

    public void spawnAll(Player viewer, UUID sessionId,
                         Map<UUID, String> players,
                         Map<UUID, double[]> initialPositions,
                         Map<UUID, String[]> skins,
                         Map<UUID, UUID> originalUuidMap) {

        final Map<UUID, Integer> entities = new ConcurrentHashMap<>();

        // 先登记，保证即使玩家中途退出，cleanup 也能把 PlayerInfo 清干净
        sessionEntities.put(sessionId, entities);
        sessionProfiles.put(sessionId, Collections.synchronizedSet(new LinkedHashSet<>(players.keySet())));
        lastPositions.put(sessionId, new ConcurrentHashMap<>());
        lastFlags.put(sessionId, new ConcurrentHashMap<>());

        if (players.isEmpty()) {
            plugin.getLogger().info("[回放] 无 NPC 可生成");
            return;
        }

        List<WrapperPlayServerPlayerInfoUpdate.PlayerInfo> infos = new ArrayList<>(players.size());
        List<WrapperPlayServerPlayerInfo.PlayerData> legacy = new ArrayList<>(players.size());
        for (Map.Entry<UUID, String> e : players.entrySet()) {
            UUID playbackUuid = e.getKey();
            String name = e.getValue();

            UserProfile profile = new UserProfile(playbackUuid, name);

            String[] skin = skins != null ? skins.get(playbackUuid) : null;
            if (skin != null && skin.length >= 2
                    && skin[0] != null && skin[1] != null) {
                profile.getTextureProperties().add(
                        new TextureProperty("textures", skin[0], skin[1])
                );
            }

            Component displayName = Component.text(TAB_PREFIX + name);
            if (VERSION.splitPlayerInfo()) {
                infos.add(new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(
                        profile, true, 0, GameMode.SURVIVAL, displayName, null));
            } else {
                legacy.add(new WrapperPlayServerPlayerInfo.PlayerData(displayName, profile, GameMode.SURVIVAL, 0));
            }
        }

        if (VERSION.splitPlayerInfo()) {
            sendPacket(viewer, new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(
                    WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LATENCY,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_GAME_MODE,
                    WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_DISPLAY_NAME), infos));
        } else {
            sendPacket(viewer, new WrapperPlayServerPlayerInfo(WrapperPlayServerPlayerInfo.Action.ADD_PLAYER, legacy));
        }

        // ===== 阶段 2：延后 2 tick 生成实体 =====
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!viewer.isOnline() || sessionEntities.get(sessionId) != entities) {
                return;
            }

            List<Integer> pendingSkinMetadata = new ArrayList<>(players.size());

            for (Map.Entry<UUID, String> e : players.entrySet()) {
                UUID uuid = e.getKey();
                int entityId = entityIdCounter.incrementAndGet();
                entities.put(uuid, entityId);

                double[] pos = initialPositions.getOrDefault(uuid,
                        new double[]{0, 64, 0, 0, 0});
                double x = pos[0], y = pos[1], z = pos[2];
                float yaw = (float) pos[3], pitch = (float) pos[4];

                Vector3d position = new Vector3d(x, y, z);
                if (VERSION.genericPlayerSpawn()) {
                    sendPacket(viewer, new WrapperPlayServerSpawnEntity(entityId, Optional.of(uuid),
                            EntityTypes.PLAYER, position, pitch, yaw, yaw, 0, Optional.empty()));
                } else {
                    sendPacket(viewer, new WrapperPlayServerSpawnPlayer(entityId, uuid, position,
                            yaw, pitch, Collections.emptyList()));
                }
                pendingSkinMetadata.add(entityId);
            }

            // 统一延后 1 tick 批量发皮肤层，避免每个 NPC 起一个任务
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (!viewer.isOnline() || sessionEntities.get(sessionId) != entities) return;
                for (int entityId : pendingSkinMetadata) {
                    try {
                        // 强转 (byte) 至关重要：否则 PacketEvents 会按 VarInt 序列化导致客户端掉线
                        EntityData<Byte> skinData = new EntityData<>(
                                VERSION.skinLayerIndex(), EntityDataTypes.BYTE, (byte) 0x7F);
                        sendPacket(viewer, new WrapperPlayServerEntityMetadata(
                                entityId, Collections.singletonList(skinData)));
                    } catch (Exception ex) {
                        plugin.getLogger().warning("发送皮肤元数据失败: " + ex.getMessage());
                    }
                }
            }, 1L);

            plugin.getLogger().info("[回放] 已为 " + viewer.getName()
                    + " 生成 " + entities.size() + " 个 NPC"
                    + "（含皮肤 " + (skins != null ? skins.size() : 0) + " 个）");
        }, 2L);
    }

    // =====================================================
    // 更新
    // =====================================================

    /**
     * 更新 NPC 位置与朝向。位置/朝向没有变化时直接跳过，避免每 tick 重复发同一个包。
     */
    public void updatePosition(Player viewer, UUID sessionId, UUID playerUuid,
                               double x, double y, double z, float yaw, float pitch) {
        Integer entityId = entityId(sessionId, playerUuid);
        if (entityId == null) return;

        Map<UUID, double[]> cache = lastPositions.computeIfAbsent(
                sessionId, k -> new ConcurrentHashMap<>());
        double[] last = cache.get(playerUuid);

        if (last != null
                && Math.abs(last[0] - x) < POS_EPSILON
                && Math.abs(last[1] - y) < POS_EPSILON
                && Math.abs(last[2] - z) < POS_EPSILON
                && Math.abs(last[3] - yaw) < ROT_EPSILON
                && Math.abs(last[4] - pitch) < ROT_EPSILON) {
            return;
        }

        cache.put(playerUuid, new double[]{x, y, z, yaw, pitch});

        WrapperPlayServerEntityTeleport teleport = new WrapperPlayServerEntityTeleport(
                entityId, new Vector3d(x, y, z), yaw, pitch, true);
        sendPacket(viewer, teleport);

        WrapperPlayServerEntityHeadLook headLook =
                new WrapperPlayServerEntityHeadLook(entityId, yaw);
        sendPacket(viewer, headLook);
    }

    /**
     * 潜行/疾跑状态。
     * 只在这一位真正变化时发包，避免每 tick 刷元数据。
     */
    public void updatePose(Player viewer, UUID sessionId, UUID playerUuid,
                           boolean sneaking, boolean sprinting) {
        Integer entityId = entityId(sessionId, playerUuid);
        if (entityId == null) return;

        byte flags = 0;
        if (sneaking) flags |= FLAG_SNEAKING;
        if (sprinting) flags |= FLAG_SPRINTING;

        Map<UUID, Byte> cache = lastFlags.computeIfAbsent(
                sessionId, k -> new ConcurrentHashMap<>());
        Byte last = cache.get(playerUuid);
        if (last != null && last == flags) return;
        cache.put(playerUuid, flags);

        List<EntityData<?>> data = new ArrayList<>(2);
        data.add(new EntityData<>(ENTITY_FLAGS_INDEX, EntityDataTypes.BYTE, flags));
        if (VERSION.poseMetadata()) {
            data.add(new EntityData<>(6, EntityDataTypes.ENTITY_POSE,
                    sneaking ? EntityPose.CROUCHING : EntityPose.STANDING));
        }
        sendPacket(viewer, new WrapperPlayServerEntityMetadata(entityId, data));
    }

    /**
     * 更新主手/副手物品。
     * 手空了也必须发包（发 AIR），否则客户端会一直显示上一次的装备。
     */
    public void updateEquipment(Player viewer, UUID sessionId, UUID playerUuid,
                                String mainHandMaterial, String offHandMaterial) {
        Integer entityId = entityId(sessionId, playerUuid);
        if (entityId == null) return;

        List<Equipment> equipmentList = new ArrayList<>(2);
        equipmentList.add(new Equipment(EquipmentSlot.MAIN_HAND, toItemOrAir(mainHandMaterial)));
        if (VERSION.offHand()) {
            equipmentList.add(new Equipment(EquipmentSlot.OFF_HAND, toItemOrAir(offHandMaterial)));
        }
        sendEquipment(viewer, entityId, equipmentList);
    }

    /** 更新护甲四件套（头盔/胸甲/护腿/靴子）。 */
    public void updateArmor(Player viewer, UUID sessionId, UUID playerUuid,
                            String helmet, String chestplate, String leggings, String boots) {
        Integer entityId = entityId(sessionId, playerUuid);
        if (entityId == null) return;

        List<Equipment> equipmentList = new ArrayList<>(4);
        equipmentList.add(new Equipment(EquipmentSlot.HELMET, toItemOrAir(helmet)));
        equipmentList.add(new Equipment(EquipmentSlot.CHEST_PLATE, toItemOrAir(chestplate)));
        equipmentList.add(new Equipment(EquipmentSlot.LEGGINGS, toItemOrAir(leggings)));
        equipmentList.add(new Equipment(EquipmentSlot.BOOTS, toItemOrAir(boots)));

        sendEquipment(viewer, entityId, equipmentList);
    }

    private void sendEquipment(Player viewer, int entityId, List<Equipment> slots) {
        try {
            if (VERSION.equipmentList()) {
                sendPacket(viewer, new WrapperPlayServerEntityEquipment(entityId, slots));
            } else {
                for (Equipment slot : slots) {
                    sendPacket(viewer, new WrapperPlayServerEntityEquipment(entityId, Collections.singletonList(slot)));
                }
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("发送装备包失败: " + ex.getMessage());
        }
    }

    /** 挥手动画。 */
    public void playSwing(Player viewer, UUID sessionId, UUID playerUuid) {
        Integer entityId = entityId(sessionId, playerUuid);
        if (entityId == null) return;
        try {
            sendPacket(viewer, new WrapperPlayServerEntityAnimation(
                    entityId, WrapperPlayServerEntityAnimation.EntityAnimationType.SWING_MAIN_ARM));
        } catch (Exception ignored) {}
    }

    /** 1.19.4 开始使用独立受击动画包。 */
    public void playStatus(Player viewer, UUID sessionId, UUID playerUuid, boolean death) {
        Integer entityId = entityId(sessionId, playerUuid);
        if (entityId == null) return;
        try {
            if (!death && VERSION.hurtAnimation()) {
                sendPacket(viewer, new WrapperPlayServerHurtAnimation(entityId, 0F));
            } else {
                sendPacket(viewer, new WrapperPlayServerEntityStatus(entityId, death ? 3 : 2));
            }
        } catch (Exception ignored) {}
    }

    /** 第一人称：把客户端摄像机绑定到指定实体。 */
    public void setCamera(Player viewer, int entityId) {
        try {
            sendPacket(viewer, new WrapperPlayServerCamera(entityId));
        } catch (Exception ignored) {}
    }

    /** 取某个回放玩家在本次会话中的实体 ID，找不到返回 null。 */
    public Integer entityId(UUID sessionId, UUID playerUuid) {
        Map<UUID, Integer> entities = sessionEntities.get(sessionId);
        if (entities == null) return null;
        return entities.get(playerUuid);
    }

    /** 跳转/后退后清空位置与状态缓存，保证下一帧一定会重新发包。 */
    public void resetPositionCache(UUID sessionId) {
        Map<UUID, double[]> cache = lastPositions.get(sessionId);
        if (cache != null) cache.clear();
        Map<UUID, Byte> flags = lastFlags.get(sessionId);
        if (flags != null) flags.clear();
    }

    private ItemStack toItemOrAir(String materialName) {
        ItemStack item = toItem(materialName);
        return item != null ? item : airItem();
    }

    private static ItemStack airItem() {
        // 走 getByName 而不是 ItemTypes.AIR 常量：
        // 这条 API 项目里已经在用，避免不同 PacketEvents 小版本字段名差异导致编译失败
        com.github.retrooper.packetevents.protocol.item.type.ItemType air = ItemTypes.getByName("minecraft:air");
        if (air == null) {
            air = ItemTypes.getByName("minecraft:stone");
        }
        return ItemStack.builder().type(air).amount(1).build();
    }

    private ItemStack toItem(String materialName) {
        if (materialName == null || materialName.isEmpty()) return null;
        String id = net.bai.baireplay.ServerVersion.itemName(materialName);
        if (!id.contains(":")) id = "minecraft:" + id;
        try {
            com.github.retrooper.packetevents.protocol.item.type.ItemType type = ItemTypes.getByName(id);
            if (type == null || type.getId(PacketEvents.getAPI().getServerManager().getVersion().toClientVersion()) < 0) {
                return null;
            }
            return ItemStack.builder().type(type).amount(1).build();
        } catch (Exception e) {
            return null;
        }
    }

    // =====================================================
    // 清理
    // =====================================================

    public void despawnAll(Player viewer, UUID sessionId) {
        Map<UUID, Integer> entities = sessionEntities.remove(sessionId);
        Set<UUID> profiles = sessionProfiles.remove(sessionId);
        lastPositions.remove(sessionId);
        lastFlags.remove(sessionId);

        // 1. 销毁实体
        if (viewer != null && viewer.isOnline() && entities != null && !entities.isEmpty()) {
            int[] ids = entities.values().stream().mapToInt(Integer::intValue).toArray();
            try {
                destroy(viewer, ids);
            } catch (Exception ignored) {}
        }

        // 2. 移除 Tab 条目（即使实体没来得及生成，也要清）
        Collection<UUID> toRemove = new ArrayList<>();
        if (profiles != null) {
            toRemove.addAll(profiles);
        } else if (entities != null) {
            toRemove.addAll(entities.keySet());
        }
        if (viewer != null && viewer.isOnline() && !toRemove.isEmpty()) {
            try {
                if (VERSION.splitPlayerInfo()) {
                    sendPacket(viewer, new WrapperPlayServerPlayerInfoRemove(new ArrayList<>(toRemove)));
                } else {
                    List<WrapperPlayServerPlayerInfo.PlayerData> legacy = new ArrayList<>();
                    for (UUID id : toRemove) {
                        legacy.add(new WrapperPlayServerPlayerInfo.PlayerData(
                                null, new UserProfile(id, ""), GameMode.SURVIVAL, 0));
                    }
                    sendPacket(viewer, new WrapperPlayServerPlayerInfo(
                            WrapperPlayServerPlayerInfo.Action.REMOVE_PLAYER, legacy));
                }
            } catch (Exception ignored) {}
        }
    }

    public void despawnAll(UUID sessionId) {
        sessionEntities.remove(sessionId);
        sessionProfiles.remove(sessionId);
        lastPositions.remove(sessionId);
        lastFlags.remove(sessionId);
    }

    static void destroy(Player viewer, int[] ids) {
        if (VERSION.singleDestroy()) {
            for (int id : ids) sendPacket(viewer, new WrapperPlayServerDestroyEntities(id));
        } else if (ids.length > 0) {
            sendPacket(viewer, new WrapperPlayServerDestroyEntities(ids));
        }
    }

    private static void sendPacket(Player viewer,
                                   com.github.retrooper.packetevents.wrapper.PacketWrapper<?> packet) {
        PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, packet);
    }
}
