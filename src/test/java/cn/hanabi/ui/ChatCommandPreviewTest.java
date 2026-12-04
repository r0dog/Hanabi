package cn.hanabi.ui;

import cn.hanabi.Hanabi;
import net.minecraft.client.gui.GuiTextField;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ChatCommandPreviewTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void arrowsPreviewWithoutEditingAndTabCyclesTheOriginalMatches() {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        GuiTextField field = new GuiTextField(0, null, 4, 100, 300, 12);
        ChatCommandPreview preview = new ChatCommandPreview(client.commands(), field, null);
        field.setText(".bi");
        assertEquals("nd", preview.suffix());
        assertTrue(preview.key(208, false));
        assertEquals("nds", preview.suffix());
        assertEquals(".bi", field.getText());
        assertTrue(preview.key(15, false));
        assertEquals(".binds", field.getText());
        assertTrue(preview.key(15, false));
        assertEquals(".bind", field.getText());
        assertTrue(preview.key(1, false));
        assertFalse(preview.key(200, false));
        assertFalse(preview.key(1, false));
        field.setText("hello");
        assertFalse(preview.local());
        assertFalse(preview.key(15, false));
    }

    @Test
    public void serverSuggestionsPreviewUntilAcceptedAndExpireOnEdit() {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        GuiTextField field = new GuiTextField(0, null, 4, 100, 300, 12);
        ChatCommandPreview preview = new ChatCommandPreview(client.commands(), field, null);
        field.setText("/warp no");
        preview.serverSuggestions(java.util.Arrays.asList("north", "northwest"));
        assertEquals("rth", preview.suffix());
        assertTrue(preview.key(208, false));
        assertEquals("/warp no", field.getText());
        assertEquals("rthwest", preview.suffix());
        assertTrue(preview.key(15, false));
        assertEquals("/warp northwest", field.getText());
        field.setText("hello");
        assertEquals("", preview.suffix());
        assertFalse(preview.key(15, false));

        field.setText("/warp norr camp");
        field.setCursorPosition(7);
        preview.serverSuggestions(java.util.Collections.singletonList("north"));
        assertEquals("/warp north camp", field.getText());
        assertFalse(preview.key(15, false));
        field.setText(".bi");
        preview.serverSuggestions(java.util.Collections.singletonList("other"));
        assertEquals("nd", preview.suffix());
    }

    @Test
    public void replacesOnlyTheCaretTokenAndRespectsSelectionAndLength() {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        client.config().setCommandPrefix("!!");
        GuiTextField field = new GuiTextField(0, null, 4, 100, 300, 12);
        ChatCommandPreview preview = new ChatCommandPreview(client.commands(), field, null);
        field.setText("  !!set fps pox  right");
        field.setCursorPosition(field.getText().indexOf("pox") + 2);
        assertEquals("", preview.suffix());
        preview.key(15, false);
        assertEquals("  !!set fps position  right", field.getText());
        field.setText("!!get fps po");
        field.setSelectionPos(3);
        preview.key(15, false);
        assertEquals("!!get fps po", field.getText());
        field.setMaxStringLength(4);
        field.setText("!!bi");
        assertEquals("", preview.suffix());
        preview.key(15, false);
        assertEquals("!!bi", field.getText());
    }
}
