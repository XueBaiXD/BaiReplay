package com.xuebaixd.bairplay.config;

public record DatabaseConfig(
        String jdbcUrl,
        String username,
        String password,
        int poolSize,
        int chunkSizeKb
) {}