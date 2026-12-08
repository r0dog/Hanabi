package cn.hanabi.ui;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

/** Match feedback from the English system messages observed in saved games. */
public final class MatchFeedback {
    private static final Pattern KILL = Pattern.compile("^\\+\\d+ SkyWars Experience \\(Kill\\)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern BED = Pattern.compile("^BED DESTRUCTION > (Red|Blue|Green|Yellow|Aqua|White|Pink|Gray|Grey) Bed was destroyed by .+!$");
    private static final Pattern RESPAWN = Pattern.compile("^You will respawn in ([1-5]) seconds?!$");
    private static final String[] TEAMS = {"Red", "Blue", "Green", "Yellow", "Aqua", "White", "Pink", "Gray"};
    private static final String COLORS = "c9aebfd7";
    private final Set<String> lostBeds = new LinkedHashSet<>();
    private Object world, connection;
    private boolean started, settled;
    private int kills, streak;
    private long resultUntil, respawnAt;
    private String result;

    public void sync(Minecraft mc) {
        if (connection != mc.getNetHandler()) {
            connection = mc.getNetHandler(); streak = 0; resultUntil = 0;
        }
        if (world != mc.theWorld) {
            if (started && !settled) streak = 0;
            world = mc.theWorld; started = settled = false; kills = 0;
            lostBeds.clear(); respawnAt = 0;
        }
    }

    public void message(Minecraft mc, IChatComponent message, byte type, boolean sky, boolean beds) {
        sync(mc);
        if (type == 2 || mc.thePlayer == null) return;
        String line = EnumChatFormatting.getTextWithoutFormattingCodes(message.getUnformattedText()).trim();
        long now = Minecraft.getSystemTime();
        if (sky) {
            if (line.equals("Cages opened! FIGHT!")) {
                if (started && !settled) streak = 0;
                started = true; settled = false; kills = 0; resultUntil = 0;
            } else if (!settled && KILL.matcher(line).matches()) {
                kills++;
            } else if (!settled) {
                boolean won = line.equalsIgnoreCase("You won! Want to play again? Click here!");
                if (won || line.equalsIgnoreCase("You died! Want to play again? Click here!")) {
                    settled = true; streak = won ? streak + 1 : 0;
                    result = I18n.format(won ? "hanabi.match.win" : "hanabi.match.loss", kills, streak);
                    if (!started) result += I18n.format("hanabi.match.partial");
                    resultUntil = now + 6500;
                }
            }
        }
        if (!beds) return;
        Matcher bed = BED.matcher(line), respawn = RESPAWN.matcher(line);
        if (bed.matches()) lostBeds.add(bed.group(1).replace("Grey", "Gray"));
        else if (line.startsWith("BED DESTRUCTION > Your Bed ")) lostBeds.add("own");
        else if (respawn.matches()) respawnAt = now + Integer.parseInt(respawn.group(1)) * 1000L;
        else if (line.equals("You have respawned!") || mc.thePlayer.isSpectator()) respawnAt = 0;
    }

    private String ownTeam(Minecraft mc) {
        Team team = mc.thePlayer.getTeam();
        if (team instanceof ScorePlayerTeam) {
            ScorePlayerTeam scoreboardTeam = (ScorePlayerTeam) team;
            for (String name : TEAMS) if (name.equalsIgnoreCase(scoreboardTeam.getRegisteredName())) return name;
            String color = scoreboardTeam.getChatFormat().toString();
            int index = color.length() == 2 ? COLORS.indexOf(color.charAt(1)) : -1;
            if (index >= 0) return TEAMS[index];
        }
        return "own";
    }

    public void draw(Minecraft mc, boolean sky, boolean beds) {
        sync(mc);
        if (mc.thePlayer == null || mc.gameSettings.hideGUI) return;
        long now = Minecraft.getSystemTime();
        ScaledResolution screen = new ScaledResolution(mc);
        int y = screen.getScaledHeight() - 57;
        if (beds && respawnAt > now) {
            row(mc, y, I18n.format("hanabi.match.respawn", (respawnAt - now + 999) / 1000)); y -= 13;
        }
        if (beds && !lostBeds.isEmpty()) {
            String own = ownTeam(mc);
            java.util.List<String> names = new java.util.ArrayList<>();
            for (String team : lostBeds) {
                if (team.equals("own")) names.add(I18n.format("hanabi.match.own"));
                else names.add(team.equals(own) ? team + " (" + I18n.format("hanabi.match.own") + ")" : team);
            }
            row(mc, y, I18n.format("hanabi.match.beds", String.join(", ", names))); y -= 13;
        }
        if (sky && resultUntil > now) row(mc, y, result);
    }

    private static void row(Minecraft mc, int y, String text) {
        if (GlassHud.active(mc)) {
            GlassHud.notice(text);
            return;
        }
        Gui.drawRect(5, y-2, 11+mc.fontRendererObj.getStringWidth(text), y+10, 0xca19232c);
        mc.fontRendererObj.drawStringWithShadow(text, 8, y, 0xffe1edfa);
    }
}
