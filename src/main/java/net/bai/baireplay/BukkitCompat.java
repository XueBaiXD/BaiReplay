package net.bai.baireplay;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

/** 只链接最低版本存在的 Bukkit 类型。热路径的可选方法在首次访问时解析。 */
public final class BukkitCompat {
    private BukkitCompat() {}

    public static final ServerVersion VERSION = ServerVersion.parse(Bukkit.getBukkitVersion());
    public static final Material CLOCK = material("CLOCK", "WATCH");
    public static final Material PLAYER_HEAD = material("PLAYER_HEAD", "SKULL_ITEM");
    public static final Material SKELETON_SKULL = material("SKELETON_SKULL", "SKULL_ITEM");
    public static final Material GRAY_STAINED_GLASS_PANE = material("GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
    public static final Material GRAY_DYE = material("GRAY_DYE", "INK_SACK");
    public static final Material LIME_DYE = material("LIME_DYE", "INK_SACK");
    public static final Material RED_BED = material("RED_BED", "BED");
    public static final Material ELYTRA = material("ELYTRA", "FEATHER");
    public static final Material AMETHYST_SHARD = material("AMETHYST_SHARD", "DIAMOND");
    public static final Material OAK_SIGN = material("OAK_SIGN", "SIGN");
    public static final Material OAK_DOOR = material("OAK_DOOR", "WOOD_DOOR");
    public static final Material WRITABLE_BOOK = material("WRITABLE_BOOK", "BOOK_AND_QUILL");

    private static Material material(String name, String legacy) {
        Material result = Material.getMaterial(name);
        if (result == null) result = Material.getMaterial(legacy);
        return result == null ? Material.PAPER : result;
    }

    public static ItemStack item(Material type) {
        if (!VERSION.atLeast(1, 13, 0)) {
            if (type == PLAYER_HEAD) return new ItemStack(type, 1, (short) 3);
            if (type == GRAY_STAINED_GLASS_PANE) return new ItemStack(type, 1, (short) 7);
        }
        return new ItemStack(type);
    }

    static Method method(Class<?> type, String name, Class<?>... args) {
        try {
            return type == null ? null : type.getMethod(name, args);
        } catch (NoSuchMethodException | LinkageError e) {
            return null;
        }
    }

    private static Object call(Method method, Object target, Object... params) {
        if (method == null) return null;
        try {
            return method.invoke(target, params);
        } catch (ReflectiveOperationException | IllegalArgumentException ignored) {
            return null;
        }
    }

    private static final Method MAIN = method(PlayerInventory.class, "getItemInMainHand");
    private static final Method OFF = method(PlayerInventory.class, "getItemInOffHand");
    private static final Method ABSORPTION = method(Player.class, "getAbsorptionAmount");
    private static final Method HIDE = method(Player.class, "hidePlayer", Plugin.class, Player.class);
    private static final Method SHOW = method(Player.class, "showPlayer", Plugin.class, Player.class);
    private static final Method GET_LOCAL = method(ItemMeta.class, "getLocalizedName");
    private static final Method SET_LOCAL = method(ItemMeta.class, "setLocalizedName", String.class);

    public static ItemStack hand(PlayerInventory inv, boolean off) {
        if (!off && MAIN == null) return inv.getItemInHand();
        return (ItemStack) call(off ? OFF : MAIN, inv);
    }

    public static float absorption(Player player) {
        Number current = (Number) call(ABSORPTION, player);
        return current == null ? 0 : current.floatValue();
    }

    public static boolean flag(Player player, String property, boolean fallback) {
        Boolean value = (Boolean) call(method(Player.class, "is" + property), player);
        return value == null ? fallback : value;
    }

    public static void setFlag(Player player, String property, boolean value) {
        call(method(Player.class, "set" + property, boolean.class), player, value);
    }

    public static void visibility(Plugin plugin, Player from, Player other, boolean show) {
        Method api = show ? SHOW : HIDE;
        if (api != null) call(api, from, plugin, other);
        else if (show) from.showPlayer(other);
        else from.hidePlayer(other);
    }

    public static String localized(ItemMeta meta) { return (String) call(GET_LOCAL, meta); }
    public static void localized(ItemMeta meta, String value) { call(SET_LOCAL, meta, value); }

    /** 旧版接受字符串，新版只接受 GameRule<T>，1.21.11 又改了部分常量名。 */
    public static void gameRule(World world, String oldKey, String key, Object value) {
        Method legacy = method(World.class, "setGameRuleValue", String.class, String.class);
        String oldValue = "doFireTick".equals(oldKey) ? "false" : value.toString();
        if (legacy != null && Boolean.TRUE.equals(call(legacy, world, oldKey, oldValue))) return;
        try {
            Class<?> rule = Class.forName("org.bukkit.GameRule");
            Object type = rule.getField(key).get(null);
            call(method(World.class, "setGameRule", rule, Object.class), world, type, value);
        } catch (ReflectiveOperationException ignored) {
            // 此版本没有这条规则。
        }
    }

    private static final Method READ_BLOCK = method(Block.class, "getBlockData");
    private static final Class<?> DATA = READ_BLOCK == null ? null : READ_BLOCK.getReturnType();
    private static final Method AS_STRING = method(DATA, "getAsString");
    private static final Method PARSE = DATA == null ? null : method(Bukkit.class, "createBlockData", String.class);
    private static final Method SEND_BLOCK = DATA == null ? null : method(Player.class, "sendBlockChange", Location.class, DATA);
    private static final Method OLD_DATA = method(Block.class, "getData");
    private static final Method OLD_SEND = method(Player.class, "sendBlockChange", Location.class, Material.class, byte.class);

    public static String blockState(Block block) {
        if (READ_BLOCK != null) {
            Object data = call(READ_BLOCK, block);
            if (data != null) return (String) call(AS_STRING, data);
        }
        Object value = call(OLD_DATA, block);
        return "legacy:" + block.getType().name() + ":" + (value == null ? 0 : value);
    }

    public static void sendBlock(Player viewer, int x, int y, int z, String state) {
        Location position = new Location(viewer.getWorld(), x, y, z);
        if (!state.startsWith("legacy:") && SEND_BLOCK != null) {
            Object data = call(PARSE, null, state);
            if (data != null) call(SEND_BLOCK, viewer, position, data);
            return;
        }
        String[] parts = state.split(":", 3);
        if (parts.length < 2) return;
        Material type = Material.matchMaterial(parts[1].split("\\[", 2)[0]);
        if (type == null) return;
        try {
            byte value = parts.length == 3 ? Byte.parseByte(parts[2]) : 0;
            call(OLD_SEND, viewer, position, type, value);
        } catch (NumberFormatException ignored) {}
    }

    public static void texture(SkullMeta skull, String value, String signature) {
        try {
            Class<?> profile = Class.forName("com.destroystokyo.paper.profile.PlayerProfile");
            Class<?> prop = Class.forName("com.destroystokyo.paper.profile.ProfileProperty");
            Object instance = Bukkit.class.getMethod("createProfile", UUID.class, String.class)
                    .invoke(null, UUID.randomUUID(), null);
            Object skin = prop.getConstructor(String.class, String.class, String.class)
                    .newInstance("textures", value.trim(), signature);
            profile.getMethod("setProperty", prop).invoke(instance, skin);
            SkullMeta.class.getMethod("setPlayerProfile", profile).invoke(skull, instance);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // 不提供 Paper 贴图接口时，保留可点击的普通头颅。
        }
    }

    public static String[] skin(Player player) throws ReflectiveOperationException {
        Object profile = call(method(Player.class, "getPlayerProfile"), player);
        if (profile == null) profile = call(method(player.getClass(), "getProfile"), player);
        if (profile == null) return null;
        Object properties = profile.getClass().getMethod("getProperties").invoke(profile);
        if (!(properties instanceof Iterable)) {
            properties = call(method(properties.getClass(), "values"), properties);
        }
        if (!(properties instanceof Iterable)) return null;
        for (Object p : (Iterable<?>) properties) {
            if (!"textures".equals(attribute(p, "Name"))) continue;
            return new String[]{attribute(p, "Value"), attribute(p, "Signature")};
        }
        return null;
    }

    private static String attribute(Object property, String name) {
        Method getter = method(property.getClass(), "get" + name);
        if (getter == null) getter = method(property.getClass(), name.toLowerCase(java.util.Locale.ROOT));
        return (String) call(getter, property);
    }

    public static void clickable(Player viewer, String message, String value, boolean copy) {
        try {
            ClickEvent.Action action = ClickEvent.Action.RUN_COMMAND;
            if (copy) {
                try { action = ClickEvent.Action.valueOf("COPY_TO_CLIPBOARD"); }
                catch (IllegalArgumentException old) { action = ClickEvent.Action.SUGGEST_COMMAND; }
            }
            BaseComponent[] parts = TextComponent.fromLegacyText(message);
            for (BaseComponent part : parts) part.setClickEvent(new ClickEvent(action, value));
            viewer.spigot().sendMessage(parts);
        } catch (LinkageError e) {
            viewer.sendMessage(message);
        }
    }

    public static void registerOptionalEvents(BaiReplayPlugin plugin) {
        try {
            Class<? extends Event> swap = Class.forName("org.bukkit.event.player.PlayerSwapHandItemsEvent")
                    .asSubclass(Event.class);
            Bukkit.getPluginManager().registerEvent(swap, new Listener() {}, EventPriority.NORMAL,
                    (listener, event) -> {
                        if (swap.isInstance(event) && plugin.playbackManager() != null
                                && plugin.playbackManager().isInReplay(((PlayerEvent) event).getPlayer())) {
                            ((Cancellable) event).setCancelled(true);
                        }
                    }, plugin);
        } catch (ClassNotFoundException ignored) {
            // 1.8 没有副手。
        }
    }

    private interface ActionBarSender { void send(Player player, String text) throws ReflectiveOperationException; }
    private static volatile ActionBarSender sender;

    public static void actionBar(Player viewer, String text) {
        try {
            if (sender == null) sender = resolveSender(viewer);
            sender.send(viewer, text);
        } catch (ReflectiveOperationException | LinkageError | IllegalArgumentException e) {
            sender = (player, ignored) -> {};
            Bukkit.getLogger().warning("[BaiReplay] ActionBar 不可用，保留经验条进度显示: " + e.getMessage());
        }
    }

    private static ActionBarSender resolveSender(Player viewer) throws ReflectiveOperationException {
        Method direct = method(Player.class, "sendActionBar", String.class);
        if (direct != null) return (player, text) -> direct.invoke(player, text);
        try {
            Class<?> channel = Class.forName("net.md_5.bungee.api.ChatMessageType");
            Object actionBar = channel.getField("ACTION_BAR").get(null);
            Method send = Player.Spigot.class.getMethod("sendMessage", channel, BaseComponent[].class);
            return (player, text) -> send.invoke(player.spigot(), actionBar, TextComponent.fromLegacyText(text));
        } catch (ClassNotFoundException | NoSuchMethodException legacy) {
            // 旧版 Spigot 尚无 ActionBar 接口，只有该分支解析版本化 NMS 类名。
            String craft = Bukkit.getServer().getClass().getPackage().getName();
            String nms = "net.minecraft.server." + craft.substring(craft.lastIndexOf('.') + 1) + ".";
            Constructor<?> component = Class.forName(nms + "ChatComponentText").getConstructor(String.class);
            Constructor<?> packet = Class.forName(nms + "PacketPlayOutChat")
                    .getConstructor(Class.forName(nms + "IChatBaseComponent"), byte.class);
            Method handle = viewer.getClass().getMethod("getHandle");
            Field connection = handle.getReturnType().getField("playerConnection");
            Method send = connection.getType().getMethod("sendPacket", Class.forName(nms + "Packet"));
            return (player, text) -> send.invoke(connection.get(handle.invoke(player)),
                    packet.newInstance(component.newInstance(text), (byte) 2));
        }
    }
}
