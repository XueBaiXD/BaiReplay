package com.xuebaixd.bairplay.storage;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 6 位房间号生成器。
 *
 * 房间号需要查数据库保证唯一，但 startRecording() 是同步返回房间号的，
 * 直接在主线程查库会卡服。所以这里改成"异步预生成池"：
 *   - 后台任务把池补满，每个号在入池前已经查过数据库
 *   - next() 只从池里取，主线程零阻塞
 *   - 池空时降级为本地随机（唯一性最终由 room_id 的 UNIQUE 索引兜底）
 */
public final class RoomIdGenerator {

    private static final String CHARSET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final int LENGTH = 6;
    private static final int POOL_TARGET = 16;
    private static final long REFILL_PERIOD_TICKS = 20L * 20L;

    private final BaiReplayPlugin plugin;
    private final ReplayRepository repository;
    private final SecureRandom random = new SecureRandom();

    private final Deque<String> pool = new ConcurrentLinkedDeque<>();
    private final AtomicBoolean refilling = new AtomicBoolean(false);

    private BukkitTask refillTask;

    public RoomIdGenerator(BaiReplayPlugin plugin, ReplayRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
    }

    public void start() {
        stop();
        // 先异步补一次池，避免开局时池是空的
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, this::refillSafely);
        this.refillTask = plugin.getServer().getScheduler().runTaskTimerAsynchronously(
                plugin, this::refillSafely, REFILL_PERIOD_TICKS, REFILL_PERIOD_TICKS);
    }

    public void stop() {
        if (refillTask != null) {
            try { refillTask.cancel(); } catch (Exception ignored) {}
            refillTask = null;
        }
        pool.clear();
    }

    /**
     * 取一个房间号。主线程调用，不会碰数据库。
     */
    public String next() {
        String id = pool.pollFirst();
        if (id != null) {
            return id;
        }

        // 池空：本地生成兜底，同时触发一次异步补充
        String fallback = randomCode(LENGTH);
        plugin.getLogger().warning("[房间号] 预生成池为空，已降级为本地生成: " + fallback);
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, this::refillSafely);
        return fallback;
    }

    /** 当前池中可用数量（调试/状态展示用） */
    public int available() {
        return pool.size();
    }

    private void refillSafely() {
        if (!refilling.compareAndSet(false, true)) return;
        try {
            refill();
        } catch (SQLException e) {
            plugin.getLogger().warning("[房间号] 预生成失败，稍后重试: " + e.getMessage());
        } catch (Exception e) {
            plugin.getLogger().warning("[房间号] 预生成异常: " + e.getMessage());
        } finally {
            refilling.set(false);
        }
    }

    private void refill() throws SQLException {
        int attempts = 0;
        int maxAttempts = POOL_TARGET * 4;

        while (pool.size() < POOL_TARGET && attempts < maxAttempts) {
            attempts++;
            String candidate = randomCode(LENGTH);

            if (pool.contains(candidate)) continue;
            if (repository.roomIdExists(candidate)) continue;

            pool.addLast(candidate);
        }
    }

    private String randomCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CHARSET.charAt(random.nextInt(CHARSET.length())));
        }
        return sb.toString();
    }
}
