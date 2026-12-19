package com.xuebaixd.bairplay.config;

/**
 * 单条保留规则：命中指定权限时，回放保留多少分钟。
 *
 * @param permission 权限节点
 * @param minutes    保留分钟数，-1 表示永久保留
 */
public record RetentionTier(String permission, long minutes) {

    public boolean isForever() {
        return minutes < 0;
    }
}