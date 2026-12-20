package com.xuebaixd.bairplay.ui;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.playback.ReplaySession;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.List;

public final class ControlMenu {

    public static final String TITLE = "§8回放菜单";

    private ControlMenu() {}

    public static void open(BaiReplayPlugin plugin, Player viewer) {
        ReplaySession session = plugin.playbackManager().getSession(viewer);
        if (session == null) {
            viewer.sendMessage("§7你不在回放中");
            return;
        }

        ReplayGuiHolder holder = new ReplayGuiHolder(
                ReplayGuiHolder.Type.CONTROL_MENU, "");
        Inventory inv = Bukkit.createInventory(holder, 9, TITLE);
        holder.setInventory(inv);

        // Slot 0: 设置
        inv.setItem(0, GuiItems.make(BukkitCompat.OAK_SIGN, "§f设置",
                java.util.Arrays.asList("§7调整回放播放选项",
                        "§7包括聊天消息、时间轴、夜视等")));

        // Slot 2: 书签
        inv.setItem(2, GuiItems.make(BukkitCompat.WRITABLE_BOOK, "§f书签",
                java.util.Arrays.asList("§7按游戏事件跳转",
                        "§7如玩家死亡、床被破坏等")));

        // Slot 4: 分享
        inv.setItem(4, GuiItems.make(Material.PAPER, "§f分享",
                java.util.Arrays.asList("§7复制回放房间号到聊天框",
                        "§7发给好友即可一起观看")));

        // Slot 6: 提交高光
        inv.setItem(6, GuiItems.make(Material.MAP, "§f提交高光",
                java.util.Arrays.asList("§7提交精彩片段给管理团队",
                        "§7有机会被官方展示")));

        // Slot 8: 离开回放
        inv.setItem(8, GuiItems.make(BukkitCompat.OAK_DOOR, "§c离开回放",
                java.util.Arrays.asList("§7返回你来的地方")));

        for (int i = 1; i < 9; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, GuiItems.filler());
        }

        viewer.openInventory(inv);
    }
}
