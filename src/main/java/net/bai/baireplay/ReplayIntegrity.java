package net.bai.baireplay;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class ReplayIntegrity {
    private ReplayIntegrity() {}

    public static String sha256(byte[] data) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder result = new StringBuilder(64);
            for (byte value : hash) {
                result.append(Character.forDigit((value >> 4) & 15, 16));
                result.append(Character.forDigit(value & 15, 16));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void verify(byte[] data, long bytes, String checksum) throws IOException {
        if (data == null || data.length == 0 || data.length != bytes) {
            throw new IOException("回放分块缺失或长度不符");
        }
        // 兼容没有写入摘要的旧录制。
        if (checksum != null && !checksum.trim().isEmpty() && !sha256(data).equalsIgnoreCase(checksum)) {
            throw new IOException("回放数据校验失败");
        }
    }
}
