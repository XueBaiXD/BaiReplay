package com.xuebaixd.bairplay.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public final class SchemaInitializer {

    private SchemaInitializer() {}

    public static void init(DatabaseManager db) throws SQLException {
        try (Connection conn = db.getConnection();
             Statement st = conn.createStatement()) {

            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS bairplay_replay (
                    game_id        CHAR(32)     NOT NULL,
                    room_id        VARCHAR(8)   NOT NULL,
                    server_id      VARCHAR(64)  NOT NULL,
                    map_id         VARCHAR(64)  NOT NULL,
                    map_version    INT          NOT NULL DEFAULT 1,
                    start_time     BIGINT       NOT NULL,
                    end_time       BIGINT       NOT NULL,
                    duration_ms    INT          NOT NULL,
                    player_count   INT          NOT NULL,
                    players_json   TEXT         NOT NULL,
                    format_version INT          NOT NULL,
                    size_bytes     BIGINT       NOT NULL,
                    checksum       CHAR(64)     NOT NULL,
                    created_at     BIGINT       NOT NULL,
                    expires_at     BIGINT       NOT NULL,
                    PRIMARY KEY (game_id),
                    UNIQUE KEY uk_room (room_id),
                    KEY idx_expires (expires_at),
                    KEY idx_map_time (map_id, start_time),
                    KEY idx_server_time (server_id, start_time)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
                """);

            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS bairplay_replay_chunk (
                    game_id     CHAR(32) NOT NULL,
                    chunk_index INT      NOT NULL,
                    data        LONGBLOB NOT NULL,
                    PRIMARY KEY (game_id, chunk_index),
                    CONSTRAINT fk_chunk_replay
                        FOREIGN KEY (game_id) REFERENCES bairplay_replay(game_id)
                        ON DELETE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
                """);

            // 玩家进入回放前的位置，退出回放时恢复
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS bairplay_return_location (
                    player_uuid CHAR(36)    NOT NULL,
                    server      VARCHAR(64) NOT NULL,
                    world       VARCHAR(64) NOT NULL,
                    x           DOUBLE      NOT NULL,
                    y           DOUBLE      NOT NULL,
                    z           DOUBLE      NOT NULL,
                    yaw         FLOAT       NOT NULL,
                    pitch       FLOAT       NOT NULL,
                    created_at  BIGINT      NOT NULL,
                    expires_at  BIGINT      NOT NULL,
                    PRIMARY KEY (player_uuid),
                    KEY idx_expires (expires_at)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
                """);

            // 玩家提交的高光
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS bairplay_highlight (
                    id           BIGINT       NOT NULL AUTO_INCREMENT,
                    room_id      VARCHAR(8)   NOT NULL,
                    player_uuid  CHAR(36)     NOT NULL,
                    player_name  VARCHAR(32)  NOT NULL,
                    tick         INT          NOT NULL,
                    note         VARCHAR(255) NOT NULL,
                    status       TINYINT      NOT NULL DEFAULT 0,
                    created_at   BIGINT       NOT NULL,
                    PRIMARY KEY (id),
                    KEY idx_status_time (status, created_at),
                    KEY idx_room (room_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
                """);

            ensureRoomIdWidth(conn);
        }
    }

    /**
     * 旧版本 room_id 是 CHAR(6)，房间号降级到 7 位时会写入失败。
     * 只在确实偏窄时才 ALTER，避免每次启动都重建大表。
     */
    private static void ensureRoomIdWidth(Connection conn) {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS " +
                        "WHERE TABLE_SCHEMA = DATABASE() " +
                        "AND TABLE_NAME = 'bairplay_replay' AND COLUMN_NAME = 'room_id'")) {
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return;
                long length = rs.getLong(1);
                if (length <= 0 || length >= 8) return;
            }
        } catch (SQLException ignored) {
            return;
        }

        try (Statement st = conn.createStatement()) {
            st.executeUpdate("ALTER TABLE bairplay_replay MODIFY room_id VARCHAR(8) NOT NULL");
        } catch (SQLException ignored) {
            // MariaDB 语法差异或权限不足时不阻塞启动
        }
    }
}