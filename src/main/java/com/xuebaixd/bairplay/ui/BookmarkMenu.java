package com.xuebaixd.bairplay.ui;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.playback.ReplaySession;
import com.xuebaixd.bairplay.recording.GameEvent;
import com.xuebaixd.bairplay.recording.GameEventType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class BookmarkMenu {

    private static final int PAGE_SIZE = 45;

    private BookmarkMenu() {}

    public static void open(BaiReplayPlugin plugin, Player viewer, int page) {
        ReplaySession session = plugin.playbackManager().getSession(viewer);
        if (session == null) {
            viewer.sendMessage("§7你不在回放中");
            return;
        }

        List<GameEvent> allEvents = session.data().events();

        if (allEvents.isEmpty()) {
            openEmpty(plugin, viewer);
            return;
        }

        int totalPages = Math.max(1, (allEvents.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int currentPage = Math.max(1, Math.min(page, totalPages));

        int fromIndex = (currentPage - 1) * PAGE_SIZE;
        int toIndex = Math.min(fromIndex + PAGE_SIZE, allEvents.size());
        List<GameEvent> pageEvents = allEvents.subList(fromIndex, toIndex);

        String title = "§8书签 §7第 §f" + currentPage + " §7/ §f" + totalPages + " §7页";
        ReplayGuiHolder holder = new ReplayGuiHolder(
                ReplayGuiHolder.Type.BOOKMARK_MENU,
                String.valueOf(currentPage)
        );
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        int slot = 0;
        for (GameEvent event : pageEvents) {
            if (slot >= PAGE_SIZE) break;
            inv.setItem(slot++, buildEventItem(session, event));
        }

        for (int i = PAGE_SIZE; i < 54; i++) {
            inv.setItem(i, GuiItems.filler());
        }

        if (currentPage > 1) {
            inv.setItem(48, GuiItems.make(Material.ARROW, "§f上一页",
                    java.util.Arrays.asList("§7第 §f" + (currentPage - 1) + " §7页")));
        }

        inv.setItem(49, GuiItems.make(Material.BARRIER, "§c返回",
                java.util.Arrays.asList("§7回到回放菜单")));

        if (currentPage < totalPages) {
            inv.setItem(50, GuiItems.make(Material.ARROW, "§f下一页",
                    java.util.Arrays.asList("§7第 §f" + (currentPage + 1) + " §7页")));
        }

        viewer.openInventory(inv);
    }

    private static void openEmpty(BaiReplayPlugin plugin, Player viewer) {
        ReplayGuiHolder holder = new ReplayGuiHolder(
                ReplayGuiHolder.Type.BOOKMARK_MENU, "1");
        Inventory inv = Bukkit.createInventory(holder, 54, "§8书签");
        holder.setInventory(inv);

        for (int i = 0; i < 54; i++) inv.setItem(i, GuiItems.filler());

        inv.setItem(22, GuiItems.make(Material.BARRIER, "§7暂无书签",
                java.util.Arrays.asList("§7该回放没有记录任何事件")));
        inv.setItem(49, GuiItems.make(Material.BARRIER, "§c返回",
                java.util.Arrays.asList("§7回到回放菜单")));

        viewer.openInventory(inv);
    }

    private static ItemStack buildEventItem(ReplaySession session, GameEvent event) {
        Material mat;
        switch (event.type()) {
            case PLAYER_DEATH: mat = BukkitCompat.SKELETON_SKULL; break;
            case PLAYER_KILL: mat = Material.IRON_SWORD; break;
            case BED_DESTROYED: mat = BukkitCompat.RED_BED; break;
            case ITEM_PICKUP: mat = Material.CHEST; break;
            case EXPLOSION: mat = Material.TNT; break;
            case CUSTOM: mat = Material.PAPER; break;
            default: throw new IllegalStateException("未知的回放事件类型");
        }

        String time = formatTick(event.tick());
        UUID playerUuid = event.player();
        String who = playerUuid == null
                ? "系统"
                : session.data().players().getOrDefault(
                        playerUuid, playerUuid.toString().substring(0, 8));
        String desc = event.data() == null || event.data().isEmpty()
                ? "" : "§7" + event.data();

        List<String> lore = new ArrayList<>();
        lore.add("§7时间: §f" + time);
        lore.add("§7玩家: §f" + who);
        if (!desc.isEmpty()) lore.add(desc);
        lore.add("");
        lore.add("§e点击跳转到此处");

        String title = "§f" + typeName(event.type());

        // 有皮肤的玩家事件用真实头颅，认人更直观
        String[] skin = playerUuid == null ? null : session.data().skins().get(playerUuid);
        if (skin != null) {
            return GuiItems.headFromSkin(skin, title, lore);
        }
        ItemStack item = GuiItems.make(mat, title, lore);
        if (event.type() == GameEventType.PLAYER_DEATH && !BukkitCompat.VERSION.atLeast(1, 13, 0)) {
            item.setDurability((short) 0);
        }
        return item;
    }

    private static String typeName(GameEventType type) {
        switch (type) {
            case PLAYER_DEATH: return "玩家死亡";
            case PLAYER_KILL: return "玩家击杀";
            case BED_DESTROYED: return "床被破坏";
            case ITEM_PICKUP: return "拾取物品";
            case EXPLOSION: return "爆炸";
            case CUSTOM: return "自定义事件";
            default: throw new IllegalStateException("未知的回放事件类型");
        }
    }

    private static String formatTick(int tick) {
        int totalSec = tick / 20;
        return String.format("%02d:%02d", totalSec / 60, totalSec % 60);
    }
}
