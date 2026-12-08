package cn.hanabi.ui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;

/** The pause menu: the world or server you are in, and the game menu's actions down the left. */
public final class GlassPause extends GlassMenuPage {
    private final GuiIngameMenu menu;
    private final List<String> labels = new ArrayList<>();
    private final List<int[]> items = new ArrayList<>();

    public GlassPause(Minecraft mc, GuiIngameMenu menu) {
        super(mc);
        this.menu = menu;
        host = menu;
        boolean local = mc.isIntegratedServerRunning();
        add("Back to Game", Glass.PLAY, 4);
        add("Options", Glass.SLIDERS, 0);
        add("Statistics", Glass.CHART, 6);
        add("Achievements", Glass.TROPHY, 5);
        if (mc.isSingleplayer() && !mc.getIntegratedServer().getPublic()) add("Open to LAN", Glass.GLOBE, 7);
        add(local ? "Save and Quit" : "Disconnect", Glass.POWER, 1);
    }

    private void add(String label, int icon, int id) {
        labels.add(label);
        items.add(new int[]{icon, id});
    }

    public static boolean active(Minecraft mc) {
        return GlassMainMenu.active(mc);
    }

    public void draw() { frame(); }
    public void mouse(int button) { click(button); }
    public void letGo(int button) { release(button); }
    public boolean typed(char ch, int code) { return key(ch, code); }

    @Override int count() { return labels.size(); }
    @Override String label(int index) { return labels.get(index); }
    @Override int icon(int index) { return items.get(index)[0]; }
    @Override void run(int index) { menu.run(items.get(index)[1]); }

    @Override
    void paint() {
        float top = top();
        String name, kind;
        if (mc.isIntegratedServerRunning()) {
            name = mc.getIntegratedServer().getWorldName();
            kind = mc.getIntegratedServer().getPublic() ? "Open to LAN" : "Singleplayer";
        } else {
            name = mc.getCurrentServerData() != null ? mc.getCurrentServerData().serverName : "";
            kind = "Multiplayer";
        }
        if (name == null || name.trim().isEmpty()) name = kind;
        Glass.text(mc, Glass.fit(mc, name, 30, Glass.BOLD, 520), X + 22, top + 14, 30, Glass.INK, Glass.BOLD);
        if (!name.equals(kind)) Glass.text(mc, kind, X + 22, top + 42, 13, Glass.MUTED, Glass.REGULAR);
        column(top + 66.8f);
    }
}
