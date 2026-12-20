package com.xuebaixd.bairplay.integration;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import net.bai.baireplay.ReplayAccess;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

/**
 * 跨服路由。
 *
 * 协议（大厅 -> 回放服，BungeeCord Forward）：
 *   client 发送:  writeUTF("Forward") + writeUTF(目标服) + writeUTF("BaiReplay")
 *                 + writeShort(len) + payload
 *   代理投递:     BungeeCord 通道上收到 writeUTF("BaiReplay") + writeShort(len) + payload
 *   payload:      PLAY|玩家UUID|房间号|返回服ID|起始tick
 */
public final class ProxyRouter {

    public static final String CHANNEL = "BungeeCord";
    public static final String SUB_CHANNEL = "BaiReplay";

    /** BungeeCord 单条插件消息上限 */
    public static final int MAX_PAYLOAD = 32767;

    private final BaiReplayPlugin plugin;
    private final java.util.Set<java.util.UUID> pending = new java.util.HashSet<>();

    public ProxyRouter(BaiReplayPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
    }

    /**
     * 通道是否可用。
     * 大厅服如果没开 bungeecord，或者注册失败，这里会返回 false，
     * 调用方必须给出明确提示，不要直接往下走。
     */
    public boolean isAvailable() {
        try {
            return plugin.getServer().getMessenger()
                    .isOutgoingChannelRegistered(plugin, CHANNEL);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 把玩家从大厅送到回放服。
     * 会先保存当前位置到数据库；保存失败或通道不可用时返回 false，不传送。
     *
     * @return 是否已成功发出 Forward + Connect
     */
    public boolean sendToReplayServer(Player player, String replayServer, String roomId) {
        return sendToReplayServer(player, replayServer, roomId, 0);
    }

    /**
     * 把玩家从大厅送到回放服。
     *
     * @param startTick 进入后直接跳到的时间点（高光跳转），0 表示从头播放
     */
    public boolean sendToReplayServer(Player player, String replayServer,
                                      String roomId, int startTick) {
        if (player == null || !player.isOnline()) return false;
        if (replayServer == null || replayServer.isEmpty()) return false;
        if (roomId == null || roomId.isEmpty()) return false;

        if (!isAvailable()) {
            plugin.getLogger().warning("跨服通道不可用（bungeecord 未开启或通道注册失败），已中止传送");
            return false;
        }

        if (!ReplayAccess.requireView(player)) return false;
        // 兼容直接调用此同步方法的已有对接。内置菜单与命令使用下方的异步入口。
        try {
            saveReturnLocation(player);
        } catch (SQLException e) {
            plugin.getLogger().warning("保存返回位置失败，中止跨服: " + e.getMessage());
            player.sendMessage("§7保存返回位置失败，暂时无法传送");
            return false;
        }

        return dispatch(player, replayServer, roomId, startTick);
    }

    public void requestPlayback(Player player, String replayServer, String roomId, int startTick) {
        if (!player.isOnline() || !ReplayAccess.requireView(player)) return;
        java.util.UUID uuid = player.getUniqueId();
        if (!pending.add(uuid)) return;
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        String origin = plugin.config().serverId();
        org.bukkit.scheduler.BukkitScheduler scheduler = plugin.getServer().getScheduler();
        scheduler.runTaskAsynchronously(plugin, () -> {
            boolean ready = false;
            try {
                if (plugin.repository().findGameIdByRoomId(roomId) != null) {
                    plugin.repository().saveReturnLocation(uuid, origin, world,
                            loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
                    ready = true;
                }
            } catch (SQLException e) {
                plugin.getLogger().warning("准备跨服回放失败: " + e.getMessage());
            }
            boolean saved = ready;
            scheduler.runTask(plugin, () -> {
                pending.remove(uuid);
                if (!player.isOnline() || !ReplayAccess.requireView(player)) return;
                if (!saved || !origin.equals(plugin.config().serverId())
                        || !isAvailable() || !dispatch(player, replayServer, roomId, startTick)) {
                    player.sendMessage("§3[§bBaiReplay§3] §c无法进入回放，请检查房间号或稍后重试");
                }
            });
        });
    }

    private boolean dispatch(Player player, String replayServer, String roomId, int startTick) {
        String returnServer = plugin.config().serverId();
        byte[] payload = ("PLAY|" + player.getUniqueId() + "|" + roomId
                + "|" + returnServer + "|" + Math.max(0, startTick))
                .getBytes(StandardCharsets.UTF_8);

        if (payload.length > MAX_PAYLOAD - 256) {
            plugin.getLogger().warning("跨服 payload 过长: " + payload.length);
            player.sendMessage("§7内部错误：跨服数据过长");
            return false;
        }

        try {
            // 3. Forward 到回放服
            ByteArrayDataOutput fwd = ByteStreams.newDataOutput();
            fwd.writeUTF("Forward");
            fwd.writeUTF(replayServer);
            fwd.writeUTF(SUB_CHANNEL);
            fwd.writeShort(payload.length);
            fwd.write(payload);
            player.sendPluginMessage(plugin, CHANNEL, fwd.toByteArray());

            // 4. Connect 把玩家送过去
            ByteArrayDataOutput connect = ByteStreams.newDataOutput();
            connect.writeUTF("Connect");
            connect.writeUTF(replayServer);
            player.sendPluginMessage(plugin, CHANNEL, connect.toByteArray());
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("跨服传送失败: " + e.getMessage());
            player.sendMessage("§7跨服传送失败，请稍后再试");
            return false;
        }
    }

    /**
     * 把玩家送回进入回放前的那个子服。
     *
     * @return 是否已发出 Connect
     */
    public boolean sendBackToOrigin(Player player, String returnServer) {
        if (player == null || !player.isOnline()) return false;
        if (returnServer == null || returnServer.isEmpty()) return false;

        if (!isAvailable()) {
            plugin.getLogger().warning("跨服通道不可用，无法送回原服: " + returnServer);
            player.sendMessage("§7跨服通道异常，请联系管理员手动返回");
            return false;
        }

        try {
            ByteArrayDataOutput connect = ByteStreams.newDataOutput();
            connect.writeUTF("Connect");
            connect.writeUTF(returnServer);
            player.sendPluginMessage(plugin, CHANNEL, connect.toByteArray());
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("送回原服失败: " + e.getMessage());
            return false;
        }
    }

    private void saveReturnLocation(Player player) throws SQLException {
        Location loc = player.getLocation();
        String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "world";
        plugin.repository().saveReturnLocation(
                player.getUniqueId(),
                plugin.config().serverId(),
                worldName,
                loc.getX(), loc.getY(), loc.getZ(),
                loc.getYaw(), loc.getPitch()
        );
    }

    public void unregister() {
        try {
            plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
        } catch (Exception ignored) {}
    }
}
