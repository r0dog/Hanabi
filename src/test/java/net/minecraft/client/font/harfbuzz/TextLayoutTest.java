package net.minecraft.client.font.harfbuzz;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.resources.DefaultResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.lwjgl.util.harfbuzz.hb_feature_t;

import static org.junit.Assert.*;
import static org.lwjgl.util.harfbuzz.HarfBuzz.*;

public class TextLayoutTest {
    private static final List<FontFace> faces = new ArrayList<>();

    @BeforeClass public static void loadFonts() throws Exception {
        SimpleReloadableResourceManager resources = new SimpleReloadableResourceManager(null);
        resources.reloadResources(Collections.singletonList(new DefaultResourcePack(Collections.emptyMap())));
        for (String file : new String[]{"noto-sans.ttf", "noto-arabic.ttf", "noto-hebrew.ttf", "noto-cjk-sc.otf"})
            faces.add(FontFace.load(resources, "minecraft:font/harfbuzz/" + file));
    }

    @AfterClass public static void releaseFonts() {
        for (FontFace face : faces) face.close();
    }

    private static TextLayout layout(String text, String... options) {
        try (hb_feature_t.Buffer features = hb_feature_t.calloc(options.length)) {
            for (int i = 0; i < options.length; i++) assertTrue(hb_feature_from_string(options[i], features.get(i)));
            return new TextLayout(text, false, faces, features, hb_language_from_string("en"));
        }
    }

    @Test public void kerningLigaturesAndCaretUseShapedAdvances() {
        assertTrue(layout("AV", "kern=1").width < layout("AV", "kern=0").width);
        TextLayout ligature = layout("office", "liga=1");
        assertTrue(ligature.glyphs.size() < layout("office", "liga=0").glyphs.size());
        for (int i = 0; i <= 6; i++) assertEquals(i, ligature.hit(ligature.caret(i), true));
    }

    @Test public void opticalCenterIncludesDescendersAccentsAndFallbackGlyphs() {
        assertTrue(layout("g").inkCenter() > layout("H").inkCenter());
        assertTrue(layout("Á").inkCenter() < layout("A").inkCenter());
        assertEquals(layout("搜索模块").inkCenter(), layout("§7搜索模块").inkCenter(), 0);
        assertEquals(.5f, layout("   ").inkCenter(), 0);
    }

    @Test public void formattingPreservesSourceOffsetsAndResetsBold() {
        TextLayout plain = layout("AV中");
        TextLayout colored = layout("§aAV§c中");
        assertEquals(plain.width, colored.width, 0.0001f);
        assertEquals(2, colored.hit(0, false));
        assertEquals(6, colored.hit(colored.width - 0.01f, false));
        assertEquals(10, colored.glyphs.get(0).style);
        assertEquals(12, colored.glyphs.get(2).style);
        assertSame(faces.get(3), colored.glyphs.get(2).face);
        assertTrue(layout("§lAV").width > layout("AV").width);
        assertEquals(plain.width, layout("§l§rAV中").width, 0.0001f);
    }

    @Test public void wrappedLinesCarryOnlyTheStylesStillInEffect() {
        assertEquals("§a§l", TextLayout.activeFormatting("§aA§LB"));
        assertEquals("§c", TextLayout.activeFormatting("§a§lA§cB"));
        assertEquals("", TextLayout.activeFormatting("§a§lA§rB"));
        assertEquals("§n", TextLayout.activeFormatting("§a§oA§rB§nC"));
    }

    @Test public void trimsAtGraphemesAndPlacesRtlCaretsInVisualOrder() {
        String text = "a\u0301中\ud840\udc00Z";
        TextLayout shaped = layout(text);
        for (int n = 0; n < 100; n++) {
            for (boolean reverse : new boolean[]{false, true}) {
                int cut = shaped.fit(n * .05f, reverse);
                assertNotEquals(1, cut);
                assertNotEquals(4, cut);
            }
        }
        TextLayout rtl = layout("אבג");
        assertTrue(rtl.caret(0) > rtl.caret(1));
        assertEquals(0, rtl.hit(rtl.width - .01f, false));
        assertEquals(2, rtl.hit(.01f, false));
        assertEquals(-1, rtl.hit(rtl.width + 1, false));
        assertEquals(2, rtl.selectionSpans(0, 2, 9).length);
    }

    @Test public void formattingDoesNotSplitLineBreaksOrArabicJoiningContext() {
        assertEquals(4, layout("§a中文世界").wordBoundary(4, Locale.CHINESE));
        TextLayout plain = layout("بب");
        TextLayout split = layout("ب§cب");
        assertEquals(2, split.glyphs.size());
        for (int i = 0; i < plain.glyphs.size(); i++)
            assertEquals(plain.glyphs.get(i).id, split.glyphs.get(i).id);
    }
}
