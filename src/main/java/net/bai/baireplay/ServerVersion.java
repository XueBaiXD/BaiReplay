package net.bai.baireplay;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 比较服务端协议分界，兼容 1.x.y 与 26.x.y 版本字符串。 */
public final class ServerVersion {
    private static final Pattern PREFIX = Pattern.compile("^(\\d+)\\.(\\d+)(?:\\.(\\d+))?");
    private final int major, minor, patch;

    private ServerVersion(int major, int minor, int patch) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
    }

    public static ServerVersion parse(String value) {
        Matcher match = PREFIX.matcher(value == null ? "" : value.trim());
        if (match.find()) {
            try {
                return new ServerVersion(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
                        match.group(3) == null ? 0 : Integer.parseInt(match.group(3)));
            } catch (NumberFormatException ignored) {}
        }
        return new ServerVersion(0, 0, 0);
    }

    public boolean atLeast(int major, int minor, int patch) {
        if (this.major != major) return this.major > major;
        if (this.minor != minor) return this.minor > minor;
        return this.patch >= patch;
    }

    public boolean splitPlayerInfo() { return atLeast(1, 19, 3); }
    public boolean genericPlayerSpawn() { return atLeast(1, 20, 2); }
    public boolean genericMobSpawn() { return atLeast(1, 19, 0); }
    public boolean equipmentList() { return atLeast(1, 16, 0); }
    public boolean offHand() { return atLeast(1, 9, 0); }
    public boolean singleDestroy() { return atLeast(1, 17, 0) && !atLeast(1, 17, 1); }
    public boolean poseMetadata() { return atLeast(1, 14, 0); }
    public boolean hurtAnimation() { return atLeast(1, 19, 4); }

    /** 旧 Bukkit 装备枚举名转成 PacketEvents 使用的物品标识。 */
    public static String itemName(String material) {
        String id = material.toLowerCase(java.util.Locale.ROOT);
        if (id.startsWith("minecraft:")) id = id.substring(10);
        if (id.startsWith("legacy_")) id = id.substring(7);
        switch (id) {
            case "bow": return "bow";
            case "gold_ingot": case "gold_nugget": case "gold_block":
            case "gold_ore": case "gold_record": return id;
            case "wood": return "oak_planks";
            case "log": return "oak_log";
            case "skull_item": return "player_head";
            case "watch": return "clock";
            case "firework": return "firework_rocket";
            case "snow_ball": return "snowball";
            case "exp_bottle": return "experience_bottle";
            case "sulphur": return "gunpowder";
            case "book_and_quill": return "writable_book";
            case "grilled_pork": return "cooked_porkchop";
            case "pork": return "porkchop";
            case "water_lily": return "lily_pad";
            default:
                if (id.endsWith("_spade")) id = id.substring(0, id.length() - 6) + "_shovel";
                if (id.startsWith("wood_")) return "wooden_" + id.substring(5);
                if (id.startsWith("gold_")) return "golden_" + id.substring(5);
                return id;
        }
    }

    public int skinLayerIndex() {
        if (atLeast(1, 21, 9)) return 16;
        if (atLeast(1, 17, 0)) return 17;
        if (atLeast(1, 15, 0)) return 16;
        if (atLeast(1, 14, 0)) return 15;
        if (atLeast(1, 10, 0)) return 13;
        return offHand() ? 12 : 10;
    }
}
