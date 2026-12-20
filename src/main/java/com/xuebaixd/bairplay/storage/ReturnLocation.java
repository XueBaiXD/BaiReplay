package com.xuebaixd.bairplay.storage;

/**
 * 记录玩家进入回放前的位置，退出时用于恢复。
 */
public final class ReturnLocation {
    private final String server;
    private final String world;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;

    public ReturnLocation(String server,
                          String world,
                          double x,
                          double y,
                          double z,
                          float yaw,
                          float pitch) {
        this.server = server;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public String server() { return server; }
    public String world() { return world; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof ReturnLocation)) return false;
        ReturnLocation other = (ReturnLocation) obj;
        return java.util.Objects.equals(server, other.server)
                && java.util.Objects.equals(world, other.world)
                && Double.compare(x, other.x) == 0
                && Double.compare(y, other.y) == 0
                && Double.compare(z, other.z) == 0
                && Float.compare(yaw, other.yaw) == 0
                && Float.compare(pitch, other.pitch) == 0;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(server, world, x, y, z, yaw, pitch);
    }
}
