package net.bai.baireplay;

import com.xuebaixd.bairplay.integration.ProxyRouter;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** BungeeCord 在主通道投递 Forward 的子通道名、长度和原始消息。 */
public final class ReplayTransfer {
    private final UUID viewer;
    private final String roomId;
    private final String origin;
    private final int tick;

    public ReplayTransfer(UUID viewer, String roomId, String origin, int tick) {
        this.viewer = viewer;
        this.roomId = roomId;
        this.origin = origin;
        this.tick = tick;
    }

    public UUID viewer() { return viewer; }
    public String roomId() { return roomId; }
    public String origin() { return origin; }
    public int tick() { return tick; }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        if (!(obj instanceof ReplayTransfer)) return false;
        ReplayTransfer other = (ReplayTransfer) obj;
        return java.util.Objects.equals(viewer, other.viewer)
                && java.util.Objects.equals(roomId, other.roomId)
                && java.util.Objects.equals(origin, other.origin)
                && tick == other.tick;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(viewer, roomId, origin, tick);
    }
    private static final Pattern ROOM = Pattern.compile("[a-z0-9]{6,7}");

    public static ReplayTransfer decode(byte[] message) {
        if (message == null || message.length > ProxyRouter.MAX_PAYLOAD) return null;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            if (!ProxyRouter.SUB_CHANNEL.equals(in.readUTF())) return null;
            int size = in.readUnsignedShort();
            if (size != in.available()) return null;
            byte[] content = new byte[size];
            in.readFully(content);
            String[] parts = new String(content, StandardCharsets.UTF_8).split("\\|", -1);
            if ((parts.length != 4 && parts.length != 5) || !"PLAY".equals(parts[0])) return null;
            UUID uuid = UUID.fromString(parts[1]);
            String room = parts[2].toLowerCase(Locale.ROOT);
            if (!uuid.toString().equalsIgnoreCase(parts[1]) || !ROOM.matcher(room).matches()
                    || parts[3].trim().isEmpty() || parts[3].length() > 64) return null;
            int tick = parts.length == 5 ? Integer.parseInt(parts[4]) : 0;
            return new ReplayTransfer(uuid, room, parts[3], Math.max(0, tick));
        } catch (IOException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
