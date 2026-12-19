package com.xuebaixd.bairplay.recording;

import java.util.UUID;

/**
 * 一条聊天消息，回放时按 tick 重新投递给观看者。
 *
 * @param tick    发生的 tick
 * @param player  发送者（原始 UUID，可为 null 表示系统消息）
 * @param message 纯文本内容
 */
public record ChatMessage(
        int tick,
        UUID player,
        String message
) {}
