package net.bai.baireplay;

import com.xuebaixd.bairplay.BaiReplayPlugin;

/** Spigot / Paper 入口。继承原插件类型，令已编译的 API 调用方仍能获取同一实例。 */
public final class BaiReplay extends BaiReplayPlugin {
    public static BaiReplay getInstance() {
        return (BaiReplay) BaiReplayPlugin.getInstance();
    }
}
