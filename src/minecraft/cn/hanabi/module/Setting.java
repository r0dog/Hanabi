package cn.hanabi.module;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.function.BooleanSupplier;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public abstract class Setting<T> {
    public final String id;
    private final T defaultValue;
    private volatile T value;
    String group = "general";
    BooleanSupplier visibility = () -> true;
    public final boolean visible() {
        return visibility.getAsBoolean();
    }
    public final String group() {
        return group;
    }
    private Consumer<JsonElement> changed;

    protected Setting(String id, T initial) {
        this.id = id;
        this.defaultValue = initial;
        this.value = initial;
    }

    public final T get() {
        return value;
    }

    public final void reset() {
        assign(defaultValue);
    }

    protected final void assign(T next) {
        if (value.equals(next))
            return;
        value = next;
        if (changed != null)
            changed.accept(json());
    }

    public final void bind(JsonElement stored, Consumer<JsonElement> changed) {
        if (stored != null)
            read(stored);
        this.changed = changed;
        changed.accept(json());
    }

    protected void read(JsonElement data) {
        if (data.isJsonPrimitive())
            restore(data.getAsJsonPrimitive());
    }
    protected void restore(JsonPrimitive data) {}
    protected abstract JsonElement json();

    public static final class Option extends Setting<Boolean> {
        public Option(String id, boolean initial) {
            super(id, initial);
        }
        public void set(boolean value) {
            assign(value);
        }
        protected void restore(JsonPrimitive data) {
            if (data.isBoolean())
                set(data.getAsBoolean());
        }
        protected JsonPrimitive json() {
            return new JsonPrimitive(get());
        }
    }

    public static final class Slider extends Setting<Double> {
        public final double min, max, step;
        public Slider(String id, double min, double max, double initial) {
            this(id, min, max, 1, initial);
        }
        public Slider(String id, double min, double max, double step, double initial) {
            super(id, initial);
            if (!(min < max && step > 0 && initial >= min && initial <= max))
                throw new IllegalArgumentException(id);
            this.min = min;
            this.max = max;
            this.step = step;
        }
        public void set(double value) {
            if (!Double.isFinite(value))
                return;
            double bounded = Math.max(min, Math.min(max, value));
            long ticks = Math.round((bounded - min) / step);
            double snapped = BigDecimal.valueOf(step)
                                     .multiply(BigDecimal.valueOf(ticks))
                                     .add(BigDecimal.valueOf(min))
                                     .doubleValue();
            assign(bounded == max ? max : Math.max(min, Math.min(max, snapped)));
        }
        public float fraction() {
            return (float) ((get() - min) / (max - min));
        }
        public String formatted() {
            return BigDecimal.valueOf(get()).stripTrailingZeros().toPlainString();
        }
        protected void restore(JsonPrimitive data) {
            if (data.isNumber())
                set(data.getAsDouble());
        }
        protected JsonPrimitive json() {
            return new JsonPrimitive(get());
        }
    }

    public static final class Text extends Setting<String> {
        public final int limit;
        public Text(String id, String initial, int limit) {
            super(id, initial);
            if (limit < 1 || initial.length() > limit)
                throw new IllegalArgumentException(id);
            this.limit = limit;
        }
        public void set(String value) {
            int end = Math.min(value.length(), limit);
            if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1)))
                end--;
            assign(value.substring(0, end));
        }
        protected void restore(JsonPrimitive data) {
            if (data.isString())
                set(data.getAsString());
        }
        protected JsonPrimitive json() {
            return new JsonPrimitive(get());
        }
    }

    public static final class Mode extends Setting<String> {
        public final List<String> choices;
        public String choiceKey(String choice) {
            return ("hud_detail".equals(id) && !"none".equals(choice) ? "hanabi.setting." : "hanabi.value.") + choice;
        }
        public Mode(String id, String initial, String... choices) {
            super(id, initial);
            this.choices = Collections.unmodifiableList(Arrays.asList(choices.clone()));
            if (!this.choices.contains(initial))
                throw new IllegalArgumentException(id);
        }
        public void set(String next) {
            if (choices.contains(next))
                assign(next);
        }
        protected void restore(JsonPrimitive data) {
            if (data.isString())
                set(data.getAsString());
        }
        protected JsonPrimitive json() {
            return new JsonPrimitive(get());
        }
    }
}
