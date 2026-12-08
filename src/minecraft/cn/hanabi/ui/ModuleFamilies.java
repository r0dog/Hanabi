package cn.hanabi.ui;

import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ModuleManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Menu organization only. Each member retains its saved settings, commands and keybind. */
final class ModuleFamilies {
    private static final Map<String, String> parents = new HashMap<>();
    static {
        family("sprint", "keepsprint");
        family("autojump", "parkour", "step");
        family("killaura", "targetstrafe");
        family("middleclickfriend", "autofriend");
        family("velocity", "reverseknockback");
        family("cheststealer", "chestaura");
        family("inventorymanager", "autoarmor", "autofill");
        family("autouse", "satregen", "regen", "fastuse", "fasteat", "blink");
        family("esp", "playeresp", "itemesp", "tracers", "chams", "hitcolor");
        family("blockesp", "chestesp", "holeesp");
        family("surround", "holefill");
        family("waypoints", "breadcrumbs");
        family("camera", "nofov", "motionblur");
        family("fullbright", "ambience", "timeshift", "weather", "nightsky");
        family("fireworks", "killeffect");
        family("particles", "cape");
        family("hud", "item_counter", "scoreboard", "targethud", "crosshair", "notifications", "text_shadows");
        family("animations", "blockanimation");
        family("autoqueue", "autogg");
        family("liquidwalk", "waterwalk", "jesus");
        family("highjump", "longjump");
    }

    private static void family(String root, String... children) {
        for (String child : children) parents.put(child, root);
    }

    static boolean child(ClientModule module) { return parents.containsKey(module.id); }
    static boolean expandable(ClientModule module) { return parents.containsValue(module.id); }

    static List<ClientModule> category(ModuleManager manager, ClientModule.Category category, String expanded) {
        List<ClientModule> entries = new ArrayList<>();
        for (ClientModule module : manager.all()) {
            if (module.category != category || child(module)) continue;
            entries.add(module);
            if (expanded != null && !module.id.equals(expanded)) continue;
            for (ClientModule member : manager.all()) if (module.id.equals(parents.get(member.id))) entries.add(member);
        }
        return entries;
    }
}
