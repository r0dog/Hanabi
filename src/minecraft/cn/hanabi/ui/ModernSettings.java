package cn.hanabi.ui;

import cn.hanabi.platform.Keyboard;
import cn.hanabi.module.*;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

/** Edits the registered settings directly so visibility rules and config bindings stay shared with the older themes. */
final class ModernSettings {
    private final ModernClickGui ui;
    private final KeybindControl keys = new KeybindControl();
    private final Rectangle field = new Rectangle(), menu = new Rectangle();
    private Setting.Mode mode;
    private Setting.Slider slider;
    private Setting.Text text;
    private EditField input;
    private SettingsEditor picker;
    private GuiSpace pickerSpace;
    private final ScrollMotion choicesScroll = new ScrollMotion();
    private int choiceOffset, sliderX, sliderWidth;

    ModernSettings(ModernClickGui ui) { this.ui = ui; }
    private Minecraft mc() { return Minecraft.getMinecraft(); }
    private void save() { mc().getHanabi().config().save(); }

    List<Setting<?>> hudSettings(HudOverlay module) {
        List<Setting<?>> result = new ArrayList<>();
        for (Setting<?> s : module.settings())
            if (s.visible() && (s == module.hudStyle || s instanceof KeybindSetting || s.group().equals(HudOverlay.LIST) || s.group().equals("list_filter") ||
                    s.group().equals("hidden_categories"))) result.add(s);
        return result;
    }

    void draw(ClientModule module, int left, int top, int right) {
        List<Setting<?>> visible = new ArrayList<>();
        for (Setting<?> s : module.settings()) if (s.visible()) visible.add(s);
        int scroll = ui.settingsOffset(visible.size(),16);
        for (int i=Math.max(0,scroll/16); i<visible.size(); i++) {
            int y=top+i*16-scroll;
            if(y-8>=ui.wy+ui.windowHeight-25) break;
            row(visible.get(i),left,y,right);
        }
    }

    void row(Setting<?> s, int left, int y, int right) {
        int width = Math.min(90, Math.max(36, (right - left) / 2));
        int x = right - width;
        ui.fit(SettingsEditor.title(s), left, y, 8, x - left - 3, ui.ink());
        if (s instanceof Setting.Option) {
            Setting.Option option = (Setting.Option)s;
            ui.activeRow = (ui.editing && ui.selected!=null ? ui.selected.part.name() : ui.module.id) + "." + s.id;
            ui.toggle(right-15,y,option.get(),()->{option.set(!option.get());save();});
        } else if (s instanceof Setting.Slider) {
            Setting.Slider number = (Setting.Slider)s;
            int track = Math.max(12,width-27);
            ui.flat(x,y,track,1,ui.line());
            float end = track * number.fraction();
            ui.flat(x,y,end,1,ui.accent());
            ui.box(x+end-2,y-2,4,5,ui.accent());
            ui.fit(number.formatted(),x+track+4,y,7,24,ui.muted());
            ui.hit(x-2,y-6,track+4,12,()->{slider=number;sliderX=x;sliderWidth=track;drag(ui.mx,ui.my);});
        } else {
            String value;
            if (s instanceof Setting.Mode) {
                value = SettingsEditor.choice((Setting.Mode)s,((Setting.Mode)s).get());
            } else if (s instanceof KeybindSetting) {
                KeybindSetting binding = (KeybindSetting)s;
                value = keys.listening() ? I18n.format("hanabi.keybind.listen") :
                        binding.get() == Keyboard.KEY_NONE ? I18n.format("hanabi.keybind.none") : binding.keyName();
            } else if (s instanceof ColorSetting) {
                ColorSetting.Paint color = ((ColorSetting)s).get();
                value = I18n.format("hanabi.color." + color.mode.name().toLowerCase(java.util.Locale.ROOT));
            } else if (s instanceof ItemSetting || s instanceof ModuleSelection) {
                value = I18n.format("hanabi.pick", ((java.util.Set<?>)s.get()).size());
            } else {
                value = String.valueOf(s.get());
            }
            ui.box(x,y-5,width,11,ui.well());
            if (s==text) input.drawText(new GuiSpace(mc(),ui.width,ui.height,1f),x+3,y-5,width-6,11,"","",false);
            else ui.fit(value,x+4,y,7.5f,width-16,ui.ink());
            if(s instanceof Setting.Mode) UiIcon.CHEVRON.draw(mc(),right-9,y-3,6,ui.muted(),mode==s?-90:90);
            ui.hit(x,y-6,width,13,()->open(s,x,y,width));
        }
    }

    private void open(Setting<?> s, int x, int y, int width) {
        if (s instanceof Setting.Mode) {
            mode=(Setting.Mode)s;
            field.setBounds(x,y-5,width,11);
            choicesScroll.seek(13*ui.clamp(mode.choices.indexOf(mode.get())-3,0,mode.choices.size()-8));
            positionMenu();
        } else if(s instanceof KeybindSetting) keys.listen((KeybindSetting)s);
        else if(s instanceof Setting.Text) {
            text=(Setting.Text)s;
            input=new EditField(mc(),text.get(),text.limit);
            input.clickText(ui.mx,x+3);
        } else {
            picker=new SettingsEditor(mc(),ui.module,keys,new ModeCombo());
            picker.openPage(s);
            pickerSpace=new GuiSpace(mc(),ui.width,ui.height,
                    Math.min(1f,Math.min(ui.width/(SettingsEditor.W+4f),ui.height/(SettingsEditor.H+4f))));
        }
    }

    private void positionMenu() {
        int rows = Math.min(8,mode.choices.size());
        int h=rows*13+4;
        int y=field.y+field.height+2;
        if(y+h>ui.height)y=field.y-h-2;
        menu.setBounds(field.x,ui.clamp(y,1,ui.height-h-1),field.width,h);
    }
    boolean modal() { return mode!=null || picker!=null; }
    void overlay() {
        if(picker!=null) {
            pickerSpace.begin();
            try { picker.draw(pickerSpace,pixel(ui.mx),pixel(ui.my)); } finally { pickerSpace.end(); }
            return;
        }
        positionMenu();
        UiShape.box(menu.x,menu.y,menu.width,menu.height,3,ui.surface(),ui.line(),.65f);
        int viewport = menu.height-4;
        choiceOffset = choicesScroll.offset(13*mode.choices.size(),viewport);
        ui.beginClip(menu.x,menu.y+2,menu.width,viewport);
        try {
            for(int i=Math.max(0,choiceOffset/13);i<mode.choices.size();i++) {
                int y=menu.y+2+i*13-choiceOffset;
                if (y>=menu.y+menu.height-2) break;
                String choice=mode.choices.get(i);
                if(choice.equals(mode.get()) || ui.over(menu.x,y,menu.width,13))
                    ui.box(menu.x+2,y,menu.width-4,13,ui.highlight());
                ui.fit(SettingsEditor.choice(mode,choice),menu.x+5,y+6,7.5f,menu.width-10,ui.ink());
            }
        } finally { ui.endClip(); }
    }
    private int pixel(int value) { return (int)Math.floor(value/pickerSpace.scale); }

    boolean click(int x,int y,int button) {
        if(keys.listening()){keys.mouse(button,mc());return true;}
        if(picker!=null){
            int px=pixel(x),py=pixel(y);
            if(!picker.contains(px,py) || (py<(pickerSpace.h-SettingsEditor.H)/2+33 && px<(pickerSpace.w-SettingsEditor.W)/2+42)) reset();
            else picker.click(px,py,button);
            return true;
        }
        if(mode!=null){
            int row=y-menu.y-2+choiceOffset;
            if(button==0 && menu.contains(x,y) && y>=menu.y+2 && y<menu.y+menu.height-2 && row>=0 && row/13<mode.choices.size()) {
                mode.set(mode.choices.get(row/13));save();
            }
            mode=null;return true;
        }
        if(text!=null){input.focus(false);text=null;input=null;save();}
        return false;
    }
    boolean drag(int x,int y){
        if(picker!=null){picker.move(pixel(x),pixel(y));return true;}
        if(slider==null)return false;
        slider.set(slider.min+(slider.max-slider.min)*(x-sliderX)/sliderWidth);return true;
    }
    void release(){if(picker!=null)picker.release();if(slider!=null){slider=null;save();}}
    boolean wheel(double delta){
        if(mode!=null){choicesScroll.wheel(delta,18);return true;}
        if(picker!=null){picker.smoothScroll(delta);return true;}
        return false;
    }
    boolean key(char ch,int code){
        if(keys.listening()){keys.key(code,mc());return true;}
        if(picker!=null){if(code==1)reset();else picker.key(ch,code);return true;}
        if(mode!=null){if(code==1)mode=null;else if(code==200 || code==208)wheel(code==200?-1:1);return true;}
        if(text==null)return false;
        if(code==1 || code==28){reset();return true;}
        if(input.key(ch,code))text.set(input.text());
        return true;
    }
    void reset(){
        release();keys.cancel();mode=null;picker=null;
        if(input!=null){input.focus(false);text=null;input=null;save();}
    }
}
