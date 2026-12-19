package com.xuebaixd.bairplay.integration;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;

/**
 * 皮肤数据提供者。
 *
 * 优先级：
 *   1. SkinsRestorer API —— 带完整签名，含披风、外套、帽子
 *   2. Paper PlayerProfile —— 从在线玩家获取，一般也带签名
 *
 * 返回格式统一为 String[]{value, signature}，两者都非空才算有效。
 */
public final class SkinProvider {

    private final BaiReplayPlugin plugin;
    private final boolean skinsRestorerAvailable;

    public SkinProvider(BaiReplayPlugin plugin) {
        this.plugin = plugin;
        this.skinsRestorerAvailable =
                Bukkit.getPluginManager().getPlugin("SkinsRestorer") != null;

        if (skinsRestorerAvailable) {
            plugin.getLogger().info("SkinsRestorer 已检测到，优先使用其 API 获取皮肤");
        } else {
            plugin.getLogger().info("未检测到 SkinsRestorer，将使用 Paper PlayerProfile 获取皮肤");
        }
    }

    /**
     * 获取玩家的皮肤数据。
     *
     * @param uuid       玩家 UUID
     * @param playerName 玩家名（SkinsRestorer 离线查询需要）
     * @return [textures value, textures signature]，两者非空才返回；找不到返回 null
     */
    public String[] getSkin(UUID uuid, String playerName) {
        if (skinsRestorerAvailable) {
            String[] fromSR = tryGetFromSkinsRestorer(uuid, playerName);
            if (isValid(fromSR)) return fromSR;
        }
        String[] fromPaper = tryGetFromPaper(uuid);
        return isValid(fromPaper) ? fromPaper : null;
    }

    private boolean isValid(String[] skin) {
        return skin != null
                && skin.length >= 2
                && skin[0] != null && !skin[0].isEmpty()
                && skin[1] != null && !skin[1].isEmpty();
    }

    /**
     * 通过 SkinsRestorer 获取。
     * 用反射调用，避免 SkinsRestorer 版本变动导致运行时报错。
     */
    private String[] tryGetFromSkinsRestorer(UUID uuid, String playerName) {
        try {
            Class<?> providerClass = Class.forName("net.skinsrestorer.api.SkinsRestorerProvider");
            Object api = providerClass.getMethod("get").invoke(null);
            if (api == null) return null;

            Object playerStorage = api.getClass().getMethod("getPlayerStorage").invoke(api);
            if (playerStorage == null) return null;

            Optional<?> skinOpt;
            try {
                skinOpt = (Optional<?>) playerStorage.getClass()
                        .getMethod("getSkinForPlayer", UUID.class, String.class)
                        .invoke(playerStorage, uuid, playerName);
            } catch (NoSuchMethodException e) {
                // 兼容旧版 API：getSkinForPlayer(UUID)
                skinOpt = (Optional<?>) playerStorage.getClass()
                        .getMethod("getSkinForPlayer", UUID.class)
                        .invoke(playerStorage, uuid);
            }

            if (skinOpt == null || skinOpt.isEmpty()) return null;

            Object prop = skinOpt.get();
            String value = (String) prop.getClass().getMethod("getValue").invoke(prop);
            String signature = (String) prop.getClass().getMethod("getSignature").invoke(prop);
            return new String[]{value, signature};

        } catch (ClassNotFoundException e) {
            // SkinsRestorer 未安装或类路径缺失，静默回退
            return null;
        } catch (Throwable e) {
            plugin.getLogger().fine("[皮肤] SkinsRestorer 获取失败 "
                    + playerName + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * 从在线玩家的 Paper PlayerProfile 获取。
     * 只对在线玩家有效。
     */
    private String[] tryGetFromPaper(UUID uuid) {
        try {
            Player online = Bukkit.getPlayer(uuid);
            if (online == null) return null;

            var profile = online.getPlayerProfile();
            if (profile == null) return null;

            for (var prop : profile.getProperties()) {
                if ("textures".equals(prop.getName())) {
                    String value = prop.getValue();
                    String signature = prop.getSignature();
                    if (value != null && signature != null) {
                        return new String[]{value, signature};
                    }
                }
            }
        } catch (Throwable e) {
            plugin.getLogger().fine("[皮肤] Paper 获取失败: " + e.getMessage());
        }
        return null;
    }

    public boolean isSkinsRestorerAvailable() {
        return skinsRestorerAvailable;
    }
}