package com.xuebaixd.bairplay.playback;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.config.MapEntry;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.generator.ChunkGenerator;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 回放世界管理。地图按需加载，只读保护，所有回放共用一份世界。
 * 方块变化通过数据包发送，不会真的修改世界。
 */
public final class ReplayWorldManager {

    private final BaiReplayPlugin plugin;
    private final Map<String, World> loadedWorlds = new ConcurrentHashMap<>();

    public ReplayWorldManager(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    public World getOrLoadWorld(String mapId) {
        MapEntry entry = plugin.config().replay().find(mapId);
        if (entry == null) return null;
        return loadedWorlds.computeIfAbsent(mapId, k -> loadWorld(entry));
    }

    private World loadWorld(MapEntry entry) {
        World existing = Bukkit.getWorld(entry.world());
        if (existing != null) {
            applyReadOnly(existing);
            return existing;
        }

        WorldCreator creator = new WorldCreator(entry.world());
        creator.generateStructures(false);
        // 使用已有存档，显式指定 null 类型避免重载歧义
        creator.generator((ChunkGenerator) null);

        World w = creator.createWorld();
        if (w != null) applyReadOnly(w);
        return w;
    }

    private void applyReadOnly(World world) {
        world.setAutoSave(false);
        world.setKeepSpawnInMemory(false);
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setSpawnFlags(false, false);
        world.setStorm(false);
        world.setThundering(false);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.MOB_GRIEFING, false);
        world.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
    }

    public void unloadAll() {
        for (World w : loadedWorlds.values()) {
            w.setAutoSave(false);
        }
        loadedWorlds.clear();
    }
}