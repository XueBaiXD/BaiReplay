package com.xuebaixd.bairplay.config;

import org.bukkit.entity.Player;

import java.util.List;

/**
 * 回放保留策略。
 *
 * 匹配逻辑：
 *   玩家按 tiers 列表从上到下依次检查 hasPermission，
 *   第一个命中的 tier 决定保留分钟数；
 *   如果全部未命中，使用 fallbackMinutes。
 */
public record RetentionConfig(
        List<RetentionTier> tiers,
        long fallbackMinutes
) {

    /**
     * 解析某个玩家的保留分钟数。
     *
     * @return 保留分钟数，-1 表示永久保留
     */
    public long resolve(Player player) {
        if (player == null) return fallbackMinutes;
        for (RetentionTier tier : tiers) {
            if (player.hasPermission(tier.permission())) {
                return tier.minutes();
            }
        }
        return fallbackMinutes;
    }

    /**
     * 取多个玩家中最长的保留时间。
     * 只要有一个玩家命中永久保留，结果就是永久。
     */
    public long resolveFor(Iterable<Player> players) {
        long max = fallbackMinutes;
        for (Player p : players) {
            long m = resolve(p);
            if (m < 0) return -1;
            if (m > max) max = m;
        }
        return max;
    }
}