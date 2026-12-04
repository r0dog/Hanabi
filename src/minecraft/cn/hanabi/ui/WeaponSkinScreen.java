package cn.hanabi.ui;

import cn.hanabi.knife.KnifeSkins;
import cn.hanabi.knife.KnifePreview;
import cn.hanabi.knife.WeaponTarget;
import net.minecraft.client.platform.Keyboard;
import net.minecraft.client.platform.Mouse;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;

/** Weapon mappings and animation previews. */
public final class WeaponSkinScreen extends GuiScreen {
    private static final int INK = 0xfff2f6f8, MUTED = 0xffa6b5c4, ACCENT = 0xff85e3cd;
    private static final int DONE = 1, HELD = 2, ORIGINAL = 3, INHERIT = 4;
    private static final int PREV_TARGET = 5, NEXT_TARGET = 6, PREV_SKIN = 7, NEXT_SKIN = 8;
    private static final int DRAW = 9, SWING = 10, INSPECT = 11;
    private static final int TARGET = 100, SKIN = 300;
    private static final WeaponTarget[] TARGETS = WeaponTarget.values();
    private final GuiScreen parent;
    private KnifeSkins skins;
    private KnifePreview preview;
    private int stageX, stageY, stageWidth, stageHeight, headingWidth;
    private WeaponTarget selected;
    private int x, y, panelWidth, panelHeight, split, targetRows, skinCells, targetPage, skinPage;

    public WeaponSkinScreen(GuiScreen parent) { this.parent = parent; }

    @Override public void initGui() {
        skins = mc.getHanabi().knives();
        if (preview == null) preview = new KnifePreview(skins);
        if (selected == null) selected = held() == null ? WeaponTarget.ALL : held();
        panelWidth = Math.min(625, width - 12);
        panelHeight = Math.min(370, height - 12);
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;
        split = x + Math.min(165, Math.max(99, panelWidth * 27 / 100));
        targetRows = Math.max(1, (panelHeight - 81) / 19);
        targetPage = selected.ordinal() / targetRows;
        rebuild(true);
    }

    private WeaponTarget held() { return mc.thePlayer == null ? null : WeaponTarget.of(mc.thePlayer.getHeldItem()); }

    private static String label(String id) {
        return KnifeSkins.VANILLA.equals(id) ? I18n.format("hanabi.knife.original") : SettingsEditor.choice(id);
    }

    private void rebuild(boolean revealSkin) {
        buttonList.clear();
        int edge = x + panelWidth - 9, right = split + 10, contentWidth = edge - right;
        int footer = y + panelHeight - 22;
        add(DONE, edge - 40, y + 8, 40, 18, I18n.format("gui.done"), false);
        Tile held = add(HELD, edge - 131, y + 8, 86, 18, I18n.format("hanabi.knife.held"), false);
        held.enabled = held() != null;
        int left = x + 8, listWidth = split - left - 7;
        for (int row = 0; row < targetRows; row++) {
            int index = targetPage * targetRows + row;
            if (index >= TARGETS.length) break;
            WeaponTarget target = TARGETS[index];
            Tile tile = add(TARGET + index, left, y + 54 + row*19, listWidth, 17, target.label(), target == selected);
            tile.target = target;
        }
        int targetPages = (TARGETS.length + targetRows - 1) / targetRows;
        pager(PREV_TARGET, NEXT_TARGET, left, footer, listWidth, targetPage, targetPages);

        String assigned = skins.assigned(selected);
        int optionWidth = Math.min(61, (contentWidth - 60) / 2);
        boolean root = selected == WeaponTarget.ALL;
        headingWidth = contentWidth - (root ? 1 : 2) * (optionWidth+4);
        if (!root) add(INHERIT, edge-2*optionWidth-4, y+39, optionWidth, 18, I18n.format("hanabi.knife.inherit"), assigned == null);
        add(ORIGINAL, edge-optionWidth, y+39, optionWidth, 18, I18n.format("hanabi.knife.original"),
            KnifeSkins.VANILLA.equals(assigned) || root && assigned == null);

        int columns = Math.min(6, Math.max(2, contentWidth / 58));
        int rows = panelHeight >= 335 && skins.choices.size() > columns ? 2 : 1;
        int tileHeight = panelHeight >= 270 ? 44 : 37;
        int tileWidth = (contentWidth - (columns-1)*4) / columns;
        int gridY = footer - rows*(tileHeight+3);
        int controlsY = gridY-23;
        stageX = right;
        stageY = y+63;
        stageWidth = contentWidth;
        stageHeight = Math.max(1, controlsY-stageY-4);
        preview.select(skins.effective(selected));
        int actionWidth = (contentWidth-8) / 3;
        action(DRAW, right, controlsY, actionWidth, "draw", KnifePreview.Action.DRAW);
        action(SWING, right+actionWidth+4, controlsY, actionWidth, "swing", KnifePreview.Action.SWING);
        action(INSPECT, right+2*(actionWidth+4), controlsY, contentWidth-2*(actionWidth+4), "inspect", KnifePreview.Action.INSPECT);
        skinCells = rows * columns;
        if (revealSkin) skinPage = Math.max(0, skins.choices.indexOf(skins.effective(selected))) / skinCells;
        int pages = (skins.choices.size() + skinCells - 1) / skinCells;
        skinPage = Math.min(skinPage, pages - 1);
        for (int n = 0; n < skinCells; n++) {
            int index = skinPage * skinCells + n;
            if (index >= skins.choices.size()) break;
            String skin = skins.choices.get(index);
            Tile tile = add(SKIN + index, right + n%columns*(tileWidth+4), gridY + n/columns*(tileHeight+3),
                tileWidth, tileHeight, label(skin), skin.equals(assigned));
            tile.skin = skin;
        }
        pager(PREV_SKIN, NEXT_SKIN, right, footer, contentWidth, skinPage, pages);
    }

    private Tile add(int id, int x, int y, int w, int h, String text, boolean selected) {
        Tile tile = new Tile(id, x, y, w, h, text, selected);
        buttonList.add(tile);
        return tile;
    }

    private void action(int id, int x, int y, int w, String key, KnifePreview.Action action) {
        Tile tile = add(id, x, y, w, 18, I18n.format("hanabi.knife.preview." + key), false);
        tile.action = action;
        tile.enabled = preview.supports(action);
    }

    private void pager(int prev, int next, int x, int y, int width, int page, int pages) {
        if (pages <= 1) return;
        add(prev, x, y, 23, 15, "‹", false).enabled = page > 0;
        add(next, x + width-23, y, 23, 15, "›", false).enabled = page + 1 < pages;
    }

    @Override public void drawScreen(int mx, int my, float partial) {
        if (mc.theWorld == null) HanabiUi.lake(mc, width, height);
        else drawDefaultBackground();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        UiShape.box(x,y,panelWidth,panelHeight,6,0xff18212a,0xff45515c,1);
        drawRect(x+1, y+33, x+panelWidth-1, y+34, 0xff36434f);
        drawRect(split, y+34, split+1, y+panelHeight-4, 0xff36434f);
        HanabiUi.text(mc, I18n.format("hanabi.knife.title"), x+10,y+10,15,INK,false);
        HanabiUi.text(mc, I18n.format("hanabi.knife.targets"), x+10,y+40,10,MUTED,false);
        HanabiUi.text(mc, fit(selected.label(), headingWidth, 13), split+10,y+41,13,INK,false);
        String active = skins.effective(selected);
        String current = KnifeSkins.VANILLA.equals(active) || skins.choices.contains(active)
            ? label(active) : I18n.format("hanabi.knife.unavailable", active);
        preview.select(active);
        UiShape.box(stageX, stageY, stageWidth, stageHeight, 3, 0xff293943, 0xff435764, 1);
        drawGradientRect(stageX+2, stageY+2, stageX+stageWidth-2, stageY+stageHeight-2, 0xff344955, 0xff1d2933);
        boolean rendered = preview.render(mc, stageX+2, stageY+2, stageWidth-4, stageHeight-4);
        if (rendered) {
            HanabiUi.text(mc, fit(current, stageWidth-12, 10), stageX+6, stageY+5, 10, INK, true);
        } else {
            String empty = KnifeSkins.VANILLA.equals(active) ? I18n.format("hanabi.knife.preview.empty") : current;
            HanabiUi.centered(mc, fit(empty, stageWidth-12, 10), stageX+stageWidth/2f, stageY+stageHeight/2f-5, 10, MUTED, false);
        }
        int footer = y + panelHeight - 22;
        pageText(x+8, split-7, footer, targetPage, (TARGETS.length+targetRows-1)/targetRows);
        pageText(split+10, x+panelWidth-9, footer, skinPage, (skins.choices.size()+skinCells-1)/skinCells);
        super.drawScreen(mx, my, partial);
        GlStateManager.enableDepth();
    }

    private void pageText(int left, int right, int top, int page, int pages) {
        if (pages > 1) HanabiUi.centered(mc, (page+1)+" / "+pages, (left+right)/2f, top+3, 9, MUTED, false);
    }

    private String fit(String s, int width, int size) {
        if (HanabiUi.width(mc,s,size) <= width) return s;
        int end = s.length();
        while (end > 0 && HanabiUi.width(mc,s.substring(0,end)+"…",size) > width) end = s.offsetByCodePoints(end,-1);
        return s.substring(0,end)+"…";
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == DONE) { mc.displayGuiScreen(parent); return; }
        if (button instanceof Tile && ((Tile)button).action != null) {
            preview.play(((Tile)button).action);
            return;
        }
        if (button.id >= SKIN) {
            String skin = skins.choices.get(button.id-SKIN);
            skins.assign(selected, skin);
            preview.select(skin);
            preview.play(KnifePreview.Action.DRAW);
        }
        else if (button.id >= TARGET) select(TARGETS[button.id-TARGET]);
        else switch (button.id) {
            case HELD: if (held() != null) select(held()); break;
            case INHERIT: skins.assign(selected, null); break;
            case ORIGINAL: skins.assign(selected, KnifeSkins.VANILLA); break;
            case PREV_TARGET: targetPage--; break;
            case NEXT_TARGET: targetPage++; break;
            case PREV_SKIN: skinPage--; break;
            case NEXT_SKIN: skinPage++; break;
            default: return;
        }
        rebuild(false);
    }

    private void select(WeaponTarget target) {
        selected = target;
        targetPage = selected.ordinal()/targetRows;
        skinPage = Math.max(0, skins.choices.indexOf(skins.effective(target))) / Math.max(skinCells,1);
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Integer.signum(Mouse.getEventDWheel());
        if (wheel == 0) return;
        int mx = Mouse.getEventX()*width/mc.displayWidth, my = height-Mouse.getEventY()*height/mc.displayHeight-1;
        if (mx < x || mx >= x+panelWidth || my < y+34 || my >= y+panelHeight) return;
        if (mx < split) targetPage = Math.max(0,Math.min((TARGETS.length-1)/targetRows, targetPage-wheel));
        else skinPage = Math.max(0,Math.min((skins.choices.size()-1)/skinCells, skinPage-wheel));
        rebuild(false);
    }

    @Override protected void keyTyped(char ch, int key) throws IOException {
        if (key == 1 || mc.gameSettings.weaponSkinSettings.menuKey.matches(key)) {
            if (!Keyboard.isRepeatEvent()) mc.displayGuiScreen(parent);
        } else super.keyTyped(ch, key);
    }

    private final class Tile extends GuiButton {
        final boolean chosen;
        String skin;
        WeaponTarget target;
        KnifePreview.Action action;

        Tile(int id, int x, int y, int w, int h, String label, boolean chosen) {
            super(id,x,y,w,h,label);
            this.chosen = chosen;
        }

        @Override public void drawButton(Minecraft mc, int mx, int my) {
            if (action != null) enabled = preview.supports(action);
            boolean active = action == null ? chosen : preview.playing(action);
            hovered = enabled && mousePressed(mc,mx,my);
            int fill = active ? 0xff21483f : hovered ? 0xff334652 : target != null ? 0xff1b2630 : 0xff25313d;
            UiShape.box(xPosition,yPosition,width,height,3,fill,active ? ACCENT : 0xff384754,active ? 1 : .5f);
            int color = !enabled ? 0xff79858e : active ? ACCENT : INK;
            if (skin != null) {
                ResourceLocation icon = skins.previewIcon(skin);
                int size = Math.min(width-8, height-16);
                if (icon != null && size > 0) HanabiUi.image(mc,icon,xPosition+(width-size)/2,yPosition+2,size,size,0,0,1,1,1,1);
                HanabiUi.centered(mc,fit(displayString,width-5,10),xPosition+width/2f,yPosition+height-13,10,color,false);
            } else if (target != null) {
                int inset = 6;
                if (target.isItem()) {
                    Item item = Item.getByNameOrId("minecraft:"+target.key);
                    mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
                    GlStateManager.color(1,1,1,1);
                    drawTexturedModalRect(xPosition+4,yPosition+2,mc.getRenderItem().getItemModelMesher().getParticleIcon(item),13,13);
                    inset = 21;
                }
                String assigned = skins.assigned(target);
                ResourceLocation mapped = assigned == null ? null : skins.previewIcon(assigned);
                if (mapped != null)
                    HanabiUi.image(mc,mapped,xPosition+width-17,yPosition+2,13,13,0,0,1,1,1,1);
                HanabiUi.text(mc,fit(displayString,width-inset-(mapped == null ? 4 : 20),10),xPosition+inset,yPosition+3,10,color,false);
            } else {
                HanabiUi.centered(mc,fit(displayString,width-3,10),xPosition+width/2f,yPosition+(height-11)/2f,10,color,false);
            }
        }
    }
}
