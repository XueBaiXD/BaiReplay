package com.xuebaixd.bairplay.command;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.integration.HighlightService;
import com.xuebaixd.bairplay.mode.ServerMode;
import com.xuebaixd.bairplay.playback.ReplaySession;
import com.xuebaixd.bairplay.recording.ReplayRecorder;
import com.xuebaixd.bairplay.storage.Highlight;
import com.xuebaixd.bairplay.ui.ReplayBrowser;
import net.bai.baireplay.ReplayAccess;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.regex.Pattern;

public final class ReplayCommand implements CommandExecutor {

    /** 6-7 位小写字母/数字 */
    private static final Pattern ROOM_ID_PATTERN = Pattern.compile("^[a-z0-9]{6,7}$");

    private final BaiReplayPlugin plugin;

    public ReplayCommand(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {

        if (args.length == 0) {
            return !ReplayAccess.requireView(sender) || handleDefault(sender);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help":
            case "?": { if (ReplayAccess.requireView(sender)) printHelp(sender); return true; }
            case "list": { requireAdmin(sender, () -> handleList(sender)); return true; }
            case "start": { requireAdmin(sender, () -> handleStart(sender, args)); return true; }
            case "stoprec": { requireAdmin(sender, () -> handleStopRec(sender, args)); return true; }
            case "delete": { handleDelete(sender, args); return true; }
            case "info": { if (ReplayAccess.requireView(sender)) handleInfo(sender, args); return true; }
            case "highlight": { handleHighlight(sender, args); return true; }
            case "highlights": { requireAdmin(sender, () -> handleHighlights(sender, args)); return true; }
            case "hlreview": { requireAdmin(sender, () -> handleHlReview(sender, args)); return true; }
            case "cleanup": { requireAdmin(sender, () -> handleCleanup(sender)); return true; }
            case "reload": { requireAdmin(sender, () -> handleReload(sender)); return true; }
            case "stop": { handleStopSelf(sender); return true; }
            case "seek": { if (ReplayAccess.requireView(sender)) handleSeek(sender, args); return true; }
            default: { return !ReplayAccess.requireView(sender) || handleRoomId(sender, sub); }
        }
    }

    private boolean handleDefault(CommandSender sender) {
        if (!(sender instanceof Player)) {
            printHelp(sender);
            return true;
        }
        Player player = (Player) sender;

        if (!plugin.mode().canViewReplay()) {
            player.sendMessage("§7本服不支持查看回放，请前往大厅使用 §f/replay");
            return true;
        }

        if (!plugin.mode().canOpenBrowser(plugin.isPlaybackAvailable())) {
            player.sendMessage("§7回放模块未启用 §8- §7请检查 PacketEvents 是否安装并重启");
            return true;
        }

        ReplayBrowser.open(plugin, player, null, 1);
        return true;
    }

    private boolean handleRoomId(CommandSender sender, String roomId) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§7该命令只能由玩家执行");
            return true;
        }
        Player player = (Player) sender;

        // 格式校验
        String normalized = roomId.toLowerCase().trim();
        if (!ROOM_ID_PATTERN.matcher(normalized).matches()) {
            player.sendMessage("§7无效的房间号，请检查后重试");
            return true;
        }

        ServerMode mode = plugin.mode();

        if (!mode.canViewReplay()) {
            player.sendMessage("§7本服不支持查看回放，请前往大厅使用 §f/replay");
            return true;
        }

        if (mode.needsProxyTransfer()) {
            String replayServer = plugin.config().replay().serverName();
            if (replayServer == null || replayServer.isEmpty()) {
                player.sendMessage("§7回放服名未配置");
                return true;
            }
            if (plugin.proxyRouter() == null || !plugin.proxyRouter().isAvailable()) {
                player.sendMessage("§7跨服通道不可用，请联系管理员检查 BungeeCord 配置");
                return true;
            }
            player.sendMessage("§7正在传送你到回放服...");
            plugin.proxyRouter().requestPlayback(player, replayServer, normalized, 0);
        } else {
            if (!plugin.isPlaybackAvailable()) {
                player.sendMessage("§7回放模块未启用 §8- §7请检查 PacketEvents 是否安装并重启");
                return true;
            }
            plugin.playbackManager().startPlayback(player, normalized);
        }
        return true;
    }

    private void handleReload(CommandSender sender) {
        plugin.reloadPluginConfig();
        sender.sendMessage("§7配置已重载 §8(数据库/地图注册需重启)");
    }

    private void handleCleanup(CommandSender sender) {
        plugin.runCleanupNow();
        sender.sendMessage("§7已触发过期回放清理任务");
    }

    /**
     * 永久删除一个回放（元数据 + 所有分块，靠外键级联）。
     * 数据库操作全部异步。
     */
    private void handleDelete(CommandSender sender, String[] args) {
        if (!sender.hasPermission("bairplay.admin.delete")) {
            sender.sendMessage("§7你没有权限删除回放");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage("§7用法: §f/replay delete <房间号>");
            return;
        }

        String roomId = args[1].toLowerCase().trim();
        if (!ROOM_ID_PATTERN.matcher(roomId).matches()) {
            sender.sendMessage("§7无效的房间号，请检查后重试");
            return;
        }

        sender.sendMessage("§7正在删除回放 §f" + roomId + " §7...");

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            String message;
            try {
                boolean removed = plugin.repository().deleteByRoomId(roomId);
                message = removed
                        ? "§7已删除回放 §f" + roomId
                        : "§7未找到回放 §f" + roomId;
            } catch (Exception e) {
                plugin.getLogger().warning("删除回放失败: " + e.getMessage());
                message = "§7删除失败: §f" + e.getMessage();
            }

            final String finalMessage = message;
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> sender.sendMessage(finalMessage));
        });
    }

    /**
     * 查询单个回放的元数据。
     */
    private void handleInfo(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§7用法: §f/replay info <房间号>");
            return;
        }

        String roomId = args[1].toLowerCase().trim();
        if (!ROOM_ID_PATTERN.matcher(roomId).matches()) {
            sender.sendMessage("§7无效的房间号，请检查后重试");
            return;
        }

        sender.sendMessage("§7正在查询回放 §f" + roomId + " §7...");

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            String message;
            try {
                com.xuebaixd.bairplay.storage.ReplayMetadata meta = plugin.repository().loadMetadataByRoomId(roomId);
                message = meta == null ? "§7未找到回放 §f" + roomId : formatInfo(meta);
            } catch (Exception e) {
                plugin.getLogger().warning("查询回放失败: " + e.getMessage());
                message = "§7查询失败: §f" + e.getMessage();
            }

            final String finalMessage = message;
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> sender.sendMessage(finalMessage.split("\n")));
        });
    }

    private String formatInfo(com.xuebaixd.bairplay.storage.ReplayMetadata meta) {
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

        int totalSec = meta.durationMs() / 1000;
        String duration = String.format("%02d:%02d", totalSec / 60, totalSec % 60);
        String size = String.format("%.2f", meta.sizeBytes() / 1024.0 / 1024.0);
        String expires = meta.expiresAt() == Long.MAX_VALUE
                ? "永久"
                : fmt.format(new java.util.Date(meta.expiresAt()));

        StringBuilder sb = new StringBuilder();
        sb.append("§8§m--------§r §f回放信息 §8§m--------\n");
        sb.append("§7房间号: §f").append(meta.roomId()).append('\n');
        sb.append("§7地图: §f").append(mapName(meta.mapId()))
                .append(" §8(版本 ").append(meta.mapVersion()).append(")\n");
        sb.append("§7录制服: §f").append(meta.serverId()).append('\n');
        sb.append("§7开始时间: §f").append(fmt.format(new java.util.Date(meta.startTime()))).append('\n');
        sb.append("§7时长: §f").append(duration).append('\n');
        sb.append("§7玩家数: §f").append(meta.playerCount()).append('\n');
        sb.append("§7数据大小: §f").append(size).append(" MB\n");
        sb.append("§7格式版本: §f").append(meta.formatVersion()).append('\n');
        sb.append("§7到期时间: §f").append(expires).append('\n');
        sb.append("§8§m---------------------------------");
        return sb.toString();
    }

    // =====================================================
    // 高光
    // =====================================================

    private void handleHighlight(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§7该子命令只能由玩家执行");
            return;
        }
        Player player = (Player) sender;
        if (!ReplayAccess.requireHighlight(player)) return;
        if (plugin.playbackManager() == null) {
            player.sendMessage("§7当前不在回放中");
            return;
        }

        ReplaySession session = plugin.playbackManager().getSession(player);
        if (session == null) {
            player.sendMessage("§7你不在回放中");
            return;
        }

        String note = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : "";
        plugin.highlightService().submit(player, session, note);
    }

    private void handleHighlights(CommandSender sender, String[] args) {
        int status = Highlight.STATUS_PENDING;
        if (args.length > 1) {
            switch (args[1].toLowerCase()) {
                case "all": status = -1; break;
                case "approved":
                case "ok": status = Highlight.STATUS_APPROVED; break;
                case "rejected":
                case "no": status = Highlight.STATUS_REJECTED; break;
                default: {
                }
            }
        }

        final int queryStatus = status;
        sender.sendMessage("§7正在查询高光...");

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            String message;
            try {
                List<Highlight> list = plugin.repository().listHighlights(queryStatus, 20);
                if (list.isEmpty()) {
                    message = "§7没有符合条件的高光";
                } else {
                    StringBuilder sb = new StringBuilder();
                    sb.append("§8§m----§r §f高光列表 §8(§f").append(list.size()).append("§8) §m----");
                    for (Highlight h : list) {
                        sb.append('\n').append("§8#").append(h.id())
                                .append(" §7房间 §f").append(h.roomId())
                                .append(" §7玩家 §f").append(h.playerName())
                                .append(" §7时间 §f").append(HighlightService.formatTick(h.tick()))
                                .append(' ').append(h.statusText());
                        if (h.note() != null && !h.note().isEmpty()) {
                            sb.append("\n   §8备注: §7").append(h.note());
                        }
                    }
                    sb.append("\n§8审核: §f/replay hlreview <id> approve|reject");
                    message = sb.toString();
                }
            } catch (Exception e) {
                plugin.getLogger().warning("查询高光失败: " + e.getMessage());
                message = "§7查询失败: §f" + e.getMessage();
            }

            final String out = message;
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> sender.sendMessage(out.split("\n")));
        });
    }

    private void handleHlReview(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage("§7用法: §f/replay hlreview <id> <approve|reject>");
            return;
        }

        long id;
        try {
            id = Long.parseLong(args[1]);
        } catch (NumberFormatException e) {
            sender.sendMessage("§7无效的高光 ID");
            return;
        }

        int status;
        switch (args[2].toLowerCase()) {
            case "approve":
            case "ok": status = Highlight.STATUS_APPROVED; break;
            case "reject":
            case "no": status = Highlight.STATUS_REJECTED; break;
            default: {
                sender.sendMessage("§7用法: §f/replay hlreview <id> <approve|reject>");
                return;
            }
        }

        final int newStatus = status;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            String message;
            try {
                boolean ok = plugin.repository().updateHighlightStatus(id, newStatus);
                message = ok
                        ? "§7高光 §f#" + id + " §7已标记为 " + (newStatus == Highlight.STATUS_APPROVED ? "§a通过" : "§c驳回")
                        : "§7未找到高光 §f#" + id;
            } catch (Exception e) {
                plugin.getLogger().warning("更新高光状态失败: " + e.getMessage());
                message = "§7操作失败: §f" + e.getMessage();
            }

            final String out = message;
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> sender.sendMessage(out));
        });
    }

    /**
     * 隐藏子命令：聊天时间轴点击时由客户端执行，跳到指定秒数。
     */
    private void handleSeek(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) return;
        Player player = (Player) sender;
        if (args.length < 2) return;

        ReplaySession session = plugin.playbackManager() == null
                ? null : plugin.playbackManager().getSession(player);
        if (session == null) return;

        int seconds;
        try {
            seconds = Integer.parseInt(args[1].trim());
        } catch (NumberFormatException e) {
            return;
        }

        session.seek(Math.max(0, seconds) * 20);
        player.sendMessage("§7已跳转到 §f"
                + String.format("%02d:%02d", Math.max(0, seconds) / 60, Math.max(0, seconds) % 60));
    }

    private void handleStopSelf(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§7该子命令只能由玩家执行");
            return;
        }
        Player p = (Player) sender;
        if (plugin.playbackManager() == null || !plugin.playbackManager().isInReplay(p)) {
            sender.sendMessage("§7你不在回放中");
            return;
        }
        plugin.playbackManager().stopSession(p);
        sender.sendMessage("§7已停止你的回放");
    }

    private void handleStart(CommandSender sender, String[] args) {
        if (plugin.recordingManager() == null) {
            sender.sendMessage("§7当前服务端未启用录制模式");
            return;
        }
        if (args.length < 3) {
            sender.sendMessage("§7用法: §f/replay start <gameId> <mapId> [玩家名...]");
            return;
        }

        String gameId = args[1];
        String mapId = args[2];

        if (plugin.config().replay().find(mapId) == null) {
            sender.sendMessage("§7地图未登记: §f" + mapId);
            return;
        }

        List<UUID> players = new ArrayList<>();
        List<String> notFound = new ArrayList<>();

        if (args.length >= 4) {
            for (int i = 3; i < args.length; i++) {
                Player p = Bukkit.getPlayerExact(args[i]);
                if (p != null) players.add(p.getUniqueId());
                else notFound.add(args[i]);
            }
        } else if (sender instanceof Player) {
            Player self = (Player) sender;
            players.add(self.getUniqueId());
        } else {
            sender.sendMessage("§7控制台执行时必须指定至少一个玩家名");
            return;
        }

        if (players.isEmpty()) {
            sender.sendMessage("§7没有可用的玩家");
            return;
        }

        try {
            String roomId = plugin.getApi().startRecording(gameId, mapId, players);
            sender.sendMessage("§8§m--------§r §f录制已开始 §8§m--------");
            sender.sendMessage("§7  gameId:  §f" + gameId);
            sender.sendMessage("§7  房间号:  §f" + roomId);
            sender.sendMessage("§7  地图:    §f" + mapName(mapId));
            sender.sendMessage("§7  玩家数:  §f" + players.size());
            if (!notFound.isEmpty()) {
                sender.sendMessage("§7以下玩家未找到: §f" + String.join(", ", notFound));
            }
            sender.sendMessage("§8§m---------------------------------");
        } catch (Exception e) {
            sender.sendMessage("§7开始录制失败: §f" + e.getMessage());
        }
    }

    private void handleStopRec(CommandSender sender, String[] args) {
        if (plugin.recordingManager() == null) {
            sender.sendMessage("§7当前服务端未启用录制模式");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage("§7用法: §f/replay stoprec <gameId>");
            return;
        }
        String gameId = args[1];
        ReplayRecorder recorder = plugin.recordingManager().getRecorder(gameId);
        if (recorder == null) {
            sender.sendMessage("§7未找到活跃录制: §f" + gameId);
            return;
        }
        String roomId = recorder.roomId();
        if (plugin.getApi().stopRecording(gameId)) {
            sender.sendMessage("§7录制已停止，正在异步入库");
            sender.sendMessage("§7  gameId: §f" + gameId + " §7房间号: §f" + roomId);
        } else {
            sender.sendMessage("§7停止失败");
        }
    }

    private void handleList(CommandSender sender) {
        if (plugin.recordingManager() == null) {
            sender.sendMessage("§7当前服务端未启用录制模式");
            return;
        }
        Map<String, String> active = plugin.getApi().listActiveRecordings();
        if (active.isEmpty()) {
            sender.sendMessage("§7当前没有活跃的录制");
            return;
        }
        sender.sendMessage("§8§m----§r §7活跃录制 §8(§f" + active.size() + "§8) §m----");
        for (Map.Entry<String, String> e : active.entrySet()) {
            List<String> names = plugin.getApi().getActivePlayers(e.getKey());
            sender.sendMessage("§8» §7gameId: §f" + e.getKey());
            sender.sendMessage("§8  §7房间号: §f" + e.getValue()
                    + " §7| 玩家: §f" + String.join("§7, §f", names));
        }
        sender.sendMessage("§8§m---------------------------------");
    }

    /** 地图 ID -> 界面显示名（未注册时回退到 ID）。 */
    private String mapName(String mapId) {
        com.xuebaixd.bairplay.config.MapEntry entry =
                plugin.config().replay().find(mapId);
        return entry != null ? entry.name() : mapId;
    }

    private void requireAdmin(CommandSender sender, Runnable action) {
        if (!sender.hasPermission("bairplay.admin")) {
            sender.sendMessage("§7你没有权限使用该子命令");
            return;
        }
        action.run();
    }

    private void printHelp(CommandSender sender) {
        String label = "replay";
        boolean admin = sender.hasPermission("bairplay.admin");

        sender.sendMessage("");
        sender.sendMessage("§8§m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        sender.sendMessage("           §f§lBaiReplay §7§l回放系统");
        sender.sendMessage("       §7作者 §fXueBaiXD §8| §7版本 §f"
                + plugin.getDescription().getVersion());
        sender.sendMessage("§8§m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");

        sender.sendMessage("");
        sender.sendMessage(" §f§l▶ §7§l玩家命令");
        sender.sendMessage("   §8» §f/" + label + " §7<房间号>");
        sender.sendMessage("     §8└ §7观看指定回放");
        sender.sendMessage("   §8» §f/" + label);
        sender.sendMessage("     §8└ §7打开回放列表");
        sender.sendMessage("   §8» §f/" + label + " stop");
        sender.sendMessage("     §8└ §7停止当前正在观看的回放");
        sender.sendMessage("   §8» §f/" + label + " info §7<房间号>");
        sender.sendMessage("     §8└ §7查看回放详细信息");
        sender.sendMessage("   §8» §f/" + label + " highlight §7[备注]");
        sender.sendMessage("     §8└ §7把当前时刻提交为高光");
        sender.sendMessage("   §8» §f/" + label + " help");
        sender.sendMessage("     §8└ §7显示本帮助信息");

        if (admin) {
            sender.sendMessage("");
            sender.sendMessage(" §f§l▶ §7§l管理命令 §8(需要 §fbairplay.admin§8)");
            sender.sendMessage("   §8» §f/" + label + " start §7<gameId> <mapId> [玩家...]");
            sender.sendMessage("     §8└ §7手动开始录制一局");
            sender.sendMessage("   §8» §f/" + label + " stoprec §7<gameId>");
            sender.sendMessage("     §8└ §7手动停止指定录制");
            sender.sendMessage("   §8» §f/" + label + " list");
            sender.sendMessage("     §8└ §7列出当前所有活跃录制");
            sender.sendMessage("   §8» §f/" + label + " cleanup");
            sender.sendMessage("     §8└ §7立即清理过期回放和位置记录");
            sender.sendMessage("   §8» §f/" + label + " reload");
            sender.sendMessage("     §8└ §7重载配置文件");
            if (sender.hasPermission("bairplay.admin.delete")) {
                sender.sendMessage("   §8» §f/" + label + " delete §7<房间号>");
                sender.sendMessage("     §8└ §7永久删除指定回放");
            }
            sender.sendMessage("   §8» §f/" + label + " highlights §7[pending|all|approved|rejected]");
            sender.sendMessage("     §8└ §7查看玩家提交的高光");
            sender.sendMessage("   §8» §f/" + label + " hlreview §7<id> <approve|reject>");
            sender.sendMessage("     §8└ §7审核高光");
        }

        sender.sendMessage("§8§m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        sender.sendMessage("");
    }
}
