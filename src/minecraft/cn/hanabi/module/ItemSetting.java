package cn.hanabi.module;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

public final class ItemSetting extends Setting<Set<String>> {
    private static final Pattern KEY = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+(@[0-9]{1,5})?");
    public final boolean multiple;

    public ItemSetting(String id, boolean multiple, String... initial) {
        super(id, Collections.unmodifiableSet(new LinkedHashSet<>(java.util.Arrays.asList(initial))));
        this.multiple = multiple;
    }

    public static String key(ItemStack stack) {
        String id = Item.itemRegistry.getNameForObject(stack.getItem()).toString();
        return stack.getHasSubtypes() && stack.getMetadata() != 0 ? id + "@" + stack.getMetadata() : id;
    }

    public void select(String key) {
        if (!KEY.matcher(key).matches())
            return;
        if (!multiple) {
            assign(Collections.singleton(key));
            return;
        }
        Set<String> selection = new LinkedHashSet<>(get());
        if (!selection.remove(key))
            selection.add(key);
        assign(Collections.unmodifiableSet(selection));
    }

    public boolean replaceSelection(Collection<String> keys) {
        if (!multiple && keys.size() != 1) return false;
        for (String key : keys)
            if (!KEY.matcher(key).matches()) return false;
        assign(Collections.unmodifiableSet(new LinkedHashSet<>(keys)));
        return true;
    }

    protected JsonElement json() {
        JsonArray a = new JsonArray();
        for (String key : get())
            a.add(new JsonPrimitive(key));
        return a;
    }

    protected void read(JsonElement data) {
        if (!data.isJsonArray())
            return;
        Set<String> out = new LinkedHashSet<>();
        for (JsonElement e : data.getAsJsonArray()) {
            if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()
                    && KEY.matcher(e.getAsString()).matches()) {
                out.add(e.getAsString());
                if (!multiple)
                    break;
            }
        }
        if (multiple || !out.isEmpty())
            assign(Collections.unmodifiableSet(out));
    }
}
