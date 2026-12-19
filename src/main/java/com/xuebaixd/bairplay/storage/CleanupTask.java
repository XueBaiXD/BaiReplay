package com.xuebaixd.bairplay.storage;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.sql.SQLException;

public final class CleanupTask {

    private static final long MIN_INTERVAL_MINUTES = 1L;
    private static final long MAX_INTERVAL_MINUTES = 1440L;

    private final BaiReplayPlugin plugin;
    private final ReplayRepository repository;
    private BukkitTask task;

    public CleanupTask(BaiReplayPlugin plugin, ReplayRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
    }

    public void start(long intervalMinutes) {
        // 边界保护
        if (intervalMinutes < MIN_INTERVAL_MINUTES) intervalMinutes = MIN_INTERVAL_MINUTES;
        if (intervalMinutes > MAX_INTERVAL_MINUTES) intervalMinutes = MAX_INTERVAL_MINUTES;

        long ticks = intervalMinutes * 60L * 20L;
        this.task = plugin.getServer().getScheduler().runTaskTimerAsynchronously(
                plugin,
                this::runCleanup,
                ticks, ticks
        );
    }

    private void runCleanup() {
        try {
            long now = System.currentTimeMillis();
            int removed = repository.deleteExpired(now);
            int locRemoved = repository.deleteExpiredReturnLocations(now);
            if (removed > 0 || locRemoved > 0) {
                plugin.getLogger().info("已清理过期回放 " + removed
                        + " 条，过期位置 " + locRemoved + " 条");
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("清理过期数据失败: " + e.getMessage());
        } catch (Exception e) {
            plugin.getLogger().warning("清理任务异常: " + e.getMessage());
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}