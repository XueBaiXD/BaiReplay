package com.xuebaixd.bairplay.storage;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Type;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ReplayRepository {

    private static final Gson GSON = new Gson();
    private static final Type PLAYERS_JSON_TYPE = new TypeToken<Map<String, String>>() {}.getType();

    private static final long RETURN_EXPIRE_MS = 60 * 60 * 1000L;
    private static final long FOREVER = Long.MAX_VALUE;

    private final DatabaseManager db;

    public ReplayRepository(DatabaseManager db) {
        this.db = db;
    }

    public boolean roomIdExists(String roomId) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT 1 FROM bairplay_replay WHERE room_id = ? LIMIT 1")) {
            ps.setString(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public String findGameIdByRoomId(String roomId) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT game_id FROM bairplay_replay WHERE room_id = ? AND expires_at > ? LIMIT 1")) {
            ps.setString(1, roomId);
            ps.setLong(2, System.currentTimeMillis());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public List<ReplaySummary> listRecent(String mapId, int limit) throws SQLException {
        if (limit <= 0 || limit > 1000) limit = 200;

        String sql = mapId == null
                ? "SELECT game_id, room_id, map_id, map_version, start_time, duration_ms, " +
                "player_count, expires_at FROM bairplay_replay " +
                "WHERE expires_at > ? ORDER BY start_time DESC LIMIT ?"
                : "SELECT game_id, room_id, map_id, map_version, start_time, duration_ms, " +
                "player_count, expires_at FROM bairplay_replay " +
                "WHERE expires_at > ? AND map_id = ? ORDER BY start_time DESC LIMIT ?";

        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, System.currentTimeMillis());
            if (mapId == null) {
                ps.setInt(2, limit);
            } else {
                ps.setString(2, mapId);
                ps.setInt(3, limit);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<ReplaySummary> out = new ArrayList<>();
                while (rs.next()) {
                    out.add(new ReplaySummary(
                            rs.getString("game_id"),
                            rs.getString("room_id"),
                            rs.getString("map_id"),
                            rs.getInt("map_version"),
                            rs.getLong("start_time"),
                            rs.getInt("duration_ms"),
                            rs.getInt("player_count"),
                            rs.getLong("expires_at")
                    ));
                }
                return out;
            }
        }
    }

    public byte[] loadReplayByRoomId(String roomId) throws SQLException {
        String gameId = findGameIdByRoomId(roomId);
        if (gameId == null) return null;
        return loadReplayByGameId(gameId);
    }

    /**
     * 加载回放数据。会校验分块连续性，缺块直接抛异常。
     */
    public byte[] loadReplayByGameId(String gameId) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT chunk_index, data FROM bairplay_replay_chunk " +
                             "WHERE game_id = ? ORDER BY chunk_index ASC")) {
            ps.setString(1, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                int expected = 0;
                boolean any = false;
                while (rs.next()) {
                    int idx = rs.getInt("chunk_index");
                    if (idx != expected) {
                        throw new SQLException("回放分块不连续: 期望 " + expected + " 实际 " + idx);
                    }
                    byte[] chunk = rs.getBytes("data");
                    if (chunk == null) {
                        throw new SQLException("回放分块数据为空: " + idx);
                    }
                    out.write(chunk);
                    expected++;
                    any = true;
                }
                return any ? out.toByteArray() : null;
            } catch (IOException e) {
                throw new SQLException("合并回放分块失败", e);
            }
        }
    }

    public ReplayMetadata loadMetadata(String gameId) throws SQLException {
        String sql = "SELECT game_id, room_id, server_id, map_id, map_version, " +
                "start_time, end_time, duration_ms, player_count, players_json, " +
                "format_version, size_bytes, checksum, created_at, expires_at " +
                "FROM bairplay_replay WHERE game_id = ? LIMIT 1";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, gameId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new ReplayMetadata(
                        rs.getString("game_id"),
                        rs.getString("room_id"),
                        rs.getString("server_id"),
                        rs.getString("map_id"),
                        rs.getInt("map_version"),
                        rs.getLong("start_time"),
                        rs.getLong("end_time"),
                        rs.getInt("duration_ms"),
                        rs.getInt("player_count"),
                        parsePlayersJson(rs.getString("players_json")),
                        rs.getInt("format_version"),
                        rs.getLong("size_bytes"),
                        rs.getString("checksum"),
                        rs.getLong("created_at"),
                        rs.getLong("expires_at")
                );
            }
        }
    }

    public ReplayMetadata loadMetadataByRoomId(String roomId) throws SQLException {
        String sql = "SELECT game_id, room_id, server_id, map_id, map_version, " +
                "start_time, end_time, duration_ms, player_count, players_json, " +
                "format_version, size_bytes, checksum, created_at, expires_at " +
                "FROM bairplay_replay WHERE room_id = ? AND expires_at > ? LIMIT 1";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roomId);
            ps.setLong(2, System.currentTimeMillis());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new ReplayMetadata(
                        rs.getString("game_id"),
                        rs.getString("room_id"),
                        rs.getString("server_id"),
                        rs.getString("map_id"),
                        rs.getInt("map_version"),
                        rs.getLong("start_time"),
                        rs.getLong("end_time"),
                        rs.getInt("duration_ms"),
                        rs.getInt("player_count"),
                        parsePlayersJson(rs.getString("players_json")),
                        rs.getInt("format_version"),
                        rs.getLong("size_bytes"),
                        rs.getString("checksum"),
                        rs.getLong("created_at"),
                        rs.getLong("expires_at")
                );
            }
        }
    }

    public void saveReplay(ReplayMetadata meta, byte[] data,
                           long retentionMinutes, int chunkSizeKb) throws SQLException {
        if (data == null || data.length == 0 || data.length != meta.sizeBytes()) {
            throw new SQLException("回放数据为空或长度不匹配");
        }
        if (chunkSizeKb <= 0 || chunkSizeKb > Integer.MAX_VALUE / 1024) {
            throw new SQLException("无效的回放分块大小: " + chunkSizeKb);
        }

        long expiresAt;
        if (retentionMinutes < 0) {
            expiresAt = FOREVER;
        } else {
            long add = retentionMinutes * 60_000L;
            long sum = meta.createdAt() + add;
            expiresAt = (sum < meta.createdAt()) ? FOREVER : sum;
        }

        try (Connection conn = db.getConnection()) {
            boolean prevAuto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                insertMetadata(conn, meta, expiresAt);
                insertChunks(conn, meta.gameId(), data, chunkSizeKb);
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                try { conn.rollback(); } catch (SQLException ignored) {}
                throw e;
            } finally {
                try { conn.setAutoCommit(prevAuto); } catch (SQLException ignored) {}
            }
        }
    }

    public int deleteExpired(long now) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "DELETE FROM bairplay_replay WHERE expires_at <= ? AND expires_at < ?")) {
            ps.setLong(1, now);
            ps.setLong(2, FOREVER);
            return ps.executeUpdate();
        }
    }

    public boolean deleteByRoomId(String roomId) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "DELETE FROM bairplay_replay WHERE room_id = ?")) {
            ps.setString(1, roomId);
            return ps.executeUpdate() > 0;
        }
    }

    // =====================================================
    // 返回位置
    // =====================================================

    public void saveReturnLocation(UUID uuid, String server, String world,
                                   double x, double y, double z,
                                   float yaw, float pitch) throws SQLException {
        String sql = "INSERT INTO bairplay_return_location " +
                "(player_uuid, server, world, x, y, z, yaw, pitch, created_at, expires_at) " +
                "VALUES (?,?,?,?,?,?,?,?,?,?) " +
                "ON DUPLICATE KEY UPDATE " +
                "server = VALUES(server), " +
                "world = VALUES(world), " +
                "x = VALUES(x), y = VALUES(y), z = VALUES(z), " +
                "yaw = VALUES(yaw), pitch = VALUES(pitch), " +
                "created_at = VALUES(created_at), " +
                "expires_at = VALUES(expires_at) ";
        long now = System.currentTimeMillis();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, server);
            ps.setString(3, world);
            ps.setDouble(4, x);
            ps.setDouble(5, y);
            ps.setDouble(6, z);
            ps.setFloat(7, yaw);
            ps.setFloat(8, pitch);
            ps.setLong(9, now);
            ps.setLong(10, now + RETURN_EXPIRE_MS);
            ps.executeUpdate();
        }
    }

    public ReturnLocation consumeReturnLocation(UUID uuid) throws SQLException {
        return consumeReturnLocation(uuid, null);
    }

    public ReturnLocation consumeReturnLocation(UUID uuid, String origin) throws SQLException {
        try (Connection conn = db.getConnection()) {
            boolean prevAuto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                ReturnLocation result = null;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT server, world, x, y, z, yaw, pitch, expires_at " +
                                "FROM bairplay_return_location WHERE player_uuid = ? FOR UPDATE")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            if (origin != null && !origin.equals(rs.getString("server"))) {
                                conn.rollback();
                                return null;
                            }
                            long expiresAt = rs.getLong("expires_at");
                            if (expiresAt > System.currentTimeMillis()) {
                                result = new ReturnLocation(
                                        rs.getString("server"),
                                        rs.getString("world"),
                                        rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z"),
                                        rs.getFloat("yaw"), rs.getFloat("pitch")
                                );
                            }
                        }
                    }
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM bairplay_return_location WHERE player_uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                }

                conn.commit();
                return result;
            } catch (SQLException e) {
                try { conn.rollback(); } catch (SQLException ignored) {}
                throw e;
            } finally {
                try { conn.setAutoCommit(prevAuto); } catch (SQLException ignored) {}
            }
        }
    }

    public int deleteExpiredReturnLocations(long now) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "DELETE FROM bairplay_return_location WHERE expires_at <= ?")) {
            ps.setLong(1, now);
            return ps.executeUpdate();
        }
    }

    // =====================================================
    // 高光
    // =====================================================

    public void saveHighlight(String roomId, UUID player, String playerName,
                              int tick, String note) throws SQLException {
        String sql = "INSERT INTO bairplay_highlight " +
                "(room_id, player_uuid, player_name, tick, note, status, created_at) " +
                "VALUES (?,?,?,?,?,?,?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roomId);
            ps.setString(2, player.toString());
            ps.setString(3, playerName == null ? "unknown" : playerName);
            ps.setInt(4, tick);
            ps.setString(5, note == null ? "" : note);
            ps.setInt(6, Highlight.STATUS_PENDING);
            ps.setLong(7, System.currentTimeMillis());
            ps.executeUpdate();
        }
    }

    /**
     * @param status 小于 0 表示查全部
     */
    public List<Highlight> listHighlights(int status, int limit) throws SQLException {
        if (limit <= 0 || limit > 200) limit = 20;

        String sql = status < 0
                ? "SELECT id, room_id, player_uuid, player_name, tick, note, status, created_at " +
                "FROM bairplay_highlight ORDER BY id DESC LIMIT ?"
                : "SELECT id, room_id, player_uuid, player_name, tick, note, status, created_at " +
                "FROM bairplay_highlight WHERE status = ? ORDER BY id DESC LIMIT ?";

        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            int idx = 1;
            if (status >= 0) ps.setInt(idx++, status);
            ps.setInt(idx, limit);

            try (ResultSet rs = ps.executeQuery()) {
                List<Highlight> out = new ArrayList<>();
                while (rs.next()) {
                    UUID uuid;
                    try {
                        uuid = UUID.fromString(rs.getString("player_uuid"));
                    } catch (IllegalArgumentException e) {
                        uuid = new UUID(0L, 0L);
                    }
                    out.add(new Highlight(
                            rs.getLong("id"),
                            rs.getString("room_id"),
                            uuid,
                            rs.getString("player_name"),
                            rs.getInt("tick"),
                            rs.getString("note"),
                            rs.getInt("status"),
                            rs.getLong("created_at")
                    ));
                }
                return out;
            }
        }
    }

    public boolean updateHighlightStatus(long id, int status) throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE bairplay_highlight SET status = ? WHERE id = ?")) {
            ps.setInt(1, status);
            ps.setLong(2, id);
            return ps.executeUpdate() > 0;
        }
    }

    // =====================================================
    // 内部实现
    // =====================================================

    private void insertMetadata(Connection conn, ReplayMetadata meta, long expiresAt)
            throws SQLException {
        String sql = "INSERT INTO bairplay_replay " +
                "(game_id, room_id, server_id, map_id, map_version, " +
                "start_time, end_time, duration_ms, player_count, players_json, " +
                "format_version, size_bytes, checksum, created_at, expires_at) " +
                "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, meta.gameId());
            ps.setString(2, meta.roomId());
            ps.setString(3, meta.serverId());
            ps.setString(4, meta.mapId());
            ps.setInt(5, meta.mapVersion());
            ps.setLong(6, meta.startTime());
            ps.setLong(7, meta.endTime());
            ps.setInt(8, meta.durationMs());
            ps.setInt(9, meta.playerCount());
            ps.setString(10, GSON.toJson(playersToJsonMap(meta.players())));
            ps.setInt(11, meta.formatVersion());
            ps.setLong(12, meta.sizeBytes());
            ps.setString(13, meta.checksum());
            ps.setLong(14, meta.createdAt());
            ps.setLong(15, expiresAt);
            ps.executeUpdate();
        }
    }

    private void insertChunks(Connection conn, String gameId, byte[] data, int chunkSizeKb)
            throws SQLException {
        if (data == null || data.length == 0) return;

        int chunkSize = Math.max(1, chunkSizeKb) * 1024;
        int total = 1 + (data.length - 1) / chunkSize;

        String sql = "INSERT INTO bairplay_replay_chunk (game_id, chunk_index, data) VALUES (?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < total; i++) {
                int off = i * chunkSize;
                int len = Math.min(chunkSize, data.length - off);
                ps.setString(1, gameId);
                ps.setInt(2, i);
                ps.setBytes(3, Arrays.copyOfRange(data, off, off + len));
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static Map<String, String> playersToJsonMap(Map<UUID, String> players) {
        Map<String, String> m = new LinkedHashMap<>();
        if (players != null) {
            players.forEach((k, v) -> m.put(k.toString(), v));
        }
        return m;
    }

    private static Map<UUID, String> parsePlayersJson(String json) {
        Map<UUID, String> result = new LinkedHashMap<>();
        if (json == null || json.isEmpty()) return result;
        try {
            Map<String, String> raw = GSON.fromJson(json, PLAYERS_JSON_TYPE);
            if (raw == null) return result;
            raw.forEach((k, v) -> {
                try {
                    result.put(UUID.fromString(k), v);
                } catch (IllegalArgumentException ignored) {}
            });
        } catch (Exception ignored) {}
        return result;
    }
}
