package cn.hanabi.module;

import cn.hanabi.ui.ClickGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/** A launcher with persisted presentation settings. Its active state follows the open screen. */
public final class ClickGuiModule extends ClientModule {
    public final Setting.Mode mode;
    public final Setting.Option searchBar, blur;
    public final Setting.Slider sheetOpacity;
    public final Setting.Slider panelOpacity;
    public final Setting.Option inline;
    public final Setting.Slider cardWidth, cardOpacity;

    public ClickGuiModule() {
        super("click_gui", Category.RENDER, false, 54); // MCP right Shift
        mode = setting(new Setting.Mode("mode", "classic", "classic", "azureware"));
        searchBar = setting("classic", new Setting.Option("module_search", true), () -> !azure());
        blur = setting("classic", new Setting.Option("blur", true), () -> !azure());
        sheetOpacity = setting("classic", new Setting.Slider("sheet_opacity", 30, 95, 5, 75), () -> !azure());
        panelOpacity = setting("classic", new Setting.Slider("panel_opacity", 15, 90, 1, 24), () -> !azure());
        inline = setting("azureware", new Setting.Option("inline_controls", true), this::azure);
        cardWidth = setting("azureware", new Setting.Slider("card_width", 180, 300, 2, 224), this::azure);
        cardOpacity = setting("azureware", new Setting.Slider("card_opacity", 35, 85, 1, 60), this::azure);
    }

    public boolean azure() {
        return "azureware".equals(mode.get());
    }

    public void open(Minecraft mc, GuiScreen parent) {
        if (!(mc.currentScreen instanceof ClickGui)) {
            mc.displayGuiScreen(new ClickGui(parent));
        }
    }
}
