package com.xuebaixd.bairplay;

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

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Locale;
import java.util.regex.Pattern;

public final class BaiReplayPlugin extends JavaPlugin {

    private static BaiReplayPlugin instance;

    private static final String BUNGEECORD_CHANNEL = "BungeeCord";
    private static final String SUB_CHANNEL = "BaiReplay";

    /** 6-7 位小写字母/数字，与 RoomIdGenerator 保持一致 */
    private static final Pattern ROOM_ID_PATTERN = Pattern.compile("^[a-z0-9]{6,7}$");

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
            getServer().getPluginManager().registerEvents(
                    new BlockChangeListener(recordingManager), this);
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
                getLogger().severe("§7  PacketEvents 是回放的核心依赖，请安装 2.7.0+ 后重启服务器");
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
                registerIncomingChannel();
                getLogger().info("§7跨服通信: §a已启用");
            } catch (Exception e) {
                getLogger().warning("§7跨服通信失败: §f" + e.getMessage());
                this.proxyRouter = null;
            }
        } else {
            getLogger().info("§7跨服通信: §8未启用 §7(非代理环境)");
        }

        getServer().getPluginManager().registerEvents(new UiListener(this), this);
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
                getServer().getMessenger().unregisterIncomingPluginChannel(this, SUB_CHANNEL);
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

    /**
     * 版本检查：插件按 Paper 1.20.1 API + Java 17 编译，
     * 允许在 1.20.x / 1.21.x 上运行；更旧的端直接拒绝，避免半残状态。
     */
    private boolean checkServerVersion() {
        String bukkitVersion = getServer().getBukkitVersion();
        try {
            String numeric = bukkitVersion.split("-")[0];
            String[] parts = numeric.split("\\.");
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);

            if (major > 1 || (major == 1 && minor >= 20)) {
                getLogger().info("§7服务端版本: §f" + numeric
                        + " §8(兼容范围 §f1.20.x §8~ §f1.21.x§8)");
                return true;
            }
        } catch (Exception ignored) {
        }

        getLogger().severe("§7服务端版本 §f" + bukkitVersion
                + " §c不受支持 §8- §f本插件最低要求 Paper 1.20.1（Java 17+）");
        return false;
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
            var pe = getServer().getPluginManager().getPlugin("PacketEvents");
            if (pe == null) {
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
                }, 1L);
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onQuit(PlayerQuitEvent e) {
                Player player = e.getPlayer();

                if (playbackManager != null && playbackManager.isInReplay(player)) {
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
                getServer().getScheduler().runTaskLater(BaiReplayPlugin.this, () -> {
                    if (!player.isOnline() || replayRepository == null) return;
                    try {
                        ReturnLocation loc = replayRepository
                                .consumeReturnLocation(player.getUniqueId());
                        if (loc == null) return;

                        World world = Bukkit.getWorld(loc.world());
                        if (world == null) return;

                        Location target = new Location(world,
                                loc.x(), loc.y(), loc.z(),
                                loc.yaw(), loc.pitch());
                        player.teleport(target);
                    } catch (SQLException ex) {
                        getLogger().warning("§7恢复返回位置失败: §f" + ex.getMessage());
                    }
                }, 10L);
            }
        }, this);
    }

    /**
     * 注册回放服的入站子通道。
     *
     * BungeeCord 的 Forward 会把消息投递到"子通道"上，
     * 因此这里必须注册 SUB_CHANNEL（BaiReplay），而不是主通道 BungeeCord。
     */
    private void registerIncomingChannel() {
        try {
            getServer().getMessenger().registerIncomingPluginChannel(
                    this, SUB_CHANNEL,
                    (channel, player, message) -> handleProxyMessage(player, message));
            incomingChannelRegistered = true;
        } catch (IllegalArgumentException e) {
            getLogger().warning("§7跨服通道已注册: §f" + e.getMessage());
            incomingChannelRegistered = true;
        }
    }

    private void handleProxyMessage(Player player, byte[] message) {
        if (player == null || !player.isOnline()) return;
        if (playbackManager == null) return;

        byte[] payload = decodeForwardPayload(message);
        if (payload == null) return;

        String text = new String(payload, StandardCharsets.UTF_8);
        String[] parts = text.split("\\|", -1);
        if (parts.length < 3) return;

        String action = parts[0];
        String targetUuid = parts[1];

        if (!"PLAY".equals(action)) return;
        if (!player.getUniqueId().toString().equals(targetUuid)) return;

        String roomId = parts[2].toLowerCase(Locale.ROOT).trim();
        if (!ROOM_ID_PATTERN.matcher(roomId).matches()) {
            getLogger().warning("§7收到非法房间号，已忽略: " + parts[2]);
            return;
        }

        String returnServer = (parts.length > 3 && !parts[3].isEmpty()) ? parts[3] : null;

        int startTick = 0;
        if (parts.length > 4) {
            try {
                startTick = Math.max(0, Integer.parseInt(parts[4].trim()));
            } catch (NumberFormatException ignored) {}
        }

        final int initialTick = startTick;

        getServer().getScheduler().runTaskLater(this, () -> {
            if (player.isOnline() && playbackManager != null) {
                playbackManager.startPlayback(player, roomId, returnServer, initialTick);
            }
        }, 40L);
    }

    /**
     * Forward 的 payload 前面带 2 字节长度。
     * 兼容个别代理/转发链不保留长度前缀的情况：长度对不上时按裸 payload 处理。
     */
    private static byte[] decodeForwardPayload(byte[] message) {
        if (message == null || message.length < 2) return null;

        int declared = ((message[0] & 0xFF) << 8) | (message[1] & 0xFF);
        if (declared > 0 && declared == message.length - 2) {
            byte[] payload = new byte[declared];
            System.arraycopy(message, 2, payload, 0, declared);
            return payload;
        }
        return message;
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