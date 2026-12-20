package com.xuebaixd.bairplay.command;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /replay 的 Tab 补全。
 *
 * 注意：补全回调在主线程执行，这里绝对不能查数据库。
 * 所以 delete 的候选房间号不做在线查询（交给玩家自己输入），
 * 只补全子命令、地图 ID 和活跃 gameId。
 */
public final class ReplayTabCompleter implements TabCompleter {

    private final BaiReplayPlugin plugin;

    public ReplayTabCompleter(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender,
                                      @NotNull Command command,
                                      @NotNull String alias,
                                      @NotNull String[] args) {
        if (!sender.hasPermission("bairplay.use")) {
            return java.util.Collections.emptyList();
        }

        if (args.length == 1) {
            List<String> subs = new ArrayList<>();
            subs.add("help");
            subs.add("stop");
            subs.add("info");
            if (sender.hasPermission("bairplay.highlight")) subs.add("highlight");
            if (sender.hasPermission("bairplay.admin")) {
                subs.add("list");
                subs.add("start");
                subs.add("stoprec");
                subs.add("cleanup");
                subs.add("reload");
                subs.add("highlights");
                subs.add("hlreview");
            }
            if (sender.hasPermission("bairplay.admin.delete")) {
                subs.add("delete");
            }
            return filter(subs, args[0]);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (args.length == 2) {
            if ("stoprec".equals(sub) && sender.hasPermission("bairplay.admin")) {
                return filter(activeGameIds(), args[1]);
            }
            if ("highlights".equals(sub) && sender.hasPermission("bairplay.admin")) {
                return filter(java.util.Arrays.asList("pending", "all", "approved", "rejected"), args[1]);
            }
            return java.util.Collections.emptyList();
        }

        if (args.length == 3 && "hlreview".equals(sub)
                && sender.hasPermission("bairplay.admin")) {
            return filter(java.util.Arrays.asList("approve", "reject"), args[2]);
        }

        if (args.length == 3 && "start".equals(sub)
                && sender.hasPermission("bairplay.admin")) {
            return filter(new ArrayList<>(plugin.config().replay().maps().keySet()), args[2]);
        }

        return java.util.Collections.emptyList();
    }

    private List<String> activeGameIds() {
        try {
            if (plugin.getApi() == null) return java.util.Collections.emptyList();
            return new ArrayList<>(plugin.getApi().listActiveRecordings().keySet());
        } catch (Throwable t) {
            return java.util.Collections.emptyList();
        }
    }

    private static List<String> filter(List<String> candidates, String prefix) {
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String candidate : candidates) {
            if (candidate != null && candidate.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(candidate);
            }
        }
        result.sort(String::compareToIgnoreCase);
        return result;
    }
}
