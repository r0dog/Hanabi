package cn.hanabi.ui;

import cn.hanabi.Hanabi;
import cn.hanabi.event.RenderEvents;
import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ModuleSelection;
import cn.hanabi.module.Setting;
import java.awt.Rectangle;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class HudOverlayTest {
    @Rule public TemporaryFolder dir = new TemporaryFolder();

    @Test public void hudStyleIsIndependentOfTheMenuAndSurvivesReload() {
        Path path = dir.getRoot().toPath();
        Hanabi client = new Hanabi(path);
        client.clickGui().mode.set("azureware");
        assertTrue(client.hud.glassStyle());
        client.hud.hudStyle.set("classic");
        client.clickGui().mode.set("modern");
        client.shutdown();

        Hanabi loaded = new Hanabi(path);
        assertFalse(loaded.hud.modernStyle());
        assertFalse(loaded.hud.glassStyle());
        assertTrue(loaded.clickGui().modern());
    }

    @Test public void foldsOnlyWhenTheLastRowDoesNotFit() {
        assertEquals(12, HudOverlay.visibleRows(12, 190, 16));
        assertEquals(10, HudOverlay.visibleRows(12, 189, 16));
        assertEquals(20, HudOverlay.visibleRows(20, 318, 16));
        assertEquals(0, HudOverlay.visibleRows(3, 8, 16));
    }

    @Test public void scoreboardYieldsVerticallyUntilTheLastListRowMustFold() {
        Rectangle board = new Rectangle(300, 76, 98, 70);
        RenderEvents.HudPanels panels = new RenderEvents.HudPanels(null, null, 0, 237, board);
        assertEquals(164, panels.bottomLimit);
        assertEquals(73, panels.placeSidebar(40, false));
        assertEquals(76, board.y);
        assertEquals(103, panels.placeSidebar(103, false));
        assertEquals(106, board.y);

        // Starting at Y=6, ten rows (14 high, 16 apart) fit exactly above the board.
        assertEquals(10, HudOverlay.visibleRows(10, panels.bottomLimit - 6, 16));
        assertEquals(164, panels.placeSidebar(164, false));
        assertEquals(237, board.y + board.height);
        assertEquals(9, HudOverlay.visibleRows(11, panels.bottomLimit - 6, 16));
        panels.placeSidebar(160, true);
        assertEquals(new Rectangle(300, 167, 98, 70), board);
    }

    private static Setting<?> setting(ClientModule module, String id) {
        return module.settings().stream().filter(s -> s.id.equals(id)).findFirst().get();
    }

    @Test public void listsAndParameterChoicesPersistIndependentlyOfModuleState() {
        Path path = dir.getRoot().toPath();
        Hanabi client = new Hanabi(path);
        client.modules().setEnabled("text_shadows", true);
        ModuleSelection blocked = (ModuleSelection)setting(client.hud, "blacklist");
        blocked.toggle("text_shadows");
        assertFalse(client.hud.listed(client.shadows));
        ((Setting.Mode)setting(client.hud, "list_filter")).set("whitelist");
        ((ModuleSelection)setting(client.hud, "whitelist")).toggle("text_shadows");
        assertTrue(client.hud.listed(client.shadows));
        ((Setting.Option)setting(client.hud, "hide_render")).set(true);
        assertFalse(client.hud.listed(client.shadows));
        ((Setting.Mode)setting(client.shadows, "hud_detail")).set("shadow_mode");
        ((Setting.Mode)setting(client.shadows, "shadow_mode")).set("outline");
        client.shutdown();

        Hanabi loaded = new Hanabi(path);
        assertTrue(loaded.shadows.isEnabled());
        assertFalse(loaded.hud.listed(loaded.shadows));
        assertEquals("outline", loaded.shadows.hudDetail().get());
        ((Setting.Option)setting(loaded.hud, "hide_render")).set(false);
        assertTrue(loaded.hud.listed(loaded.shadows));
        ((Setting.Mode)setting(loaded.hud, "list_filter")).set("blacklist");
        assertFalse(loaded.hud.listed(loaded.shadows));
    }
}
