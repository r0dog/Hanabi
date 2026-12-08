package cn.hanabi.ui;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Session;
import org.apache.logging.log4j.LogManager;

/**
 * The signed-in player's face, cut from their skin. The skin is looked up once per account, the same
 * way the game does when a world is entered; until it arrives the face is the default skin's.
 */
final class GlassFace {
    private GlassFace() {}

    private static final Map<UUID, ResourceLocation> SKINS = new HashMap<>();
    private static final Set<UUID> ASKED = new HashSet<>();
    private static final ExecutorService LOOKUP = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Hanabi Skin Lookup");
        thread.setDaemon(true);
        return thread;
    });

    private static ResourceLocation skin(Minecraft mc) {
        Session session = mc.getSession();
        GameProfile profile = session.getProfile();
        UUID id = profile.getId();
        if (id == null) return DefaultPlayerSkin.getDefaultSkinLegacy();
        ResourceLocation known = SKINS.get(id);
        if (known != null) return known;
        if (ASKED.add(id)) {
            LOOKUP.submit(() -> {
                try {
                    GameProfile filled = new GameProfile(id, profile.getName());
                    filled.getProperties().putAll(mc.getProfileProperties(session));
                    MinecraftProfileTexture skin = mc.getSessionService().getTextures(filled, false).get(MinecraftProfileTexture.Type.SKIN);
                    if (skin != null) mc.addScheduledTask(() -> SKINS.put(id, mc.getSkinManager().loadSkin(skin, MinecraftProfileTexture.Type.SKIN)));
                } catch (RuntimeException e) {
                    LogManager.getLogger("Hanabi").debug("Could not look up the skin of " + profile.getName(), e);
                }
            });
        }
        return DefaultPlayerSkin.getDefaultSkin(id);
    }

    /** The face with its hat layer over it, as a rounded square. */
    static void draw(Minecraft mc, float x, float y, float size, float radius, float opacity) {
        mc.getTextureManager().bindTexture(skin(mc));
        GlStateManager.color(1, 1, 1, 1);
        UiShape.image(x, y, size, size, radius, 8 / 64f, 8 / 64f, 8 / 64f, 8 / 64f, opacity);
        UiShape.image(x, y, size, size, radius, 40 / 64f, 8 / 64f, 8 / 64f, 8 / 64f, opacity);
    }
}
