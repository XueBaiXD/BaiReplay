package com.xuebaixd.bairplay.playback;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 回放观看者隔离。
 *
 * 让每个观看者只能看到自己回放里的 NPC，看不到其他观看者，
 * 也看不到其他观看者正在观看的 NPC。
 */
public final class PlaybackIsolation {

    private final BaiReplayPlugin plugin;

    /** 当前处于隔离状态的观看者 */
    private final Set<UUID> isolated = ConcurrentHashMap.newKeySet();

    public PlaybackIsolation(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    public void isolate(Player viewer) {
        if (viewer == null || !viewer.isOnline()) return;

        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(viewer)) continue;
            try {
                BukkitCompat.visibility(plugin, viewer, other, false);
                BukkitCompat.visibility(plugin, other, viewer, false);
            } catch (Exception ignored) {}
        }

        isolated.add(viewer.getUniqueId());
    }

    /**
     * 恢复 viewer 与其他玩家的可见性。
     * 关键：如果对方仍在隔离中（例如对方还在看另一场回放），
     * 就保持隐藏，不要恢复。
     */
    public void restore(Player viewer) {
        if (viewer == null) return;

        isolated.remove(viewer.getUniqueId());

        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(viewer)) continue;
            // 对方仍在回放中，保持隐藏
            if (isolated.contains(other.getUniqueId())) continue;

            try {
                BukkitCompat.visibility(plugin, viewer, other, true);
                BukkitCompat.visibility(plugin, other, viewer, true);
            } catch (Exception ignored) {}
        }
    }

    /**
     * 新玩家加入时调用。如果新玩家与任何一个已被隔离的观看者同时在线，
     * 需要对新玩家与隔离玩家做双向隐藏。
     */
    public void handleJoin(Player joined) {
        if (joined == null) return;

        for (UUID uuid : isolated) {
            Player viewer = Bukkit.getPlayer(uuid);
            if (viewer == null || !viewer.isOnline()) continue;
            if (viewer.equals(joined)) continue;
            try {
                BukkitCompat.visibility(plugin, viewer, joined, false);
                BukkitCompat.visibility(plugin, joined, viewer, false);
            } catch (Exception ignored) {}
        }
    }

    public void handleQuit(Player player) {
        if (player == null) return;
        boolean wasIsolated = isolated.remove(player.getUniqueId());
        if (!wasIsolated) return;

        // 观看者退出时，其他非隔离玩家对他的隐藏状态必须解除，
        // 否则他重新进服后会一直对这些人不可见。
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(player)) continue;
            if (isolated.contains(other.getUniqueId())) continue;
            try {
                BukkitCompat.visibility(plugin, other, player, true);
            } catch (Exception ignored) {}
        }
    }

    public boolean isIsolated(Player player) {
        if (player == null) return false;
        return isolated.contains(player.getUniqueId());
    }

    /**
     * 显示其他玩家（"显示其他玩家"设置项）。
     * 仍然不会显示其它回放场次的观看者，避免穿帮。
     */
    public void revealOthers(Player viewer) {
        if (viewer == null || !viewer.isOnline()) return;

        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(viewer)) continue;
            if (isolated.contains(other.getUniqueId())) continue;
            try {
                BukkitCompat.visibility(plugin, viewer, other, true);
                BukkitCompat.visibility(plugin, other, viewer, true);
            } catch (Exception ignored) {}
        }
    }

    /** 重新隐藏其他玩家（恢复默认隔离）。 */
    public void hideOthers(Player viewer) {
        if (viewer == null || !viewer.isOnline()) return;

        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(viewer)) continue;
            try {
                BukkitCompat.visibility(plugin, viewer, other, false);
                BukkitCompat.visibility(plugin, other, viewer, false);
            } catch (Exception ignored) {}
        }
    }

    public void clear() {
        isolated.clear();
    }
}
