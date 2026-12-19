package com.xuebaixd.bairplay.ui;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;
import java.util.UUID;

public final class GuiItems {

    private GuiItems() {}

    public static ItemStack make(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null && !lore.isEmpty()) meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack filler() {
        return make(Material.GRAY_STAINED_GLASS_PANE, "§r", null);
    }

    public static ItemStack toggle(String name, boolean on) {
        return make(on ? Material.LIME_DYE : Material.GRAY_DYE,
                "§f" + name,
                List.of("§7当前: " + (on ? "§a开启" : "§c关闭"), "§e点击切换"));
    }

    /**
     * 带自定义贴图的头颅。value 为 base64 的 textures 属性值，留空则显示普通头颅。
     */
    public static ItemStack headFromTexture(String texturesValue, String name, List<String> lore) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta rawMeta = item.getItemMeta();
        if (!(rawMeta instanceof SkullMeta meta)) {
            return make(Material.PLAYER_HEAD, name, lore);
        }

        if (texturesValue != null && !texturesValue.isBlank()) {
            try {
                PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), null);
                profile.setProperty(new ProfileProperty("textures", texturesValue.trim()));
                meta.setPlayerProfile(profile);
            } catch (Exception ignored) {
                // 贴图非法时退回普通头颅，不影响按钮功能
            }
        }

        if (name != null) meta.setDisplayName(name);
        if (lore != null && !lore.isEmpty()) meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /**
     * 用录制里保存的皮肤数据生成头颅：[0] = value，[1] = signature（可为 null）。
     */
    public static ItemStack headFromSkin(String[] skin, String name, List<String> lore) {
        if (skin == null || skin.length < 1 || skin[0] == null || skin[0].isBlank()) {
            return make(Material.PLAYER_HEAD, name, lore);
        }

        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta rawMeta = item.getItemMeta();
        if (!(rawMeta instanceof SkullMeta meta)) {
            return make(Material.PLAYER_HEAD, name, lore);
        }

        try {
            PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), null);
            String signature = skin.length > 1 ? skin[1] : null;
            profile.setProperty(new ProfileProperty("textures", skin[0], signature));
            meta.setPlayerProfile(profile);
        } catch (Exception ignored) {
        }

        if (name != null) meta.setDisplayName(name);
        if (lore != null && !lore.isEmpty()) meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }
}