package cn.hanabi.ui;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.awt.Desktop;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;

/** Player-created elements in the HUD layout editor. Coordinates are relative to the available travel. */
final class CustomHud {
    private static final Gson JSON = new Gson();
    private final Minecraft mc;
    private final Path folder;
    private final List<Element> elements = new ArrayList<>();
    private final List<String> filenames = new ArrayList<>();
    private Element selected;
    private boolean dragging, imageInput;
    private int offsetX, offsetY;
    private EditField field, colorField;
    private Rectangle fieldBounds = new Rectangle();
    private String error;

    private static final class Element {
        boolean image;
        String value;
        int size;
        int color = 0xffffffff;
        float u = .5f, v = .5f;
        transient Rectangle bounds = new Rectangle();
        transient ResourceLocation texture;
        transient int pixelWidth, pixelHeight;
        transient boolean attempted;
    }

    CustomHud(Minecraft mc, Path folder, Properties prefs) {
        this.mc = mc;
        this.folder = folder.toAbsolutePath().normalize();
        try {
            for (JsonElement data : new JsonParser().parse(prefs.getProperty("widgets", "[]")).getAsJsonArray()) {
                if (!data.isJsonObject()) continue;
                try {
                    Element item = JSON.fromJson(data, Element.class);
                    if (item.value == null || item.value.trim().isEmpty()) continue;
                    item.u = unit(item.u);
                    item.v = unit(item.v);
                    item.size = boundedSize(item.image, item.size);
                    elements.add(item);
                } catch (RuntimeException invalid) { LogManager.getLogger("Hanabi").warn("Invalid HUD element", invalid); }
            }
        } catch (RuntimeException invalid) { LogManager.getLogger("Hanabi").warn("Invalid HUD layout", invalid); }
    }

    void store(Properties prefs) { prefs.setProperty("widgets", JSON.toJson(elements)); }
    private static float unit(float n) { return Float.isFinite(n) ? Math.max(0, Math.min(1, n)) : .5f; }
    private static int boundedSize(boolean image, int size) {
        return image ? Math.max(8, Math.min(256, size)) : Math.max(6, Math.min(40, size));
    }

    private BufferedImage readImage(String filename) throws IOException {
        Path path = folder.resolve(filename).normalize();
        if (!folder.equals(path.getParent()) || !filename.toLowerCase(Locale.ROOT).endsWith(".png"))
            throw new IOException("Expected a PNG in the HUD images folder");
        try (ImageInputStream input = ImageIO.createImageInputStream(path.toFile())) {
            if (input == null) throw new IOException("Missing image");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unreadable image");
            ImageReader reader = readers.next();
            try {
                if (!reader.getFormatName().equalsIgnoreCase("png")) throw new IOException("Expected PNG");
                reader.setInput(input);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                ImageReadParam param = reader.getDefaultReadParam();
                int sample = Math.max(1, (int)Math.ceil(Math.max(w, h) / 512d));
                param.setSourceSubsampling(sample, sample, 0, 0);
                return reader.read(0, param);
            } finally { reader.dispose(); }
        }
    }

    private void upload(Element item, BufferedImage image) {
        releaseTexture(item);
        item.texture = mc.getTextureManager().getDynamicTextureLocation("hud_image", new DynamicTexture(image));
        item.pixelWidth = image.getWidth();
        item.pixelHeight = image.getHeight();
        item.attempted = true;
    }

    private void releaseTexture(Element item) {
        if (item.texture != null) mc.getTextureManager().deleteTexture(item.texture);
        item.texture = null;
    }

    void draw(int width, int height, boolean editing) {
        for (Element item : elements) {
            if (item.image && !item.attempted) {
                item.attempted = true;
                try { upload(item, readImage(item.value)); }
                catch (IOException | IllegalArgumentException e) { LogManager.getLogger("Hanabi").warn("Could not load HUD image {}", item.value); }
            }
            int w, h;
            boolean picture = item.image && item.texture != null;
            if (picture) {
                float scale = Math.min(item.size, Math.min(width, height)) / (float)Math.max(item.pixelWidth, item.pixelHeight);
                w = Math.max(1, Math.round(item.pixelWidth * scale));
                h = Math.max(1, Math.round(item.pixelHeight * scale));
            } else {
                if (item.image && !editing) continue;
                int font = item.image ? 10 : item.size;
                w = Math.min(width, (int)Math.ceil(HanabiUi.width(mc, item.value, font)) + 2);
                h = Math.min(height, font + 3);
            }
            int x = Math.round(item.u * (width - w)), y = Math.round(item.v * (height - h));
            item.bounds.setBounds(x, y, w, h);
            if (picture) HanabiUi.image(mc, item.texture, x, y, w, h, 0, 0, item.pixelWidth, item.pixelHeight, item.pixelWidth, item.pixelHeight);
            else {
                int font = item.image ? 10 : item.size;
                String label = w == width ? HanabiUi.fit(mc, item.value, font, width) : item.value;
                HanabiUi.text(mc, label, x, y, font, item.image ? 0xffff9999 : item.color, true);
            }
            if (editing && item == selected) UiShape.box(x-1,y-1,w+2,h+2,1,0,0xffacd8f5,1);
        }
    }

    void begin(boolean image, boolean edit) {
        if (!edit) selected = null;
        imageInput = image;
        String value = edit ? selected.value : "";
        if (image) {
            refreshFiles();
            if (!edit && !filenames.isEmpty()) value = filenames.get(0);
        }
        field = new EditField(mc, value, 255);
        field.focus(true);
        colorField = image ? null : new EditField(mc, String.format(Locale.ROOT, "#%06X", edit ? selected.color & 0xffffff : 0xffffff), 7);
        error = null;
    }

    private void refreshFiles() {
        filenames.clear();
        try {
            Files.createDirectories(folder);
            try (Stream<Path> paths = Files.list(folder)) {
                paths.filter(Files::isRegularFile).map(p -> p.getFileName().toString())
                    .filter(name -> name.toLowerCase(Locale.ROOT).endsWith(".png"))
                    .sorted(String.CASE_INSENSITIVE_ORDER).forEach(filenames::add);
            }
        } catch (IOException e) { LogManager.getLogger("Hanabi").warn("Could not list HUD images", e); }
    }

    boolean modal() { return field != null; }
    void clearSelection() { selected = null; dragging = false; field = null; }
    boolean select(int x, int y) {
        clearSelection();
        for (int i = elements.size()-1; i >= 0; i--) {
            Element item = elements.get(i);
            if (item.bounds.contains(x,y)) {
                selected = item;
                offsetX = x - item.bounds.x;
                offsetY = y - item.bounds.y;
                dragging = true;
                return true;
            }
        }
        return false;
    }
    boolean drag(int x, int y, int w, int h) {
        if (!dragging || selected == null) return false;
        selected.u = unit((x - offsetX) / (float)Math.max(1, w-selected.bounds.width));
        selected.v = unit((y - offsetY) / (float)Math.max(1, h-selected.bounds.height));
        return true;
    }
    boolean release() { boolean was = dragging; dragging = false; return was; }

    void toolbar(ModernClickGui ui, int left) {
        ui.button(left, 7, 49, ModernClickGui.tr("add_text"), UiIcon.PANELS, () -> { ui.selected = null; begin(false,false); });
        ui.button(left+51, 7, 49, ModernClickGui.tr("add_image"), UiIcon.PALETTE, () -> { ui.selected = null; begin(true,false); });
        if (selected == null || modal()) return;
        int x = (ui.width-164)/2, y = ui.height-20;
        ui.box(x-3,y-2,170,18,ui.surface());
        ui.button(x,y,42,ModernClickGui.tr("modify"),UiIcon.SLIDERS,()->begin(selected.image,true));
        ui.button(x+44,y,31,"−",UiIcon.RESET,()->resize(ui,-1));
        ui.button(x+77,y,31,"+",UiIcon.SLIDERS,()->resize(ui,1));
        ui.button(x+110,y,54,ModernClickGui.tr("remove"),UiIcon.RESET,()->{
            releaseTexture(selected); elements.remove(selected); clearSelection(); ui.save();
        });
    }
    private void resize(ModernClickGui ui, int step) {
        selected.size = boundedSize(selected.image, selected.size + step * (selected.image ? 8 : 1));
        ui.save();
    }

    void dialog(ModernClickGui ui, GuiSpace space) {
        ui.zones.clear(); ui.actions.clear();
        ui.flat(0,0,ui.width,ui.height,0x88000000);
        int w = Math.min(230,ui.width-8), x=(ui.width-w)/2, y=(ui.height-86)/2;
        ui.box(x,y,w,86,ui.surface());
        ui.text(ModernClickGui.tr(imageInput ? "image_file" : "text_value"),x+8,y+10,9,ui.ink());
        fieldBounds.setBounds(x+8,y+19,w-16,16);
        field.draw(space,fieldBounds.x,fieldBounds.y,fieldBounds.width,16,"",ui.mx,ui.my);
        ui.hit(fieldBounds.x,fieldBounds.y,fieldBounds.width,16,()->{
            if (colorField != null) colorField.focus(false);
            field.click(ui.mx,fieldBounds.x);
        });
        if (imageInput) {
            ui.button(x+8,y+39,55,ModernClickGui.tr("folder"),UiIcon.PACKAGE,()->{
                try { Files.createDirectories(folder); Desktop.getDesktop().open(folder.toFile()); }
                catch (IOException | RuntimeException e) { error = folder.toString(); }
            });
            ui.button(x+65,y+39,55,ModernClickGui.tr("next_image"),UiIcon.CHEVRON,()->{
                refreshFiles();
                if (!filenames.isEmpty()) field.replace(filenames.get((filenames.indexOf(field.text())+1)%filenames.size()));
            });
        }
        if (colorField != null) {
            ui.text(ModernClickGui.tr("text_color"),x+8,y+45,8,ui.muted());
            int left = x+w-74;
            colorField.draw(space,left,y+38,66,15,"#FFFFFF",ui.mx,ui.my);
            ui.hit(left,y+38,66,15,()->{ field.focus(false); colorField.click(ui.mx,left); });
        }
        if (error != null) ui.fit(error,x+8,y+59,8,w-16,0xffff8888);
        ui.button(x+w-104,y+68,46,ModernClickGui.tr("cancel"),UiIcon.RESET,()->field=null);
        ui.button(x+w-56,y+68,48,ModernClickGui.tr("done"),UiIcon.CHECK,()->apply(ui));
    }
    private void apply(ModernClickGui ui) {
        String value = field.text();
        if (value.trim().isEmpty()) { error=ModernClickGui.tr("value_required"); return; }
        Element item = selected == null ? new Element() : selected;
        if (imageInput) {
            try { upload(item, readImage(value)); }
            catch (IOException | IllegalArgumentException e) { error=ModernClickGui.tr("image_error"); return; }
        }
        if (colorField != null) {
            String rgb = colorField.text();
            if (!rgb.matches("#?[0-9a-fA-F]{6}")) { error=ModernClickGui.tr("color_error"); return; }
            item.color = 0xff000000 | Integer.parseInt(rgb.startsWith("#") ? rgb.substring(1) : rgb,16);
        }
        item.value = value;
        item.image = imageInput;
        if (selected == null) { item.size=imageInput?64:12; elements.add(item); }
        selected = item;
        field = null;
        ui.save();
    }
    boolean key(ModernClickGui ui, char ch, int key) {
        if (modal()) {
            if (key==1) field=null;
            else if (key==28 || key==156) apply(ui);
            else if (key==15 && colorField!=null) {
                boolean selectColor = field.focused();
                field.focus(!selectColor); colorField.focus(selectColor);
            } else if (colorField!=null && colorField.focused()) colorField.key(ch,key);
            else field.key(ch,key);
            return true;
        }
        if (selected != null && (key==200 || key==208 || key==203 || key==205)) {
            int step=net.minecraft.client.gui.GuiScreen.isShiftKeyDown()?8:1;
            selected.u=unit(selected.u+(key==203?-step:key==205?step:0)/(float)Math.max(1,ui.width-selected.bounds.width));
            selected.v=unit(selected.v+(key==200?-step:key==208?step:0)/(float)Math.max(1,ui.height-selected.bounds.height));
            ui.save(); return true;
        }
        return false;
    }
}
