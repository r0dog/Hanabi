package cn.hanabi.ui;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.network.LanServerDetector;
import net.minecraft.client.network.OldServerPinger;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;

/** Multiplayer: the saved servers, then worlds found on the local network. */
final class GlassServers extends GlassListPage {
    private static final ThreadPoolExecutor PINGS = new ScheduledThreadPoolExecutor(5,
            new ThreadFactoryBuilder().setNameFormat("Hanabi Server Pinger #%d").setDaemon(true).build());
    private static int iconIds;

    private final OldServerPinger pinger = new OldServerPinger();
    private ServerList servers;
    private List<ServerData> local = new ArrayList<>();
    private LanServerDetector.LanServerList found;
    private LanServerDetector.ThreadLanServerFind finder;
    private final Map<ServerData, Icon> icons = new HashMap<>();
    private final GlassField address = new GlassField(128);
    private final Runnable focusAddress = () -> {};
    /** 0 closed, 1 direct connect, 2 add server */
    private int typing;

    private static final class Icon {
        String data;
        ResourceLocation location;
    }

    GlassServers(Minecraft mc, GuiScreen parent) {
        super(mc, parent);
    }

    @Override
    void opened() {
        // The game starts its network threads on first use, and that first use is not safe from
        // several ping threads at once: start them here, before any ping is queued.
        net.minecraft.network.NetworkManager.CLIENT_NIO_EVENTLOOP.getValue();
        if (servers == null) {
            servers = new ServerList(mc);
            servers.loadServerList();
        }
        if (finder == null) {
            found = new LanServerDetector.LanServerList();
            try {
                finder = new LanServerDetector.ThreadLanServerFind(found);
                finder.start();
            } catch (Exception e) {
                LogManager.getLogger("Hanabi").warn("Unable to start LAN server detection: " + e.getMessage());
            }
        }
    }

    @Override
    void closed() {
        super.closed();
        typing = 0;
        address.focus(false, false);
        if (finder != null) {
            finder.interrupt();
            finder = null;
        }
        pinger.clearPendingNetworks();
        for (Icon icon : icons.values()) if (icon.location != null) mc.getTextureManager().deleteTexture(icon.location);
        icons.clear();
    }

    @Override
    void tick() {
        if (found != null && found.getWasUpdated()) {
            List<ServerData> next = new ArrayList<>();
            for (LanServerDetector.LanServer server : found.getLanServers())
                next.add(new ServerData(server.getServerMotd(), server.getServerIpPort(), true));
            found.setWasNotUpdated();
            local = next;
        }
        pinger.pingPendingNetworks();
    }

    private int saved() { return servers == null ? 0 : servers.countServers(); }
    private ServerData at(int i) { return i < saved() ? servers.getServerData(i) : local.get(i - saved()); }
    private static String plain(String text) {
        String clean = text == null ? "" : EnumChatFormatting.getTextWithoutFormattingCodes(text);
        return clean == null ? "" : clean.replace('\n', ' ').replaceAll("\\s+", " ").trim();
    }

    @Override String title() { return "Multiplayer"; }
    @Override String emptyText() { return "No servers yet"; }
    @Override int count() { return saved() + local.size(); }
    @Override boolean editable(int i) { return i < saved(); }
    @Override String detail(int i) { return i < saved() ? at(i).serverIP : null; }

    @Override
    String name(int i) {
        return i < saved() ? at(i).serverName : "LAN World";
    }

    @Override
    String meta(int i) {
        ServerData server = at(i);
        if (i >= saved()) return plain(server.serverName) + "  ·  " + server.serverIP;
        ping(server);
        String motd = plain(server.serverMOTD);
        return motd.isEmpty() || waiting(server) || server.pingToServer < 0 ? server.serverIP : motd;
    }

    private void ping(ServerData server) {
        if (server.field_78841_f) return;
        server.field_78841_f = true;
        server.pingToServer = -2L;
        server.serverMOTD = "";
        server.populationInfo = "";
        PINGS.submit(() -> {
            try {
                pinger.ping(server);
            } catch (UnknownHostException e) {
                server.pingToServer = -1L;
                server.serverMOTD = "Can't resolve hostname";
            } catch (Exception e) {
                LogManager.getLogger("Hanabi").debug("Ping of " + server.serverIP + " failed", e);
                server.pingToServer = -1L;
                server.serverMOTD = "Can't connect to server";
            }
        });
    }

    private static boolean waiting(ServerData server) {
        return server.pingToServer == -2L || "Pinging...".equals(server.serverMOTD);
    }

    @Override
    float lead(int i, float x, float y) {
        tile(i, x, y + 10, 42);
        return 42 + 14;
    }

    /** The server's own icon, or its initial on a colour of its own until the icon is known. */
    private void tile(int i, float x, float y, float size) {
        ResourceLocation icon = i < saved() ? icon(at(i)) : null;
        float radius = size * 12 / 42;
        if (icon != null) {
            mc.getTextureManager().bindTexture(icon);
            GlStateManager.color(1, 1, 1, 1);
            UiShape.image(x, y, size, size, radius, 0, 0, 1, 1, 1);
        } else {
            String name = plain(name(i));
            int color = i < saved() ? 0xff000000 | java.awt.Color.HSBtoRGB((name.hashCode() & 0x7fffffff) % 360 / 360f, .63f, .672f) : Glass.white(.14f);
            Glass.fill(x, y, size, size, radius, color);
            String letter = name.isEmpty() ? "?" : new String(Character.toChars(name.codePointAt(0))).toUpperCase(java.util.Locale.ROOT);
            Glass.centered(mc, letter, x + size * .5f, y + size * .5f, size * 17 / 42, Glass.INK, Glass.BOLD);
        }
    }

    // ---------- the selected server ----------

    private long copied;

    @Override
    float sideRoom(float w) {
        return 22 + 56 + 18 + 3 * 21 + 10 + 2 * 48 + 8 + 22 + 8 * 19 + 20;
    }

    @Override
    void side(int i, float x, float y, float w) {
        ServerData server = at(i);
        boolean saved = i < saved();
        boolean wait = saved && waiting(server), down = saved && !wait && server.pingToServer < 0;
        List<String> motd = new ArrayList<>();
        String raw = wait ? "Pinging\u2026" : saved ? server.serverMOTD : server.serverName;
        if (raw != null) {
            for (String part : raw.split("\n")) {
                if (part.trim().isEmpty()) continue;
                for (String line : Glass.lines(mc, part.trim(), 14, w - 52).split("\n")) if (motd.size() < 3) motd.add(line);
            }
        }
        List<String> online = new ArrayList<>();
        if (saved && !wait && !down && server.playerList != null) {
            String[] names = server.playerList.split("\n");
            for (String name : names) if (!name.trim().isEmpty() && online.size() < 8) online.add(name.trim());
            if (names.length > 8) online.set(7, "+" + (names.length - 7) + " more");
        }
        boolean live = saved && !wait && !down;
        float h = 22 + 56 + 18 + motd.size() * 21 + (saved ? 10 + (live ? 2 : 1) * 48 : 0) + (online.isEmpty() ? 0 : 8 + 22 + online.size() * 19) + 20;
        LiquidGlass.card(x, y, w, h, 28, 1, .62f, 3, .08f);

        tile(i, x + 22, y + 22, 56);
        float tx = x + 94, room = w - 94 - 22 - 40;
        Glass.text(mc, Glass.fit(mc, name(i), 19, Glass.BOLD, room), tx, y + 39, 19, Glass.INK, Glass.BOLD);
        Glass.text(mc, Glass.fit(mc, server.serverIP, 13, Glass.REGULAR, room), tx, y + 62, 13, Glass.MUTED, Glass.REGULAR);
        boolean done = System.currentTimeMillis() - copied < 1400;
        float cx = x + w - 22 - 34, cy = y + 33;
        boolean over = hot(cx, cy, 34, 34);
        Glass.fill(cx, cy, 34, 34, 17, Glass.white(.085f + .07f * ease("copy", over ? 1 : 0, 24)));
        Glass.icon(mc, done ? Glass.CHECK : Glass.COPY, cx + 9.5f, cy + 9.5f, 15, over ? Glass.INK : Glass.MUTED);
        hit(cx, cy, 34, 34, () -> {
            GuiScreen.setClipboardString(server.serverIP);
            copied = System.currentTimeMillis();
        });

        float left = x + 26, line = y + 22 + 56 + 18;
        for (String text : motd) {
            Glass.text(mc, text, left, line + 8, 14, down || wait ? Glass.MUTED : Glass.INK, Glass.REGULAR);
            line += 21;
        }
        if (saved) {
            line += 10;
            float column = (w - 52) * .5f, right = left + column, fit = column - 14;
            // What the server answered; nothing to show until it has.
            float px = left, py = line;
            if (live) {
                boolean old = server.version != 47;
                String version = plain(server.gameVersion), people = plain(server.populationInfo).replace("/", " / ");
                fact(left, line, fit, "Players", people.isEmpty() ? "\u2014" : people, Glass.INK);
                fact(right, line, fit, "Ping", server.pingToServer + " ms", Glass.INK);
                fact(left, line + 48, fit, old ? "Version, not compatible" : "Version", version.isEmpty() ? "\u2014" : version, old ? Glass.WARN : Glass.INK);
                px = right;
                py = line + 48;
            }
            // The one setting a saved server has: whether it may send its resource pack.
            ServerData.ServerResourceMode mode = server.getResourceMode();
            String packs = mode == ServerData.ServerResourceMode.ENABLED ? "Allowed" : mode == ServerData.ServerResourceMode.DISABLED ? "Refused" : "Ask";
            Glass.text(mc, "Server resource packs", px, py + 7, 12, Glass.MUTED, Glass.REGULAR);
            float pw = Glass.width(mc, packs, 13.5f, Glass.REGULAR) + 24;
            boolean on = hot(px - 4, py + 15, pw, 26);
            Glass.fill(px - 4, py + 15, pw, 26, 13, Glass.white(.085f + .07f * ease("packs", on ? 1 : 0, 24)));
            Glass.text(mc, packs, px + 8, py + 28, 13.5f, Glass.INK, Glass.REGULAR);
            hit(px - 4, py + 15, pw, 26, () -> {
                ServerData.ServerResourceMode[] all = {ServerData.ServerResourceMode.PROMPT, ServerData.ServerResourceMode.ENABLED, ServerData.ServerResourceMode.DISABLED};
                server.setResourceMode(all[(java.util.Arrays.asList(all).indexOf(mode) + 1) % all.length]);
                servers.saveServerList();
            });
            line += live ? 96 : 48;
        }
        if (!online.isEmpty()) {
            line += 8;
            Glass.text(mc, "Online now", left, line + 7, 12, Glass.MUTED, Glass.REGULAR);
            line += 22;
            for (String name : online) {
                Glass.text(mc, Glass.fit(mc, name, 13.5f, Glass.REGULAR, w - 52), left, line + 8, 13.5f, Glass.INK, Glass.REGULAR);
                line += 19;
            }
        }
    }

    private ResourceLocation icon(ServerData server) {
        String data = server.getBase64EncodedIconData();
        if (data == null) return null;
        Icon icon = icons.computeIfAbsent(server, s -> new Icon());
        if (data.equals(icon.data)) return icon.location;
        icon.data = data;
        if (icon.location != null) mc.getTextureManager().deleteTexture(icon.location);
        icon.location = null;
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(data)));
            if (image != null && image.getWidth() == 64 && image.getHeight() == 64) {
                icon.location = new ResourceLocation("hanabi", "glass/server-icon-" + iconIds++);
                mc.getTextureManager().loadTexture(icon.location, new DynamicTexture(image));
            }
        } catch (Exception e) {
            LogManager.getLogger("Hanabi").warn("Invalid icon for server " + server.serverName);
        }
        return icon.location;
    }

    @Override
    float tail(int i, float right, float y) {
        if (i >= saved()) return 0;
        ServerData server = at(i);
        boolean wait = waiting(server), down = !wait && server.pingToServer < 0, old = !wait && !down && server.version != 47;
        String people = wait || down ? "" : plain(server.populationInfo).replace("/", " / ");
        String state = wait ? "…" : down ? "Offline" : old ? plain(server.gameVersion) : server.pingToServer + " ms";
        int dot = wait ? Glass.FAINT : down || old || server.pingToServer > 150 ? Glass.BAD : server.pingToServer > 80 ? Glass.WARN : Glass.GOOD;
        float pw = Glass.width(mc, people, 13, Glass.REGULAR), sw = Glass.width(mc, state, 13, Glass.REGULAR);
        float edge = right - 8;
        if (pw > 0) Glass.text(mc, people, edge - pw, y + 20.2f, 13, Glass.MUTED, Glass.REGULAR);
        Glass.text(mc, state, edge - sw, y + 41.8f, 13, Glass.MUTED, Glass.REGULAR);
        Glass.fill(edge - sw - 13, y + 38.3f, 7, 7, 3.5f, dot);
        return Math.max(pw, sw + 13) + 8;
    }

    @Override
    void rename(int i, String name, String detail) {
        ServerData server = at(i);
        boolean moved = !server.serverIP.equals(detail);
        server.serverName = name;
        server.serverIP = detail;
        if (moved) {
            server.setBase64EncodedIconData(null);
            server.field_78841_f = false;
        }
        servers.saveServerList();
    }

    @Override
    void remove(int i) {
        if (i >= saved()) return;
        servers.removeServerData(i);
        servers.saveServerList();
    }

    @Override
    void enter(int i) {
        ServerData server = at(i);
        mc.displayGuiScreen(new GuiConnecting(host, mc, server));
    }

    private void refresh() {
        pinger.clearPendingNetworks();
        for (int i = 0; i < saved(); i++) at(i).field_78841_f = false;
    }

    // ---------- the button row and its address box ----------

    private void type(int mode) {
        typing = mode;
        address.set(mode == 1 && mc.gameSettings.lastServer != null ? mc.gameSettings.lastServer : "");
        address.focus(mode != 0, true);
    }

    private void confirm() {
        String value = address.text().trim();
        int mode = typing;
        if (value.isEmpty()) return;
        type(0);
        if (mode == 1) {
            mc.gameSettings.lastServer = value;
            mc.gameSettings.saveOptions();
            mc.displayGuiScreen(new GuiConnecting(host, mc, new ServerData("Minecraft Server", value, false)));
        } else {
            servers.addServerData(new ServerData(value, value, false));
            servers.saveServerList();
            select(saved() - 1);
        }
    }

    @Override
    void bar(float x, float y, float w) {
        float next = x + button("join", x, y, "Join", true, count() > 0 && typing == 0, () -> enter(selected)) + 10;
        if (typing == 0) {
            next += button("direct", next, y, "Direct Connect", false, true, () -> type(1)) + 10;
            button("add", next, y, "Add Server", false, true, () -> type(2));
        } else {
            float fw = x + w - 46 - 10 - next;
            LiquidGlass.lens(next, y, fw, 50, 25, 1, 1, .3f);
            address.draw(mc, next + 24, y + 25, fw - 48, 15, "Server address", Glass.INK, Glass.FAINT);
            hit(next, y, fw, 50, focusAddress);
        }
        round("refresh", x + w - 46, y + 2, Glass.REFRESH, this::refresh);
    }

    @Override
    void beforeClick(Runnable action) {
        // the address box closes when the click lands anywhere else
        if (typing != 0 && action != focusAddress) type(0);
    }

    @Override
    boolean barKey(char ch, int code) {
        if (typing != 0) {
            if (code == 1) type(0);
            else if (code == 28 || code == 156) confirm();
            else address.key(ch, code);
            return true;
        }
        if (code == 63) { refresh(); return true; }
        if (GuiScreen.isShiftKeyDown() && (code == 200 || code == 208) && selected < saved()) {
            // Shift with an arrow moves the selected server, as in the vanilla list
            int other = selected + (code == 200 ? -1 : 1);
            if (other >= 0 && other < saved()) {
                servers.swapServers(selected, other);
                servers.saveServerList();
                select(other);
            }
            return true;
        }
        return false;
    }
}
