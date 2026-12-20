package com.xuebaixd.bairplay.ui;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.mode.ServerMode;
import com.xuebaixd.bairplay.playback.ReplaySession;
import com.xuebaixd.bairplay.recording.GameEvent;
import net.bai.baireplay.ReplayAccess;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

public final class UiListener implements Listener {

    private final BaiReplayPlugin plugin;

    public UiListener(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean inReplay(Player player) {
        return plugin.playbackManager() != null
                && plugin.playbackManager().isInReplay(player);
    }

    // 1.8 没有 setInvulnerable，所有版本都要保护真实玩家和地图里的实体。
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player && inReplay((Player) event.getEntity())) {
            event.setCancelled(true);
        }
        if (event instanceof EntityDamageByEntityEvent) {
            org.bukkit.entity.Entity damager = ((EntityDamageByEntityEvent) event).getDamager();
            if (damager instanceof Player && inReplay((Player) damager)) event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (inReplay(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler
    public void onPickup(PlayerPickupItemEvent event) {
        if (inReplay(event.getPlayer())) event.setCancelled(true);
    }

    // =====================================================
    // 快捷栏交互
    // =====================================================

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player player = e.getPlayer();

        if (!inReplay(player)) return;

        if (e.getAction() == Action.LEFT_CLICK_BLOCK
                || e.getAction() == Action.PHYSICAL) {
            e.setCancelled(true);
            return;
        }

        if (e.getAction() != Action.RIGHT_CLICK_AIR
                && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        e.setCancelled(true);

        ItemStack item = e.getItem();
        if (item == null) return;

        ReplaySession session = plugin.playbackManager().getSession(player);
        if (session == null) return;

        int interval = Math.max(1, plugin.config().replay().fastForwardInterval());
        int slot = player.getInventory().getHeldItemSlot();

        switch (slot) {
            case 0: {
                if (item.getType() == Material.COMPASS) PlayerSelectMenu.open(plugin, player);
                break;
            }
            case 1: {
                if (item.getType() == BukkitCompat.CLOCK) {
                    double s = Math.max(0.25, session.getSpeed() - 0.25);
                    session.setSpeed(s);
                    player.sendMessage("§7播放速度: §f" + s + "x");
                }
                break;
            }
            case 3: {
                if (item.getType() == BukkitCompat.PLAYER_HEAD) {
                    session.skipSeconds(-interval);
                    player.sendMessage("§7后退 §f" + interval + " §7秒");
                }
                break;
            }
            case 4: {
                if (item.getType() == Material.BOOK) {
                    boolean next = !session.isPaused();
                    session.setPaused(next);
                    player.sendMessage(next ? "§7已暂停" : "§7已继续");
                }
                break;
            }
            case 5: {
                if (item.getType() == BukkitCompat.PLAYER_HEAD) {
                    session.skipSeconds(interval);
                    player.sendMessage("§7前进 §f" + interval + " §7秒");
                }
                break;
            }
            case 7: {
                if (item.getType() == BukkitCompat.CLOCK) {
                    double s = Math.min(4.0, session.getSpeed() + 0.25);
                    session.setSpeed(s);
                    player.sendMessage("§7播放速度: §f" + s + "x");
                }
                break;
            }
            case 8: {
                if (item.getType() == Material.NETHER_STAR) ControlMenu.open(plugin, player);
                break;
            }
            default: {
                break;
            }
        }
    }

    /** 回放中禁止丢弃控制物品，避免玩家把下界之星丢出去后没法打开菜单 */
    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (!inReplay(e.getPlayer())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage("§7回放中不能丢弃控制物品");
    }

    // =====================================================
    // 菜单点击 / 拖拽
    // =====================================================

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player && inReplay((Player) e.getWhoClicked())) e.setCancelled(true);
        InventoryHolder holder = e.getInventory().getHolder();
        if (!(holder instanceof ReplayGuiHolder)) return;
        ReplayGuiHolder guiHolder = (ReplayGuiHolder) holder;

        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player viewer = (Player) e.getWhoClicked();

        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getInventory().getSize()) return;

        ItemStack clicked = e.getCurrentItem();

        if ((guiHolder.type() == ReplayGuiHolder.Type.REPLAY_BROWSER
                || guiHolder.type() == ReplayGuiHolder.Type.HIGHLIGHT_MENU)
                && !ReplayAccess.requireView(viewer)) {
            viewer.closeInventory();
            return;
        }

        switch (guiHolder.type()) {
            case CONTROL_MENU: handleControl(viewer, slot); break;
            case SETTINGS_MENU: handleSettings(viewer, slot, e.isLeftClick()); break;
            case BOOKMARK_MENU: handleBookmark(viewer, guiHolder, slot); break;
            case REPLAY_BROWSER: handleBrowser(viewer, guiHolder, slot, clicked); break;
            case PLAYER_SELECT: handlePlayerSelect(viewer, slot, e.isRightClick()); break;
            case HIGHLIGHT_MENU: handleHighlightMenu(viewer, guiHolder, slot, clicked); break;
        }
    }

    /**
     * 拖拽也必须拦截。只挡 InventoryClickEvent 的话，
     * 玩家可以把菜单里的物品拖进自己背包。
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof ReplayGuiHolder
                || (e.getWhoClicked() instanceof Player && inReplay((Player) e.getWhoClicked()))) {
            e.setCancelled(true);
        }
    }

    private void handleControl(Player viewer, int slot) {
        ReplaySession session = plugin.playbackManager().getSession(viewer);
        if (session == null) { viewer.closeInventory(); return; }

        switch (slot) {
            case 0: SettingsMenu.open(plugin, viewer); break;
            case 2: BookmarkMenu.open(plugin, viewer, 1); break;
            case 4: {
                String roomId = session.data().roomId();
                viewer.closeInventory();

                // 跟 Hypixel 一样：点击直接复制房间号
                BukkitCompat.clickable(viewer, "§7回放房间号: §f" + roomId + " §8(点击复制)", roomId, true);
                viewer.sendMessage("§7把房间号发给好友，他们可以输入 §f/replay " + roomId);
                break;
            }
            case 6: {
                viewer.closeInventory();
                plugin.highlightService().submit(viewer, session, "");
                break;
            }
            case 8: {
                viewer.closeInventory();
                plugin.playbackManager().stopSession(viewer);
                break;
            }
            default: {
                break;
            }
        }
    }

    private void handleSettings(Player viewer, int slot, boolean leftClick) {
        ReplaySession session = plugin.playbackManager().getSession(viewer);
        if (session == null) { viewer.closeInventory(); return; }

        switch (slot) {
            case 10: {
                session.setShowChatMessages(!session.isShowChatMessages());
                SettingsMenu.open(plugin, viewer);
                break;
            }
            case 11: {
                session.setProgressVisible(!session.isProgressVisible());
                SettingsMenu.open(plugin, viewer);
                break;
            }
            case 12: {
                session.setShowOtherPlayers(!session.isShowOtherPlayers());
                SettingsMenu.open(plugin, viewer);
                break;
            }
            case 13: {
                session.setNightVision(!session.isNightVision());
                SettingsMenu.open(plugin, viewer);
                break;
            }
            case 14: {
                session.setChatTimeline(!session.isChatTimeline());
                SettingsMenu.open(plugin, viewer);
                break;
            }
            case 15: {
                double delta = leftClick ? 0.25 : -0.25;
                session.setSpeed(session.getSpeed() + delta);
                SettingsMenu.open(plugin, viewer);
                break;
            }
            case 16: {
                int cur = plugin.config().replay().fastForwardInterval();
                viewer.sendMessage("§7快进间隔为 §f" + cur + " 秒（改 replay.yml 后 reload 生效）");
                SettingsMenu.open(plugin, viewer);
                break;
            }
            case 17: {
                double delta = leftClick ? 0.25 : -0.25;
                session.setFlySpeedMultiplier(session.getFlySpeedMultiplier() + delta);
                SettingsMenu.open(plugin, viewer);
                break;
            }
            case 22: ControlMenu.open(plugin, viewer); break;
            default: SettingsMenu.open(plugin, viewer); break;
        }
    }

    private void handleBookmark(Player viewer, ReplayGuiHolder holder, int slot) {
        ReplaySession session = plugin.playbackManager().getSession(viewer);
        if (session == null) { viewer.closeInventory(); return; }

        int currentPage = 1;
        try {
            currentPage = Integer.parseInt(holder.payload());
        } catch (NumberFormatException ignored) {}

        if (slot == 49) { ControlMenu.open(plugin, viewer); return; }
        if (slot == 48) {
            if (currentPage > 1) BookmarkMenu.open(plugin, viewer, currentPage - 1);
            return;
        }
        if (slot == 50) {
            BookmarkMenu.open(plugin, viewer, currentPage + 1);
            return;
        }

        if (slot < 0 || slot >= 45) return;

        java.util.List<GameEvent> events = session.data().events();
        int fromIndex = (currentPage - 1) * 45;
        int eventIndex = fromIndex + slot;

        if (eventIndex >= events.size()) return;

        GameEvent event = events.get(eventIndex);
        session.seek(event.tick());

        int seconds = event.tick() / 20;
        viewer.sendMessage("§7已跳转到: §f" + eventName(event)
                + " §8(§f" + String.format("%02d:%02d", seconds / 60, seconds % 60) + "§8)");
        viewer.closeInventory();
    }

    private String eventName(GameEvent event) {
        switch (event.type()) {
            case PLAYER_DEATH: return "玩家死亡";
            case PLAYER_KILL: return "玩家击杀";
            case BED_DESTROYED: return "床被破坏";
            case ITEM_PICKUP: return "拾取物品";
            case EXPLOSION: return "爆炸";
            case CUSTOM: return "自定义事件";
            default: throw new IllegalStateException("未知的回放事件类型");
        }
    }

    private void handlePlayerSelect(Player viewer, int slot, boolean rightClick) {
        ReplaySession session = plugin.playbackManager().getSession(viewer);
        if (session == null) { viewer.closeInventory(); return; }

        if (slot == 49) { viewer.closeInventory(); return; }

        if (slot == 0) {
            session.teleportToStart();
            viewer.closeInventory();
            return;
        }

        if (slot >= 1 && slot < 45) {
            Map<UUID, String> players = session.mappedPlayers();
            int idx = slot - 1;
            int i = 0;
            for (Map.Entry<UUID, String> e : players.entrySet()) {
                if (i == idx) {
                    if (rightClick) {
                        session.enterFirstPerson(e.getKey());
                    } else {
                        session.teleportToPlayer(e.getKey());
                    }
                    viewer.closeInventory();
                    return;
                }
                i++;
            }
        }
    }

    private void handleBrowser(Player viewer, ReplayGuiHolder holder, int slot, ItemStack clicked) {
        String payload = holder.payload() == null ? "|1" : holder.payload();
        String[] parts = payload.split("\\|", -1);
        String filterMap = (parts.length > 0 && !parts[0].isEmpty()) ? parts[0] : null;
        int page = 1;
        if (parts.length > 1) {
            try { page = Integer.parseInt(parts[1]); } catch (NumberFormatException ignored) {}
        }

        if (slot == 48) { viewer.closeInventory(); return; }

        // 高光集锦入口
        if (slot == 47) {
            HighlightMenu.open(plugin, viewer, 1);
            return;
        }

        if (slot == 49) {
            java.util.List<String> mapIds = new ArrayList<>(plugin.config().replay().maps().keySet());
            int idx = filterMap == null ? -1 : mapIds.indexOf(filterMap);
            String nextFilter = (idx + 1 < mapIds.size()) ? mapIds.get(idx + 1) : null;
            ReplayBrowser.open(plugin, viewer, nextFilter, 1);
            return;
        }

        if (slot == 45) {
            if (page > 1) ReplayBrowser.open(plugin, viewer, filterMap, page - 1);
            return;
        }

        if (slot == 53) {
            ReplayBrowser.open(plugin, viewer, filterMap, page + 1);
            return;
        }

        if (slot >= 0 && slot < 45) {
            if (clicked == null || !clicked.hasItemMeta()) return;
            ItemMeta meta = clicked.getItemMeta();
            if (meta == null || !meta.hasDisplayName()) return;

            String roomId = ChatColor.stripColor(meta.getDisplayName());
            if (roomId == null || roomId.isEmpty()) return;
            roomId = roomId.toLowerCase().trim();

            viewer.closeInventory();

            ServerMode mode = plugin.mode();
            if (mode.needsProxyTransfer()) {
                String replayServer = plugin.config().replay().serverName();
                if (replayServer == null || replayServer.isEmpty()) {
                    viewer.sendMessage("§7回放服名未配置");
                    return;
                }
                if (plugin.proxyRouter() == null || !plugin.proxyRouter().isAvailable()) {
                    viewer.sendMessage("§7跨服通道不可用，请联系管理员检查 BungeeCord 配置");
                    return;
                }
                viewer.sendMessage("§7正在传送你到回放服...");
                plugin.proxyRouter().requestPlayback(viewer, replayServer, roomId, 0);
            } else {
                if (!plugin.isPlaybackAvailable()) {
                    viewer.sendMessage("§7回放模块未启用 §8- §7请检查 PacketEvents 是否安装并重启");
                    return;
                }
                plugin.playbackManager().startPlayback(viewer, roomId);
            }
        }
    }

    private void handleHighlightMenu(Player viewer, ReplayGuiHolder holder,
                                     int slot, ItemStack clicked) {
        int page = 1;
        try { page = Integer.parseInt(holder.payload()); } catch (NumberFormatException ignored) {}

        if (slot == 48) { viewer.closeInventory(); return; }
        if (slot == 49) { ReplayBrowser.open(plugin, viewer, null, 1); return; }
        if (slot == 45) {
            if (page > 1) HighlightMenu.open(plugin, viewer, page - 1);
            return;
        }
        if (slot == 53) {
            HighlightMenu.open(plugin, viewer, page + 1);
            return;
        }

        if (slot < 0 || slot >= 45) return;
        if (clicked == null || !clicked.hasItemMeta()) return;

        ItemMeta meta = clicked.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) return;

        // 显示名固定为 "<房间号> | <mm:ss>"
        String raw = ChatColor.stripColor(meta.getDisplayName());
        if (raw == null || raw.isEmpty()) return;

        String[] parts = raw.split("\\|");
        if (parts.length < 2) return;

        String roomId = parts[0].trim().toLowerCase();
        if (roomId.isEmpty()) return;

        int tick = parseHighlightTick(meta, parts[1]);

        viewer.closeInventory();

        ServerMode mode = plugin.mode();
        if (mode.needsProxyTransfer()) {
            String replayServer = plugin.config().replay().serverName();
            if (replayServer == null || replayServer.isEmpty()) {
                viewer.sendMessage("§7回放服名未配置");
                return;
            }
            if (plugin.proxyRouter() == null || !plugin.proxyRouter().isAvailable()) {
                viewer.sendMessage("§7跨服通道不可用，请联系管理员检查 BungeeCord 配置");
                return;
            }
            viewer.sendMessage("§7正在传送你到回放服...");
            plugin.proxyRouter().requestPlayback(viewer, replayServer, roomId, tick);
        } else {
            if (!plugin.isPlaybackAvailable()) {
                viewer.sendMessage("§7回放模块未启用 §8- §7请检查 PacketEvents 是否安装并重启");
                return;
            }
            plugin.playbackManager().startPlayback(viewer, roomId, null, tick);
        }
    }

    /** 优先读 localizedName 里的精确 tick，读不到再退回显示名里的 mm:ss。 */
    private static int parseHighlightTick(ItemMeta meta, String timeText) {
        try {
            String localized = BukkitCompat.localized(meta);
            if (localized != null && localized.startsWith("bairplay:tick:")) {
                return Integer.parseInt(localized.substring("bairplay:tick:".length()));
            }
        } catch (Exception ignored) {}
        return HighlightMenu.parseTick(timeText);
    }
}
