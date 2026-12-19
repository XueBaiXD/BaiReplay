package com.xuebaixd.bairplay.recording.serializer;

import net.jpountz.lz4.LZ4Compressor;
import net.jpountz.lz4.LZ4Factory;
import net.jpountz.lz4.LZ4FastDecompressor;

import java.util.Arrays;

public final class LZ4Util {

    private static final LZ4Factory FACTORY = LZ4Factory.fastestInstance();
    private static final LZ4Compressor COMPRESSOR = FACTORY.fastCompressor();
    private static final LZ4FastDecompressor DECOMPRESSOR = FACTORY.fastDecompressor();

    private LZ4Util() {}

    public static byte[] compress(byte[] data) {
        int maxLen = COMPRESSOR.maxCompressedLength(data.length);
        byte[] out = new byte[maxLen];
        int len = COMPRESSOR.compress(data, 0, data.length, out, 0, maxLen);
        return Arrays.copyOf(out, len);
    }

    public static byte[] decompress(byte[] compressed, int originalLength) {
        byte[] out = new byte[originalLength];
        DECOMPRESSOR.decompress(compressed, 0, out, 0, originalLength);
        return out;
    }
}