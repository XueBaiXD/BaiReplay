package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/**
 * 一条聊天消息，回放时按 tick 重新投递给观看者。
 *
 * @param tick    发生的 tick
 * @param player  发送者（原始 UUID，可为 null 表示系统消息）
 * @param message 纯文本内容
 */
public final class ChatMessage {
    private final int tick;
    private final UUID player;
    private final String message;

    public ChatMessage(int tick, UUID player, String message) {
        this.tick = tick;
        this.player = player;
        this.message = message;
    }

    public int tick() { return tick; }
    public UUID player() { return player; }
    public String message() { return message; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof ChatMessage)) return false;
        ChatMessage other = (ChatMessage) obj;
        return tick == other.tick
                && java.util.Objects.equals(player, other.player)
                && java.util.Objects.equals(message, other.message);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(tick, player, message);
    }
}
