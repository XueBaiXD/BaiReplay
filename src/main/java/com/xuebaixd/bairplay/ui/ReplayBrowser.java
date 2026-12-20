package com.xuebaixd.bairplay.ui;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.storage.ReplaySummary;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public final class ReplayBrowser {

    public static final String TITLE_PREFIX = "§8回放列表 §7第 ";
    private static final int PAGE_SIZE = 45;

    private ReplayBrowser() {}

    public static void open(BaiReplayPlugin plugin, Player viewer, String filterMapId, int page) {
        if (viewer == null || !viewer.isOnline()) return;

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<ReplaySummary> all;
            try {
                all = plugin.repository().listRecent(filterMapId, 200);
            } catch (Exception e) {
                plugin.getLogger().warning("加载回放列表失败: " + e.getMessage());
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (viewer.isOnline()) viewer.sendMessage("§7加载回放列表失败");
                });
                return;
            }

            int totalPages = Math.max(1, (all.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            int p = Math.max(1, Math.min(page, totalPages));
            int from = (p - 1) * PAGE_SIZE;
            int to = Math.min(from + PAGE_SIZE, all.size());
            List<ReplaySummary> slice = new ArrayList<>(all.subList(from, to));

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!viewer.isOnline() || !net.bai.baireplay.ReplayAccess.requireView(viewer)) return;
                try {
                    buildAndOpen(plugin, viewer, filterMapId, p, totalPages, slice);
                } catch (Exception e) {
                    plugin.getLogger().warning("打开回放列表失败: " + e.getMessage());
                }
            });
        });
    }

    private static void buildAndOpen(BaiReplayPlugin plugin, Player viewer, String filterMapId,
                                     int page, int totalPages, List<ReplaySummary> slice) {
        String title = TITLE_PREFIX + page + "§7/§f" + totalPages;
        ReplayGuiHolder holder = new ReplayGuiHolder(
                ReplayGuiHolder.Type.REPLAY_BROWSER,
                (filterMapId == null ? "" : filterMapId) + "|" + page
        );
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm");

        int slot = 0;
        for (ReplaySummary s : slice) {
            Material icon;
            switch (s.mapId()) {
                case "dust2": icon = Material.SAND; break;
                case "military": icon = Material.IRON_BLOCK; break;
                case "harbor": icon = Material.PRISMARINE; break;
                default: icon = Material.MAP; break;
            }

            List<String> lore = new ArrayList<>();
            lore.add("§7房间号: §f" + s.roomId());
            lore.add("§7地图: §f" + mapName(plugin, s.mapId()));
            lore.add("§7时长: §f" + formatDuration(s.durationMs()));
            lore.add("§7玩家数: §f" + s.playerCount());
            lore.add("§7时间: §f" + fmt.format(new Date(s.startTime())));
            lore.add("");
            lore.add("§e点击观看");

            inv.setItem(slot++, GuiItems.make(icon, "§f" + s.roomId(), lore));
        }

        for (int i = 45; i < 54; i++) inv.setItem(i, GuiItems.filler());

        if (page > 1) {
            inv.setItem(45, GuiItems.make(Material.ARROW, "§f上一页", java.util.Collections.emptyList()));
        }
        if (page < totalPages) {
            inv.setItem(53, GuiItems.make(Material.ARROW, "§f下一页", java.util.Collections.emptyList()));
        }
        inv.setItem(49, GuiItems.make(Material.BOOK, "§f筛选",
                java.util.Arrays.asList("§7当前: §f" + mapName(plugin, filterMapId),
                        "§e点击切换到下一张地图")));
        inv.setItem(47, GuiItems.make(Material.NETHER_STAR, "§6高光集锦",
                java.util.Arrays.asList("§7玩家提交并通过审核的高光",
                        "§e点击打开")));
        inv.setItem(48, GuiItems.make(Material.BARRIER, "§c关闭", java.util.Collections.emptyList()));

        viewer.openInventory(inv);
    }

    private static String formatDuration(int ms) {
        int sec = ms / 1000;
        return String.format("%02d:%02d", sec / 60, sec % 60);
    }

    /** 地图 ID -> 界面显示名（未注册时回退到 ID）。 */
    private static String mapName(BaiReplayPlugin plugin, String mapId) {
        if (mapId == null) return "全部地图";

        com.xuebaixd.bairplay.config.MapEntry entry =
                plugin.config().replay().find(mapId);
        return entry != null ? entry.name() : mapId;
    }
}
