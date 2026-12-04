package cn.hanabi.command;

import cn.hanabi.Hanabi;
import cn.hanabi.module.ClientModule;
import net.minecraft.client.platform.Keyboard;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.minecraft.util.ChatComponentTranslation;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ClientCommandsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void commandsAndGameplayUseTheSamePersistedBindings() {
        Path dir = temp.getRoot().toPath();
        Hanabi client = new Hanabi(dir);
        List<ChatComponentTranslation> replies = new ArrayList<>();
        assertTrue(client.clickGui().keybind.matches(Keyboard.keyByName("RSHIFT")));
        client.commands().execute(".BiNd FPS r", replies::add);
        client.commands().execute(".bind fps UNKNOWN", replies::add);
        assertEquals("hanabi.command.unknown_key", replies.get(1).getKey());
        client.commands().execute(".bind clickgui Insert", replies::add);
        client.commands().execute(".prefix !!", replies::add);

        Hanabi restored = new Hanabi(dir);
        ClientCommands commands = restored.commands();
        assertFalse(commands.matches(".help"));
        assertFalse(commands.matches("hello"));
        assertFalse(commands.matches("/help"));
        assertTrue(commands.matches("!!unknown"));
        assertTrue(restored.clickGui().keybind.matches(Keyboard.keyByName("INSERT")));
        ClientModule fps = restored.modules().get("fps");
        boolean initial = fps.isEnabled();
        restored.modules().onKeyPress(Keyboard.KEY_NONE);
        assertEquals(initial, fps.isEnabled());
        restored.modules().onKeyPress(Keyboard.keyByName("R"));
        assertEquals(!initial, fps.isEnabled());
        commands.execute("!!toggle fps", replies::add);
        assertEquals(initial, fps.isEnabled());
        commands.execute("!!unbind fps", replies::add);
        restored.modules().onKeyPress(Keyboard.keyByName("R"));
        assertEquals(initial, fps.isEnabled());
        assertEquals(Keyboard.KEY_NONE, new Hanabi(dir).modules().get("fps").keybind.get().intValue());
    }

    @Test
    public void helpCompletionAndUsageFollowTheActivePrefix() {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        ClientCommands commands = client.commands();
        List<ChatComponentTranslation> replies = new ArrayList<>();
        commands.execute(".prefix ::", replies::add);
        commands.execute("::bind", replies::add);
        assertEquals("hanabi.command.help.bind", replies.get(1).getKey());
        assertEquals("::", replies.get(1).getFormatArgs()[0]);
        assertEquals(Arrays.asList("::bind", "::binds"), commands.complete("::bi"));
        assertTrue(commands.complete("::toggle cl").contains("click_gui"));
        assertEquals(Collections.singletonList("RSHIFT"), commands.complete("::bind fps rsh"));
        assertTrue(commands.complete(".bi").isEmpty());
        commands.execute("::binds", replies::add);
        assertArrayEquals(new Object[]{"click_gui", "RSHIFT"}, replies.get(2).getFormatArgs());
        commands.execute("::unknown", replies::add);
        commands.execute("::toggle unknown", replies::add);
        assertEquals("hanabi.command.unknown", replies.get(3).getKey());
        assertEquals("hanabi.command.unknown_module", replies.get(4).getKey());
    }

    private ChatComponentTranslation execute(Hanabi client, String text) {
        List<ChatComponentTranslation> replies = new ArrayList<>();
        client.commands().execute(text, replies::add);
        return replies.get(replies.size() - 1);
    }

    private String value(Hanabi client, String command) {
        ChatComponentTranslation result = execute(client, command);
        assertEquals("hanabi.command.setting", result.getKey());
        return (String)result.getFormatArgs()[2];
    }

    @Test
    public void moduleCommandsAreIdempotentAndDiscoverable() {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        execute(client, ".enable FPS");
        execute(client, ".enable FPS");
        assertTrue(client.modules().get("fps").isEnabled());
        assertTrue(Arrays.asList(execute(client, ".enabled").getFormatArgs()[0].toString().split(", ")).contains("fps"));
        assertTrue(execute(client, ".search itemcount").getFormatArgs()[0].toString().contains("item_counter"));
        assertEquals("hanabi.command.no_matches", execute(client, ".search xyzzy").getKey());
        execute(client, ".disable fps");
        assertFalse(client.modules().get("fps").isEnabled());
        assertEquals("hanabi.command.help.reset", execute(client, ".help reset").getKey());
        assertEquals(Collections.singletonList("position"), client.commands().complete(".set fps pos"));
        assertEquals(Arrays.asList("left", "right"), client.commands().complete(".set fps position "));
    }

    @Test
    public void settingEditsPreserveWhitespaceValidateAndPersist() {
        Path directory = temp.getRoot().toPath();
        Hanabi client = new Hanabi(directory);
        assertEquals("\"My  FPS\"", value(client, ".set fps label My  FPS"));
        assertEquals("false", value(client, ".set fps show_label OFF"));
        assertEquals("right", value(client, ".set fps position RIGHT"));
        assertEquals("12", value(client, ".set fps margin 12"));
        assertEquals("hanabi.command.range", execute(client, ".set fps margin NaN").getKey());
        assertEquals("hanabi.command.range", execute(client, ".set fps margin 33").getKey());
        assertEquals("12", value(client, ".get fps margin"));
        assertEquals("gradient #FF123456 #80334455", value(client, ".set fps color gradient #123456 #80334455"));
        assertEquals("hanabi.command.color_usage", execute(client, ".set fps color gradient #000000 nope").getKey());
        assertEquals("minecraft:wool@14,minecraft:apple", value(client, ".set item_counter items minecraft:wool@14, minecraft:apple"));
        assertEquals("hanabi.command.item_usage", execute(client, ".set item_counter items minecraft:apple,?").getKey());
        Hanabi reopened = new Hanabi(directory);
        assertEquals("minecraft:wool@14,minecraft:apple", value(reopened, ".get item_counter items"));
        assertEquals("gradient #FF123456 #80334455", value(reopened, ".get fps color"));
        assertEquals("\"My  FPS\"", value(reopened, ".get fps label"));
        assertEquals("\"\"", value(reopened, ".set fps label \"\""));
        assertEquals("\"FPS\"", value(reopened, ".reset fps label"));
        assertEquals("12", value(reopened, ".get fps margin"));
        assertEquals("hanabi.command.unknown_setting", execute(reopened, ".reset fps missing").getKey());
    }
}
