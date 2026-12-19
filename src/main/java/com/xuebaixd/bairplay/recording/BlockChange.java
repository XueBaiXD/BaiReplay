package com.xuebaixd.bairplay.recording;

/**
 * 一次方块变化。
 * 回放时通过数据包发送给观看者，不修改实际世界。
 */
public record BlockChange(
        int x, int y, int z,
        String blockData
) {}