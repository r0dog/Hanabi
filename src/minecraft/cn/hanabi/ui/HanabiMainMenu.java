package cn.hanabi.ui;

import cn.hanabi.Hanabi;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;

/** Presentation for GuiMainMenu. Vanilla owns the world, demo and navigation actions. */
public final class HanabiMainMenu {
    public static final int MODULES = 14;
    public static final int ACCOUNTS = 15;
    private static final ResourceLocation AVATAR = new ResourceLocation("hanabi:textures/menu/avatar.png");
    private static final ResourceLocation ACTIONS = new ResourceLocation("hanabi:textures/menu/actions.png");

    private HanabiMainMenu() {}

    public static void addButtons(Minecraft mc, List<GuiButton> buttons, int width, int height) {
        boolean demo = mc.isDemo();
        int[] ids = {demo ? 11 : 1, demo ? 12 : 2, MODULES, 0, 4};
        String[] labels = {demo ? "menu.playdemo" : "menu.singleplayer",
                demo ? "menu.resetdemo" : "menu.multiplayer", "hanabi.modules", "menu.options", "menu.quit"};
        int gap = Math.min(70, (width - 12) / ids.length);
        int size = Math.min(60, gap - 6);
        float pixel = (float) (new ScaledResolution(mc).getScaledWidth_double() / mc.displayWidth);
        for (int i = 0; i < ids.length; i++) {
            int x = width / 2 - Math.min(10, Math.max(0, (width - 5 * gap) / 2)) + (i - 2) * gap - size / 2;
            CircleButton button =
                    new CircleButton(ids[i], x, (height - size) / 2, size, i, I18n.format(labels[i]), pixel);
            if (ids[i] == 12)
                button.enabled = mc.getSaveLoader().getWorldInfo("Demo_World") != null;
            buttons.add(button);
        }
        buttons.add(new AccountButton(mc, width));
    }

    public static void drawBackground(Minecraft mc, int width, int height) {
        HanabiUi.lake(mc, width, height);
    }

    public static void drawBrand(Minecraft mc, int width, int height) {
        HanabiUi.text(mc, Hanabi.TITLE, 2, height - 12, 10, 0xffffffff, false);
    }

    private static final class AccountButton extends GuiButton {
        private final String welcome;

        AccountButton(Minecraft mc, int screenWidth) {
            super(ACCOUNTS, 0, 7, 0, 36, I18n.format("hanabi.accounts.title"));
            welcome = I18n.format("hanabi.welcome", mc.getSession().getUsername());
            width = 48 + (int) Math.ceil(Math.max(HanabiUi.width(mc, welcome, 10), HanabiUi.width(mc, displayString, 9)));
            xPosition = screenWidth - 10 - width;
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            int right = xPosition + width;
            hovered = mouseX >= xPosition && mouseX < right && mouseY >= yPosition && mouseY < yPosition + height;
            HanabiUi.image(mc, AVATAR, right - 36, 9, 32, 32, 0, 0, 252, 252, 252, 252);
            HanabiUi.text(mc, welcome, right - 45 - HanabiUi.width(mc, welcome, 10), 13, 10, 0xffffffff, true);
            HanabiUi.text(mc, displayString, right - 45 - HanabiUi.width(mc, displayString, 9), 27, 9,
                    hovered ? 0xffffffff : 0xffd7e4ee, true);
        }
    }

    private static final class CircleButton extends GuiButton {
        private final int icon;
        private final int diameter;
        private final Animation hover = new Animation(0);
        private final float pixel;

        CircleButton(int id, int x, int y, int size, int icon, String label, float pixel) {
            super(id, x - 2, y - 2, size + 4, size + 4, label);
            this.icon = icon;
            this.diameter = size;
            this.pixel = pixel;
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            hovered = mouseX >= xPosition && mouseX < xPosition + width && mouseY >= yPosition
                    && mouseY < yPosition + height;
            float focus = hover.update(
                    hovered ? 1 : 0, mc.getHanabi().animations().halfLife(40), mc.getHanabi().animate());
            int cx = xPosition + width / 2, cy = yPosition + height / 2;
            GlStateManager.pushMatrix();
            GlStateManager.translate(0, -10f * focus, 0);
            HanabiUi.whiteDisc(cx, cy, diameter / 2f, pixel);
            int glyph = Math.round(diameter * .53f);
            HanabiUi.image(
                    mc, ACTIONS, cx - glyph / 2, cy - glyph / 2, glyph, glyph, icon * 96, 0, 96, 96, 480, 96);
            GlStateManager.popMatrix();
            int alpha = Math.round(focus * 255);
            if (alpha >= 4) {
                HanabiUi.centered(
                        mc, displayString, cx, cy + diameter / 2f + 10.5f, 11, (alpha / 3 << 24) | 0x202026, false);
                HanabiUi.centered(mc, displayString, cx, cy + diameter / 2f + 10, 11,
                        (alpha << 24) | (enabled ? 0xffffff : 0xbfc1c5), false);
            }
        }
    }
}
