package com.xuebaixd.bairplay.integration;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.playback.ReplaySession;
import net.bai.baireplay.ReplayAccess;
import org.bukkit.entity.Player;

/**
 * 高光提交。玩家在回放中把当前位置标成高光，写入数据库等管理员审核。
 */
public final class HighlightService {

    private static final int MAX_NOTE_LENGTH = 200;

    private final BaiReplayPlugin plugin;

    public HighlightService(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    public void submit(Player player, ReplaySession session, String note) {
        if (player == null || session == null || !ReplayAccess.requireHighlight(player)) return;

        final java.util.UUID playerId = player.getUniqueId();
        final String roomId = session.data().roomId();
        final int tick = session.getCursorTick();
        final String playerName = player.getName();
        final String safeNote = note == null ? ""
                : (note.length() > MAX_NOTE_LENGTH ? note.substring(0, MAX_NOTE_LENGTH) : note);

        player.sendMessage("§7正在提交高光...");

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                plugin.repository().saveHighlight(
                        roomId, playerId, playerName, tick, safeNote);

                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        player.sendMessage("§a✔ §7高光已提交 §8(房间 §f" + roomId
                                + "§8，时间 §f" + formatTick(tick) + "§8)，等待管理员审核");
                    }
                });
            } catch (Exception e) {
                plugin.getLogger().warning("提交高光失败: " + e.getMessage());
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        player.sendMessage("§7提交高光失败，请稍后再试");
                    }
                });
            }
        });
    }

    public static String formatTick(int tick) {
        int sec = Math.max(0, tick) / 20;
        return String.format("%02d:%02d", sec / 60, sec % 60);
    }
}
