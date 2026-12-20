package com.xuebaixd.bairplay.recording.serializer;

import net.jpountz.lz4.LZ4Compressor;
import net.jpountz.lz4.LZ4Factory;
import net.jpountz.lz4.LZ4SafeDecompressor;

import java.util.Arrays;

public final class LZ4Util {

    // 使用纯 Java 路径，避免重定位后的 JNI 符号和服务器本机库冲突。
    private static final LZ4Factory FACTORY = LZ4Factory.safeInstance();
    private static final LZ4Compressor COMPRESSOR = FACTORY.fastCompressor();
    private static final LZ4SafeDecompressor DECOMPRESSOR = FACTORY.safeDecompressor();

    private LZ4Util() {}

    public static byte[] compress(byte[] data) {
        int maxLen = COMPRESSOR.maxCompressedLength(data.length);
        byte[] out = new byte[maxLen];
        int len = COMPRESSOR.compress(data, 0, data.length, out, 0, maxLen);
        return Arrays.copyOf(out, len);
    }

    public static byte[] decompress(byte[] compressed, int originalLength) {
        byte[] out = new byte[originalLength];
        int actual = DECOMPRESSOR.decompress(compressed, 0, compressed.length, out, 0, originalLength);
        if (actual != originalLength) throw new IllegalArgumentException("回放解压长度不匹配");
        return out;
    }
}
