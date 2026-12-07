package cn.hanabi.command;

import cn.hanabi.Hanabi;
import cn.hanabi.module.ClientModule;
import cn.hanabi.platform.Keyboard;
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
        client.commands().execute(".BiNd CHAT r", replies::add);
        client.commands().execute(".bind chat UNKNOWN", replies::add);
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
        ClientModule chat = restored.modules().get("chat");
        boolean initial = chat.isEnabled();
        restored.modules().onKeyPress(Keyboard.KEY_NONE);
        assertEquals(initial, chat.isEnabled());
        restored.modules().onKeyPress(Keyboard.keyByName("R"));
        assertEquals(!initial, chat.isEnabled());
        commands.execute("!!toggle chat", replies::add);
        assertEquals(initial, chat.isEnabled());
        commands.execute("!!unbind chat", replies::add);
        restored.modules().onKeyPress(Keyboard.keyByName("R"));
        assertEquals(initial, chat.isEnabled());
        assertEquals(Keyboard.KEY_NONE, new Hanabi(dir).modules().get("chat").keybind.get().intValue());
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
        assertEquals(Collections.singletonList("RSHIFT"), commands.complete("::bind chat rsh"));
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
        execute(client, ".enable CHAT");
        execute(client, ".enable CHAT");
        assertTrue(client.modules().get("chat").isEnabled());
        assertTrue(Arrays.asList(execute(client, ".enabled").getFormatArgs()[0].toString().split(", ")).contains("chat"));
        assertTrue(execute(client, ".search itemcount").getFormatArgs()[0].toString().contains("item_counter"));
        assertEquals("hanabi.command.no_matches", execute(client, ".search xyzzy").getKey());
        execute(client, ".disable chat");
        assertFalse(client.modules().get("chat").isEnabled());
        assertEquals("hanabi.command.help.reset", execute(client, ".help reset").getKey());
        assertEquals(Collections.singletonList("selection"), client.commands().complete(".set item_counter sel"));
        assertEquals(Arrays.asList("single", "multiple"), client.commands().complete(".set item_counter selection "));
    }

    @Test
    public void settingEditsPreserveWhitespaceValidateAndPersist() {
        Path directory = temp.getRoot().toPath();
        Hanabi client = new Hanabi(directory);
        assertEquals("\"My  FPS\"", value(client, ".set autogg message My  FPS"));
        assertEquals("false", value(client, ".set chat chat_animation OFF"));
        assertEquals("multiple", value(client, ".set item_counter selection MULTIPLE"));
        assertEquals("12", value(client, ".set chat chat_input_opacity 12"));
        assertEquals("hanabi.command.range", execute(client, ".set chat chat_input_opacity NaN").getKey());
        assertEquals("hanabi.command.range", execute(client, ".set chat chat_input_opacity 101").getKey());
        assertEquals("12", value(client, ".get chat chat_input_opacity"));
        assertEquals("gradient #FF123456 #80334455", value(client, ".set hud color gradient #123456 #80334455"));
        assertEquals("hanabi.command.color_usage", execute(client, ".set hud color gradient #000000 nope").getKey());
        assertEquals("minecraft:wool@14,minecraft:apple", value(client, ".set item_counter items minecraft:wool@14, minecraft:apple"));
        assertEquals("hanabi.command.item_usage", execute(client, ".set item_counter items minecraft:apple,?").getKey());
        Hanabi reopened = new Hanabi(directory);
        assertEquals("minecraft:wool@14,minecraft:apple", value(reopened, ".get item_counter items"));
        assertEquals("gradient #FF123456 #80334455", value(reopened, ".get hud color"));
        assertEquals("\"My  FPS\"", value(reopened, ".get autogg message"));
        assertEquals("\"\"", value(reopened, ".set autogg message \"\""));
        assertEquals("\"gg\"", value(reopened, ".reset autogg message"));
        assertEquals("12", value(reopened, ".get chat chat_input_opacity"));
        assertEquals("hanabi.command.unknown_setting", execute(reopened, ".reset chat missing").getKey());
    }
}
