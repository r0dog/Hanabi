package cn.hanabi.ui;

import cn.hanabi.module.ClickGuiModule;
import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ModuleSelection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

final class ModulePicker implements SettingsPage {
    private static final int ROW = 19;
    private final Minecraft mc;
    private final ModuleSelection selected;
    private final EditField search;
    private final List<ClientModule> matches = new ArrayList<>();
    private final int limit;
    private int x, y, width, offset, pixels;
    private final ScrollMotion smooth = new ScrollMotion();

    ModulePicker(Minecraft mc, ModuleSelection selected, int limit) {
        this.mc = mc;
        this.selected = selected;
        this.limit = limit;
        search = new EditField(mc, "", 80, true);
        filter();
    }

    private void filter() {
        String query = search.text().trim().toLowerCase(Locale.ROOT);
        matches.clear();
        for (ClientModule module : mc.getHanabi().modules().all()) {
            if (!(module instanceof ClickGuiModule) && (module.id.contains(query) ||
                    ModulePanel.label(module).toLowerCase(Locale.ROOT).contains(query))) matches.add(module);
        }
        matches.sort(Comparator.comparing(ModulePanel::label, String.CASE_INSENSITIVE_ORDER));
        offset = 0;
        smooth.reset();
    }

    private int shown() { return Math.min(limit, matches.size()); }

    public void draw(GuiSpace space, int x, int y, int width, int mx, int my) {
        this.x = x + 16;
        this.y = y + 40;
        this.width = width;
        ControlStyle skin = ControlStyle.of(mc);
        search.draw(space, this.x, this.y, width, 22, I18n.format("hanabi.search"), mx, my);
        pixels = mc.getHanabi().clickGui().modern() || mc.getHanabi().clickGui().glass() ? smooth.offset(matches.size()*ROW,shown()*ROW) : offset*ROW;
        space.clip(this.x,this.y+27,width,shown()*ROW);
        try {
            for (int i = Math.max(0,pixels/ROW); i<matches.size(); i++) {
                ClientModule module = matches.get(i);
                int top = this.y + 27 + i * ROW - pixels;
                if (top >= this.y+27+shown()*ROW) break;
                boolean on = selected.get().contains(module.id);
                boolean hover = mx >= this.x && mx < this.x + width && my >= top && my < top + ROW;
                skin.field(mc, this.x, top, width, ROW - 1, hover ? 1 : 0, on ? 1 : 0);
                skin.fittedLabel(mc, ModulePanel.label(module), this.x + 7, top + 9, 10, width - 28, -1);
                if (on) UiIcon.CHECK.draw(mc, this.x + width - 17, top + 3, 12, skin.accent);
            }
        } finally { space.unclip(); }
        skin.fittedLabel(mc, I18n.format("hanabi.selected", selected.get().size(), matches.size()),
                this.x, this.y + 36 + shown() * ROW, 9, width, 0xffc4ccd2);
    }

    public int bodyHeight() { return 57 + shown() * ROW; }
    public boolean focused() { return search.focused(); }
    public void blur() { search.focus(false); }
    public void click(int mx, int my, int button) {
        if (button != 0) return;
        boolean inside = mx >= x && mx < x + width;
        if (inside && my >= y && my < y + 22) {
            search.click(mx, x);
            return;
        }
        blur();
        int dy = my - y - 27;
        if (inside && dy >= 0 && dy < shown() * ROW) {
            if (dy+pixels < 0 || (dy+pixels)/ROW >= matches.size()) return;
            selected.toggle(matches.get((dy+pixels)/ROW).id);
            mc.getHanabi().config().save();
        }
    }

    public boolean key(char ch, int code) {
        String before = search.text();
        if (!search.key(ch, code)) return false;
        if (!before.equals(search.text())) filter();
        return true;
    }

    public void smoothScroll(double delta) { smooth.wheel(delta,ROW); }
    public void scroll(int delta) {
        offset = Math.max(0, Math.min(Math.max(0, matches.size() - limit), offset + delta));
    }

    public boolean wheel(int mx, int my, int delta) {
        if (mx < x || mx >= x + width || my < y + 27 || my >= y + 27 + shown() * ROW) return false;
        int previous = offset;
        scroll(delta);
        return previous != offset;
    }
}
