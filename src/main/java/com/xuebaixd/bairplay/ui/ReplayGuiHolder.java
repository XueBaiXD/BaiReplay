package com.xuebaixd.bairplay.ui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * 所有 BaiReplay GUI 的 Holder，用于在 Listener 中识别我方 GUI。
 *
 * type 标识菜单类型，payload 用于携带额外数据：
 *   - BOOKMARK_MENU   -> 当前页码（字符串形式的 int）
 *   - REPLAY_BROWSER  -> "mapId|page"，mapId 为空表示全部地图
 *   - 其他            -> 空字符串
 */
public final class ReplayGuiHolder implements InventoryHolder {

    public enum Type {
        CONTROL_MENU,
        SETTINGS_MENU,
        BOOKMARK_MENU,
        REPLAY_BROWSER,
        PLAYER_SELECT,
        HIGHLIGHT_MENU
    }

    private final Type type;
    private final String payload;
    private Inventory inventory;

    public ReplayGuiHolder(Type type, String payload) {
        this.type = type;
        this.payload = payload == null ? "" : payload;
    }

    public Type type() { return type; }
    public String payload() { return payload; }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }
}