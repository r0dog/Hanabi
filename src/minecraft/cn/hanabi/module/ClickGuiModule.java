package cn.hanabi.module;

import cn.hanabi.ui.ClickGui;
import cn.hanabi.ui.GlassClickGui;
import cn.hanabi.ui.ModernClickGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/** A launcher with persisted presentation settings. Its active state follows the open screen. */
public final class ClickGuiModule extends ClientModule {
    public final Setting.Mode mode;
    /** How the liquid glass interface draws its panels: clear with a light frost, heavily frosted, or opaque. */
    public final Setting.Mode material;
    public final Setting.Option searchBar, blur;
    public final Setting.Slider sheetOpacity;
    public final Setting.Slider panelOpacity;
    public final Setting.Option inline;
    public final Setting.Slider cardWidth, cardOpacity;

    public ClickGuiModule() {
        super("click_gui", Category.RENDER, false, 54); // MCP right Shift
        mode = setting(new Setting.Mode("mode", "glass", "glass", "modern", "classic", "azureware"));
        material = setting("general", new Setting.Mode("window_material", "liquid", "liquid", "frosted", "solid"), this::glass);
        searchBar = setting("classic", new Setting.Option("module_search", true), () -> "classic".equals(mode.get()));
        blur = setting("classic", new Setting.Option("blur", true), () -> "classic".equals(mode.get()));
        sheetOpacity = setting("classic", new Setting.Slider("sheet_opacity", 30, 95, 5, 75), () -> "classic".equals(mode.get()));
        panelOpacity = setting("classic", new Setting.Slider("panel_opacity", 15, 90, 1, 24), () -> "classic".equals(mode.get()));
        inline = setting("azureware", new Setting.Option("inline_controls", false), this::azure);
        cardWidth = setting("azureware", new Setting.Slider("card_width", 180, 300, 2, 224), this::azure);
        cardOpacity = setting("azureware", new Setting.Slider("card_opacity", 35, 85, 1, 60), this::azure);
    }

    private ModernClickGui modernScreen;

    public ModernClickGui interfaceScreen(Minecraft mc) {
        if (modernScreen == null) modernScreen = new ModernClickGui(mc);
        return modernScreen;
    }

    public boolean modern() { return "modern".equals(mode.get()); }
    public boolean glass() { return "glass".equals(mode.get()); }

    public boolean azure() {
        return "azureware".equals(mode.get());
    }

    public void open(Minecraft mc, GuiScreen parent) {
        if (glass()) { if (!(mc.currentScreen instanceof GlassClickGui)) mc.displayGuiScreen(new GlassClickGui(mc, parent)); }
        else if (modern()) { if (!(mc.currentScreen instanceof ModernClickGui)) interfaceScreen(mc).open(parent); }
        else if (!(mc.currentScreen instanceof ClickGui)) {
            mc.displayGuiScreen(new ClickGui(parent));
        }
    }
}
