package com.xuebaixd.bairplay.config;

public final class DatabaseConfig {
    private final String jdbcUrl;
    private final String username;
    private final String databasePassword;
    private final int poolSize;
    private final int chunkSizeKb;

    public DatabaseConfig(String jdbcUrl, String username, String password, int poolSize, int chunkSizeKb) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.databasePassword = password;
        this.poolSize = poolSize;
        this.chunkSizeKb = chunkSizeKb;
    }

    public String jdbcUrl() { return jdbcUrl; }
    public String username() { return username; }
    public String password() { return databasePassword; }
    public int poolSize() { return poolSize; }
    public int chunkSizeKb() { return chunkSizeKb; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof DatabaseConfig)) return false;
        DatabaseConfig other = (DatabaseConfig) obj;
        return java.util.Objects.equals(jdbcUrl, other.jdbcUrl)
                && java.util.Objects.equals(username, other.username)
                && java.util.Objects.equals(databasePassword, other.databasePassword)
                && poolSize == other.poolSize
                && chunkSizeKb == other.chunkSizeKb;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(jdbcUrl, username, databasePassword, poolSize, chunkSizeKb);
    }
}
