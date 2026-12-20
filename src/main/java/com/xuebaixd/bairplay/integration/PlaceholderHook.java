package com.xuebaixd.bairplay.integration;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * BaiReplay 的 PlaceholderAPI 扩展。
 * 提供变量：
 *   %bairplay_roomid%   当前房间号，不在游戏中返回 ------
 *   %bairplay_gameid%   完整 gameId
 *   %bairplay_status%   playing / replay / none
 *   %bairplay_players%  当前房间玩家数
 */
public final class PlaceholderHook extends PlaceholderExpansion {

    private final BaiReplayPlugin plugin;

    public PlaceholderHook(BaiReplayPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "bairplay";
    }

    @Override
    public @NotNull String getAuthor() {
        return "XueBaiXD";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    /** 让 PAPI reload 时保留此扩展 */
    @Override
    public boolean persist() {
        return true;
    }

    /** 允许无玩家上下文解析（控制台/其他插件占位） */
    @Override
    public boolean canRegister() {
        return true;
    }

    /**
     * 新版 API：OfflinePlayer 上下文。
     */
    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null) return "";

        // 只有在线玩家才有房间信息
        Player online = player.getPlayer();
        if (online == null) {
            switch (params.toLowerCase()) {
                case "roomid": return "------";
                case "status": return "none";
                case "players": return "0";
                case "gameid": return "";
                default: return null;
            }
        }

        return resolve(online, params);
    }

    /**
     * 老版 API：在线 Player 上下文。转发给 onRequest 统一处理。
     */
    @Override
    public String onPlaceholderRequest(Player player, @NotNull String params) {
        if (player == null) return "";
        return resolve(player, params);
    }

    private String resolve(Player player, String params) {
        switch (params.toLowerCase()) {
            case "roomid": {
                if (plugin.recordingManager() == null) return "------";
                String roomId = plugin.recordingManager().getRoomId(player);
                return (roomId == null || roomId.isEmpty()) ? "------" : roomId;
            }
            case "gameid": {
                if (plugin.recordingManager() == null) return "";
                String gameId = plugin.recordingManager().getGameId(player);
                return gameId == null ? "" : gameId;
            }
            case "status": {
                if (plugin.playbackManager() != null
                        && plugin.playbackManager().isInReplay(player)) {
                    return "replay";
                }
                if (plugin.recordingManager() != null
                        && plugin.recordingManager().getGameId(player) != null) {
                    return "playing";
                }
                return "none";
            }
            case "players": {
                if (plugin.recordingManager() == null) return "0";
                String gid = plugin.recordingManager().getGameId(player);
                if (gid == null) return "0";
                com.xuebaixd.bairplay.recording.ReplayRecorder recorder = plugin.recordingManager().getRecorder(gid);
                return recorder == null ? "0" : String.valueOf(recorder.playerUuids().size());
            }
            default: return null;
        }
    }
}
