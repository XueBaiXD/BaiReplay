package com.xuebaixd.bairplay.recording.listener;

import com.xuebaixd.bairplay.recording.RecordingManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntitySpawnEvent;

/**
 * 非玩家实体录制：怪物、弹射物、点燃的 TNT。
 *
 * 这里只监听"生成"。消失不依赖 EntityRemoveEvent（1.20.4 才加入），
 * 而是由 RecordingManager 的采样器发现实体失效后补一条 despawn，
 * 这样在 1.20.x 全系都能跑。
 */
public final class EntityRecordingListener implements Listener {

    private final RecordingManager manager;

    public EntityRecordingListener(RecordingManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(EntitySpawnEvent e) {
        manager.handleEntitySpawn(e.getEntity());
    }
}
