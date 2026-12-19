package com.xuebaixd.bairplay.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public class ConfigManager {

    private final JavaPlugin plugin;

    private FileConfiguration mainConfig;
    private FileConfiguration databaseConfig;
    private FileConfiguration recordingConfig;
    private FileConfiguration replayConfig;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void loadAll() {
        mainConfig = loadConfig("config.yml");
        databaseConfig = loadConfig("database.yml");
        recordingConfig = loadConfig("recording.yml");
        replayConfig = loadConfig("replay.yml");
    }

    private FileConfiguration loadConfig(String fileName) {
        File file = new File(plugin.getDataFolder(), fileName);
        if (!file.exists()) {
            plugin.saveResource(fileName, false);
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    public FileConfiguration getMain() { return mainConfig; }
    public FileConfiguration getDatabase() { return databaseConfig; }
    public FileConfiguration getRecording() { return recordingConfig; }
    public FileConfiguration getReplay() { return replayConfig; }
}