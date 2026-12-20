package com.xuebaixd.bairplay.ui;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.playback.ReplaySession;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.List;

public final class SettingsMenu {

    public static final String TITLE = "§8回放设置";

    private SettingsMenu() {}

    public static void open(BaiReplayPlugin plugin, Player viewer) {
        ReplaySession session = plugin.playbackManager().getSession(viewer);
        if (session == null) return;

        ReplayGuiHolder holder = new ReplayGuiHolder(ReplayGuiHolder.Type.SETTINGS_MENU, "");
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE);
        holder.setInventory(inv);

        // Slot 10: 聊天消息
        inv.setItem(10, GuiItems.toggle("聊天回放", session.isShowChatMessages()));

        // Slot 11: 底部进度条
        inv.setItem(11, GuiItems.toggle("底部进度条", session.isProgressVisible()));

        // Slot 12: 显示其他玩家
        inv.setItem(12, GuiItems.toggle("显示其他玩家", session.isShowOtherPlayers()));

        // Slot 13: 夜视
        inv.setItem(13, GuiItems.toggle("夜视", session.isNightVision()));

        // Slot 14: 聊天时间轴
        inv.setItem(14, GuiItems.toggle("聊天时间轴", session.isChatTimeline()));

        // Slot 15: 播放速度
        inv.setItem(15, GuiItems.make(Material.FEATHER, "§f播放速度",
                java.util.Arrays.asList("§7调整回放播放速度",
                        "§7当前: §f" + session.getSpeed() + "x",
                        "§e左键 +0.25x  §e右键 -0.25x")));

        // Slot 16: 快进间隔
        int interval = plugin.config().replay().fastForwardInterval();
        inv.setItem(16, GuiItems.make(Material.ARROW, "§f快进间隔",
                java.util.Arrays.asList("§7前进/后退按钮的跳转秒数",
                        "§7当前: §f" + interval + " 秒",
                        "§e修改 replay.yml 后 /replay reload 生效")));

        // Slot 17: 旁观飞行速度
        inv.setItem(17, GuiItems.make(BukkitCompat.ELYTRA, "§f旁观飞行速度",
                java.util.Arrays.asList("§7调整回放里的飞行速度",
                        "§7当前: §f" + session.getFlySpeedMultiplier() + "x",
                        "§e左键 +0.25x  §e右键 -0.25x")));

        // Slot 22: 返回
        inv.setItem(22, GuiItems.make(Material.BARRIER, "§c返回",
                java.util.Arrays.asList("§7回到回放菜单")));

        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) inv.setItem(i, GuiItems.filler());
        }

        viewer.openInventory(inv);
    }
}
