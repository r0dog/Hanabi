package cn.hanabi.features;

import cn.hanabi.module.ClientModule.Category;
import cn.hanabi.module.ModuleManager;
import java.util.ArrayList;
import java.util.List;

abstract class FeatureGroup {
    private final List<Feature> modules = new ArrayList<>();

    protected Feature add(String id, Category category) {
        Feature feature = new Feature(id, category);
        modules.add(feature);
        return feature;
    }

    final void register(ModuleManager manager) {
        for (Feature feature : modules)
            manager.register(feature);
    }
}
