package cn.hanabi.knife;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.client.resources.FileResourcePack;
import net.minecraft.client.resources.IResourcePack;
import org.apache.logging.log4j.LogManager;

/** Adapts compatible melee assets from an external archive to the vanilla resource manager. */
public final class KnifePack extends FileResourcePack {
    private static final Pattern DISPLAY = Pattern.compile("assets/([a-z0-9_.-]+)/display/melee/([a-z0-9_./-]+)\\.json");
    private static final Pattern AUDIO = Pattern.compile("assets/([a-z0-9_.-]+)/tacz_sounds/(.+)\\.ogg");
    private final Map<String, byte[]> generated = new HashMap<>();
    private final Map<String, String> aliases = new HashMap<>();
    private final Set<String> domains = new TreeSet<>();
    private final Set<String> choices = new TreeSet<>();

    private KnifePack(File file) throws IOException {
        super(file);
        try (ZipFile zip = new ZipFile(file)) {
            Map<String, List<String>> audio = new HashMap<>();
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String path = entries.nextElement().getName();
                Matcher display = DISPLAY.matcher(path);
                if (display.matches()) {
                    domains.add(display.group(1));
                    choices.add(display.group(1) + ":" + display.group(2));
                }
                Matcher sound = AUDIO.matcher(path);
                if (sound.matches()) {
                    audio.computeIfAbsent(sound.group(1), k -> new ArrayList<>()).add(sound.group(2));
                    aliases.put(path.replace("/tacz_sounds/", "/sounds/"), path);
                }
            }
            for (String domain : domains) {
                String prefix = "assets/" + domain + "/";
                List<String> extra = audio.get(domain);
                if (extra != null) {
                    JsonObject index = readJson(zip, prefix + "sounds.json");
                    for (String name : extra) {
                        if (index.has(name)) continue;
                        JsonObject event = new JsonObject();
                        JsonArray files = new JsonArray();
                        files.add(new JsonPrimitive(domain + ":" + name));
                        event.add("sounds", files);
                        event.addProperty("category", "player");
                        index.add(name, event);
                    }
                    generated.put(prefix + "sounds.json", index.toString().getBytes(StandardCharsets.UTF_8));
                }
                for (String locale : new String[]{"en_US", "zh_CN"}) {
                    JsonObject labels = readJson(zip, prefix + "lang/" + locale.toLowerCase(Locale.ROOT) + ".json");
                    StringBuilder values = new StringBuilder();
                    for (String id : choices) {
                        if (!id.startsWith(domain + ":")) continue;
                        JsonElement label = labels.get("item." + id.replace(':', '.'));
                        if (label == null || !label.isJsonPrimitive()) continue;
                        String value = label.getAsString().replace("§r", "").replace('\n', ' ').replace('\r', ' ');
                        values.append("hanabi.value.").append(id).append('=').append(value).append('\n');
                    }
                    if (values.length() > 0) generated.put(prefix + "lang/" + locale + ".lang", values.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
        }
    }

    private static JsonObject readJson(ZipFile zip, String path) throws IOException {
        ZipEntry entry = zip.getEntry(path);
        if (entry == null) return new JsonObject();
        try (Reader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonObject();
        }
    }

    public static List<String> mount(List<IResourcePack> packs, File gameDir) {
        File folder = new File(gameDir, "Hanabi/knife");
        File[] files = folder.listFiles(f -> {
            String name = f.getName().toLowerCase(Locale.ROOT);
            return f.isFile() && (name.endsWith(".jar") || name.endsWith(".zip"));
        });
        if (files == null) return Collections.emptyList();
        Arrays.sort(files, Comparator.comparing(File::getName));
        Set<String> choices = new TreeSet<>();
        for (File file : files) {
            try {
                KnifePack pack = new KnifePack(file);
                if (!pack.choices.isEmpty()) {
                    packs.add(pack);
                    choices.addAll(pack.choices);
                }
            } catch (IOException | RuntimeException ex) {
                LogManager.getLogger().warn("Skipping invalid knife pack " + file, ex);
            }
        }
        return new ArrayList<>(choices);
    }

    @Override public Set<String> getResourceDomains() { return Collections.unmodifiableSet(domains); }

    @Override public boolean hasResourceName(String name) {
        return generated.containsKey(name) || super.hasResourceName(aliases.getOrDefault(name, name));
    }

    @Override protected InputStream getInputStreamByName(String name) throws IOException {
        byte[] data = generated.get(name);
        return data != null ? new ByteArrayInputStream(data) : super.getInputStreamByName(aliases.getOrDefault(name, name));
    }
}
