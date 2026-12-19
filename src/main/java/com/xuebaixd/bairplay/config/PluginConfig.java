package com.xuebaixd.bairplay.config;

import com.xuebaixd.bairplay.mode.ServerMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class PluginConfig {

    private final ServerMode mode;
    private final String serverId;
    private final DatabaseConfig database;
    private final RetentionConfig retention;
    private final long cleanupIntervalMinutes;
    private final RecordingConfig recording;
    private final ReplayConfig replay;
    private final String guiTitlePrefix;
    private final String rewindHeadTexture;
    private final String forwardHeadTexture;

    private PluginConfig(ServerMode mode, String serverId, DatabaseConfig database,
                         RetentionConfig retention, long cleanupIntervalMinutes,
                         RecordingConfig recording, ReplayConfig replay,
                         String guiTitlePrefix, String rewindHeadTexture,
                         String forwardHeadTexture) {
        this.mode = mode;
        this.serverId = serverId;
        this.database = database;
        this.retention = retention;
        this.cleanupIntervalMinutes = cleanupIntervalMinutes;
        this.recording = recording;
        this.replay = replay;
        this.guiTitlePrefix = guiTitlePrefix;
        this.rewindHeadTexture = rewindHeadTexture;
        this.forwardHeadTexture = forwardHeadTexture;
    }

    public static PluginConfig load(ConfigManager configManager) {
        FileConfiguration main = configManager.getMain();
        FileConfiguration db = configManager.getDatabase();
        FileConfiguration rec = configManager.getRecording();
        FileConfiguration rep = configManager.getReplay();

        // 1. 核心配置
        ServerMode mode = ServerMode.parse(main.getString("server.mode", "BOTH"));
        String serverId = main.getString("server.id", "default");
        String prefix = main.getString("gui.title-prefix", "§8BaiReplay §7» ");
        String rewindHead = main.getString("gui.heads.rewind", "");
        String forwardHead = main.getString("gui.heads.forward", "");

        // 2. 数据库配置
        DatabaseConfig dbConf = new DatabaseConfig(
                db.getString("database.jdbc-url", ""),
                db.getString("database.username", "root"),
                db.getString("database.password", ""),
                db.getInt("database.pool-size", 5),
                db.getInt("database.chunk-size-kb", 1024)
        );

        // 3. 保留策略
        java.util.List<RetentionTier> tiers = new java.util.ArrayList<>();
        java.util.List<Map<?, ?>> rawTiers = db.getMapList("retention.tiers");
        for (Map<?, ?> raw : rawTiers) {
            Object permObj = raw.get("permission");
            Object minObj = raw.get("minutes");
            if (permObj == null || minObj == null) continue;
            try {
                tiers.add(new RetentionTier(String.valueOf(permObj), Long.parseLong(String.valueOf(minObj))));
            } catch (NumberFormatException ignored) {}
        }
        RetentionConfig retConf = new RetentionConfig(tiers, db.getLong("retention.fallback-minutes", 30L));
        long cleanup = db.getLong("cleanup.interval-minutes", 5L);

        // 4. 录制配置
        RecordingConfig recConf = new RecordingConfig(
                rec.getInt("buffer-size-mb", 64),
                rec.getInt("flush-interval-seconds", 10),
                new HashSet<>(rec.getStringList("packet-blacklist")),
                rec.getInt("auto-stop-empty-seconds", 60),
                rec.getInt("max-duration-minutes", 180),
                rec.getInt("max-samples", 2_000_000),
                rec.getBoolean("record-entities", true)
        );

        // 5. 回放配置
        Map<String, MapEntry> maps = new java.util.LinkedHashMap<>();
        ConfigurationSection section = rep.getConfigurationSection("maps");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                String world = section.getString(key + ".world", "world_" + key);
                int version = section.getInt(key + ".version", 1);
                String displayName = section.getString(key + ".display-name", key);
                maps.put(key, new MapEntry(key, world, version, displayName));
            }
        }

        ReplayConfig repConf = new ReplayConfig(
                rep.getString("server-name", "replay-1"),
                maps,
                rep.getDouble("default-speed", 1.0),
                rep.getInt("fast-forward-interval", 10),
                rep.getBoolean("show-entities", true)
        );

        return new PluginConfig(mode, serverId, dbConf, retConf, cleanup, recConf, repConf,
                prefix, rewindHead, forwardHead);
    }

    public ServerMode mode() { return mode; }
    public String serverId() { return serverId; }
    public DatabaseConfig database() { return database; }
    public RetentionConfig retention() { return retention; }
    public long cleanupIntervalMinutes() { return cleanupIntervalMinutes; }
    public RecordingConfig recording() { return recording; }
    public ReplayConfig replay() { return replay; }
    public String guiTitlePrefix() { return guiTitlePrefix; }
    public String rewindHeadTexture() { return rewindHeadTexture; }
    public String forwardHeadTexture() { return forwardHeadTexture; }
}