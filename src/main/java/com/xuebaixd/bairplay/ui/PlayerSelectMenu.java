package com.xuebaixd.bairplay.ui;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.playback.ReplaySession;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PlayerSelectMenu {

    public static final String TITLE = "§8传送到玩家";

    private PlayerSelectMenu() {}

    public static void open(BaiReplayPlugin plugin, Player viewer) {
        ReplaySession session = plugin.playbackManager().getSession(viewer);
        if (session == null) {
            viewer.sendMessage("§c你不在回放中");
            return;
        }

        ReplayGuiHolder holder = new ReplayGuiHolder(
                ReplayGuiHolder.Type.PLAYER_SELECT, "");
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE);
        holder.setInventory(inv);

        Map<UUID, String> players = session.mappedPlayers();

        // 存活的排前面，死亡的排后面（跟 Hypixel 的"传送到存活玩家"一致）
        List<Map.Entry<UUID, String>> alive = new ArrayList<>();
        List<Map.Entry<UUID, String>> dead = new ArrayList<>();
        for (Map.Entry<UUID, String> e : players.entrySet()) {
            if (session.isAliveAt(e.getKey(), session.getCursorTick())) {
                alive.add(e);
            } else {
                dead.add(e);
            }
        }
        List<Map.Entry<UUID, String>> ordered = new ArrayList<>(alive);
        ordered.addAll(dead);

        inv.setItem(0, GuiItems.make(Material.COMPASS, "§f回到起点",
                java.util.Arrays.asList("§7传送到回放起始位置")));

        int slot = 1;
        for (Map.Entry<UUID, String> e : ordered) {
            if (slot >= 45) break;
            String name = e.getValue();
            boolean aliveNow = alive.contains(e);

            List<String> lore = new ArrayList<>();
            lore.add("§7左键: 传送到该玩家附近");
            lore.add("§7右键: 进入该玩家第一人称");
            if (!aliveNow) {
                lore.add("§c该时间点已死亡（仍可查看视角）");
            }

            // 用录制时保存的真实皮肤生成头颅，跟 Hypixel 一样能认出是谁
            inv.setItem(slot++, GuiItems.headFromSkin(
                    session.skinOf(e.getKey()), "§f" + name, lore));
        }

        inv.setItem(49, GuiItems.make(Material.BARRIER, "§c关闭", java.util.Collections.emptyList()));

        for (int i = 45; i < 54; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, GuiItems.filler());
        }

        viewer.openInventory(inv);
    }
}
