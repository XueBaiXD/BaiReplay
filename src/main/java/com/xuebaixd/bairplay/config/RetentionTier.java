package com.xuebaixd.bairplay.config;

/**
 * 单条保留规则：命中指定权限时，回放保留多少分钟。
 *
 * @param permission 权限节点
 * @param minutes    保留分钟数，-1 表示永久保留
 */
public final class RetentionTier {
    private final String permission;
    private final long minutes;

    public RetentionTier(String permission, long minutes) {
        this.permission = permission;
        this.minutes = minutes;
    }

    public String permission() { return permission; }
    public long minutes() { return minutes; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof RetentionTier)) return false;
        RetentionTier other = (RetentionTier) obj;
        return java.util.Objects.equals(permission, other.permission)
                && minutes == other.minutes;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(permission, minutes);
    }

    public boolean isForever() {
        return minutes < 0;
    }
}
