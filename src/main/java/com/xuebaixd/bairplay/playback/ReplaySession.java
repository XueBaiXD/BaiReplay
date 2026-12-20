package com.xuebaixd.bairplay.playback;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.config.MapEntry;
import com.xuebaixd.bairplay.integration.ProxyRouter;
import com.xuebaixd.bairplay.playback.data.PlayerTimeline;
import com.xuebaixd.bairplay.playback.data.ReplayData;
import com.xuebaixd.bairplay.recording.ChatMessage;
import com.xuebaixd.bairplay.recording.EntityDespawn;
import com.xuebaixd.bairplay.recording.EntityMotion;
import com.xuebaixd.bairplay.recording.EntitySpawn;
import com.xuebaixd.bairplay.recording.PlayerAction;
import com.xuebaixd.bairplay.recording.PlayerActionType;
import com.xuebaixd.bairplay.recording.PlayerState;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单个观看者的回放会话。
 *
 * 每个观看者独立维护 cursorTick / 速度 / 暂停状态，
 * 因此同一张地图上的多场回放互不干扰。
 */
public final class ReplaySession {

    private static final double MIN_SPEED = 0.25;
    private static final double MAX_SPEED = 4.0;

    /** ActionBar 进度条分段数，死亡点为红点 */
    private static final int DEATH_BUCKETS = 24;

    private final BaiReplayPlugin plugin;
    private final UUID sessionId = UUID.randomUUID();
    private final Player viewer;
    private final ReplayData data;
    private final FakePlayerManager fakePlayers;
    private final FakeEntityManager fakeEntities;
    private final PlaybackIsolation isolation;
    private final World world;
    private final String returnServer;

    private BukkitTask task;
    private volatile boolean cleanedUp = false;
    private volatile boolean stopping = false;

    private volatile boolean paused = false;
    private volatile double speed;
    private volatile int cursorTick = 0;
    private int blockChangePointer = 0;
    private int actionPointer = 0;
    private int chatPointer = 0;
    private int entitySpawnPointer = 0;
    private int entityMotionPointer = 0;
    private int entityDespawnPointer = 0;
    private double tickAccumulator = 0.0;
    private int actionBarCooldown = 0;
    private int viewCooldown = 0;
    private int consecutiveErrors = 0;

    private volatile boolean showChatMessages = true;
    private volatile boolean chatTimeline = true;
    private volatile boolean progressVisible = true;
    private volatile double flySpeedMultiplier = 1.0;
    private volatile boolean nightVision = false;
    private volatile boolean showOtherPlayers = false;
    private volatile UUID firstPersonTarget = null;

    private final Map<UUID, UUID> uuidRemap = new HashMap<>();
    private final Map<UUID, UUID> uuidReverse = new HashMap<>();

    private final Map<UUID, String> lastMainHand = new HashMap<>();
    private final Map<UUID, String> lastOffHand = new HashMap<>();
    private final Map<UUID, String> lastArmorKey = new HashMap<>();

    /** 皮肤查询缓存，避免每次打开玩家列表都重新走 SkinsRestorer */
    private final Map<UUID, Optional<String[]>> skinCache = new ConcurrentHashMap<>();

    /** 已播放死亡动画、等待复活的玩家（playback uuid）。死亡期间冻结位置，避免尸体乱飘 */
    private final Set<UUID> deadPlayers = new HashSet<>();

    /** 进度条上的死亡标记：把死亡 tick 映射到 24 个分段 */
    private final boolean[] deathBuckets = new boolean[DEATH_BUCKETS];

    // ===== 进入回放前的玩家状态，退出时逐项恢复 =====
    private final GameMode previousGameMode;
    private final boolean previousAllowFlight;
    private final boolean previousFlying;
    private final boolean previousInvulnerable;
    private final boolean previousCollidable;
    private final boolean previousSilent;
    private final Location previousLocation;
    private final ItemStack[] previousInventory;
    private final ItemStack[] previousArmor;
    private final ItemStack previousCursor;
    private final int previousLevel;
    private final float previousExp;
    private final int previousTotalExp;
    private final double previousHealth;
    private final int previousFood;
    private final float previousSaturation;
    private final int previousFireTicks;
    private final float previousFlySpeed;
    private final List<PotionEffect> previousEffects;

    /** 构造函数期间的异常回滚标记 */
    private boolean stateChanged = false;

    public ReplaySession(BaiReplayPlugin plugin, Player viewer, ReplayData data,
                         FakePlayerManager fakePlayers, FakeEntityManager fakeEntities,
                         PlaybackIsolation isolation, String returnServer, int startTick) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.data = data;
        this.fakePlayers = fakePlayers;
        this.fakeEntities = fakeEntities;
        this.isolation = isolation;
        this.returnServer = returnServer;
        this.speed = clampSpeed(plugin.config().replay().defaultSpeed());
        this.cursorTick = Math.max(0, Math.min(data.totalTick(), startTick));

        // 预计算死亡点分布，供 ActionBar 进度条显示红点
        int totalTicks = Math.max(1, data.totalTick());
        for (PlayerAction action : data.actions()) {
            if (action.type() != PlayerActionType.DEATH) continue;
            int idx = (int) ((long) action.tick() * DEATH_BUCKETS / totalTicks);
            if (idx < 0) idx = 0;
            if (idx >= DEATH_BUCKETS) idx = DEATH_BUCKETS - 1;
            deathBuckets[idx] = true;
        }

        this.previousGameMode = viewer.getGameMode();
        this.previousAllowFlight = viewer.getAllowFlight();
        this.previousFlying = viewer.isFlying();
        this.previousInvulnerable = BukkitCompat.flag(viewer, "Invulnerable", false);
        this.previousCollidable = BukkitCompat.flag(viewer, "Collidable", true);
        this.previousSilent = BukkitCompat.flag(viewer, "Silent", false);
        this.previousLocation = viewer.getLocation().clone();
        this.previousInventory = deepCopyInventory(viewer.getInventory().getContents());
        this.previousArmor = deepCopyInventory(viewer.getInventory().getArmorContents());
        this.previousCursor = cloneItem(viewer.getItemOnCursor());
        this.previousLevel = viewer.getLevel();
        this.previousExp = viewer.getExp();
        this.previousTotalExp = viewer.getTotalExperience();
        this.previousHealth = viewer.getHealth();
        this.previousFood = viewer.getFoodLevel();
        this.previousSaturation = viewer.getSaturation();
        this.previousFireTicks = viewer.getFireTicks();
        this.previousFlySpeed = viewer.getFlySpeed();
        this.previousEffects = new ArrayList<>(viewer.getActivePotionEffects());

        World w = plugin.replayWorldManager() == null
                ? null : plugin.replayWorldManager().getOrLoadWorld(data.mapId());
        if (w == null) {
            throw new IllegalStateException("地图未加载: " + data.mapId());
        }
        this.world = w;

        // 地图版本校验：地图改版后旧回放可能错位，这里只提示不阻止
        MapEntry mapEntry = plugin.config().replay().find(data.mapId());
        if (mapEntry != null && mapEntry.version() != data.mapVersion()) {
            String warn = "§e警告: 地图 §f" + mapEntry.name() + " §e的录制版本为 §f"
                    + data.mapVersion() + " §e，当前为 §f" + mapEntry.version()
                    + " §e，画面可能错位";
            viewer.sendMessage(warn);
            plugin.getLogger().warning("[回放] 地图版本不一致 room=" + data.roomId()
                    + " 回放=" + data.mapVersion() + " 当前=" + mapEntry.version());
        }

        try {
            buildUuidRemap();

            // 隔离：让观看者与其他所有玩家互相不可见
            if (isolation != null) isolation.isolate(viewer);

            Map<UUID, String> mappedPlayers = new HashMap<>();
            Map<UUID, double[]> mappedPositions = new HashMap<>();
            Map<UUID, String[]> mappedSkins = new HashMap<>();
            Location startLoc = null;

            for (Map.Entry<UUID, PlayerTimeline> e : data.timelines().entrySet()) {
                UUID original = e.getKey();
                UUID playback = map(original);
                mappedPlayers.put(playback, data.players().get(original));

                String[] skin = data.skins().get(original);
                if (skin == null) {
                    String name = data.players().get(original);
                    skin = plugin.skinProvider().getSkin(original, name);
                }
                if (skin != null) mappedSkins.put(playback, skin);

                PlayerState first = e.getValue().stateAt(cursorTick);
                if (first != null) {
                    mappedPositions.put(playback,
                            new double[]{first.x(), first.y(), first.z(),
                                    first.yaw(), first.pitch()});
                    if (startLoc == null) {
                        startLoc = new Location(world, first.x(), first.y(), first.z(),
                                first.yaw(), first.pitch());
                    }
                }
            }
            if (startLoc == null) startLoc = world.getSpawnLocation();

            if (!viewer.teleport(startLoc)) {
                throw new IllegalStateException("传送到回放地图失败");
            }
            stateChanged = true;
            viewer.setGameMode(GameMode.ADVENTURE);
            viewer.setAllowFlight(true);
            viewer.setFlying(true);
            BukkitCompat.setFlag(viewer, "Invulnerable", true);
            BukkitCompat.setFlag(viewer, "Collidable", false);
            BukkitCompat.setFlag(viewer, "Silent", true);
            viewer.setFlySpeed(0.05f);

            viewer.getInventory().clear();
            viewer.getInventory().setArmorContents(new ItemStack[4]);
            giveControlItems();
            updateXpBar();

            viewer.sendMessage("§8§m----------------------------------");
            viewer.sendMessage("§a✔ §f进入回放");
            viewer.sendMessage("§7  右键第9格下界之星打开回放菜单");
            viewer.sendMessage("§7  使用快捷栏按钮控制播放");
            viewer.sendMessage("§8§m----------------------------------");

            final Map<UUID, String> fPlayers = mappedPlayers;
            final Map<UUID, double[]> fPositions = mappedPositions;
            final Map<UUID, String[]> fSkins = mappedSkins;
            final Map<UUID, UUID> fReverse = new HashMap<>(uuidReverse);

            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (cleanedUp || !viewer.isOnline()) return;
                try {
                    fakePlayers.spawnAll(viewer, sessionId, fPlayers, fPositions, fSkins, fReverse);

                    // spawnAll 内部会把实体生成再延后 2 tick（发包顺序要求），
                    // 所以初始位置/装备必须在这之后补发，否则 NPC 会光着手站在原点。
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                        if (cleanedUp || !viewer.isOnline()) return;
                        try {
                            lastMainHand.clear();
                            lastOffHand.clear();
                            lastArmorKey.clear();
                            fakePlayers.resetPositionCache(sessionId);
                            initializeAt(cursorTick);
                            this.task = plugin.getServer().getScheduler().runTaskTimer(
                                    plugin, this::tick, 1L, 1L);
                        } catch (RuntimeException ex) {
                            plugin.getLogger().warning("回放时间轴初始化失败: " + ex.getMessage());
                            stopSelf();
                        }
                    }, 3L);

                } catch (Exception e) {
                    plugin.getLogger().warning("回放初始化失败: " + e.getMessage());
                    stopSelf();
                }
            }, 5L);

        } catch (Exception e) {
            if (stateChanged) restorePlayerState();
            if (isolation != null) isolation.restore(viewer);
            throw e;
        }
    }

    private static double clampSpeed(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return 1.0;
        return Math.max(MIN_SPEED, Math.min(MAX_SPEED, value));
    }

    private static ItemStack cloneItem(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private static ItemStack[] deepCopyInventory(ItemStack[] src) {
        if (src == null) return new ItemStack[41];
        ItemStack[] copy = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            ItemStack s = src[i];
            copy[i] = (s == null) ? null : s.clone();
        }
        return copy;
    }

    private void buildUuidRemap() {
        for (UUID original : data.players().keySet()) {
            UUID fake = UUID.randomUUID();
            uuidRemap.put(original, fake);
            uuidReverse.put(fake, original);
        }
    }

    private UUID map(UUID original) {
        return uuidRemap.getOrDefault(original, original);
    }

    private void stopSelf() {
        PlaybackManager manager = plugin.playbackManager();
        if (manager != null) {
            manager.stopSession(viewer);
        }
    }

    // =====================================================
    // 快捷栏
    // =====================================================

    private void giveControlItems() {
        org.bukkit.inventory.PlayerInventory inv = viewer.getInventory();
        int interval = Math.max(1, plugin.config().replay().fastForwardInterval());

        inv.setItem(0, namedItem(Material.COMPASS, "§f传送到玩家",
                "§7右键选择要传送到的玩家，或进入第一人称"));
        inv.setItem(1, namedItem(BukkitCompat.CLOCK, "§f放慢倍速",
                "§7降低回放播放速度", "§7当前: §f" + speed + "x"));
        inv.setItem(3, headItem(plugin.config().rewindHeadTexture(),
                "§f◀ 后退 " + interval + " 秒",
                "§7点击后退 §f" + interval + " §7秒",
                "§8贴图可在 config.yml 的 gui.heads.rewind 自定义"));
        inv.setItem(4, namedItem(Material.BOOK,
                paused ? "§a继续播放" : "§f暂停播放",
                "§7当前: " + (paused ? "§c已暂停" : "§a播放中"),
                "§e右键切换"));
        inv.setItem(5, headItem(plugin.config().forwardHeadTexture(),
                "§f前进 " + interval + " 秒 ▶",
                "§7点击前进 §f" + interval + " §7秒",
                "§8贴图可在 config.yml 的 gui.heads.forward 自定义"));
        inv.setItem(7, namedItem(BukkitCompat.CLOCK, "§f加快倍速",
                "§7提高回放播放速度", "§7当前: §f" + speed + "x"));
        inv.setItem(8, namedItem(Material.NETHER_STAR, "§e回放菜单",
                "§7右键打开回放菜单"));
    }

    /**
     * 带自定义贴图的头颅按钮。
     * texturesValue 为空时退回普通头颅，功能不受影响。
     */
    private ItemStack headItem(String texturesValue, String name, String... lore) {
        return com.xuebaixd.bairplay.ui.GuiItems.headFromTexture(texturesValue, name, Arrays.asList(lore));
    }

    /** 取某个回放玩家的皮肤数据（value + signature），供 UI 头颅使用。 */
    public String[] skinOf(UUID playbackUuid) {
        return skinCache.computeIfAbsent(playbackUuid, uuid -> {
            UUID original = uuidReverse.get(uuid);
            if (original == null) return Optional.empty();

            String[] skin = data.skins().get(original);
            if (skin != null) return Optional.of(skin);

            String name = data.players().get(original);
            String[] fetched = plugin.skinProvider().getSkin(original, name);
            return fetched == null ? Optional.empty() : Optional.of(fetched);
        }).orElse(null);
    }

    private ItemStack namedItem(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore.length > 0) meta.setLore(Arrays.asList(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    public void refreshHotbar() {
        org.bukkit.inventory.PlayerInventory inv = viewer.getInventory();

        ItemStack slow = inv.getItem(1);
        if (slow != null && slow.getType() == BukkitCompat.CLOCK) {
            ItemMeta meta = slow.getItemMeta();
            if (meta != null) {
                meta.setLore(java.util.Arrays.asList("§7降低回放播放速度", "§7当前: §f" + speed + "x"));
                slow.setItemMeta(meta);
                inv.setItem(1, slow);
            }
        }
        ItemStack pause = inv.getItem(4);
        if (pause != null && pause.getType() == Material.BOOK) {
            ItemMeta meta = pause.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(paused ? "§a继续播放" : "§f暂停播放");
                meta.setLore(java.util.Arrays.asList(
                        "§7当前: " + (paused ? "§c已暂停" : "§a播放中"),
                        "§e右键切换"));
                pause.setItemMeta(meta);
                inv.setItem(4, pause);
            }
        }
        ItemStack fast = inv.getItem(7);
        if (fast != null && fast.getType() == BukkitCompat.CLOCK) {
            ItemMeta meta = fast.getItemMeta();
            if (meta != null) {
                meta.setLore(java.util.Arrays.asList("§7提高回放播放速度", "§7当前: §f" + speed + "x"));
                fast.setItemMeta(meta);
                inv.setItem(7, fast);
            }
        }
    }

    private void updateXpBar() {
        int totalTick = data.totalTick();
        if (totalTick <= 0) return;
        int curSec = cursorTick / 20;
        float percent = Math.min(1.0f, (float) cursorTick / totalTick);
        // 原版等级上限 32767，超长回放必须夹一下
        viewer.setLevel(Math.min(curSec, 32767));
        viewer.setExp(percent);
    }

    // =====================================================
    // 主循环
    // =====================================================

    private void tick() {
        try {
            if (cleanedUp || stopping || !viewer.isOnline()) return;

            if (paused) {
                followFirstPerson();
                refreshEntityView();
                if (++actionBarCooldown >= 5) {
                    actionBarCooldown = 0;
                    sendProgress();
                    updateXpBar();
                }
                return;
            }

            // 播放速度通过"每 tick 推进几次"实现：0.25x 时 4 tick 推进一次，4x 时一次推进 4 格
            tickAccumulator += speed;
            while (tickAccumulator >= 1.0) {
                tickAccumulator -= 1.0;
                if (cleanedUp || stopping) return;
                advanceOneTick();
            }

            followFirstPerson();
            refreshEntityView();

            // 进度条/经验条每 5 个服务器 tick 更新一次（不能按推进次数算，4x 时会刷屏）
            if (++actionBarCooldown >= 5) {
                actionBarCooldown = 0;
                sendProgress();
                updateXpBar();
            }

            consecutiveErrors = 0;
        } catch (Exception e) {
            consecutiveErrors++;
            if (consecutiveErrors >= 10) {
                plugin.getLogger().severe("回放 tick 连续异常 10 次，强制停止: " + viewer.getName());
                stopSelf();
            } else {
                plugin.getLogger().warning("回放 tick 异常 (" + consecutiveErrors + "): "
                        + e.getClass().getSimpleName() + " - " + e.getMessage());
            }
        }
    }

    private void advanceOneTick() {
        int t = cursorTick;

        for (Map.Entry<UUID, PlayerTimeline> e : data.timelines().entrySet()) {
            UUID original = e.getKey();
            UUID playback = map(original);

            PlayerState state = e.getValue().interpolatedAt(t);
            if (state == null) continue;

            // 死亡动画播放后冻结在死亡位置，直到血量恢复（复活）
            if (deadPlayers.contains(playback)) {
                if (state.health() > 0.5f) {
                    deadPlayers.remove(playback);
                } else {
                    continue;
                }
            }

            fakePlayers.updatePosition(viewer, sessionId, playback,
                    state.x(), state.y(), state.z(), state.yaw(), state.pitch());
            fakePlayers.updatePose(viewer, sessionId, playback,
                    state.sneaking(), state.sprinting());
            updateEquipmentIfChanged(playback, state);
            updateArmorIfChanged(playback, state);
        }

        // 动作与聊天按 tick 顺序回放
        dispatchActionsUpTo(t);
        dispatchChatsUpTo(t);
        dispatchEntitiesUpTo(t);

        applyBlockChangesUpTo(t);

        cursorTick++;

        if (cursorTick > data.totalTick() + 40) {
            stopSelf();
        }
    }

    private void applyBlockChangesUpTo(int tick) {
        List<ReplayData.TimedBlockChange> changes = data.blockChanges();
        while (blockChangePointer < changes.size()
                && changes.get(blockChangePointer).tick() <= tick) {
            BlockInjector.send(viewer, changes.get(blockChangePointer));
            blockChangePointer++;
        }
    }

    /** 每 5 tick 按观看者位置刷新一次实体可见性，避免远处实体在区块未加载时发包丢失。 */
    private void refreshEntityView() {
        if (++viewCooldown < 5) return;
        viewCooldown = 0;

        Location loc = viewer.getLocation();
        fakeEntities.refreshView(viewer, sessionId, loc.getX(), loc.getZ());
    }

    private void dispatchActionsUpTo(int tick) {
        List<PlayerAction> actions = data.actions();
        while (actionPointer < actions.size()
                && actions.get(actionPointer).tick() <= tick) {
            PlayerAction action = actions.get(actionPointer++);
            UUID playback = uuidRemap.get(action.player());
            if (playback == null) continue;

            switch (action.type()) {
                case SWING: fakePlayers.playSwing(viewer, sessionId, playback); break;
                case HURT: fakePlayers.playStatus(viewer, sessionId, playback, false); break;
                case DEATH: {
                    deadPlayers.add(playback);
                    fakePlayers.playStatus(viewer, sessionId, playback, true);
                    break;
                }
            }
        }
    }

    private void dispatchChatsUpTo(int tick) {
        List<ChatMessage> chats = data.chats();
        while (chatPointer < chats.size()
                && chats.get(chatPointer).tick() <= tick) {
            ChatMessage chat = chats.get(chatPointer++);
            if (!showChatMessages) continue;

            String name = chat.player() == null
                    ? "系统"
                    : data.players().getOrDefault(chat.player(), "未知");

            int sec = Math.max(0, chat.tick()) / 20;
            String time = String.format("%02d:%02d", sec / 60, sec % 60);
            String line = "§8[§7" + name + "§8] §f" + chat.message();

            if (chatTimeline) {
                // 聊天时间轴：点聊天直接跳到那一刻（与 Hypixel 一致）
                BukkitCompat.clickable(viewer, line, "/replay seek " + sec, false);
            } else {
                viewer.sendMessage(line);
            }
        }
    }

    /**
     * 非玩家实体：生成 / 移动 / 消失。
     * 三类数据各自按 tick 有序，先处理生成，再移动，最后消失。
     */
    private void dispatchEntitiesUpTo(int tick) {
        if (fakeEntities == null) return;
        if (!plugin.config().replay().showEntities()) return;

        List<EntitySpawn> spawns = data.entitySpawns();
        while (entitySpawnPointer < spawns.size()
                && spawns.get(entitySpawnPointer).tick() <= tick) {
            EntitySpawn spawn = spawns.get(entitySpawnPointer++);
            fakeEntities.spawn(viewer, sessionId, spawn.uuid(), spawn.type(),
                    spawn.x(), spawn.y(), spawn.z(), spawn.yaw(), spawn.pitch());
        }

        List<EntityMotion> motions = data.entityMotions();
        while (entityMotionPointer < motions.size()
                && motions.get(entityMotionPointer).tick() <= tick) {
            EntityMotion motion = motions.get(entityMotionPointer++);
            fakeEntities.move(viewer, sessionId, motion.uuid(),
                    motion.x(), motion.y(), motion.z(), motion.yaw(), motion.pitch());
        }

        List<EntityDespawn> despawns = data.entityDespawns();
        while (entityDespawnPointer < despawns.size()
                && despawns.get(entityDespawnPointer).tick() <= tick) {
            EntityDespawn despawn = despawns.get(entityDespawnPointer++);
            fakeEntities.despawn(viewer, sessionId, despawn.uuid());
        }
    }

    private void updateEquipmentIfChanged(UUID playbackUuid, PlayerState state) {
        String lastM = lastMainHand.get(playbackUuid);
        String lastO = lastOffHand.get(playbackUuid);
        String curM = state.mainHand();
        String curO = state.offHand();

        if (Objects.equals(lastM, curM) && Objects.equals(lastO, curO)) return;

        lastMainHand.put(playbackUuid, curM);
        lastOffHand.put(playbackUuid, curO);
        fakePlayers.updateEquipment(viewer, sessionId, playbackUuid, curM, curO);
    }

    private void updateArmorIfChanged(UUID playbackUuid, PlayerState state) {
        String key = armorKey(state.helmet(), state.chestplate(), state.leggings(), state.boots());
        String last = lastArmorKey.get(playbackUuid);
        if (Objects.equals(last, key)) return;

        lastArmorKey.put(playbackUuid, key);
        fakePlayers.updateArmor(viewer, sessionId, playbackUuid,
                state.helmet(), state.chestplate(), state.leggings(), state.boots());
    }

    private static String armorKey(String helmet, String chest, String legs, String boots) {
        return String.valueOf(helmet) + "|" + chest + "|" + legs + "|" + boots;
    }

    /**
     * 进入回放时按起始 tick 初始化：
     * 方块、实体、玩家状态都直接对齐到目标时间点；动作/聊天不补发历史。
     */
    private void initializeAt(int tick) {
        applyBlockChangesUpTo(tick);
        dispatchEntitiesUpTo(tick);

        actionPointer = indexAfterActions(data.actions(), tick);
        chatPointer = indexAfterChats(data.chats(), tick);

        applyAllStatesAt(tick);
        updateXpBar();

        if (tick > 0) {
            int sec = tick / 20;
            viewer.sendMessage("§7已跳转到 §f"
                    + String.format("%02d:%02d", sec / 60, sec % 60));
        }
    }

    private void applyAllStatesAt(int tick) {
        for (Map.Entry<UUID, PlayerTimeline> e : data.timelines().entrySet()) {
            UUID original = e.getKey();
            UUID playback = map(original);
            PlayerState state = e.getValue().interpolatedAt(tick);
            if (state == null) continue;

            fakePlayers.updatePosition(viewer, sessionId, playback,
                    state.x(), state.y(), state.z(), state.yaw(), state.pitch());
            fakePlayers.updatePose(viewer, sessionId, playback,
                    state.sneaking(), state.sprinting());
            fakePlayers.updateEquipment(viewer, sessionId, playback,
                    state.mainHand(), state.offHand());
            fakePlayers.updateArmor(viewer, sessionId, playback,
                    state.helmet(), state.chestplate(), state.leggings(), state.boots());

            lastMainHand.put(playback, state.mainHand());
            lastOffHand.put(playback, state.offHand());
            lastArmorKey.put(playback, armorKey(state.helmet(), state.chestplate(),
                    state.leggings(), state.boots()));
        }
    }

    private void sendProgress() {
        if (!progressVisible) return;

        int totalTick = data.totalTick();
        if (totalTick <= 0) return;

        int curSec = cursorTick / 20;
        int totalSec = totalTick / 20;

        // 24 段进度条：绿色已播放、灰色未播放、红点是玩家死亡时刻（仿 Hypixel 聊天时间轴）
        StringBuilder bar = new StringBuilder("§8[");
        for (int i = 0; i < DEATH_BUCKETS; i++) {
            if (deathBuckets[i]) {
                bar.append("§c●");
            } else if ((long) totalTick * i / DEATH_BUCKETS <= cursorTick) {
                bar.append("§a▮");
            } else {
                bar.append("§8▮");
            }
        }
        bar.append("§8] ");

        String state = paused ? "§c❚❚" : "§a▶";
        String legacy = bar + state + " §f"
                + String.format("%02d:%02d", curSec / 60, curSec % 60)
                + " §7/ §f"
                + String.format("%02d:%02d", totalSec / 60, totalSec % 60)
                + (speed != 1.0 ? "  §e" + speed + "x" : "")
                + (flySpeedMultiplier != 1.0 ? "  §b飞" + flySpeedMultiplier + "x" : "");

        BukkitCompat.actionBar(viewer, legacy);
    }

    // =====================================================
    // 第一人称
    // =====================================================

    /**
     * 进入某个玩家的第一人称视角。
     * 做法：把客户端摄像机绑定到该 NPC 实体，并每 tick 把观看者本体同步到该位置，
     * 这样区块加载、实体可见性都由观看者本体保证，客户端渲染出来的就是"从 NPC 眼睛看出去"。
     */
    public void enterFirstPerson(UUID playbackUuid) {
        Integer entityId = fakePlayers.entityId(sessionId, playbackUuid);
        if (entityId == null) {
            viewer.sendMessage("§7该玩家还没有生成，稍后再试");
            return;
        }
        if (firstPersonTarget != null && firstPersonTarget.equals(playbackUuid)) {
            exitFirstPerson();
            return;
        }

        firstPersonTarget = playbackUuid;
        fakePlayers.setCamera(viewer, entityId);

        String name = data.players().getOrDefault(uuidReverse.get(playbackUuid), "未知");
        viewer.sendMessage("§7已进入 §f" + name + " §7的第一人称视角，再点一次退出");
    }

    public void exitFirstPerson() {
        if (firstPersonTarget == null) return;
        firstPersonTarget = null;
        fakePlayers.setCamera(viewer, viewer.getEntityId());
        viewer.sendMessage("§7已退出第一人称视角");
    }

    public boolean isFirstPerson() {
        return firstPersonTarget != null;
    }

    public UUID firstPersonTarget() {
        return firstPersonTarget;
    }

    /** 第一人称时把本体同步到 NPC 眼睛位置，否则客户端看不到周围区块。 */
    private void followFirstPerson() {
        UUID target = firstPersonTarget;
        if (target == null || !viewer.isOnline()) return;

        UUID original = uuidReverse.get(target);
        if (original == null) return;

        PlayerTimeline timeline = data.timelines().get(original);
        if (timeline == null) return;

        PlayerState state = timeline.interpolatedAt(cursorTick);
        if (state == null) return;

        Location loc = new Location(world,
                state.x(), state.y(), state.z(), state.yaw(), state.pitch());
        if (viewer.getLocation().distanceSquared(loc) > 0.0001
                || Math.abs(viewer.getLocation().getYaw() - state.yaw()) > 0.5
                || Math.abs(viewer.getLocation().getPitch() - state.pitch()) > 0.5) {
            viewer.teleport(loc);
        }
    }

    // =====================================================
    // 传送 / 视角
    // =====================================================

    public void teleportToPlayer(UUID playbackUuid) {
        UUID original = uuidReverse.get(playbackUuid);
        if (original == null) {
            viewer.sendMessage("§7找不到该玩家");
            return;
        }

        PlayerTimeline tl = data.timelines().get(original);
        if (tl == null) {
            viewer.sendMessage("§7找不到该玩家的时间线");
            return;
        }

        PlayerState state = tl.stateAt(cursorTick);
        if (state == null) {
            for (int t = cursorTick; t >= 0; t -= 5) {
                state = tl.stateAt(t);
                if (state != null) break;
            }
        }
        if (state == null) {
            viewer.sendMessage("§7该玩家在此时间点没有位置数据");
            return;
        }

        if (firstPersonTarget != null) {
            exitFirstPerson();
        }

        double rad = Math.toRadians(state.yaw());
        double dx = -Math.sin(rad) * 4.0;
        double dz = Math.cos(rad) * 4.0;

        Location tp = new Location(world,
                state.x() + dx, state.y() + 2.0, state.z() + dz);

        Vector dir = new Vector(state.x() - tp.getX(),
                (state.y() + 1.5) - tp.getY(),
                state.z() - tp.getZ());
        tp.setDirection(dir);

        viewer.teleport(tp);

        String name = data.players().get(original);
        viewer.sendMessage("§7已传送到 §f" + (name != null ? name : "未知") + " §7附近");
    }

    public void teleportToStart() {
        if (firstPersonTarget != null) exitFirstPerson();

        for (PlayerTimeline tl : data.timelines().values()) {
            PlayerState first = tl.stateAt(0);
            if (first != null) {
                Location tp = new Location(world,
                        first.x(), first.y(), first.z(),
                        first.yaw(), first.pitch());
                viewer.teleport(tp);
                viewer.sendMessage("§7已回到回放起点");
                return;
            }
        }
        viewer.sendMessage("§7没有可用的起始位置");
    }

    // =====================================================
    // 控制接口
    // =====================================================

    public void setPaused(boolean p) {
        paused = p;
        refreshHotbar();
        sendProgress();
    }

    public boolean isPaused() { return paused; }

    public void setSpeed(double s) {
        this.speed = clampSpeed(s);
        refreshHotbar();
        sendProgress();
    }

    public double getSpeed() { return speed; }
    public int getCursorTick() { return cursorTick; }
    public int getTotalTick() { return data.totalTick(); }

    public boolean isShowChatMessages() { return showChatMessages; }
    public void setShowChatMessages(boolean b) { this.showChatMessages = b; }

    public boolean isChatTimeline() { return chatTimeline; }
    public void setChatTimeline(boolean b) { this.chatTimeline = b; }

    /** 该玩家在指定 tick 是否还活着（用于"传送到玩家"列表标注）。 */
    public boolean isAliveAt(UUID playbackUuid, int tick) {
        UUID original = uuidReverse.get(playbackUuid);
        if (original == null) return true;

        PlayerTimeline tl = data.timelines().get(original);
        if (tl == null) return false;

        PlayerState state = tl.stateAt(tick);
        return state == null || state.health() > 0.5f;
    }

    public boolean isProgressVisible() { return progressVisible; }

    public void setProgressVisible(boolean visible) {
        this.progressVisible = visible;
        if (!visible) {
            BukkitCompat.actionBar(viewer, "");
        } else {
            sendProgress();
        }
    }

    public boolean isNightVision() { return nightVision; }

    public void setNightVision(boolean on) {
        this.nightVision = on;
        try {
            if (on) {
                viewer.addPotionEffect(new PotionEffect(
                        PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0,
                        false, false));
            } else {
                viewer.removePotionEffect(PotionEffectType.NIGHT_VISION);
            }
        } catch (Exception ignored) {}
    }

    public boolean isShowOtherPlayers() { return showOtherPlayers; }

    public double getFlySpeedMultiplier() { return flySpeedMultiplier; }

    /** 旁观飞行速度倍率，范围 0.5x ~ 4x（Hypixel 同款设置）。 */
    public void setFlySpeedMultiplier(double multiplier) {
        this.flySpeedMultiplier = Math.max(0.5, Math.min(4.0, multiplier));
        try {
            viewer.setFlySpeed((float) (0.05 * flySpeedMultiplier));
        } catch (Exception ignored) {}
        sendProgress();
    }

    public void setShowOtherPlayers(boolean show) {
        this.showOtherPlayers = show;
        if (isolation == null) return;
        if (show) {
            isolation.revealOthers(viewer);
        } else {
            isolation.hideOthers(viewer);
        }
    }

    public Map<UUID, String> mappedPlayers() {
        Map<UUID, String> result = new LinkedHashMap<>();
        for (Map.Entry<UUID, UUID> e : uuidRemap.entrySet()) {
            UUID playback = e.getValue();
            String name = data.players().get(e.getKey());
            if (name != null) result.put(playback, name);
        }
        return result;
    }

    /**
     * 跳转到指定 tick。
     *
     * 后退时必须先把"目标时间点之后才发生的方块变化"恢复成地图原始状态，
     * 再按时间顺序重放 0..target，否则后退后会残留未来的方块状态。
     */
    public void seek(int targetTick) {
        int t = Math.max(0, Math.min(data.totalTick(), targetTick));

        if (t < cursorTick) {
            rollbackBlocksAfter(t);
            blockChangePointer = 0;

            // 实体回退：全部清掉，再按时间线重建到目标时刻
            fakeEntities.despawnAll(viewer, sessionId);
            entitySpawnPointer = 0;
            entityMotionPointer = 0;
            entityDespawnPointer = 0;
        }
        applyBlockChangesUpTo(t);
        dispatchEntitiesUpTo(t);

        cursorTick = t;

        // 跳转后立刻按新位置校准一次实体可见性（不能走 5 tick 冷却）
        viewCooldown = 0;
        Location now = viewer.getLocation();
        fakeEntities.refreshView(viewer, sessionId, now.getX(), now.getZ());

        // 动作/聊天是瞬时数据，跳转后只从当前位置往后继续，不重放历史
        actionPointer = indexAfterActions(data.actions(), t);
        chatPointer = indexAfterChats(data.chats(), t);

        fakePlayers.resetPositionCache(sessionId);
        lastMainHand.clear();
        lastOffHand.clear();
        lastArmorKey.clear();
        deadPlayers.clear();
        applyAllStatesAt(t);

        updateXpBar();
        sendProgress();
    }

    private static int indexAfterActions(List<PlayerAction> list, int tick) {
        int lo = 0, hi = list.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (list.get(mid).tick() <= tick) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    private static int indexAfterChats(List<ChatMessage> list, int tick) {
        int lo = 0, hi = list.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (list.get(mid).tick() <= tick) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    /**
     * 把 tick > target 的方块变化恢复成地图原始方块。
     * 回放世界是只读的基准地图，所以直接读世界方块就是"原始状态"。
     */
    private void rollbackBlocksAfter(int target) {
        List<ReplayData.TimedBlockChange> changes = data.blockChanges();
        int limit = Math.min(blockChangePointer, changes.size());

        Set<BlockPos> touched = new LinkedHashSet<>();
        for (int i = 0; i < limit; i++) {
            ReplayData.TimedBlockChange c = changes.get(i);
            if (c.tick() > target) {
                touched.add(new BlockPos(c.change().x(), c.change().y(), c.change().z()));
            }
        }
        if (touched.isEmpty()) return;

        for (BlockPos pos : touched) {
            try {
                Block block = world.getBlockAt(pos.x(), pos.y(), pos.z());
                BlockInjector.sendRaw(viewer, pos.x(), pos.y(), pos.z(),
                        BukkitCompat.blockState(block));
            } catch (Exception ignored) {
                // 坐标越界等异常跳过，不影响其它方块
            }
        }
    }

    public void skipSeconds(int seconds) {
        seek(cursorTick + seconds * 20);
    }

    public ReplayData data() { return data; }
    public Player viewer() { return viewer; }
    public UUID sessionId() { return sessionId; }
    public String returnServer() { return returnServer; }

    // =====================================================
    // 收尾
    // =====================================================

    public void restorePlayerState() {
        try {
            try { viewer.closeInventory(); } catch (Exception ignored) {}

            viewer.setGameMode(previousGameMode);
            viewer.setAllowFlight(previousAllowFlight);
            viewer.setFlying(previousFlying);
            BukkitCompat.setFlag(viewer, "Invulnerable", previousInvulnerable);
            BukkitCompat.setFlag(viewer, "Collidable", previousCollidable);
            BukkitCompat.setFlag(viewer, "Silent", previousSilent);
            try { viewer.setFlySpeed(previousFlySpeed); } catch (Exception ignored) {}

            viewer.getInventory().setContents(previousInventory);
            viewer.getInventory().setArmorContents(previousArmor);
            try { viewer.setItemOnCursor(previousCursor); } catch (Exception ignored) {}

            viewer.setLevel(previousLevel);
            viewer.setExp(previousExp);
            viewer.setTotalExperience(previousTotalExp);

            for (PotionEffect effect : viewer.getActivePotionEffects()) {
                try { viewer.removePotionEffect(effect.getType()); } catch (Exception ignored) {}
            }
            for (PotionEffect effect : previousEffects) {
                try { viewer.addPotionEffect(effect); } catch (Exception ignored) {}
            }

            try {
                viewer.setHealth(Math.min(previousHealth, viewer.getMaxHealth()));
            } catch (Exception ignored) {}
            try { viewer.setFoodLevel(previousFood); } catch (Exception ignored) {}
            try { viewer.setSaturation(previousSaturation); } catch (Exception ignored) {}
            try { viewer.setFireTicks(previousFireTicks); } catch (Exception ignored) {}

            if (previousLocation != null) {
                World prevWorld = previousLocation.getWorld();
                if (prevWorld != null && Bukkit.getWorld(prevWorld.getUID()) != null) {
                    viewer.teleport(previousLocation);
                } else {
                    World main = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
                    if (main != null) viewer.teleport(main.getSpawnLocation());
                }
            }
        } catch (Exception ignored) {}
    }

    public void cleanup() {
        if (cleanedUp) return;
        cleanedUp = true;
        stopping = true;

        if (firstPersonTarget != null) {
            firstPersonTarget = null;
            try { fakePlayers.setCamera(viewer, viewer.getEntityId()); } catch (Exception ignored) {}
        }
        if (nightVision) {
            nightVision = false;
            try { viewer.removePotionEffect(PotionEffectType.NIGHT_VISION); } catch (Exception ignored) {}
        }

        if (task != null) {
            try { task.cancel(); } catch (Exception ignored) {}
            task = null;
        }
        try {
            fakePlayers.despawnAll(viewer, sessionId);
        } catch (Exception ignored) {}
        try {
            fakeEntities.despawnAll(viewer, sessionId);
        } catch (Exception ignored) {}

        restorePlayerState();
        if (viewer.isOnline()) {
            viewer.sendMessage("§7已退出回放");
        }

        if (isolation != null) {
            try { isolation.restore(viewer); } catch (Exception ignored) {}
        }

        final ProxyRouter router = plugin.proxyRouter();
        if (returnServer != null && !returnServer.isEmpty()
                && router != null
                && router.isAvailable()
                && plugin.isEnabled() && viewer.isOnline()) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                try {
                    if (viewer.isOnline()) {
                        router.sendBackToOrigin(viewer, returnServer);
                    }
                } catch (Exception ignored) {}
            }, 5L);
        }
    }

    private static final class BlockPos {
        private final int x;
        private final int y;
        private final int z;

        private BlockPos(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public int x() { return x; }
        public int y() { return y; }
        public int z() { return z; }

        @Override
        public boolean equals(Object obj) {
            if (obj == this) return true;
            if (!(obj instanceof BlockPos)) return false;
            BlockPos other = (BlockPos) obj;
            return x == other.x
                    && y == other.y
                    && z == other.z;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(x, y, z);
        }
    }
}
