package cn.hanabi.features;

import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.Setting;

/** A switch with the controls consumed by its game hook. */
public final class Feature extends ClientModule {
    Setting.Mode mode;
    Setting.Slider amount;
    Setting.Text text;
    ColorSetting color;
    ItemSetting items;

    Feature(String id, Category category) {
        super(id, category, false);
    }

    Feature modes(String initial, String... choices) {
        mode = setting(new Setting.Mode("mode", initial, choices));
        return this;
    }

    Setting.Mode choice(String name, String initial, String... choices) {
        return setting(new Setting.Mode(name, initial, choices));
    }

    Setting.Mode choiceWhen(
        String name, String initial, java.util.function.BooleanSupplier visible, String... choices) {
        return setting("general", new Setting.Mode(name, initial, choices), visible);
    }

    Setting.Slider distance(String name, double min, double max, double initial) {
        return setting(new Setting.Slider(name, min, max, .1, initial));
    }

    public boolean using(String choice) {
        return mode.get().equals(choice);
    }

    Setting.Option toggle(String name, boolean initial) {
        return setting(new Setting.Option(name, initial));
    }

    Setting.Option optionWhen(String name, boolean initial, java.util.function.BooleanSupplier visible) {
        return setting("general", new Setting.Option(name, initial), visible);
    }

    Setting.Slider slider(String name, int min, int max, int initial) {
        return setting(new Setting.Slider(name, min, max, initial));
    }

    Setting.Slider sliderWhen(
        String name, int min, int max, int initial, java.util.function.BooleanSupplier visible) {
        return setting("general", new Setting.Slider(name, min, max, initial), visible);
    }

    Setting.Slider fineSliderWhen(String name, double min, double max, double step, double initial,
                                  java.util.function.BooleanSupplier visible) {
        return setting("general", new Setting.Slider(name, min, max, step, initial), visible);
    }

    Feature rangeWhen(String name, int min, int max, int initial, String choice) {
        amount = sliderWhen(name, min, max, initial, () -> using(choice));
        return this;
    }

    Feature range(String name, int min, int max, int initial) {
        amount = setting(new Setting.Slider(name, min, max, initial));
        return this;
    }

    Feature tint(int initial) {
        color = setting(new ColorSetting("tint", initial));
        return this;
    }

    ColorSetting tintWhen(String id, int initial, java.util.function.BooleanSupplier visible) {
        return setting("general", new ColorSetting(id, initial), visible);
    }

    Feature text(String name, String initial) {
        text = textControl(name, initial);
        return this;
    }

    Setting.Text textControl(String name, String initial) {
        return setting(new Setting.Text(name, initial, 128));
    }

    Feature itemsWhen(String initial, java.util.function.BooleanSupplier visible) {
        items = setting("items", new ItemSetting("items", true, initial), visible);
        return this;
    }

    ItemSetting itemList(String name, java.util.function.BooleanSupplier visible, String... initial) {
        return setting("items", new ItemSetting(name, true, initial), visible);
    }

    Feature items(String... initial) {
        items = setting(new ItemSetting("items", true, initial));
        return this;
    }

    public boolean matchesBlock(net.minecraft.block.state.IBlockState state) {
        net.minecraft.block.Block block = state.getBlock();
        String id = net.minecraft.block.Block.blockRegistry.getNameForObject(block).toString();
        return items.get().contains(id) || items.get().contains(id + "@" + block.damageDropped(state));
    }

    public int value() {
        return amount.get().intValue();
    }
    public int argb() {
        return color.get().sample(0, System.currentTimeMillis());
    }
}
