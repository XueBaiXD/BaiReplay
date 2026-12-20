package com.xuebaixd.bairplay.recording.listener;

import net.bai.baireplay.BukkitCompat;
import com.xuebaixd.bairplay.recording.BlockChange;
import com.xuebaixd.bairplay.recording.RecordingManager;
import com.xuebaixd.bairplay.recording.ReplayRecorder;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;

import java.util.List;

/**
 * 方块变化监听。
 *
 * 关键：按录制会话精确推送，而不是广播给所有录制器。
 *   - 玩家触发的方块变化（放置/破坏）-> 只推给包含该玩家的录制
 *   - 环境触发的方块变化（爆炸/火焰/流体/活塞/作物/实体改方块）-> 推给使用该世界的录制
 */
public final class BlockChangeListener implements Listener {

    private final RecordingManager manager;

    public BlockChangeListener(RecordingManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        recordByPlayer(e.getPlayer(), e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        String gameId = manager.getGameId(e.getPlayer());
        ReplayRecorder recorder = gameId == null ? null : manager.getRecorder(gameId);
        Block block = e.getBlock();
        if (recorder != null) recorder.pushBlockChange(recorder.currentTick(),
                new BlockChange(block.getX(), block.getY(), block.getZ(), "minecraft:air"));
    }

    /** 早期 1.8 没有 BlockExplodeEvent，不能把它写入监听器方法签名。 */
    public void registerBlockExplosions(Plugin plugin) {
        try {
            Class<? extends Event> type = Class.forName("org.bukkit.event.block.BlockExplodeEvent").asSubclass(Event.class);
            java.lang.reflect.Method blocks = type.getMethod("blockList");
            plugin.getServer().getPluginManager().registerEvent(type, this, EventPriority.MONITOR, (listener, event) -> {
                if (!type.isInstance(event)) return;
                try {
                    for (Object block : (List<?>) blocks.invoke(event)) recordDestroyed((Block) block);
                } catch (ReflectiveOperationException error) {
                    throw new org.bukkit.event.EventException(error);
                }
            }, plugin, true);
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {}
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        for (Block block : e.blockList()) recordDestroyed(block);
    }

    // ===== 环境类方块变化 =====

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        recordDestroyed(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) {
        recordBlock(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFromTo(BlockFromToEvent e) {
        // 流体流动：记录目标方块的新状态
        recordBlock(e.getToBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) {
        recordBlock(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        recordBlock(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent e) {
        recordBlock(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        recordBlocks(e.getBlocks());
        recordBlock(e.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        recordBlocks(e.getBlocks());
        recordBlock(e.getBlock());
    }

    /**
     * 玩家触发的方块变化：只推送给该玩家所在的那个录制。
     */
    private void recordByPlayer(Player player, Block block) {
        String gameId = manager.getGameId(player);
        if (gameId == null) return;

        ReplayRecorder recorder = manager.getRecorder(gameId);
        if (recorder == null) return;

        recorder.pushBlockChange(recorder.currentTick(), toChange(block));
    }

    /**
     * 环境触发的方块变化：推送给所有正在使用该世界的录制。
     */
    private void recordDestroyed(Block block) {
        manager.broadcastBlockChangeToWorld(block.getWorld().getName(),
                new BlockChange(block.getX(), block.getY(), block.getZ(), "minecraft:air"));
    }

    private void recordBlock(Block block) {
        if (block == null) return;
        manager.broadcastBlockChangeToWorld(
                block.getWorld().getName(), toChange(block));
    }

    private void recordBlocks(List<Block> blocks) {
        for (Block block : blocks) {
            if (block != null) recordBlock(block);
        }
    }

    private BlockChange toChange(Block block) {
        return new BlockChange(
                block.getX(), block.getY(), block.getZ(),
                BukkitCompat.blockState(block)
        );
    }
}
