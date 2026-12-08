package cn.hanabi.ui;

import cn.hanabi.module.ClientModule;
import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.boss.BossStatus;

/** Each priority owns its display time, so frequent switch feedback cannot displace a health warning. */
public final class Notifications extends ClientModule {
    private final Setting.Option skyResults = setting(new Setting.Option("sky_results", true));
    private final Setting.Option bedStatus = setting(new Setting.Option("bed_status", true));
    private final MatchFeedback matches = new MatchFeedback();

    public void matchMessage(Minecraft mc, net.minecraft.util.IChatComponent component, byte type) {
        if (isEnabled()) matches.message(mc, component, type, skyResults.get(), bedStatus.get());
    }

    @Override protected void renderHud(Minecraft mc) {
        matches.draw(mc, skyResults.get(), bedStatus.get());
    }
    private final Setting.Option warnings = setting(new Setting.Option("health_alerts", true));
    private final Setting.Option locations = setting(new Setting.Option("world_notices", true));
    private final Setting.Option switches = setting(new Setting.Option("switch_notices", true));
    private final Banner warning = new Banner(4400), location = new Banner(3000), feedback = new Banner(1650);
    private final Banner replay = new Banner(3000);
    private String actionTitle, actionDetail;
    private WorldClient world;

    public void action(String title, String detail) {
        if (!isEnabled()) return;
        actionTitle=title; actionDetail=detail;
        replay.show(Minecraft.getSystemTime());
    }
    private boolean lowHealth, switchedOn;
    private ClientModule switched;
    private String dimension;

    private static final class Banner {
        private static final int IN = 200, OUT = 230;
        final int duration;
        long start, end;
        Banner(int duration) { this.duration = duration; }

        void show(long now) {
            // Replacing feedback keeps the current opacity, including when reversing a fade-out.
            float progress = fraction(now);
            start = now - Math.round(IN * progress);
            end = now + duration;
        }

        float fraction(long now) {
            if (now >= end) return 0;
            return Math.max(0, Math.min(1, Math.min((now - start) / (float) IN, (end - now) / (float) OUT)));
        }

        float opacity(long now) {
            float t = fraction(now);
            return t * t * (3 - 2 * t);
        }

        void dismiss(long now) {
            if (now < end) end = Math.min(end, now + Math.round(OUT * fraction(now)));
        }
    }

    public Notifications() {
        super("notifications", Category.RENDER, true);
    }

    @Override
    protected void onDisable() {
        replay.end = warning.end = location.end = feedback.end = 0;
        lowHealth = false;
    }

    public void moduleChanged(ClientModule module) {
        if (!isEnabled() || !switches.get() || module == this) return;
        switched = module;
        switchedOn = module.isEnabled();
        GlassHud.toast(module);
        feedback.show(Minecraft.getSystemTime());
    }

    public void tick(Minecraft mc) {
        matches.sync(mc);
        WorldClient current = mc.thePlayer == null ? null : mc.theWorld;
        long now = Minecraft.getSystemTime();
        if (world != current) {
            world = current;
            if (current == null) replay.end = 0;
            warning.end = location.end = feedback.end = 0;
            lowHealth = false;
            if (world != null && isEnabled() && locations.get()) {
                int id = world.provider.getDimensionId();
                dimension = id == 0 || id == -1 || id == 1 ? I18n.format("hanabi.dimension." + id)
                        : world.provider.getDimensionName();
                location.show(now);
            }
        }
        if (current == null || !isEnabled()) return;
        float health = mc.thePlayer.getHealth();
        float max = mc.thePlayer.getMaxHealth();
        if (!warnings.get() || health <= 0 || health > max * .35f ||
                mc.thePlayer.capabilities.disableDamage || mc.thePlayer.isSpectator()) {
            lowHealth = false;
            warning.dismiss(now);
        } else if (!lowHealth && health <= max * .25f) {
            lowHealth = true;
            warning.show(now);
        }
    }

    /** Returns the first free y in the upper right column, including its animated clearance. */
    public float draw(Minecraft mc, ScaledResolution res, int top, int rightLimit) {
        if (!isEnabled()) return top;
        int w = res.getScaledWidth(), h = res.getScaledHeight();
        long now = Minecraft.getSystemTime();
        float alert = warning.opacity(now), context = location.opacity(now);
        if (alert > .025f && warnings.get()) drawWarning(mc, w, h, top, alert);
        float replayOpacity = replay.opacity(now);
        boolean replaying = replayOpacity > .025f;
        if (replaying) context = replayOpacity;
        else if (context <= .025f || !locations.get()) return top;
        int y = Math.max(6, top);
        // Compact sidebars (e.g. a full vanilla scoreboard) can leave room for just one line.
        int height = rightLimit - y >= (mc.getHanabi().hud.isEnabled() ? 46 : 28) ? 28 : 15;
        if (rightLimit - y < height) return top;
        int maxWidth = Math.max(36, (int) (w * .30f) - 7);
        if (GlassHud.active(mc))
            return GlassHud.banner(mc, replaying ? Glass.en(actionTitle) : dimension,
                    replaying ? actionDetail : Glass.en("hanabi.notice.world"), y, rightLimit, context);
        String name = replaying ? I18n.format(actionTitle) : dimension;
        String caption = replaying ? actionDetail : I18n.format("hanabi.notice.world");
        name = HanabiUi.fit(mc, name, 10, maxWidth - 26);
        caption = HanabiUi.fit(mc, caption, 8, maxWidth - 26);
        float width = 26 + Math.max(HanabiUi.width(mc, name, 10), height == 28 ? HanabiUi.width(mc, caption, 8) : 0);
        float x = w - 7 - width + (1 - context) * 12;
        float cardY = y - (1 - context) * (height + 4);
        GuiSpace clip = new GuiSpace(mc, w, h, 1);
        clip.clip(0, y, w, height);
        try {
            HanabiUi.rounded(x, cardY, width, height, 3, HanabiUi.alpha(0xb8000000, context));
            HanabiUi.rounded(x, cardY + 3, 1.5f, height - 6, .75f, HanabiUi.alpha(0xff9eb8ca, context));
            UiIcon.GLOBE.draw(mc, x + 6, cardY + (height - 11) * .5f, 11, HanabiUi.alpha(0xffd8e7f1, context));
            if (height == 28)
                ControlStyle.CLASSIC.label(mc, caption, x + 21, cardY + 8, 8, HanabiUi.alpha(0xffb6c1cc, context), false);
            ControlStyle.CLASSIC.label(mc, name, x + 21, cardY + (height == 28 ? 19 : 7.5f),
                    10, HanabiUi.alpha(-1, context), false);
        } finally {
            clip.unclip();
        }
        return cardY + height + 4;
    }

    private void drawWarning(Minecraft mc, int w, int h, int top, float p) {
        if (GlassHud.active(mc)) {
            GlassHud.warning(mc, Glass.en("hanabi.notice.low_health"), Math.max(top, BossStatus.statusBarTime > 0 ? 24 : 7), p);
            return;
        }
        String label = HanabiUi.fit(mc, I18n.format("hanabi.notice.low_health"), 11, w * .37f - 28);
        float width = 28 + HanabiUi.width(mc, label, 11);
        float x = (w - width) * .5f;
        int reserved = Math.max(top, BossStatus.statusBarTime > 0 ? 24 : 7);
        float y = Math.max(reserved, Math.min(42, h * .10f) - 7 * (1 - p));
        HanabiUi.rounded(x, y, width, 21, 10.5f, HanabiUi.alpha(0xc6000000, p));
        UiIcon.ACTIVITY.draw(mc, x + 7, y + 4.5f, 12, HanabiUi.alpha(0xffffae98, p));
        ControlStyle.CLASSIC.label(mc, label, x + 22, y + 10.5f, 11, HanabiUi.alpha(-1, p), false);
    }

    public void drawFeedback(Minecraft mc, int w, int h) {
        if (GlassHud.active(mc)) {
            if (isEnabled() && switches.get()) GlassHud.toastFrame(mc);
            return;
        }
        float p = feedback.opacity(Minecraft.getSystemTime());
        if (!isEnabled() || !switches.get() || p <= .025f) return;
        String state = I18n.format(switchedOn ? "hanabi.notice.on" : "hanabi.notice.off");
        float stateWidth = HanabiUi.width(mc, state, 9);
        String name = HanabiUi.fit(mc, ModulePanel.label(switched), 10, w * .44f - stateWidth - 36);
        float nameWidth = HanabiUi.width(mc, name, 10);
        float width = 32 + nameWidth + stateWidth;
        float y = h - (mc.currentScreen instanceof net.minecraft.client.gui.GuiChat ? 36 : 26) + 7 * (1 - p);
        float x = w - 7 - width;
        if (!(mc.currentScreen instanceof ClickGui)) {
            x = Math.max(5, mc.getHanabi().hud.feedbackRight(y) - width);
            if (x < w * .5f + 94 && x + width > w * .5f - 94) {
                y = h - 67 + 7 * (1 - p);
                x = Math.max(5, mc.getHanabi().hud.feedbackRight(y) - width);
            }
        }
        HanabiUi.rounded(x, y, width, 18, 4, HanabiUi.alpha(0xaa000000, p));
        (switchedOn ? UiIcon.CHECK : UiIcon.RESET).draw(mc, x + 5, y + 4, 10, HanabiUi.alpha(-1, p));
        ControlStyle.CLASSIC.label(mc, name, x + 18, y + 9, 10, HanabiUi.alpha(-1, p), false);
        HanabiUi.rounded(x + 23 + nameWidth, y + 5, 1, 8, 0, HanabiUi.alpha(0x64ffffff, p));
        ControlStyle.CLASSIC.label(mc, state, x + 27 + nameWidth, y + 9, 9, HanabiUi.alpha(0xffc0c8ce, p), false);
    }

}
