package cn.hanabi.ui;

import cn.hanabi.module.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;

/** AzureWare uses top tabs, a horizontally scrolling card layout, and compact inline controls. */
final class AzurePage extends Gui {
    enum Skin {
        BACKGROUND,
        NAVIBAR_NO,
        NAVIBAR_YES,
        MOD_ENABLE_BG,
        MOD_DISABLE_BG,
        MOD_ENABLE_BUTTON,
        MOD_DISABLE_BUTTON,
        VALUE_BOOLEAN_TRUE,
        VALUE_BOOLEAN_FALSE,
        VALUE_MENU;
        private final ResourceLocation texture = new ResourceLocation(
                "hanabi:textures/azureware/" + name().toLowerCase(java.util.Locale.ROOT) + ".png");
        void draw(Minecraft mc, int x, int y, int w, int h) {
            if (w > 0 && h > 0)
                HanabiUi.image(mc, texture, x, y, w, h, 0, 0, 1, 1, 1, 1);
        }
    }
    private static final ClientModule.Category[] TABS = {ClientModule.Category.COMBAT,
            ClientModule.Category.MOVEMENT, ClientModule.Category.RENDER, ClientModule.Category.PLAYER,
            ClientModule.Category.WORLD};
    private final Minecraft mc;
    private final Consumer<ClientModule> edit;
    private final List<Card> cards = new ArrayList<>();
    private ClientModule.Category tab = ClientModule.Category.RENDER;
    private int offset, maxOffset;
    private Setting.Slider slider;
    private int trackStart;

    private static final class Card {
        final ClientModule module;
        final List<Setting<?>> visible = new ArrayList<>();
        int x, y, h;
        Card(ClientModule m) {
            module = m;
        }
    }
    AzurePage(Minecraft mc, Consumer<ClientModule> edit) {
        this.mc = mc;
        this.edit = edit;
    }
    void layout(GuiSpace space) {
        cards.clear();
        int x = 5, y = 47;
        for (ClientModule module : mc.getHanabi().modules().all())
            if (module.category == tab) {
                Card c = new Card(module);
                for (Setting<?> s : module.settings())
                    if (s.visible())
                        c.visible.add(s);
                c.h = 27 + c.visible.size() * 26;
                if (y > 47 && y + c.h > space.h - 12) {
                    x += 140;
                    y = 47;
                }
                c.x = x;
                c.y = y;
                cards.add(c);
                y += c.h + 7;
            }
        maxOffset = Math.max(0, x + 140 - space.w);
        offset = Math.min(offset, maxOffset);
    }
    void draw(GuiSpace space, int mx, int my) {
        Skin.BACKGROUND.draw(mc, 0, 0, space.w, space.h);
        Skin.NAVIBAR_NO.draw(mc, 5, 10, 355, 31);
        for (int i = 0; i < TABS.length; i++) {
            int l = 5 + 71 * i;
            if (TABS[i] == tab)
                Skin.NAVIBAR_YES.draw(mc, l, 10, 71, 31);
            String label = I18n.format(TABS[i].translationKey);
            text(label, l + 35, 19, 11, true);
        }
        for (Card c : cards) {
            int x = c.x - offset, y = c.y;
            Skin.NAVIBAR_NO.draw(mc, x, y, 130, c.h);
            text(ModulePanel.label(c.module), x + 7, y + 6, 11, false);
            int sw = x + 100;
            (c.module.isEnabled() ? Skin.MOD_ENABLE_BG : Skin.MOD_DISABLE_BG).draw(mc, sw, y + 5, 22, 11);
            (c.module.isEnabled() ? Skin.MOD_ENABLE_BUTTON : Skin.MOD_DISABLE_BUTTON)
                    .draw(mc, sw + (c.module.isEnabled() ? 11 : 0), y + 5, 11, 11);
            for (int i = 0; i < c.visible.size(); i++) {
                Setting<?> s = c.visible.get(i);
                int t = y + 24 + i * 26;
                text(SettingsEditor.title(s), x + (s instanceof Setting.Toggle ? 26 : 7), t, 9, false);
                if (s instanceof Setting.Toggle) {
                    boolean on = ((Setting.Toggle) s).get();
                    (on ? Skin.VALUE_BOOLEAN_TRUE : Skin.VALUE_BOOLEAN_FALSE).draw(mc, x + 10, t, 10, 10);
                } else if (s instanceof Setting.Slider) {
                    Setting.Slider a = (Setting.Slider) s;
                    text(a.formatted(), x + 91, t, 9, false);
                    Skin.VALUE_BOOLEAN_FALSE.draw(mc, x + 7, t + 15, 115, 2);
                    int fill = Math.round(115 * a.fraction());
                    Skin.VALUE_BOOLEAN_TRUE.draw(mc, x + 7, t + 15, fill, 2);
                    Skin.VALUE_BOOLEAN_TRUE.draw(mc, x + 5 + fill, t + 13, 6, 6);
                } else {
                    String value = s instanceof Setting.Choice ? SettingsEditor.choice(((Setting.Choice) s).get())
                            : s instanceof Setting.Text        ? ((Setting.Text) s).get()
                                                               : I18n.format("hanabi.edit");
                    Skin.VALUE_MENU.draw(mc, x + 7, t + 10, 115, 15);
                    space.clip(x + 10, t + 11, 108, 14);
                    try {
                        text(value, x + 11, t + 12, 9, false);
                    } finally {
                        space.unclip();
                    }
                }
            }
        }
    }
    private void text(String text, float x, float y, float size, boolean centered) {
        net.minecraft.client.font.harfbuzz.HarfBuzzFontRenderer font = mc.getAzureFont();
        if (font.isAvailable()) {
            font.drawString(
                    text, centered ? x - font.getStringWidth(text, size) / 2 : x, y, size, 0xffeeeeee, false);
        } else if (centered)
            HanabiUi.centered(mc, text, x, y, size, 0xffeeeeee, false);
        else
            HanabiUi.text(mc, text, x, y, size, 0xffeeeeee, false);
    }
    void click(GuiSpace space, int mx, int my, int button) {
        if (button == 0 && mx >= 5 && mx < 360 && my >= 10 && my < 41) {
            tab = TABS[(mx - 5) / 71];
            offset = 0;
            layout(space);
            return;
        }
        for (Card c : cards) {
            int dx = mx - c.x + offset, dy = my - c.y;
            if (dx < 0 || dx >= 130 || dy < 0 || dy >= c.h)
                continue;
            if (button == 1 || (button == 0 && dy < 23 && dx < 97)) {
                edit.accept(c.module);
                return;
            }
            if (button != 0)
                return;
            if (dy < 23)
                mc.getHanabi().modules().setEnabled(c.module.id, !c.module.isEnabled());
            else {
                int index = (dy - 24) / 26;
                if (index < 0 || index >= c.visible.size())
                    return;
                Setting<?> s = c.visible.get(index);
                if (s instanceof Setting.Toggle) {
                    Setting.Toggle a = (Setting.Toggle) s;
                    a.set(!a.get());
                } else if (s instanceof Setting.Slider) {
                    slider = (Setting.Slider) s;
                    trackStart = c.x - offset + 7;
                    move(mx);
                } else if (s instanceof Setting.Choice) {
                    Setting.Choice a = (Setting.Choice) s;
                    a.set(a.choices.get((a.choices.indexOf(a.get()) + 1) % a.choices.size()));
                } else {
                    edit.accept(c.module);
                    return;
                }
            }
            layout(space);
            if (slider == null)
                mc.getHanabi().config().save();
            return;
        }
    }
    void move(float mx) {
        if (slider != null)
            slider.set(slider.min + (slider.max - slider.min) * (mx - trackStart) / 115d);
    }
    void release(GuiSpace space) {
        if (slider != null) {
            slider = null;
            layout(space);
            mc.getHanabi().config().save();
        }
    }
    void scroll(int delta) {
        offset = Math.max(0, Math.min(maxOffset, offset + delta * 30));
    }
}
