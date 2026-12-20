package com.xuebaixd.bairplay.playback;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.config.MapEntry;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.generator.ChunkGenerator;
import static net.bai.baireplay.BukkitCompat.gameRule;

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
        // BOTH 模式下可能正是游戏服的主世界，沿用现有世界的存档和游戏规则。
        if (existing != null) return existing;
        if (!new java.io.File(Bukkit.getWorldContainer(), entry.world() + "/level.dat").isFile()) {
            plugin.getLogger().warning("找不到回放地图存档: " + entry.world());
            return null;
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
        gameRule(world, "doMobSpawning", "SPAWN_MOBS", false);
        gameRule(world, "doDaylightCycle", "ADVANCE_TIME", false);
        gameRule(world, "doWeatherCycle", "ADVANCE_WEATHER", false);
        gameRule(world, "randomTickSpeed", "RANDOM_TICK_SPEED", 0);
        gameRule(world, "doFireTick", "FIRE_SPREAD_RADIUS_AROUND_PLAYER", 0);
        gameRule(world, "mobGriefing", "MOB_GRIEFING", false);
        gameRule(world, "doImmediateRespawn", "IMMEDIATE_RESPAWN", true);
    }

    public void unloadAll() {
        loadedWorlds.clear();
    }
}
