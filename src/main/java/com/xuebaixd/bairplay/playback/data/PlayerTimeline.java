package com.xuebaixd.bairplay.playback.data;

import com.xuebaixd.bairplay.recording.PlayerState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 单个玩家的位置时间线。按 tick 排序，供回放时插值查询。
 *
 * 录制端是"状态变化才采样"，所以样本之间的间隔不固定：
 *   - stateAt()        取不大于给定 tick 的最近一个样本（用于传送、跳转）
 *   - interpolatedAt() 在最近两个样本之间做线性插值（用于每 tick 的平滑播放）
 */
public final class PlayerTimeline {

    private final UUID uuid;
    private final String name;
    private final List<Sample> samples = new ArrayList<>();

    public PlayerTimeline(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    public void add(int tick, PlayerState state) {
        samples.add(new Sample(tick, state));
    }

    /** 不大于 tick 的最后一个样本；早于第一个样本时返回第一个样本。 */
    public PlayerState stateAt(int tick) {
        if (samples.isEmpty()) return null;
        return samples.get(floorIndex(tick)).state;
    }

    /**
     * 平滑位置：在前后两个样本之间按 tick 线性插值。
     * 血量、潜行、手持物等离散字段沿用前一个样本，避免插值出中间值。
     */
    public PlayerState interpolatedAt(int tick) {
        if (samples.isEmpty()) return null;

        int idx = floorIndex(tick);
        Sample base = samples.get(idx);
        if (idx + 1 >= samples.size()) {
            return base.state;
        }

        Sample next = samples.get(idx + 1);
        if (next.tick <= base.tick || tick >= next.tick) {
            return next.tick <= tick ? next.state : base.state;
        }

        float alpha = (float) (tick - base.tick) / (float) (next.tick - base.tick);
        if (alpha <= 0f) return base.state;

        PlayerState a = base.state;
        PlayerState b = next.state;

        return new PlayerState(
                a.uuid(),
                lerp(a.x(), b.x(), alpha),
                lerp(a.y(), b.y(), alpha),
                lerp(a.z(), b.z(), alpha),
                lerpAngle(a.yaw(), b.yaw(), alpha),
                lerp(a.pitch(), b.pitch(), alpha),
                a.health(),
                a.absorption(),
                a.sneaking(),
                a.sprinting(),
                a.onGround(),
                a.mainHand(),
                a.offHand(),
                a.helmet(),
                a.chestplate(),
                a.leggings(),
                a.boots()
        );
    }

    /** 该 tick 是否有"新"样本（用于调试/统计，不参与发包判断）。 */
    public boolean hasSampleAt(int tick) {
        if (samples.isEmpty()) return false;
        return samples.get(floorIndex(tick)).tick == tick;
    }

    private int floorIndex(int tick) {
        int lo = 0;
        int hi = samples.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (samples.get(mid).tick <= tick) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }

    private static double lerp(double a, double b, float alpha) {
        return a + (b - a) * alpha;
    }

    private static float lerp(float a, float b, float alpha) {
        return a + (b - a) * alpha;
    }

    /** 角度插值走最短路径，避免 359° -> 1° 时转一整圈。 */
    private static float lerpAngle(float a, float b, float alpha) {
        float delta = b - a;
        while (delta > 180f) delta -= 360f;
        while (delta < -180f) delta += 360f;
        return a + delta * alpha;
    }

    public UUID uuid() { return uuid; }
    public String name() { return name; }
    public List<Sample> samples() { return samples; }

    public static final class Sample {
        private final int tick;
        private final PlayerState state;

        public Sample(int tick, PlayerState state) {
            this.tick = tick;
            this.state = state;
        }

        public int tick() { return tick; }
        public PlayerState state() { return state; }

        @Override
        public boolean equals(Object obj) {
            if (obj == this) return true;
            if (!(obj instanceof Sample)) return false;
            Sample other = (Sample) obj;
            return tick == other.tick
                    && java.util.Objects.equals(state, other.state);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(tick, state);
        }
    }
}
