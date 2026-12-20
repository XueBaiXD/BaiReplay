package net.bai.baireplay;

import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.command.ReplayCommand;
import com.xuebaixd.bairplay.mode.ServerMode;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ReplayAccessTest {
    @Test
    void lobbyDoesNotRequireLocalPlayback() {
        assertTrue(ServerMode.LOBBY.canOpenBrowser(false));
        assertFalse(ServerMode.RECORDER.canOpenBrowser(true));
        assertFalse(ServerMode.REPLAY.canOpenBrowser(false));
        assertTrue(ServerMode.BOTH.canOpenBrowser(true));
    }

    @Test
    void oldApiEntryRemainsAvailable() throws ReflectiveOperationException {
        assertTrue(BaiReplayPlugin.class.isAssignableFrom(BaiReplay.class));
        assertEquals(BaiReplayPlugin.class, BaiReplayPlugin.class.getMethod("getInstance").getReturnType());
        assertEquals("com.xuebaixd.bairplay.api.BaiReplayAPI", BaiReplay.class.getMethod("getApi").getReturnType().getName());
    }

    @Test
    void viewCommandsCheckPermissionBeforeAccessingPlugin() {
        List<String> messages = new ArrayList<>();
        CommandSender sender = (CommandSender) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {CommandSender.class}, (obj, method, args) -> {
                    if ("hasPermission".equals(method.getName())) return false;
                    if ("sendMessage".equals(method.getName())) {
                        messages.add((String) args[0]);
                        return null;
                    }
                    throw new AssertionError(method.getName());
                });
        ReplayCommand command = new ReplayCommand(null);
        for (String[] args : Arrays.asList(new String[0], new String[]{"abc123"}, new String[]{"info", "abc123"})) {
            assertTrue(command.onCommand(sender, null, "replay", args));
        }
        assertEquals(3, messages.size());
        assertTrue(messages.stream().allMatch(message -> message.contains("权限")));
        assertFalse(ReplayAccess.requireHighlight(sender));
    }

    private byte[] forward(String channel, String text) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buf);
        byte[] payload = text.getBytes(StandardCharsets.UTF_8);
        out.writeUTF(channel);
        out.writeShort(payload.length);
        out.write(payload);
        return buf.toByteArray();
    }

    @Test
    void decodesForwardWithAndWithoutHighlightTick() throws IOException {
        UUID id = UUID.randomUUID();
        String body = "PLAY|" + id + "|ABC123|lobby";
        assertEquals(new ReplayTransfer(id, "abc123", "lobby", 120),
                ReplayTransfer.decode(forward("BaiReplay", body + "|120")));
        assertEquals(new ReplayTransfer(id, "abc123", "lobby", 0),
                ReplayTransfer.decode(forward("BaiReplay", body)));
    }

    @Test
    void rejectsOtherChannelsAndIncompleteMessages() throws IOException {
        String body = "PLAY|" + UUID.randomUUID() + "|abc123|lobby|20";
        byte[] bytes = forward("BaiReplay", body);
        assertNull(ReplayTransfer.decode(Arrays.copyOf(bytes, bytes.length - 1)));
        assertNull(ReplayTransfer.decode(forward("Other", body)));
        assertNull(ReplayTransfer.decode(forward("BaiReplay", body.replace("abc123", "a"))));
    }
}
