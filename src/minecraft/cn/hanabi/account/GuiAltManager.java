package cn.hanabi.account;

import cn.hanabi.platform.Mouse;
import cn.hanabi.platform.Platform;
import cn.hanabi.ui.AccountPanel;
import cn.hanabi.ui.AccountPanel.Action;
import com.mojang.util.UUIDTypeAdapter;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.Session;

public final class GuiAltManager extends GuiScreen {
    private enum Page { ACCOUNTS, LOGIN, REMOVE }

    private static final int BACK = 0, ADD = 1, USE = 2, REMOVE = 3, OPEN = 4, PREV = 6, NEXT = 7, ROW = 10;
    private static final int PAD = 14, TOP = 56, STEP = 41, FOOTER = 43;
    private final GuiScreen parent;
    private AccountStore store;
    private AccountPanel panel;
    private List<AccountStore.Account> accounts = Collections.emptyList();
    private List<String> notices = Collections.emptyList();
    private int selected, capacity, left, top, panelWidth, panelHeight, bodyEnd;
    private int lastRow = -1;
    private long lastClick;
    private Page page = Page.ACCOUNTS;
    private String message = "", loginSubtitle = "";
    private Thread worker;
    private int attempt;
    private MicrosoftLogin.Challenge challenge;
    private String copyFeedback;
    private long copyFeedbackUntil;
    private boolean readable;
    /** GUI units per layout unit. */
    private float zoom = 1;

    public GuiAltManager(GuiScreen parent) {
        this.parent = parent;
    }

    private static String tr(String key, Object... args) {
        return I18n.format("hanabi.accounts." + key, args);
    }

    @Override
    public void initGui() {
        if (panel == null) panel = new AccountPanel(mc);
        // With the liquid glass look the sheet uses that interface's scale, not the game's GUI scale:
        // the screen is measured in the sheet's own units, and drawing and the pointer follow.
        float unit = panel.unit();
        zoom = 1;
        if (unit > 0) {
            zoom = unit / new net.minecraft.client.gui.ScaledResolution(mc).getScaleFactor();
            width = (int) Math.ceil(mc.displayWidth / unit);
            height = (int) Math.ceil(mc.displayHeight / unit);
        }
        if (store == null) {
            store = new AccountStore(mc.mcDataDir.toPath().resolve("Hanabi"));
            reload();
            for (int i = 0; i < accounts.size(); i++)
                if (active(accounts.get(i))) selected = i + 1;
        }
        layout();
    }

    private void reload() {
        try {
            accounts = store.load();
            selected = Math.min(selected, accounts.size());
            readable = true;
        } catch (IOException failure) {
            accounts = Collections.emptyList();
            selected = 0;
            readable = false;
            message = tr("storage");
        }
    }

    private void layout() {
        buttonList.clear();
        panelWidth = Math.min(372, width - 16);
        left = (width - panelWidth) / 2;
        int inner = panelWidth - 2 * PAD;
        notices = panel.lines(message, inner - 18);
        int noticeHeight = notices.isEmpty() ? 0 : 14 + notices.size() * 13;
        int count = accounts.size() + 1;
        capacity = Math.max(1, Math.min(6, (height - 16 - TOP - FOOTER - noticeHeight) / STEP));
        int rows = Math.min(count, capacity);
        int bodyHeight = page == Page.ACCOUNTS ? rows * STEP : page == Page.LOGIN && challenge != null ? 75 : 51;
        panelHeight = TOP + bodyHeight + noticeHeight + FOOTER;
        top = (height - panelHeight) / 2;
        int x = left + PAD, y = top + TOP;
        int right = x + inner;
        bodyEnd = y + bodyHeight;
        int footer = top + panelHeight - 35;
        button(BACK, x, top + 10, 26, 26, I18n.format("gui.back"), Action.BACK);
        if (page == Page.ACCOUNTS) {
            int start = selected / capacity * capacity;
            if (count > capacity) {
                button(PREV, right - 68, top + 12, 18, 21, I18n.format("spectatorMenu.previous_page"), Action.BACK).enabled = start > 0;
                button(NEXT, right - 18, top + 12, 18, 21, I18n.format("spectatorMenu.next_page"), Action.NEXT).enabled = start + capacity < count;
            }
            for (int i = start; i < Math.min(count, start + capacity); i++) {
                Session launch = mc.getLaunchSession();
                AccountStore.Account a = i == 0 ? null : accounts.get(i - 1);
                String name = a == null ? launch.getUsername() : a.name;
                UUID profile = a == null ? launch.getProfile().getId() : UUIDTypeAdapter.fromString(a.id);
                boolean inUse = a == null ? mc.getSession() == launch : active(a);
                buttonList.add(panel.row(ROW + i, x, y + (i - start) * STEP, inner,
                        name, a == null ? tr("launcher") : "Microsoft", inUse ? tr("active") : "", profile,
                        a == null ? null : a.skinHash, i == selected));
            }
            boolean showUse = selected != 0 || mc.getSession() != mc.getLaunchSession();
            int addWidth = showUse ? Math.min(136, inner * 4 / 10) : inner;
            button(ADD, x, footer, addWidth, 24, tr("add"), Action.PRIMARY).enabled = readable;
            if (showUse) {
                int useX = x + addWidth + 5;
                int removeWidth = selected == 0 ? 0 : Math.min(66, inner / 5);
                int useWidth = right - useX - (removeWidth == 0 ? 0 : removeWidth + 5);
                String use = selected > 0 && active(selection()) ? tr("refresh") : tr("use");
                button(USE, useX, footer, useWidth, 24, use, Action.SECONDARY);
                if (removeWidth > 0) button(REMOVE, right - removeWidth, footer, removeWidth, 24, tr("remove"), Action.REMOVE);
            }
        } else if (page == Page.LOGIN && challenge != null) {
            button(OPEN, x, footer, inner, 24, tr("browser"), Action.PRIMARY);
        } else if (page == Page.REMOVE) {
            int half = (inner - 5) / 2;
            button(BACK, x, footer, half, 24, I18n.format("gui.cancel"), Action.SECONDARY);
            button(REMOVE, x + half + 5, footer, inner - half - 5, 24, tr("remove"), Action.REMOVE);
        } else {
            button(BACK, x, footer, inner, 24, I18n.format("gui.cancel"), Action.SECONDARY);
        }
    }

    private GuiButton button(int id, int x, int y, int w, int h, String label, Action action) {
        GuiButton result = panel.button(id, x, y, w, h, label, action);
        buttonList.add(result);
        return result;
    }

    private AccountStore.Account selection() {
        return selected == 0 ? null : accounts.get(selected - 1);
    }

    private boolean active(AccountStore.Account a) {
        return mc.getSession() != mc.getLaunchSession() && a.id.equals(mc.getSession().getPlayerID());
    }

    private void back() {
        if (page == Page.ACCOUNTS) mc.displayGuiScreen(parent);
        else {
            cancel();
            showAccounts("");
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id >= ROW) {
            int index = button.id - ROW;
            long now = System.nanoTime();
            boolean twice = index == lastRow && now - lastClick < 280_000_000L;
            select(index);
            lastRow = index;
            lastClick = now;
            if (twice) useSelected();
            return;
        }
        lastRow = -1;
        switch (button.id) {
            case BACK: back(); break;
            case USE: useSelected(); break;
            case ADD: begin(null); break;
            case PREV: select((selected / capacity - 1) * capacity); break;
            case NEXT: select((selected / capacity + 1) * capacity); break;
            case OPEN:
                if (!Platform.openURL(challenge.url)) {
                    message = tr("manual");
                    layout();
                }
                break;
            case REMOVE:
                if (page == Page.REMOVE) remove();
                else { page = Page.REMOVE; message = ""; layout(); }
                break;
            default: break;
        }
    }

    private void select(int index) {
        selected = Math.max(0, Math.min(index, accounts.size()));
        layout();
    }

    private void useSelected() {
        if (selected == 0) {
            mc.useMenuSession(mc.getLaunchSession());
            showAccounts("");
        } else begin(selection());
    }

    private void remove() {
        AccountStore.Account old = selection();
        try {
            accounts = store.update(old, null);
            if (active(old)) mc.useMenuSession(mc.getLaunchSession());
            selected = Math.min(selected, accounts.size());
            showAccounts("");
        } catch (IOException failure) {
            reload();
            showAccounts(tr("storage"));
        }
    }

    private void begin(AccountStore.Account old) {
        final String application;
        try {
            application = old == null ? MicrosoftLogin.clientForNewAccount(System.getenv("HANABI_MICROSOFT_CLIENT_ID")) : old.clientId;
        } catch (MicrosoftLogin.Failure failure) {
            showAccounts(tr(failure.key, failure.args));
            return;
        }
        final int current = ++attempt;
        MicrosoftLogin login = MicrosoftLogin.online(mc.getProxy());
        page = Page.LOGIN;
        challenge = null;
        copyFeedback = null;
        message = "";
        loginSubtitle = old != null ? old.name : MicrosoftLogin.PRISM_CLIENT_ID.equalsIgnoreCase(application)
                ? tr("application", "Prism Launcher") : tr("customApplication");
        layout();
        worker = new Thread(() -> {
            try {
                MicrosoftLogin.Result result = old == null
                        ? login.signIn(application, value -> post(current, () -> { challenge = value; layout(); }))
                        : login.refresh(old);
                post(current, () -> finish(old, result));
            } catch (MicrosoftLogin.Failure failure) {
                post(current, () -> showAccounts(tr(failure.key, failure.args)));
            } catch (IOException | RuntimeException failure) {
                post(current, () -> showAccounts(tr("network")));
            } catch (InterruptedException cancelled) {
                Thread.currentThread().interrupt();
            }
        }, "Hanabi account login");
        worker.setDaemon(true);
        worker.start();
    }

    private void post(int current, Runnable action) {
        mc.addScheduledTask(() -> {
            if (attempt == current && mc.currentScreen == this && page == Page.LOGIN) action.run();
        });
    }

    private void finish(AccountStore.Account old, MicrosoftLogin.Result result) {
        try {
            accounts = store.update(old, result.account);
            selected = accounts.indexOf(result.account) + 1;
            mc.useMenuSession(result.session);
            showAccounts("");
        } catch (IOException failure) {
            reload();
            showAccounts(tr("storage"));
        }
    }

    private void showAccounts(String status) {
        worker = null;
        challenge = null;
        page = Page.ACCOUNTS;
        message = status;
        layout();
    }

    private void cancel() {
        ++attempt;
        if (worker != null) worker.interrupt();
        worker = null;
        challenge = null;
    }

    @Override
    public void onGuiClosed() {
        cancel();
        if (panel != null) panel.close();
    }

    @Override
    protected void keyTyped(char character, int key) {
        if (key == 1) back();
        else if (page == Page.ACCOUNTS) {
            if (key == 200 || key == 208) select(selected + (key == 200 ? -1 : 1));
            else if (key == 201 || key == 209) select(selected + (key == 201 ? -capacity : capacity));
            else if (key == 28 || key == 156) useSelected();
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (button != 0) return;
        if (overDeviceCode(x, y)) {
            copyFeedback = tr(trySetClipboardString(challenge.code) ? "copied" : "copyFailed");
            copyFeedbackUntil = System.nanoTime() + 1_500_000_000L;
            return;
        }
        for (GuiButton target : buttonList) {
            if (target.mousePressed(mc, x, y)) {
                target.playPressSound(mc.getSoundHandler());
                actionPerformed(target);
                return;
            }
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && page == Page.ACCOUNTS && accounts.size() + 1 > capacity) {
            int x = Mouse.getEventX() * width / mc.displayWidth;
            int y = height - Mouse.getEventY() * height / mc.displayHeight - 1;
            if (x >= left && x < left + panelWidth && y >= top + TOP && y < bodyEnd)
                select(selected + (wheel > 0 ? -capacity : capacity));
        }
    }

    private boolean overDeviceCode(int x, int y) {
        return page == Page.LOGIN && challenge != null
                && x >= left + PAD && x < left + panelWidth - PAD
                && y >= top + TOP && y < top + TOP + AccountPanel.CODE_HEIGHT;
    }

    @Override
    public void drawScreen(int x, int y, float delta) {
        if (zoom == 1) {
            drawSheet(x, y, delta);
            return;
        }
        net.minecraft.client.renderer.GlStateManager.pushMatrix();
        net.minecraft.client.renderer.GlStateManager.scale(zoom, zoom, 1);
        try {
            drawSheet(Mouse.getX() * width / mc.displayWidth, height - Mouse.getY() * height / mc.displayHeight - 1, delta);
        } finally {
            net.minecraft.client.renderer.GlStateManager.popMatrix();
        }
    }

    private void drawSheet(int x, int y, float delta) {
        panel.frame(width, height, left, top, panelWidth, panelHeight, delta);
        int inner = panelWidth - 2 * PAD, cx = left + panelWidth / 2, y0 = top + TOP;
        if (page == Page.ACCOUNTS) {
            boolean pages = accounts.size() + 1 > capacity;
            panel.heading(tr("title"), tr("current", mc.getSession().getUsername()), left + 49, top, panelWidth - (pages ? 142 : 66));
            if (pages) panel.centered((selected / capacity + 1) + "/" + (accounts.size() / capacity + 1),
                    left + panelWidth - PAD - 34, top + 23, 9);
        } else if (page == Page.LOGIN) {
            panel.heading(tr("signIn"), loginSubtitle, left + 49, top, panelWidth - 66);
            if (challenge == null) panel.centered(tr("waiting"), cx, y0 + 26, 12);
            else {
                String label = copyFeedback != null && System.nanoTime() - copyFeedbackUntil < 0 ? copyFeedback : tr("code");
                panel.deviceCode(label, challenge.code, left + PAD, y0, inner, overDeviceCode(x, y));
                panel.centered(tr("enterCode", challenge.url), cx, y0 + 61, 10);
            }
        } else {
            panel.heading(tr("remove"), selection().name, left + 49, top, panelWidth - 66);
            panel.centered(tr("confirm", selection().name), cx, y0 + 26, 12);
        }
        panel.notice(notices, left + PAD, bodyEnd, inner);
        super.drawScreen(x, y, delta);
    }
}
