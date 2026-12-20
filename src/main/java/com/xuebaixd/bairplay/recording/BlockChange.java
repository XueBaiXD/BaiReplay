package com.xuebaixd.bairplay.recording;

/**
 * 一次方块变化。
 * 回放时通过数据包发送给观看者，不修改实际世界。
 */
public final class BlockChange {
    private final int x;
    private final int y;
    private final int z;
    private final String blockData;

    public BlockChange(int x, int y, int z, String blockData) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.blockData = blockData;
    }

    public int x() { return x; }
    public int y() { return y; }
    public int z() { return z; }
    public String blockData() { return blockData; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof BlockChange)) return false;
        BlockChange other = (BlockChange) obj;
        return x == other.x
                && y == other.y
                && z == other.z
                && java.util.Objects.equals(blockData, other.blockData);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(x, y, z, blockData);
    }
}
