package com.xuebaixd.bairplay.storage;

import java.util.UUID;

/**
 * 一条玩家提交的高光。
 *
 * @param status 0 = 待审核，1 = 通过，2 = 驳回
 */
public record Highlight(
        long id,
        String roomId,
        UUID playerUuid,
        String playerName,
        int tick,
        String note,
        int status,
        long createdAt
) {
    public static final int STATUS_PENDING = 0;
    public static final int STATUS_APPROVED = 1;
    public static final int STATUS_REJECTED = 2;

    public String statusText() {
        return switch (status) {
            case STATUS_APPROVED -> "§a已通过";
            case STATUS_REJECTED -> "§c已驳回";
            default -> "§e待审核";
        };
    }
}
