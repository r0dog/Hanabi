package cn.hanabi.knife;

import cn.hanabi.Hanabi;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.util.ResourceLocation;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class KnifePackTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void defaultGameHasSixSkinsWithoutAnyExternalFiles() {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        assertEquals(6, client.knives().choices.size());
        assertTrue(KnifePack.mount(new ArrayList<>(), temp.getRoot()).isEmpty());
        for (String id : client.knives().choices)
            assertNotNull(getClass().getResource("/assets/wtyj/display/melee/" + id + ".json"));
    }

    @Test public void discoversArchivesAndRestoresExternalSelection() throws Exception {
        File folder = temp.newFolder("Hanabi", "knife");
        for (String name : Arrays.asList("B.zip", "A.jar")) {
            try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(new File(folder, name).toPath()))) {
                entry(out, "assets/example/display/melee/test.json", "{}");
                entry(out, "assets/example/tacz_sounds/melee/test/draw.ogg", "clip");
                entry(out, "assets/example/lang/zh_cn.json", "{'item.example.test':'测试刀'}");
                entry(out, "assets/wtyj/display/melee/future_butterfly.json", "{}");
            }
        }
        List<IResourcePack> packs = new ArrayList<>();
        List<String> extra = KnifePack.mount(packs, temp.getRoot());
        assertEquals(Arrays.asList("example:test", "wtyj:future_butterfly"), extra);
        assertEquals("A.jar", packs.get(0).getPackName());
        assertEquals("B.zip", packs.get(1).getPackName());
        try {
            assertTrue(packs.get(0).resourceExists(new ResourceLocation("example:sounds/melee/test/draw.ogg")));
            try (InputStream in = packs.get(0).getInputStream(new ResourceLocation("example:sounds.json"))) {
                assertTrue(new Scanner(in, "UTF-8").useDelimiter("\\A").next().contains("example:melee/test/draw"));
            }
            Hanabi client = new Hanabi(temp.getRoot().toPath(), extra);
            assertEquals(7, client.knives().choices.size());
            client.knives().assign(WeaponTarget.IRON_AXE, "example:test");
            client.shutdown();
            assertEquals("example:test", new Hanabi(temp.getRoot().toPath(), extra).knives().effective(WeaponTarget.IRON_AXE));
        } finally {
            for (IResourcePack pack : packs) ((KnifePack)pack).close();
        }
    }

    @Test public void exactWeaponOverridesItsFamilyAndSharedDefault() {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        assertFalse(client.modules().all().stream().anyMatch(m -> m.id.equals("knife_skins")));
        KnifeSkins skins = client.knives();
        skins.assign(WeaponTarget.ALL, "eternal_axe");
        skins.assign(WeaponTarget.SWORDS, "future_butterfly");
        skins.assign(WeaponTarget.IRON_SWORD, "future_dagger");
        skins.assign(WeaponTarget.DIAMOND_SWORD, KnifeSkins.VANILLA);
        assertEquals("future_dagger", skins.effective(WeaponTarget.IRON_SWORD));
        assertEquals("future_butterfly", skins.effective(WeaponTarget.STONE_SWORD));
        assertEquals(KnifeSkins.VANILLA, skins.effective(WeaponTarget.DIAMOND_SWORD));
        assertEquals("eternal_axe", skins.effective(WeaponTarget.WOODEN_AXE));
        KnifeSkins reopened = new Hanabi(temp.getRoot().toPath()).knives();
        assertEquals("future_dagger", reopened.effective(WeaponTarget.IRON_SWORD));
        reopened.assign(WeaponTarget.IRON_SWORD, null);
        assertEquals("future_butterfly", reopened.effective(WeaponTarget.IRON_SWORD));
    }

    @Test public void oldGlobalSwordModuleMigratesToSwordFamily() throws Exception {
        File directory = temp.newFolder("Hanabi");
        Files.write(new File(directory, "config.json").toPath(),
            "{\"modules\":{\"knife_skins\":true},\"settings\":{\"knife_skins\":{\"knife_skin\":\"future_dagger\"}}}".getBytes(StandardCharsets.UTF_8));
        KnifeSkins skins = new Hanabi(temp.getRoot().toPath()).knives();
        assertEquals("future_dagger", skins.effective(WeaponTarget.IRON_SWORD));
        assertEquals(KnifeSkins.VANILLA, skins.effective(WeaponTarget.IRON_AXE));
    }

    private static void entry(ZipOutputStream out, String path, String value) throws IOException {
        out.putNextEntry(new ZipEntry(path));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}
