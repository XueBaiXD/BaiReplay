package com.xuebaixd.bairplay.recording.listener;

import com.xuebaixd.bairplay.recording.GameEventType;
import com.xuebaixd.bairplay.recording.PlayerActionType;
import com.xuebaixd.bairplay.recording.RecordingManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAnimationEvent;

/**
 * 玩家动作与聊天录制。
 *
 * 挥手、受击、死亡是瞬时动作，单独走动作流；
 * 聊天单独走聊天流，避免把书签事件表刷爆。
 */
public final class PlayerActionListener implements Listener {

    private final RecordingManager manager;

    public PlayerActionListener(RecordingManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnimation(PlayerAnimationEvent e) {
        manager.pushAction(e.getPlayer(), PlayerActionType.SWING);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player player)) return;
        manager.pushAction(player, PlayerActionType.HURT);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player player = e.getEntity();
        manager.pushAction(player, PlayerActionType.DEATH);
        manager.broadcastEvent(player.getUniqueId(), GameEventType.PLAYER_DEATH, player.getName());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        String text = PlainTextComponentSerializer.plainText().serialize(e.message());
        manager.pushChat(e.getPlayer(), text);
    }
}
