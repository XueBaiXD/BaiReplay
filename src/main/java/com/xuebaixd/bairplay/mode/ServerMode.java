package com.xuebaixd.bairplay.mode;

public enum ServerMode {

    /** 游戏服：只录制，禁止查看回放 */
    RECORDER,

    /** 大厅服：只能查看回放列表，点击后跨服到回放服 */
    LOBBY,

    /** 回放服：播放回放 */
    REPLAY,

    /** 单服测试：录制 + 回放 */
    BOTH;

    public boolean isRecorder() { return this == RECORDER || this == BOTH; }

    public boolean isReplay() { return this == REPLAY || this == BOTH; }

    public boolean isLobby() { return this == LOBBY; }

    /** 是否允许打开回放 GUI / 查看回放 */
    public boolean canViewReplay() {
        return this == LOBBY || this == REPLAY || this == BOTH;
    }

    /** 查看回放是否需要跨服 */
    public boolean needsProxyTransfer() {
        return this == LOBBY;
    }

    public boolean canOpenBrowser(boolean localPlaybackAvailable) {
        return isLobby() || (isReplay() && localPlaybackAvailable);
    }

    public static ServerMode parse(String raw) {
        if (raw == null) return BOTH;
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return BOTH;
        }
    }
}
