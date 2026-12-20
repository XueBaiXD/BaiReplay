package com.xuebaixd.bairplay.ui;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.storage.Highlight;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 高光集锦 GUI。
 *
 * 数据来源是玩家在回放里提交、并且被管理员 /replay hlreview approve 通过的高光。
 * 点击某个高光会直接进入该回放并跳到对应时间点。
 */
public final class HighlightMenu {

    public static final String TITLE_PREFIX = "§8高光集锦 §7第 ";
    private static final int PAGE_SIZE = 45;
    private static final int MAX_LOAD = 200;

    private HighlightMenu() {}

    public static void open(BaiReplayPlugin plugin, Player viewer, int page) {
        if (viewer == null || !viewer.isOnline()) return;

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<Highlight> all;
            try {
                all = plugin.repository().listHighlights(Highlight.STATUS_APPROVED, MAX_LOAD);
            } catch (Exception e) {
                plugin.getLogger().warning("加载高光列表失败: " + e.getMessage());
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (viewer.isOnline()) viewer.sendMessage("§7加载高光列表失败");
                });
                return;
            }

            int totalPages = Math.max(1, (all.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            int p = Math.max(1, Math.min(page, totalPages));
            int from = (p - 1) * PAGE_SIZE;
            int to = Math.min(from + PAGE_SIZE, all.size());
            List<Highlight> slice = new ArrayList<>(all.subList(from, to));

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!viewer.isOnline() || !net.bai.baireplay.ReplayAccess.requireView(viewer)) return;
                try {
                    buildAndOpen(viewer, p, totalPages, slice);
                } catch (Exception e) {
                    plugin.getLogger().warning("打开高光列表失败: " + e.getMessage());
                }
            });
        });
    }

    private static void buildAndOpen(Player viewer, int page, int totalPages,
                                     List<Highlight> slice) {
        ReplayGuiHolder holder = new ReplayGuiHolder(
                ReplayGuiHolder.Type.HIGHLIGHT_MENU, String.valueOf(page));
        Inventory inv = Bukkit.createInventory(holder, 54,
                TITLE_PREFIX + page + "§7/§f" + totalPages);
        holder.setInventory(inv);

        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm");

        int slot = 0;
        for (Highlight h : slice) {
            if (slot >= PAGE_SIZE) break;

            List<String> lore = new ArrayList<>();
            lore.add("§7房间号: §f" + h.roomId());
            lore.add("§7玩家: §f" + h.playerName());
            lore.add("§7时间点: §f" + formatTick(h.tick()));
            if (h.note() != null && !h.note().isEmpty()) {
                lore.add("§7备注: §f" + h.note());
            }
            lore.add("§7提交于: §f" + fmt.format(new Date(h.createdAt())));
            lore.add("");
            lore.add("§e点击观看该高光");

            // 显示名格式固定为 "<房间号> | <mm:ss>"
            String name = "§f" + h.roomId() + " §8| §7" + formatTick(h.tick());
            org.bukkit.inventory.ItemStack item =
                    GuiItems.make(BukkitCompat.AMETHYST_SHARD, name, lore);

            // 精确 tick 藏在 localizedName 里（服务端专用，不会发给客户端）
            org.bukkit.inventory.meta.ItemMeta itemMeta = item.getItemMeta();
            if (itemMeta != null) {
                BukkitCompat.localized(itemMeta, "bairplay:tick:" + h.tick());
                item.setItemMeta(itemMeta);
            }

            inv.setItem(slot++, item);
        }

        if (slice.isEmpty()) {
            inv.setItem(22, GuiItems.make(Material.BARRIER, "§7暂无高光",
                    java.util.Arrays.asList("§7还没有通过审核的高光", "§7可以在回放菜单里提交")));
        }

        for (int i = PAGE_SIZE; i < 54; i++) inv.setItem(i, GuiItems.filler());

        if (page > 1) {
            inv.setItem(45, GuiItems.make(Material.ARROW, "§f上一页", java.util.Collections.emptyList()));
        }
        if (page < totalPages) {
            inv.setItem(53, GuiItems.make(Material.ARROW, "§f下一页", java.util.Collections.emptyList()));
        }

        inv.setItem(48, GuiItems.make(Material.BARRIER, "§c关闭", java.util.Collections.emptyList()));
        inv.setItem(49, GuiItems.make(Material.BOOK, "§f回放列表",
                java.util.Arrays.asList("§7返回 §f/replay §7列表")));

        viewer.openInventory(inv);
    }

    public static String formatTick(int tick) {
        int sec = Math.max(0, tick) / 20;
        return String.format("%02d:%02d", sec / 60, sec % 60);
    }

    /** 解析显示名里的 mm:ss，返回 tick。 */
    public static int parseTick(String timeText) {
        try {
            String[] parts = timeText.split(":");
            int minutes = Integer.parseInt(parts[0].trim());
            int seconds = Integer.parseInt(parts[1].trim());
            return (minutes * 60 + seconds) * 20;
        } catch (Exception e) {
            return 0;
        }
    }
}
