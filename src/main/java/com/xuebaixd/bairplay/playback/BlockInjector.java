package com.xuebaixd.bairplay.playback;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.xuebaixd.bairplay.playback.data.ReplayData;
import org.bukkit.entity.Player;

/**
 * 方块变化注入。通过数据包发送，不改世界。
 *
 * 世界本身是只读的基准地图，所以"后退时恢复原始方块"可以直接读真实世界，
 * 不需要在回放数据里额外记录旧方块状态。
 */
public final class BlockInjector {

    private BlockInjector() {}

    public static void send(Player viewer, ReplayData.TimedBlockChange change) {
        sendRaw(viewer, change.change().x(), change.change().y(), change.change().z(),
                change.change().blockData());
    }

    /**
     * 直接发送某个坐标的方块状态（用于后退/跳转时把方块恢复成地图原始状态）。
     */
    public static void sendRaw(Player viewer, int x, int y, int z, String blockData) {
        if (viewer == null || !viewer.isOnline()) return;
        if (blockData == null || blockData.isEmpty()) return;
        try {
            WrappedBlockState state = WrappedBlockState.getByString(blockData);
            WrapperPlayServerBlockChange packet = new WrapperPlayServerBlockChange(
                    new Vector3i(x, y, z),
                    state.getGlobalId()
            );
            PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, packet);
        } catch (Exception ignored) {
            // 方块状态解析失败时跳过，不能让单个坏包打断整场回放
        }
    }
}
