package com.xuebaixd.bairplay;

import net.bai.baireplay.ServerVersion;
import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.api.BaiReplayAPI;
import com.xuebaixd.bairplay.api.BaiReplayAPIImpl;
import com.xuebaixd.bairplay.command.ReplayCommand;
import com.xuebaixd.bairplay.command.ReplayTabCompleter;
import com.xuebaixd.bairplay.config.ConfigManager;
import com.xuebaixd.bairplay.config.PluginConfig;
import com.xuebaixd.bairplay.integration.PlaceholderHook;
import com.xuebaixd.bairplay.integration.ProxyRouter;
import com.xuebaixd.bairplay.integration.HighlightService;
import com.xuebaixd.bairplay.integration.SkinProvider;
import com.xuebaixd.bairplay.mode.ServerMode;
import com.xuebaixd.bairplay.playback.PlaybackIsolation;
import com.xuebaixd.bairplay.playback.PlaybackManager;
import com.xuebaixd.bairplay.playback.ReplayWorldManager;
import com.xuebaixd.bairplay.recording.RecordingManager;
import com.xuebaixd.bairplay.recording.listener.BlockChangeListener;
import com.xuebaixd.bairplay.recording.listener.EntityRecordingListener;
import com.xuebaixd.bairplay.recording.listener.PlayerActionListener;
import com.xuebaixd.bairplay.storage.CleanupTask;
import com.xuebaixd.bairplay.storage.DatabaseManager;
import com.xuebaixd.bairplay.storage.ReplayRepository;
import com.xuebaixd.bairplay.storage.RoomIdGenerator;
import com.xuebaixd.bairplay.storage.SchemaInitializer;
import com.xuebaixd.bairplay.ui.UiListener;
import com.xuebaixd.bairplay.storage.ReturnLocation;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import net.bai.baireplay.ReplayTransfer;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 保留 1.0.x 的插件类型和 getInstance().getApi() 调用方式。 */
public abstract class BaiReplayPlugin extends JavaPlugin {

    private static BaiReplayPlugin instance;

    private final Map<UUID, ReplayTransfer> pendingTransfers = new HashMap<>();

    private ConfigManager configManager;
    private PluginConfig config;

    private DatabaseManager databaseManager;
    private ReplayRepository replayRepository;
    private RoomIdGenerator roomIdGenerator;
    private CleanupTask cleanupTask;

    private RecordingManager recordingManager;

    private ReplayWorldManager replayWorldManager;
    private PlaybackManager playbackManager;
    private PlaybackIsolation playbackIsolation;

    private ProxyRouter proxyRouter;
    private PlaceholderHook placeholderHook;
    private SkinProvider skinProvider;
    private HighlightService highlightService;

    private BaiReplayAPI api;

    private boolean incomingChannelRegistered = false;
    private boolean packetEventsAvailable = false;

    @Override
    public void onEnable() {
        instance = this;

        printEnableHeader();

        if (!checkServerVersion()) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 1. 初始化配置管理器
        this.configManager = new ConfigManager(this);
        configManager.loadAll();
        this.config = PluginConfig.load(configManager);

        getLogger().info("§7运行模式: §f" + config.mode()
                + " §8| §7实例 ID: §f" + config.serverId());

        try {
            this.databaseManager = new DatabaseManager(config.database());
            SchemaInitializer.init(databaseManager);
            getLogger().info("§7数据库连接: §a成功");
        } catch (Exception e) {
            getLogger().severe("§7数据库连接: §c失败 §8- §f" + e.getMessage());
            e.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.replayRepository = new ReplayRepository(databaseManager);
        this.roomIdGenerator = new RoomIdGenerator(this, replayRepository);
        this.roomIdGenerator.start();

        this.skinProvider = new SkinProvider(this);

        this.cleanupTask = new CleanupTask(this, replayRepository);
        cleanupTask.start(config.cleanupIntervalMinutes());
        getLogger().info("§7过期清理: §a已启动 §8(每 §f"
                + config.cleanupIntervalMinutes() + " §8分钟)");

        if (config.mode().isRecorder()) {
            this.recordingManager = new RecordingManager(this, replayRepository, roomIdGenerator);
            BlockChangeListener blocks = new BlockChangeListener(recordingManager);
            getServer().getPluginManager().registerEvents(blocks, this);
            blocks.registerBlockExplosions(this);
            getServer().getPluginManager().registerEvents(
                    new PlayerActionListener(recordingManager), this);
            getServer().getPluginManager().registerEvents(
                    new EntityRecordingListener(recordingManager), this);
            getLogger().info("§7录制模块: §a已启用");
        } else {
            getLogger().info("§7录制模块: §8未启用");
        }

        this.packetEventsAvailable = detectPacketEvents();

        if (config.mode().isReplay()) {
            if (!packetEventsAvailable) {
                getLogger().severe("§7回放模块: §c未启用 §8- §f未检测到 PacketEvents");
                getLogger().severe("§7  PacketEvents 是回放的核心依赖，请安装与服务端匹配的 2.15.1 或兼容版本 后重启服务器");
            } else {
                this.replayWorldManager = new ReplayWorldManager(this);
                this.playbackIsolation = new PlaybackIsolation(this);
                this.playbackManager = new PlaybackManager(this, replayRepository, playbackIsolation);
                getLogger().info("§7回放模块: §a已启用");
            }
        } else {
            getLogger().info("§7回放模块: §8未启用");
        }

        if (config.mode().isLobby()) {
            getLogger().info("§7大厅模块: §a已启用 §8(仅跨服查看回放)");
        }

        this.api = new BaiReplayAPIImpl(this, recordingManager);
        this.highlightService = new HighlightService(this);

        if (isProxyEnvironment()) {
            try {
                this.proxyRouter = new ProxyRouter(this);
                if (playbackManager != null) registerIncomingChannel();
                getLogger().info("§7跨服通信: §a已启用");
            } catch (Exception e) {
                getLogger().warning("§7跨服通信失败: §f" + e.getMessage());
                this.proxyRouter = null;
            }
        } else {
            getLogger().info("§7跨服通信: §8未启用 §7(非代理环境)");
        }

        getServer().getPluginManager().registerEvents(new UiListener(this), this);
        BukkitCompat.registerOptionalEvents(this);
        registerPlayerLifecycleListeners();

        if (config.mode().isLobby()) {
            registerLobbyReturnHandler();
        }

        registerCommands();
        registerPlaceholder();

        printEnableFooter();
    }

    @Override
    public void onDisable() {
        printDisableHeader();

        if (placeholderHook != null) {
            try { placeholderHook.unregister(); } catch (Exception ignored) {}
            placeholderHook = null;
            getLogger().info("§7PlaceholderAPI 变量: §a已注销");
        }

        if (playbackManager != null) {
            try { playbackManager.shutdown(); } catch (Exception ignored) {}
            playbackManager = null;
            getLogger().info("§7回放模块: §a已关闭");
        }

        if (playbackIsolation != null) {
            playbackIsolation.clear();
            playbackIsolation = null;
        }

        if (replayWorldManager != null) {
            try { replayWorldManager.unloadAll(); } catch (Exception ignored) {}
            replayWorldManager = null;
        }

        if (recordingManager != null) {
            try { recordingManager.shutdown(); } catch (Exception ignored) {}
            recordingManager = null;
            getLogger().info("§7录制模块: §a已关闭");
        }

        if (proxyRouter != null) {
            ProxyRouter temp = proxyRouter;
            proxyRouter = null;
            try { temp.unregister(); } catch (Exception ignored) {}
        }

        if (incomingChannelRegistered) {
            try {
                getServer().getMessenger().unregisterIncomingPluginChannel(this, ProxyRouter.CHANNEL);
            } catch (Exception ignored) {}
            incomingChannelRegistered = false;
        }

        if (roomIdGenerator != null) {
            try { roomIdGenerator.stop(); } catch (Exception ignored) {}
            roomIdGenerator = null;
        }

        if (cleanupTask != null) {
            try { cleanupTask.stop(); } catch (Exception ignored) {}
            cleanupTask = null;
        }

        if (databaseManager != null) {
            try { databaseManager.close(); } catch (Exception ignored) {}
            databaseManager = null;
            getLogger().info("§7数据库连接: §a已释放");
        }

        instance = null;
        pendingTransfers.clear();
        getLogger().info("§7感谢使用 BaiReplay，再见！");
        getLogger().info("§8§m================================================");
    }

    // =====================================================
    // 日志美化
    // =====================================================

    private void printEnableHeader() {
        getLogger().info("§8§m================================================");
        getLogger().info("");
        getLogger().info("        §f§lBaiReplay §7v" + getDescription().getVersion());
        getLogger().info("        §7仿 Hypixel 回放系统");
        getLogger().info("        §8作者: §7XueBaiXD");
        getLogger().info("");
        getLogger().info("§8§m================================================");
    }

    private void printEnableFooter() {
        getLogger().info("§8§m================================================");
        getLogger().info(" §a✔ §fBaiReplay §7已成功启用");
        getLogger().info("§8§m================================================");
    }

    private void printDisableHeader() {
        getLogger().info("§8§m================================================");
        getLogger().info(" §7正在卸载 §fBaiReplay §7...");
        getLogger().info("§8§m------------------------------------------------");
    }

    // =====================================================
    // 初始化辅助
    // =====================================================

    private boolean checkServerVersion() {
        String version = getServer().getBukkitVersion();
        if (!ServerVersion.parse(version).atLeast(1, 8, 0)) {
            getLogger().severe("§c无法识别或不支持的服务端版本 " + version);
            return false;
        }
        getLogger().info("§3[BaiReplay] §bMinecraft §f" + version + " §8· §bJava §f"
                + System.getProperty("java.version"));
        return true;
    }

    private boolean isProxyEnvironment() {
        try {
            return getServer().spigot().getConfig()
                    .getBoolean("settings.bungeecord", false);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * PacketEvents 是回放的硬依赖。启动时先探一下，
     * 缺失就明确报错并关掉回放模块，而不是等玩家点开回放时抛 NoClassDefFoundError。
     */
    private boolean detectPacketEvents() {
        try {
            org.bukkit.plugin.PluginManager manager = getServer().getPluginManager();
            org.bukkit.plugin.Plugin pe = manager.getPlugin("packetevents");
            if (pe == null) pe = manager.getPlugin("PacketEvents");
            if (pe == null || !pe.isEnabled()) {
                return false;
            }
            Class.forName("com.github.retrooper.packetevents.PacketEvents");
            getLogger().info("§7PacketEvents: §a" + pe.getDescription().getVersion());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void registerCommands() {
        PluginCommand replayCmd = getCommand("replay");
        if (replayCmd != null) {
            replayCmd.setExecutor(new ReplayCommand(this));
            replayCmd.setTabCompleter(new ReplayTabCompleter(this));
            getLogger().info("§7命令 §f/replay §7: §a已注册");
        } else {
            getLogger().warning("§7未找到 §f/replay §7命令，请检查 plugin.yml");
        }
    }

    private void registerPlayerLifecycleListeners() {
        getServer().getPluginManager().registerEvents(new Listener() {

            @EventHandler(priority = EventPriority.MONITOR)
            public void onJoin(PlayerJoinEvent e) {
                getServer().getScheduler().runTaskLater(BaiReplayPlugin.this, () -> {
                    if (playbackIsolation != null) {
                        playbackIsolation.handleJoin(e.getPlayer());
                    }
                    beginTransfer(e.getPlayer());
                }, 1L);
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onQuit(PlayerQuitEvent e) {
                Player player = e.getPlayer();

                if (playbackManager != null) {
                    try {
                        playbackManager.stopSession(player);
                    } catch (Exception ignored) {}
                }

                if (playbackIsolation != null) {
                    playbackIsolation.handleQuit(player);
                }
            }
        }, this);
    }

    private int papiRetryCount = 0;

    private void registerPlaceholder() {
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
            getLogger().info("§7PlaceholderAPI: §8未安装");
            return;
        }

        try {
            if (placeholderHook == null) {
                placeholderHook = new PlaceholderHook(this);
            }

            boolean ok = placeholderHook.register();
            if (ok) {
                getLogger().info("§7PlaceholderAPI: §a变量已注册");
            } else {
                papiRetryCount++;
                if (papiRetryCount <= 5) {
                    getServer().getScheduler().runTaskLater(this,
                            this::registerPlaceholder, 60L);
                }
            }
        } catch (Throwable t) {
            getLogger().warning("§7PlaceholderAPI 注册异常: §f" + t.getMessage());
        }
    }

    private void registerLobbyReturnHandler() {
        getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onJoin(PlayerJoinEvent e) {
                Player player = e.getPlayer();
                UUID uuid = player.getUniqueId();
                String origin = config.serverId();
                org.bukkit.scheduler.BukkitScheduler scheduler = getServer().getScheduler();
                scheduler.runTaskLaterAsynchronously(BaiReplayPlugin.this, () -> {
                    try {
                        ReturnLocation loc = replayRepository.consumeReturnLocation(uuid, origin);
                        if (loc == null) return;
                        scheduler.runTask(BaiReplayPlugin.this, () -> {
                            if (!player.isOnline()) return;
                            World world = Bukkit.getWorld(loc.world());
                            if (world != null) {
                                player.teleport(new Location(world, loc.x(), loc.y(), loc.z(),
                                        loc.yaw(), loc.pitch()));
                            }
                        });
                    } catch (SQLException ex) {
                        getLogger().warning("§7恢复返回位置失败: §f" + ex.getMessage());
                    }
                }, 10L);
            }
        }, this);
    }

    private void registerIncomingChannel() {
        getServer().getMessenger().registerIncomingPluginChannel(this, ProxyRouter.CHANNEL,
                (channel, carrier, message) -> {
                    ReplayTransfer transfer = ReplayTransfer.decode(message);
                    if (transfer == null || playbackManager == null) return;
                    UUID target = transfer.viewer();
                    pendingTransfers.put(target, transfer);
                    // 目标服有人时，消息可能由另一名在线玩家的连接提前送达。
                    getServer().getScheduler().runTaskLater(this,
                            () -> pendingTransfers.remove(target, transfer), 600L);
                    Player viewer = getServer().getPlayer(target);
                    if (viewer != null) beginTransfer(viewer);
                });
        incomingChannelRegistered = true;
    }

    private void beginTransfer(Player viewer) {
        if (!viewer.isOnline() || playbackManager == null) return;
        ReplayTransfer transfer = pendingTransfers.remove(viewer.getUniqueId());
        if (transfer == null) return;
        getServer().getScheduler().runTaskLater(this, () -> {
            if (viewer.isOnline() && playbackManager != null) {
                playbackManager.startPlayback(viewer, transfer.roomId(), transfer.origin(), transfer.tick());
            }
        }, 40L);
    }

    // =====================================================
    // 公共方法
    // =====================================================

    public void runCleanupNow() {
        if (cleanupTask == null || replayRepository == null) return;
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            try {
                long now = System.currentTimeMillis();
                int removed = replayRepository.deleteExpired(now);
                int locRemoved = replayRepository.deleteExpiredReturnLocations(now);
                getLogger().info("§7清理完成: 回放 §f" + removed
                        + " §7条 §8| §7位置 §f" + locRemoved + " §7条");
            } catch (SQLException e) {
                getLogger().warning("§7清理失败: §f" + e.getMessage());
            }
        });
    }

    public void reloadPluginConfig() {
        // 重新加载所有 4 个文件
        configManager.loadAll();
        this.config = PluginConfig.load(configManager);
        if (cleanupTask != null) {
            cleanupTask.stop();
            cleanupTask.start(config.cleanupIntervalMinutes());
        }
        getLogger().info("§7配置文件已重载");
    }

    // =====================================================
    // Getter
    // =====================================================

    public PluginConfig config() { return config; }
    public ServerMode mode() { return config.mode(); }

    public ReplayRepository repository() { return replayRepository; }
    public RoomIdGenerator roomIdGenerator() { return roomIdGenerator; }

    public RecordingManager recordingManager() { return recordingManager; }
    public PlaybackManager playbackManager() { return playbackManager; }
    public ReplayWorldManager replayWorldManager() { return replayWorldManager; }
    public PlaybackIsolation playbackIsolation() { return playbackIsolation; }

    public ProxyRouter proxyRouter() { return proxyRouter; }
    public SkinProvider skinProvider() { return skinProvider; }
    public HighlightService highlightService() { return highlightService; }
    public BaiReplayAPI getApi() { return api; }

    /** PacketEvents 是否可用（回放模块是否真的启用） */
    public boolean packetEventsAvailable() { return packetEventsAvailable; }

    /** 回放模块是否已启用 */
    public boolean isPlaybackAvailable() { return playbackManager != null; }

    public static BaiReplayPlugin getInstance() { return instance; }
}
