package com.xuebaixd.bairplay.api;

import com.xuebaixd.bairplay.recording.GameEventType;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * BaiReplay 对外 API。
 * 搜打撤插件通过 BaiReplayPlugin.getInstance().getApi() 获取。
 */
public interface BaiReplayAPI {

    /**
     * 开始录制一局游戏。
     *
     * @param gameId  全局唯一 ID（建议 UUID 去连字符）
     * @param mapId   地图 ID，必须已在 replay.yml 中登记
     * @param players 参局玩家 UUID 集合
     * @return 分配到的 6 位房间号
     */
    String startRecording(String gameId, String mapId, Collection<UUID> players);

    /**
     * 停止录制并异步入库。
     *
     * @param gameId 录制开始时传入的 gameId
     * @return 是否成功停止
     */
    boolean stopRecording(String gameId);

    /**
     * 记录一次游戏事件（死亡、击杀、撤离等），用于回放书签。
     */
    void recordEvent(String gameId, UUID player, GameEventType type, String data);

    /** 玩家当前所在的房间号（用于计分板变量） */
    Optional<String> getRoomId(Player player);

    /** 玩家当前所在的 gameId */
    Optional<String> getGameId(Player player);

    /** 玩家状态：playing / replay / none */
    String getStatus(Player player);

    /**
     * 列出所有活跃录制会话。
     * 返回 Map: gameId -> roomId
     */
    Map<String, String> listActiveRecordings();

    /**
     * 获取指定 gameId 的活跃玩家名列表。找不到返回空列表。
     */
    List<String> getActivePlayers(String gameId);

    /** 手动触发一次过期清理（调试用） */
    void runCleanupNow();
}
