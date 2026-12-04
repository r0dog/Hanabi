package cn.hanabi.module;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class ModuleSelection extends Setting<Set<String>> {
    private static final Pattern ID = Pattern.compile("[a-z0-9_]+");

    public ModuleSelection(String id, String... defaults) {
        super(id, Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(defaults))));
    }

    public boolean replace(Collection<String> ids) {
        Set<String> next = new LinkedHashSet<>();
        for (String id : ids) {
            String key = id.trim().toLowerCase(Locale.ROOT);
            if (!ID.matcher(key).matches()) return false;
            next.add(key);
        }
        assign(Collections.unmodifiableSet(next));
        return true;
    }

    public void toggle(String id) {
        Set<String> next = new LinkedHashSet<>(get());
        if (!next.remove(id)) next.add(id);
        replace(next);
    }

    protected JsonElement json() {
        JsonArray array = new JsonArray();
        for (String id : get()) array.add(new JsonPrimitive(id));
        return array;
    }

    protected void read(JsonElement data) {
        if (!data.isJsonArray()) return;
        Set<String> ids = new LinkedHashSet<>();
        for (JsonElement item : data.getAsJsonArray()) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) return;
            ids.add(item.getAsString());
        }
        replace(ids);
    }
}
