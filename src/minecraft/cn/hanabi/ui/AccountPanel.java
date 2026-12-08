package cn.hanabi.ui;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;

/** Account controls use the same font metrics, sheet material and icons as ClickGUI. */
public final class AccountPanel {
    public enum Action { PRIMARY, SECONDARY, REMOVE, BACK, NEXT }
    public static final int CODE_HEIGHT = 48;

    private static final int INK = 0xfffaf9f7;
    private static final int MUTED = 0xffc2c3c7;
    private static final int GREEN = 0xffa2ddae;
    private final Minecraft mc;
    private static final ControlStyle STYLE = ControlStyle.CLASSIC;
    private final MenuBlur blur = new MenuBlur();

    public AccountPanel(Minecraft mc) {
        this.mc = mc;
    }

    private boolean glass() {
        return mc.getHanabi().clickGui().glass();
    }

    /**
     * Framebuffer pixels per layout unit with the liquid glass look, 0 without it. The sheet is laid
     * out in units where a row's name is 12 tall; this makes that the 16 design units the name of a
     * row has on the other glass pages, at any window size and whatever the game's GUI scale is.
     */
    public float unit() {
        return glass() ? Glass.scaleFor(mc) * 16 / 12f : 0;
    }

    public void frame(int sw, int sh, int x, int y, int w, int h, float ticks) {
        if (glass()) {
            GlassSkin.sheet(mc, sw, sh, x, y, w, h);
            Glass.fill(x + 14, y + 47, w - 28, .7f, 0, Glass.white(.1f));
            return;
        }
        HanabiUi.lake(mc, sw, sh);
        if (mc.getHanabi().clickGui().blur.get() && blur.prepare(mc)) blur.apply(mc, ticks);
        Gui.drawRect(0, 0, sw, sh, 0x2614181c);
        UiShape.box(x - 1, y + 3, w + 2, h, 9, 0x36000000, 0, 0);
        int alpha = (int)Math.round(mc.getHanabi().clickGui().sheetOpacity.get() * 2.55);
        UiShape.box(x, y, w, h, 8, alpha << 24 | 0x202022, 0x847f7d78, .8f);
        HanabiUi.rounded(x + 14, y + 47, w - 28, .7f, 0, 0x757e7b76);
    }

    public void heading(String title, String subtitle, int x, int y, int room) {
        if (glass()) {
            Glass.text(mc, Glass.fit(mc, title, 15, Glass.MEDIUM, room), x, y + 16, 15, Glass.INK, Glass.MEDIUM);
            Glass.text(mc, Glass.fit(mc, subtitle, 9.5f, Glass.REGULAR, room), x, y + 33, 9.5f, Glass.MUTED, Glass.REGULAR);
            return;
        }
        STYLE.fittedLabel(mc, title, x, y + 16, 16, room, INK);
        STYLE.fittedLabel(mc, subtitle, x, y + 34, 9.5f, room, MUTED);
    }

    public void centered(String text, int x, int centerY, float size) {
        if (glass()) {
            Glass.centered(mc, text, x, centerY, size, Glass.MUTED, Glass.REGULAR);
            return;
        }
        STYLE.label(mc, text, x, centerY, size, MUTED, true);
    }

    public List<String> lines(String text, int width) {
        if (text.isEmpty()) return Collections.emptyList();
        if (glass() && Glass.ready(mc)) return Arrays.asList(Glass.lines(mc, text, 10, width).split("\n"));
        if (STYLE.font(mc).isAvailable())
            return Arrays.asList(STYLE.font(mc).wrapToWidth(text, width, 10).split("\\n"));
        return mc.fontRendererObj.listFormattedStringToWidth(text, width);
    }

    public void notice(List<String> lines, int x, int y, int w) {
        if (lines.isEmpty()) return;
        if (glass()) {
            Glass.fill(x, y, w, lines.size() * 13 + 8, 9, 0x33ffb86b);
            int line = y + 10;
            for (String text : lines) {
                Glass.text(mc, text, x + 9, line, 10, 0xffffddbb, Glass.REGULAR);
                line += 13;
            }
            return;
        }
        UiShape.box(x, y, w, lines.size() * 13 + 8, STYLE.radius, 0xe5403027, 0xa5896950, .7f);
        int cy = y + 10;
        for (String line : lines) {
            STYLE.label(mc, line, x + 9, cy, 10, 0xffffddbb, false);
            cy += 13;
        }
    }

    public void deviceCode(String label, String code, int x, int y, int w, boolean hovered) {
        if (glass()) {
            UiShape.box(x, y, w, CODE_HEIGHT, 10, 0x47000000, Glass.white(hovered ? .4f : .12f), .6f);
            Glass.centered(mc, label, x + w / 2f, y + 11, 9, Glass.MUTED, Glass.REGULAR);
            Glass.centered(mc, code, x + w / 2f, y + 31, 19, Glass.INK, Glass.MEDIUM);
            return;
        }
        UiShape.box(x, y, w, CODE_HEIGHT, STYLE.radius, 0xa5202022, hovered ? STYLE.accent : STYLE.outline, .8f);
        STYLE.label(mc, label, x + w / 2f, y + 11, 9, MUTED, true);
        STYLE.label(mc, code, x + w / 2f, y + 32, 20, INK, true);
    }

    public GuiButton button(int id, int x, int y, int w, int h, String label, Action action) {
        return new GuiButton(id, x, y, w, h, label) {
            private final Animation hover = new Animation(0);

            @Override
            public void drawButton(Minecraft client, int mx, int my) {
                hovered = mousePressed(client, mx, my);
                float t = hover.toward(mc, hovered ? 1 : 0, 42);
                if (glass()) {
                    // Inside the card controls are flat; the one primary action is the light one.
                    boolean light = action == Action.PRIMARY;
                    float opacity = enabled ? 1 : .4f, middle = yPosition + height * .5f;
                    Glass.fill(xPosition, yPosition, width, height, height * .5f,
                            Glass.white((light ? .9f + .1f * t : .085f + .07f * t) * opacity));
                    if (action == Action.BACK || action == Action.NEXT) {
                        Glass.icon(mc, Glass.BACK, xPosition + (width - 13) * .5f, middle - 6.5f, 13,
                                Glass.alpha(ControlStyle.mix(Glass.MUTED, Glass.INK, t), opacity), action == Action.BACK ? 0 : 180);
                    } else {
                        int color = light ? Glass.DARK : action == Action.REMOVE ? 0xffff9a9a : Glass.INK;
                        Glass.centered(mc, Glass.fit(mc, displayString, 10, Glass.REGULAR, width - 10), xPosition + width * .5f, middle, 10,
                                Glass.alpha(color, opacity), light ? Glass.MEDIUM : Glass.REGULAR);
                    }
                    return;
                }
                int fill = STYLE.well, border = STYLE.outline, ink = INK;
                int over = 0xff474647;
                if (action == Action.PRIMARY) {
                    fill = STYLE.accent;
                    border = fill;
                    over = 0xfff9f3e8;
                    ink = 0xff262626;
                } else if (action == Action.REMOVE) {
                    ink = 0xffffc1b9;
                    over = 0xff633d3b;
                }
                float cy = yPosition + height * .5f;
                UiShape.box(xPosition, yPosition, width, height, STYLE.radius,
                        enabled ? ControlStyle.mix(fill, over, t) : 0x6656585c, border, .7f);
                if (action == Action.BACK || action == Action.NEXT) {
                    int color = enabled ? ink : 0xff74777c;
                    UiIcon.CHEVRON.draw(mc, xPosition + (width - 11) * .5f, cy - 5.5f, 11, color,
                            action == Action.BACK ? 180 : 0);
                } else {
                    STYLE.label(mc, displayString, xPosition + width * .5f, cy, 10, enabled ? ink : 0xffa4a5a8, true);
                }
            }
        };
    }

    public GuiButton row(int id, int x, int y, int w, String name, String source, String activeLabel,
                         UUID profile, String skinHash, boolean selected) {
        ResourceLocation face = skinHash == null
                ? (profile == null ? DefaultPlayerSkin.getDefaultSkinLegacy() : DefaultPlayerSkin.getDefaultSkin(profile))
                : mc.getSkinManager().loadSkin(new MinecraftProfileTexture("https://textures.minecraft.net/texture/" + skinHash,
                        Collections.emptyMap()), MinecraftProfileTexture.Type.SKIN);
        return new GuiButton(id, x, y, w, 37, name) {
            private final Animation hover = new Animation(0);

            @Override
            public void drawButton(Minecraft client, int mx, int my) {
                hovered = mousePressed(client, mx, my);
                float t = hover.toward(mc, hovered ? 1 : 0, 48);
                if (glass()) {
                    Glass.fill(xPosition, yPosition, width, height, 13, Glass.white(selected ? .12f : .055f * t));
                    HanabiUi.image(mc, face, xPosition + 10, yPosition + 8, 21, 21, 8, 8, 8, 8, 64, 64);
                    HanabiUi.image(mc, face, xPosition + 10, yPosition + 8, 21, 21, 40, 8, 8, 8, 64, 64);
                    float mark = activeLabel.isEmpty() ? 0 : Glass.width(mc, activeLabel, 9, Glass.REGULAR) + 17;
                    Glass.text(mc, Glass.fit(mc, displayString, 12, Glass.REGULAR, width - 55 - mark), xPosition + 42, yPosition + 12.5f, 12, Glass.INK, Glass.REGULAR);
                    Glass.text(mc, Glass.fit(mc, source, 9, Glass.REGULAR, width - 54), xPosition + 42, yPosition + 26, 9, Glass.MUTED, Glass.REGULAR);
                    if (mark > 0) {
                        float right = xPosition + width - 11;
                        Glass.icon(mc, Glass.CHECK, right - mark, yPosition + 13, 11, Glass.GOOD);
                        Glass.text(mc, activeLabel, right - mark + 15, yPosition + 18.5f, 9, Glass.GOOD, Glass.REGULAR);
                    }
                    return;
                }
                int fill = selected ? 0xdc484641 : STYLE.well;
                UiShape.box(xPosition, yPosition, width, height, STYLE.radius, ControlStyle.mix(fill,
                        0xf4504f4c, t * .65f), selected ? STYLE.accent : STYLE.outline, .8f);
                UiShape.box(xPosition + 9, yPosition + 6, 25, 25, 3, 0xff27282b, 0x66888782, .65f);
                HanabiUi.image(mc, face, xPosition + 12, yPosition + 9, 19, 19, 8, 8, 8, 8, 64, 64);
                HanabiUi.image(mc, face, xPosition + 12, yPosition + 9, 19, 19, 40, 8, 8, 8, 64, 64);
                int marker = activeLabel.isEmpty() ? 0 : (int)Math.ceil(STYLE.width(mc, activeLabel, 9)) + 17;
                STYLE.fittedLabel(mc, displayString, xPosition + 43, yPosition + 12, 12, width - 55 - marker, INK);
                STYLE.fittedLabel(mc, source, xPosition + 43, yPosition + 26, 9, width - 54, MUTED);
                if (marker > 0) {
                    int right = xPosition + width - 11;
                    UiIcon.CHECK.draw(mc, right - marker, yPosition + 13, 11, GREEN);
                    STYLE.label(mc, activeLabel, right - marker + 15, yPosition + 18.5f, 9, GREEN, false);
                }
            }
        };
    }

    public void close() {
        blur.close();
    }
}
