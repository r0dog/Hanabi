package cn.hanabi.event;

import cn.hanabi.Hanabi;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class ClientEventBindingsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void renderEventsPreserveDefaultsAndApplyEnabledModules() {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        RenderEvents render = client.events().render;

        assertEquals(120.0f, render.fov.post(new RenderEvents.Fov(80.0f, true, 1.5f)).value, 0.001f);
        assertEquals(15, render.scoreboard.post(new RenderEvents.Scoreboard()).maxRows);
        assertEquals(0, render.lightmap.post(new RenderEvents.Lightmap()).minimumChannel);

        client.modules().setEnabled("nofov", true);
        client.modules().setEnabled("zoom", true);
        client.modules().setEnabled("scoreboard", true);
        client.modules().setEnabled("fullbright", true);

        assertEquals(20.0f, render.fov.post(new RenderEvents.Fov(80.0f, true, 1.5f)).value, 0.001f);
        assertEquals(6, render.scoreboard.post(new RenderEvents.Scoreboard()).maxRows);
        assertEquals(229, render.lightmap.post(new RenderEvents.Lightmap()).minimumChannel);
        assertFalse(render.hudElement.post(new RenderEvents.HudElement(
            RenderEvents.HudElement.Element.CROSSHAIR, 0, 0)).isCancelled());
    }
}
