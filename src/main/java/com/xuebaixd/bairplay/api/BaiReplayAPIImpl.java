package com.xuebaixd.bairplay.api;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.recording.GameEvent;
import com.xuebaixd.bairplay.recording.GameEventType;
import com.xuebaixd.bairplay.recording.RecordingManager;
import com.xuebaixd.bairplay.recording.ReplayRecorder;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class BaiReplayAPIImpl implements BaiReplayAPI {

    private final BaiReplayPlugin plugin;
    private final RecordingManager recordingManager;

    public BaiReplayAPIImpl(BaiReplayPlugin plugin, RecordingManager recordingManager) {
        this.plugin = plugin;
        this.recordingManager = recordingManager;
    }

    @Override
    public String startRecording(String gameId, String mapId, Collection<UUID> players) {
        requireRecording();
        return recordingManager.startRecording(gameId, mapId, players);
    }

    @Override
    public boolean stopRecording(String gameId) {
        requireRecording();
        return recordingManager.stopRecording(gameId);
    }

    @Override
    public void recordEvent(String gameId, UUID player, GameEventType type, String data) {
        if (recordingManager == null) return;
        ReplayRecorder recorder = recordingManager.getRecorder(gameId);
        if (recorder == null) return;
        recorder.pushEvent(new GameEvent(recorder.currentTick(), type, player, data));
    }

    @Override
    public Optional<String> getRoomId(Player player) {
        if (recordingManager == null) return Optional.empty();
        return Optional.ofNullable(recordingManager.getRoomId(player));
    }

    @Override
    public Optional<String> getGameId(Player player) {
        if (recordingManager == null) return Optional.empty();
        return Optional.ofNullable(recordingManager.getGameId(player));
    }

    @Override
    public String getStatus(Player player) {
        if (recordingManager != null && recordingManager.getGameId(player) != null) {
            return "playing";
        }
        if (plugin.playbackManager() != null && plugin.playbackManager().isInReplay(player)) {
            return "replay";
        }
        return "none";
    }

    @Override
    public Map<String, String> listActiveRecordings() {
        if (recordingManager == null) return Collections.emptyMap();
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, ReplayRecorder> e : recordingManager.activeRecorders().entrySet()) {
            out.put(e.getKey(), e.getValue().roomId());
        }
        return out;
    }

    @Override
    public List<String> getActivePlayers(String gameId) {
        if (recordingManager == null) return Collections.emptyList();
        ReplayRecorder recorder = recordingManager.getRecorder(gameId);
        if (recorder == null) return Collections.emptyList();
        return new ArrayList<>(recorder.players().values());
    }

    @Override
    public void runCleanupNow() {
        plugin.runCleanupNow();
    }

    private void requireRecording() {
        if (recordingManager == null) {
            throw new IllegalStateException(
                    "当前服务端未启用录制模式（server.mode 应为 RECORDER 或 BOTH）");
        }
    }
}