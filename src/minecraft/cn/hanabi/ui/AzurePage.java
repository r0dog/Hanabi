package cn.hanabi.ui;

import cn.hanabi.module.ClientModule;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;

/** A fixed navigation strip above a vertically scrolling grid of independent module cards. */
final class AzurePage {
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
            draw(mc, x, y, w, h, 1);
        }
        void draw(Minecraft mc, int x, int y, int w, int h, float alpha) {
            if (w > 0 && h > 0 && alpha > .002f)
                HanabiUi.image(mc, texture, x, y, w, h, 0, 0, 1, 1, 1, 1, alpha);
        }
    }
    static final int CONTENT_TOP = 54;
    private static final int MARGIN = 14, GAP = 12, TAB_Y = 10, TAB_H = 30, TAB_W = 77;
    private static final ClientModule.Category[] TABS = {ClientModule.Category.COMBAT, ClientModule.Category.MOVEMENT,
            ClientModule.Category.RENDER, ClientModule.Category.PLAYER, ClientModule.Category.WORLD};
    private static final UiIcon[] ICONS = {UiIcon.SWORDS, UiIcon.FOOTPRINTS, UiIcon.EYE, UiIcon.USER, UiIcon.GLOBE};

    private final Minecraft mc;
    private final Map<ClientModule.Category, List<AzureCard>> categories = new EnumMap<>(ClientModule.Category.class);
    private final Animation tabMotion = new Animation(2), scrollMotion = new Animation(0);
    private int tab = 2, preferredWidth, viewport;
    private float scroll, drawnScroll, maxScroll, thumbTop, thumbHeight, grab;
    private float[] bottoms = {};
    private boolean draggingBar;
    private AzureCard active;
    private GuiSpace space;

    AzurePage(Minecraft mc, KeybindControl keybind, ModeCombo combo) {
        this.mc = mc;
        for (ClientModule.Category category : TABS) categories.put(category, new ArrayList<>());
        for (ClientModule.Category category : TABS)
            for (ClientModule module : ModuleFamilies.category(mc.getHanabi().modules(), category, null))
                categories.get(category).add(new AzureCard(mc, module, keybind, combo));
    }

    private List<AzureCard> cards() { return categories.get(TABS[tab]); }

    void layout(GuiSpace space) {
        this.space = space;
        viewport = Math.max(1, space.h - CONTENT_TOP - MARGIN);
        if (active == null || !active.changingWidth()) preferredWidth = mc.getHanabi().clickGui().cardWidth.get().intValue();
        int available = space.w - 2 * MARGIN - 5;
        int columns = Math.max(1, Math.min(cards().size(), Math.min((available + GAP) / (180 + GAP),
                Math.round((available + GAP) / (float)(preferredWidth + GAP)))));
        int width = Math.min(preferredWidth, (available - (columns - 1) * GAP) / columns);
        if (bottoms.length != columns) bottoms = new float[columns];
        Arrays.fill(bottoms, 0);
        float end = 0;
        for (int i = 0; i < cards().size(); i++) {
            AzureCard card = cards().get(i);
            int column = i % columns;
            card.x = MARGIN + column * (width + GAP);
            card.top = bottoms[column];
            card.measure(width, viewport);
            end = Math.max(end, card.top + card.height);
            bottoms[column] = card.top + card.height + GAP;
        }
        maxScroll = Math.max(0, end - viewport);
        if (active != null) scroll = active.revealTarget(scroll, viewport);
        scroll = clamp(scroll);
        drawnScroll = Math.min(maxScroll, scrollMotion.toward(mc, scroll, draggingBar ? 0 : 32));
        thumbHeight = Math.max(22, viewport * viewport / Math.max(viewport, end));
        thumbTop = CONTENT_TOP + (maxScroll == 0 ? 0 : drawnScroll * (viewport - thumbHeight) / maxScroll);
    }

    private float clamp(float y) { return Math.max(0, Math.min(maxScroll, y)); }
    private float y(AzureCard card) { return CONTENT_TOP + card.top - drawnScroll; }
    private AzureCard at(int mx, int my) {
        if (my < CONTENT_TOP || my >= CONTENT_TOP + viewport) return null;
        for (AzureCard card : cards())
            if (mx >= card.x && mx < card.x + card.width && my >= y(card) && my < y(card) + card.height) return card;
        return null;
    }

    void draw(GuiSpace space, int mx, int my) {
        layout(space);
        Skin.BACKGROUND.draw(mc, 0, 0, space.w, space.h, .8f);
        space.clip(0, CONTENT_TOP, space.w, viewport);
        try {
            for (AzureCard card : cards()) {
                float y = y(card);
                if (y + card.height <= CONTENT_TOP || y >= CONTENT_TOP + viewport) continue;
                boolean inside = my >= CONTENT_TOP && my < CONTENT_TOP + viewport;
                card.draw(space, y, inside ? mx - card.x : -1, (int)Math.floor(my - y));
            }
        } finally { space.unclip(); }
        if (maxScroll > 0) {
            HanabiUi.rounded(space.w - 7, CONTENT_TOP, 2, viewport, 0, 0x67071220);
            HanabiUi.rounded(space.w - 7, thumbTop, 2, thumbHeight, 0, 0xc795afc5);
        }
        Skin.NAVIBAR_NO.draw(mc, MARGIN, TAB_Y, TAB_W * TABS.length, TAB_H);
        float selection = tabMotion.toward(mc, tab, 34) * TAB_W;
        space.translate(selection, 0);
        Skin.NAVIBAR_YES.draw(mc, MARGIN, TAB_Y, TAB_W, TAB_H);
        space.translate(-selection, 0);
        for (int i = 0; i < TABS.length; i++) {
            String label = I18n.format(TABS[i].translationKey);
            float left = MARGIN + i * TAB_W + (TAB_W - 17 - ControlStyle.AZURE.width(mc, label, 11)) / 2;
            int color = i == tab ? -1 : 0xffcedae5;
            ICONS[i].draw(mc, left, TAB_Y + 9, 12, color);
            ControlStyle.AZURE.label(mc, label, left + 17, TAB_Y + TAB_H * .5f, 11, color, false);
        }
    }

    void click(int mx, int my, int button) {
        if (active != null) active.cancelReveal();
        if (button == 0 && my >= TAB_Y && my < TAB_Y + TAB_H && mx >= MARGIN && mx < MARGIN + TAB_W * TABS.length) {
            int next = (mx - MARGIN) / TAB_W;
            if (next != tab) {
                if (active != null) active.blur();
                UiTransition.region(mc, space, 0, CONTENT_TOP, space.w, viewport);
                active = null;
                tab = next;
                scroll = 0;
                scrollMotion.update(0, 0, false);
                layout(space);
            }
            return;
        }
        if (button == 0 && maxScroll > 0 && mx >= space.w - 12 && my >= CONTENT_TOP && my < CONTENT_TOP + viewport) {
            draggingBar = true;
            grab = my >= thumbTop && my < thumbTop + thumbHeight ? my - thumbTop : thumbHeight / 2;
            move(mx, my);
            return;
        }
        AzureCard card = at(mx, my);
        if (active != null && active != card) active.blur();
        active = card;
        if (card != null) card.click(mx - card.x, (int)Math.floor(my - y(card)), button);
    }

    void move(float mx, float my) {
        if (draggingBar) scroll = clamp((my - CONTENT_TOP - grab) * maxScroll / Math.max(1, viewport - thumbHeight));
        else if (active != null) active.move((int)Math.floor(mx - active.x), (int)Math.floor(my - y(active)));
    }
    void release() {
        draggingBar = false;
        if (active != null) active.release();
    }
    void scroll(int mx, int my, int delta) {
        if (active != null) active.cancelReveal();
        AzureCard under = at(mx, my);
        if (under == null || !under.wheel(mx - under.x, (int)Math.floor(my - y(under)), delta))
            scroll = clamp(scroll + delta * 38);
    }
    boolean editing() { return active != null && active.focused(); }
    boolean key(char ch, int key) {
        if (active != null && active.key(ch, key)) return true;
        if (editing() || maxScroll <= 0) return false;
        if (key == 201 || key == 209 || key == 199 || key == 207) {
            if (active != null) active.cancelReveal();
            scroll = key == 199 ? 0 : key == 207 ? maxScroll : clamp(scroll + (key == 201 ? -1 : 1) * viewport * .85f);
            return true;
        }
        return false;
    }
}
