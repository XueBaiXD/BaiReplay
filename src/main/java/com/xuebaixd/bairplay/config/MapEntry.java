package com.xuebaixd.bairplay.config;

/**
 * 一张回放地图的注册信息。
 *
 * @param displayName GUI 里显示的地图名，留空时回退到 mapId
 */
public record MapEntry(String mapId, String world, int version, String displayName) {

    /** 用于界面展示的名字。 */
    public String name() {
        return (displayName == null || displayName.isBlank()) ? mapId : displayName;
    }
}
