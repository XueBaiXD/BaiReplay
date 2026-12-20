package net.bai.baireplay;

import org.bukkit.command.CommandSender;

/** 命令、菜单及跨服接收端使用同一组权限。退出回放始终允许。 */
public final class ReplayAccess {
    private ReplayAccess() {}

    public static boolean requireView(CommandSender sender) {
        if (sender.hasPermission("bairplay.use")) return true;
        sender.sendMessage("§3[§bBaiReplay§3] §c你没有观看回放的权限");
        return false;
    }

    public static boolean requireHighlight(CommandSender sender) {
        if (sender.hasPermission("bairplay.highlight")) return true;
        sender.sendMessage("§3[§bBaiReplay§3] §c你没有提交高光的权限");
        return false;
    }
}
