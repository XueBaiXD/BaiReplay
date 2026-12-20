package com.xuebaixd.bairplay.ui;

import net.bai.baireplay.BukkitCompat;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

public final class GuiItems {

    private GuiItems() {}

    public static ItemStack make(Material mat, String name, List<String> lore) {
        ItemStack item = BukkitCompat.item(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null && !lore.isEmpty()) meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack filler() {
        return make(BukkitCompat.GRAY_STAINED_GLASS_PANE, "§r", null);
    }

    public static ItemStack toggle(String name, boolean on) {
        ItemStack item = make(on ? BukkitCompat.LIME_DYE : BukkitCompat.GRAY_DYE,
                "§f" + name,
                java.util.Arrays.asList("§7当前: " + (on ? "§a开启" : "§c关闭"), "§e点击切换"));
        if (!BukkitCompat.VERSION.atLeast(1, 13, 0)) item.setDurability((short) (on ? 10 : 8));
        return item;
    }

    /**
     * 带自定义贴图的头颅。value 为 base64 的 textures 属性值，留空则显示普通头颅。
     */
    public static ItemStack headFromTexture(String texturesValue, String name, List<String> lore) {
        return headFromSkin(new String[]{texturesValue}, name, lore);
    }

    /**
     * 用录制里保存的皮肤数据生成头颅：[0] = value，[1] = signature（可为 null）。
     */
    public static ItemStack headFromSkin(String[] skin, String name, List<String> lore) {
        if (skin == null || skin.length < 1 || skin[0] == null || skin[0].trim().isEmpty()) {
            return make(BukkitCompat.PLAYER_HEAD, name, lore);
        }

        ItemStack item = make(BukkitCompat.PLAYER_HEAD, name, lore);
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof SkullMeta)) return item;
        BukkitCompat.texture((SkullMeta) meta, skin[0], skin.length > 1 ? skin[1] : null);

        if (name != null) meta.setDisplayName(name);
        if (lore != null && !lore.isEmpty()) meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
