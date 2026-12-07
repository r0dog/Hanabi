package cn.hanabi.ui;

import cn.hanabi.module.*;
import cn.hanabi.features.LocalRules;
import cn.hanabi.platform.Mouse;
import java.awt.Rectangle;
import static org.lwjgl.glfw.GLFW.*;
import java.io.*;
import java.nio.file.*;
import java.text.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

public final class ModernClickGui extends GuiScreen {
    public enum Part {
        BRAND("brand",UiIcon.GAUGE,0,0), LIST("list",UiIcon.PANELS,1,0),
        BOARD("board",UiIcon.GLOBE,1,.47f), STATUS("status",UiIcon.ACTIVITY,0,1),
        TARGET("target",UiIcon.USER,.63f,.57f), RADAR("radar",UiIcon.GLOBE,.015f,.19f),
        WAYPOINT("waypoint",UiIcon.GLOBE,.13f,.09f), COUNTER("counter",UiIcon.PANELS,0,.16f);
        String moduleId() {
            switch(this) {
                case TARGET: return "targethud";
                case RADAR: return "radar";
                case WAYPOINT: return "waypoints";
                case COUNTER: return "item_counter";
                default: return null;
            }
        }
        final String title; final UiIcon icon; final float initialX, initialY;
        Part(String title, UiIcon icon,float x,float y){this.title=title;this.icon=icon;initialX=x;initialY=y;}
    }
    static final int DEFAULT_W=444, DEFAULT_H=232, MIN_W=210, MIN_H=110, RAIL=20, ROW=16, RADIUS=3;
    int windowWidth=DEFAULT_W, windowHeight=DEFAULT_H, resizeEdges, activeCursor;
    final Rectangle dragOrigin=new Rectangle();
    final long[] cursorHandles=new long[5];
    static final int LEFT=1, RIGHT=2, TOP=4, BOTTOM=8;
    int listWidth(){return clamp(Math.round(windowWidth*.27f),62,155);}
    private final ScrollMotion listScroll = new ScrollMotion(), settingsScroll = new ScrollMotion();
    private final Rectangle searchBox = new Rectangle();
    private EditField search;
    private GuiSpace space;
    private Rectangle clip;
    void beginClip(int x, int y, int w, int h) {
        clip = new Rectangle(x,y,w,h);
        space.clip(x,y,w,h);
    }
    void endClip() { space.unclip(); clip = null; }
    int settingsOffset(int count, int step) {
        return settingsScroll.offset(count * step, windowHeight - 49);
    }
    int categoriesY(){return windowHeight>=140?25:3;}
    int savedInt(String key,int fallback){try{return Integer.parseInt(prefs.getProperty(key));}catch(RuntimeException e){return fallback;}}
    static final UiIcon[] CATEGORIES={UiIcon.SWORDS,UiIcon.FOOTPRINTS,UiIcon.USER,UiIcon.EYE,UiIcon.GLOBE,UiIcon.PACKAGE};
    static final ClientModule.Category[] GROUPS=ClientModule.Category.values();
    static final int HUD_WHITE=0xfff4f4f4,HUD_MUTED=0xffd4d4d4;
    static final class Item {
        final Part part;
        final Rectangle bounds=new Rectangle();
        float u,v;
        int opacity=30;
        boolean shadow=true,enabled=true;
        Item(Part p){part=p;u=p.initialX;v=p.initialY;}
    }
    final EnumMap<Part,Item> items=new EnumMap<>(Part.class);
    final BackdropMaterial backdrop=new BackdropMaterial();
    BackdropMaterial.Finish material=BackdropMaterial.Finish.FROSTED;
    static final String[] FINISH_NAMES={"solid","blur","frosted","mica"};
    boolean materialsOpen;
    final Rectangle materialsButton=new Rectangle();
    final Map<String,Animation> switches=new HashMap<>();
    final ControlStyle font=ControlStyle.CLASSIC;
    final DecimalFormat decimal=new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.ROOT));
    final Properties prefs=new Properties();
    final Path prefsFile;
    final CustomHud custom;
    private GuiScreen parent;
    private int reservedTop;
    private int listAnchorHeight;
    private final List<String> boardNames = new ArrayList<>(), boardScores = new ArrayList<>();
    private String boardTitle = "";
    private int boardWidth, boardHeight;
    private final ModernSettings controls = new ModernSettings(this);

    public void open(GuiScreen parent) {
        this.parent = parent;
        mc.displayGuiScreen(this);
    }

    void openEditor(GuiScreen previous) {
        open(previous);
        editing = true;
    }

    public void sidebar(net.minecraft.scoreboard.ScoreObjective objective, Collection<net.minecraft.scoreboard.Score> scores) {
        boardNames.clear();
        boardScores.clear();
        boardTitle = objective == null ? "" : objective.getDisplayName();
        for (net.minecraft.scoreboard.Score score : scores) {
            String name = score.getPlayerName();
            boardNames.add(net.minecraft.scoreboard.ScorePlayerTeam.formatPlayerName(objective.getScoreboard().getPlayersTeam(name), name));
            boardScores.add(Integer.toString(score.getScorePoints()));
        }
        Collections.reverse(boardNames);
        Collections.reverse(boardScores);
    }

    public Rectangle customBoardSize(int maxW, int maxH) {
        boolean showScores = mc.getHanabi().features().display.boardScores.get();
        int w = boardTextWidth(boardTitle) + 16;
        for (int i=0;i<boardNames.size();i++) w = Math.max(w, 16 + boardTextWidth(boardNames.get(i))
                + (showScores ? 8 + boardTextWidth(boardScores.get(i)) : 0));
        return new Rectangle(0,0,Math.min(w,maxW),Math.min(maxH,16+11*boardNames.size()));
    }

    private int boardTextWidth(String text) {
        return mc.getHanabi().features().display.boardFont.get() ? (int)Math.ceil(HanabiUi.width(mc,text,9)) : mc.fontRendererObj.getStringWidth(text);
    }

    private void boardLine(String value,int x,int y,int limit,int color) {
        if (mc.getHanabi().features().display.boardFont.get()) HanabiUi.text(mc,HanabiUi.fit(mc,value,9,limit),x,y,9,color,true);
        else mc.fontRendererObj.drawStringWithShadow(mc.fontRendererObj.trimStringToWidth(value,limit),x,y,color);
    }

    public void drawCustomBoard(Rectangle b) {
        cn.hanabi.features.DisplayFeatures display = mc.getHanabi().features().display;
        int fill=display.scoreboard.argb(), x=b.x+7, y=b.y;
        if (display.scoreboard.using("glass_board")) {
            UiShape.box(b.x,y,b.width,b.height,4,fill,0x448baabb,.65f);
            flat(x,y+13,b.width-14,1,0x557facc1);
        } else if (display.scoreboard.using("ribbon_board")) {
            UiShape.box(b.x,y,b.width,14,2,fill,0,0);
            flat(b.x,y+14,2,b.height-14,0xff8caec5);
            flat(b.x+2,y+14,b.width-2,b.height-14,HanabiUi.alpha(fill,.65f));
        }
        boardLine(boardTitle,x,y+3,b.width-14,-1);
        for (int i=0;i<boardNames.size() && 16+(i+1)*11<=b.height;i++) {
            String score=boardScores.get(i);
            int scoreWidth=display.boardScores.get()?boardTextWidth(score)+8:0;
            int lineY=y+16+i*11;
            boardLine(boardNames.get(i),x,lineY,Math.max(0,b.width-14-scoreWidth),0xffe6ebf3);
            if (scoreWidth>0) boardLine(score,b.x+b.width-scoreWidth+1,lineY,scoreWidth,0xffb7c7d5);
        }
    }

    public void renderOverlay(int w, int h, int top) {
        reservedTop = top;
        if (mc.currentScreen == this) return;
        width = w;
        height = h;
        drawHud();
    }
    final List<Rectangle> zones=new ArrayList<>();
    final List<Runnable> actions=new ArrayList<>();
    final List<ClientModule> modules=new ArrayList<>();
    boolean light,editing,stacked,coords=true,speed=true,showFps=true,dropdown,windowDrag,moved;
    int wx=-1,wy=-1,mx,my,dx,dy,downX,downY,category=3;
    ClientModule module;
    Item selected,dragging,slider;
    int sliderX,sliderWidth;
    Rectangle popup=new Rectangle(),choice=new Rectangle();
    String tooltip;
    int tipX,tipY,shownTipX,shownTipY;
    String shownTip;
    Animation tipFade = new Animation(0);
    private long tipSince;
    private final Animation railSelection = new Animation(3);
    public ModernClickGui(Minecraft client){
        mc = client;
        prefsFile = client.mcDataDir.toPath().resolve(cn.hanabi.Hanabi.NAME).resolve("appearance.properties");
        try(InputStream in=Files.newInputStream(prefsFile)){prefs.load(in);}catch(NoSuchFileException ignored){}catch(IOException | IllegalArgumentException e){org.apache.logging.log4j.LogManager.getLogger("Hanabi").warn("Could not read appearance settings",e);}
        custom = new CustomHud(mc, prefsFile.getParent().resolve("hud-images").toAbsolutePath(), prefs);
        windowWidth=savedInt("window.width",DEFAULT_W);windowHeight=savedInt("window.height",DEFAULT_H);
        wx=savedInt("window.x",-1);wy=savedInt("window.y",-1);
        try{material=BackdropMaterial.Finish.valueOf(prefs.getProperty("material","FROSTED"));}catch(IllegalArgumentException ignored){}
        light=flag("light",false);stacked=flag("stacked",false);coords=flag("coords",true);speed=flag("speed",true);showFps=flag("fps",true);
        for(Part p:Part.values()){
            Item item=new Item(p);String k=p.name()+".";
            item.u=normalized(k+"x",p.initialX);item.v=normalized(k+"y",p.initialY);
            item.enabled=flag(k+"enabled",true);item.shadow=flag(k+"shadow",true);
            item.opacity=Math.round(normalized(k+"opacity",.30f)*100);items.put(p,item);
        }
    }
    float normalized(String key,float fallback){try{float v=Float.parseFloat(prefs.getProperty(key));return Float.isFinite(v)?Math.max(0,Math.min(1,v)):fallback;}catch(RuntimeException e){return fallback;}}
    boolean flag(String key,boolean fallback){return Boolean.parseBoolean(prefs.getProperty(key,Boolean.toString(fallback)));}
    void save(){
        custom.store(prefs);
        prefs.setProperty("window.width",""+windowWidth);prefs.setProperty("window.height",""+windowHeight);
        prefs.setProperty("window.x",""+wx);prefs.setProperty("window.y",""+wy);
        prefs.setProperty("material",material.name());prefs.setProperty("light",""+light);prefs.setProperty("stacked",""+stacked);prefs.setProperty("coords",""+coords);prefs.setProperty("speed",""+speed);prefs.setProperty("fps",""+showFps);
        for(Item it:items.values()){String k=it.part.name()+".";prefs.setProperty(k+"x",""+it.u);prefs.setProperty(k+"y",""+it.v);prefs.setProperty(k+"enabled",""+it.enabled);prefs.setProperty(k+"shadow",""+it.shadow);prefs.setProperty(k+"opacity",""+it.opacity/100f);}
        Path tmp=prefsFile.resolveSibling("appearance.tmp");
        try{Files.createDirectories(prefsFile.getParent());try(OutputStream out=Files.newOutputStream(tmp)){prefs.store(out,"Hanabi interface");}
            try { Files.move(tmp,prefsFile,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp,prefsFile,StandardCopyOption.REPLACE_EXISTING); }
        }catch(IOException | IllegalArgumentException e){org.apache.logging.log4j.LogManager.getLogger("Hanabi").warn("Could not save appearance settings",e);}
    }
    @Override public void initGui(){
        windowWidth=clamp(windowWidth,MIN_W,width);windowHeight=clamp(windowHeight,MIN_H,height);
        if(wx<0||wy<0){wx=(width-windowWidth)/2;wy=(height-windowHeight)/2;}
        wx=clamp(wx,0,width-windowWidth);wy=clamp(wy,0,height-windowHeight);
        space = new GuiSpace(mc,width,height,1f);
        if(search==null) { search=new EditField(mc,"",80); group(3); }
    }
    void group(int i){
        expandedFamily = "";
        if (i != category && space != null && mc.currentScreen == this)
            UiTransition.region(mc,space,wx+RAIL,wy,windowWidth-RAIL,windowHeight);
        category=i;
        search.replace("");
        search.focus(false);
        filterModules();
    }
    private String expandedFamily = "";
    private final Animation selectedRow = new Animation(0);
    private long settingsChanged;

    private void transitionSettings() {
        if (space == null || editing || mc.currentScreen != this || !mc.getHanabi().animate()) return;
        int left = wx + RAIL + listWidth();
        UiTransition.region(mc, space, left, wy + 1, wx + windowWidth - left, windowHeight - 25);
        settingsChanged = System.nanoTime();
    }

    void filterModules() {
        controls.reset();
        String query = search.text().trim().toLowerCase(Locale.ROOT);
        modules.clear();
        if (query.isEmpty()) modules.addAll(ModuleFamilies.category(mc.getHanabi().modules(), GROUPS[category], expandedFamily));
        else for (ClientModule entry : mc.getHanabi().modules().all())
            if ((entry.id+" "+title(entry)).toLowerCase(Locale.ROOT).contains(query)) modules.add(entry);
        if (!modules.contains(module)) module=modules.isEmpty()?null:modules.get(0);
        listScroll.reset();
        settingsScroll.reset();
        dropdown=false;
    }
    void selectModule(ClientModule entry) {
        if (entry != module) transitionSettings();
        if (search.text().trim().isEmpty() && ModuleFamilies.expandable(entry)) {
            expandedFamily = entry.id.equals(expandedFamily) ? "" : entry.id;
            filterModules();
        }
        controls.reset();
        module=entry;
        settingsScroll.reset();
        dropdown=false;
        zones.clear(); actions.clear();
    }
    int clamp(int x,int lo,int hi){return Math.max(lo,Math.min(Math.max(lo,hi),x));}
    int col(int dark,int day){return light?day:dark;}
    int rail(){return col(0xff14161a,0xffe8eaee);} int middle(){return col(0xff1b1d22,0xfff2f3f5);}
    int surface(){return col(0xff222429,0xfffcfcfd);} int well(){return col(0xff30333a,0xffe6e9ee);}
    int line(){return col(0xff363940,0xffd6d9df);} int ink(){return col(0xfff0f1f3,0xff202329);}
    int muted(){return col(0xffb3b8c1,0xff555d68);} int accent(){return col(0xff9ac9ef,0xff285e92);}
    int highlight(){return col(0xff303b48,0xffdbe6f2);}
    void box(float x,float y,float w,float h,int fill){UiShape.box(x,y,w,h,RADIUS,fill,0,0);}
    void flat(float x,float y,float w,float h,int fill){UiShape.box(x,y,w,h,0,fill,0,0);}
    void text(String s,float x,float y,float size,int color){font.label(mc,s,x,y,size,color,false);}
    void fit(String s,float x,float y,float size,int avail,int color){font.fittedLabel(mc,s,x,y,size,avail,color);}
    int tw(String s,float size){return (int)Math.ceil(font.width(mc,s,size));}
    void icon(UiIcon i,int x,int y,int size,int color){i.draw(mc,x,y,size,color);}
    boolean over(int x,int y,int w,int h){return mx>=x && mx<x+w && my>=y && my<y+h;}
    void hit(int x,int y,int w,int h,Runnable f){Rectangle area=new Rectangle(x,y,w,h);zones.add(clip==null?area:clip.intersection(area));actions.add(f);}
    void hint(String s,int x,int y,int w,int h){if(over(x,y,w,h)){tooltip=s;tipX=x+w+3;tipY=y;}}
    String activeRow="";
    void controlRow(UiIcon i,String label,int x,int cy){
        activeRow=(editing && selected!=null?selected.part.name():"settings")+label;
        icon(i,x,cy-4,8,muted());text(label,x+(editing?12:14),cy,8,ink());
    }
    void toggle(int x,int cy,boolean on,Runnable change){
        float p=switches.computeIfAbsent(activeRow,k->new Animation(on?1:0)).toward(mc,on?1:0,24);
        int fill=ControlStyle.mix(well(),col(0xff42637a,0xff416b88),p);
        int border=ControlStyle.mix(line(),col(0xff7799ad,0xff50768e),p);
        UiShape.box(x,cy-4,15,8,RADIUS,fill,border,.55f);
        UiShape.box(x+1.3f+6.9f*p,cy-2.7f,5.6f,5.4f,RADIUS,ControlStyle.mix(muted(),0xfff1f7fa,p),0,0);
        hit(x-2,cy-7,19,14,change);
    }
    void button(int x,int y,int w,String title,UiIcon i,Runnable action){
        box(x,y,w,14,over(x,y,w,14)?highlight():well());icon(i,x+4,y+3,8,muted());fit(title,x+16,y+7,8,w-18,ink());hit(x,y,w,14,action);
    }
    void opacity(int x,int cy,int w,Item item){
        int track=w-22;flat(x,cy,track,1,line());int pos=track*item.opacity/100;flat(x,cy,pos,1,accent());box(x+pos-2,cy-2,4,5,accent());
        String label=item.opacity+"%";text(label,x+w-tw(label,7),cy,7,muted());
        hit(x-2,cy-6,track+4,12,()->{slider=item;sliderX=x;sliderWidth=track;slide(mx);});
    }
    void slide(int x){slider.opacity=clamp(Math.round((x-sliderX)*100f/sliderWidth),0,100);}
    void layoutControl(int x,int cy){
        box(x,cy-5,36,11,well());text(stacked?tr("stacked"):tr("single"),x+4,cy+.5f,7.5f,ink());
        UiIcon.CHEVRON.draw(mc,x+26,cy-3,6,muted(),dropdown?-90:90);choice.setBounds(x,cy-5,36,11);hit(x,cy-6,36,13,()->dropdown=!dropdown);
    }
    int choicesY(){int y=choice.y+13;return y+27<=height?y:choice.y-29;}
    void drawChoices(){
        int x=choice.x,y=choicesY();UiShape.box(x,y,36,27,RADIUS,surface(),line(),.75f);
        for(int i=0;i<2;i++){final boolean value=i==1;int ry=y+2+12*i;if(value==stacked)box(x+2,ry,32,11,highlight());
            text(value?tr("stacked"):tr("single"),x+4,ry+5.5f,7.5f,ink());if(value==stacked)icon(UiIcon.CHECK,x+26,ry+2,6,accent());}
    }
    static String tr(String key){return I18n.format("hanabi.modern."+key);}
    static String title(ClientModule module) { return ModulePanel.label(module); }

    private void switchLanguage() {
        String next = "zh_CN".equals(mc.gameSettings.language) ? "en_US" : "zh_CN";
        for (net.minecraft.client.resources.Language language : mc.getLanguageManager().getLanguages()) {
            if (language.getLanguageCode().equals(next)) {
                controls.reset();
                net.minecraft.client.gui.GuiLanguage.applyLanguage(mc, language);
                net.minecraft.client.gui.ScaledResolution size = new net.minecraft.client.gui.ScaledResolution(mc);
                setWorldAndResolution(mc, size.getScaledWidth(), size.getScaledHeight());
                break;
            }
        }
    }
    UiIcon moduleIcon(ClientModule m){
        switch(m.id){case "hud":return UiIcon.PANELS;case "scoreboard":return UiIcon.SLIDERS;case "notifications":return UiIcon.ACTIVITY;case "animations":return UiIcon.FOOTPRINTS;case "click_gui":return UiIcon.PALETTE;default:return CATEGORIES[m.category.ordinal()];}
    }
    void panel(){
        int W=windowWidth,H=windowHeight,LIST=listWidth();
        int x=wx,y=wy,l=x+RAIL,p=l+LIST,right=x+W-(W>=300?12:7);
        materialPanel(x,y,W,H);
        int railTone=material==BackdropMaterial.Finish.SOLID?rail():(rail()&0xffffff)|0xba000000;
        int listTone=material==BackdropMaterial.Finish.SOLID?middle():(middle()&0xffffff)|0x83000000;
        box(x,y,RAIL+3,H,railTone);flat(l,y,LIST,H,listTone);
        UiShape.box(x,y,W,H,RADIUS,0,col(0x508b97a7,0x62959fad),.55f);
        if(categoriesY()>3){ModernSymbol.MARK.draw(mc,x+5,y+7,10,ink());flat(x+5,y+21,10,.6f,line());}
        flat(l,y,.55f,H,line());flat(p,y,.55f,H,line());
        float railY=y+categoriesY()+railSelection.toward(mc,category,45)*14;
        box(x+3,railY,14,13,highlight());
        for(int i=0;i<GROUPS.length;i++){int yy=y+categoriesY()+i*14;final int index=i;
            if(i!=category && over(x+2,yy,16,13))box(x+3,yy,14,13,well());
            icon(CATEGORIES[i],x+6,yy+2,9,i==category?accent():muted());hit(x+1,yy,18,14,()->group(index));hint(I18n.format(GROUPS[i].translationKey),x+1,yy,18,13);}
        int ty=y+H-16;(light?ModernSymbol.MOON:ModernSymbol.SUN).draw(mc,x+5,ty+2,10,muted());hit(x+1,ty-1,18,17,()->{light=!light;save();});hint(light?tr("dark"):tr("light"),x+1,ty-1,18,16);
        searchBox.setBounds(l+4,y+4,LIST-8,15);
        box(searchBox.x,searchBox.y,searchBox.width,15,well());
        icon(UiIcon.SEARCH,l+7,y+7,8,search.focused()?accent():muted());
        search.drawText(space,l+18,y+4,LIST-24,15,I18n.format("hanabi.search"),"",false,ink(),muted());
        hit(searchBox.x,searchBox.y,searchBox.width,15,()->search.clickText(mx,l+18));
        int listTop=y+23, listHeight=H-44;
        int scroll=listScroll.offset(modules.size()*ROW,listHeight);
        beginClip(l+1,listTop,LIST-2,listHeight);
        try {
            if(modules.isEmpty()) fit(tr("no_results"),l+8,listTop+8,8,LIST-14,muted());
            int selectedIndex = modules.indexOf(module);
            if (selectedIndex >= 0) {
                float rowY = listTop + selectedRow.toward(mc, selectedIndex, 38) * ROW - scroll;
                box(l+4,rowY,LIST-8,14,highlight());
            }
            for(int j=Math.max(0,scroll/ROW);j<modules.size();j++){
                int yy=listTop+j*ROW-scroll;
                if(yy>=listTop+listHeight) break;
                ClientModule entry=modules.get(j);
                if(entry!=module && over(l+3,yy,LIST-6,ROW))box(l+4,yy,LIST-8,14,well());
                int indent = ModuleFamilies.child(entry) && search.text().trim().isEmpty() ? 5 : 0;
                if (ModuleFamilies.expandable(entry) && search.text().trim().isEmpty())
                    UiIcon.CHEVRON.draw(mc,l+7,yy+3,8,muted(),entry.id.equals(expandedFamily)?90:0);
                else moduleGlyph(entry,l+7+indent,yy+3,8,entry.isEnabled()?accent():muted());
                boolean launcher=entry instanceof ClickGuiModule;
                fit(title(entry),l+18+indent,yy+7,7.8f,LIST-(launcher?23:41)-indent,entry==module?ink():muted());
                hit(l+3,yy,LIST-6,ROW,()->selectModule(entry));
                if(!launcher){
                    activeRow="module."+entry.id;
                    toggle(p-21,yy+7,entry.isEnabled(),()->mc.getHanabi().modules().setEnabled(entry.id,!entry.isEnabled()));
                }
            }
        } finally { endClip(); }
        if(modules.size()*ROW>listHeight){
            int thumb=Math.max(6,listHeight*listHeight/(modules.size()*ROW));
            int pos=clamp(scroll,0,modules.size()*ROW-listHeight);
            flat(p-2,listTop+(listHeight-thumb)*pos/(modules.size()*ROW-listHeight),1,thumb,muted());
        }
        int languageY = y + H - 18;
        flat(l+7,languageY-3,LIST-14,.6f,line());
        if(over(l+3,languageY,LIST-6,14))box(l+4,languageY,LIST-8,14,well());
        icon(UiIcon.GLOBE,l+9,languageY+3,8,muted());
        fit(tr("language"),l+22,languageY+7,7.8f,LIST-26,ink());
        hit(l+3,languageY,LIST-6,14,this::switchLanguage);
        hint(tr("switch_language"),l+3,languageY,LIST-6,14);
        hit(p+1,y,W-RAIL-LIST-2,17,this::startWindowDrag);
        if(module==null)return;
        int pad=W>=300?12:7,sx=p+pad;
        box(sx,y+5,13,13,highlight());moduleGlyph(module,sx+2,y+7,9,accent());
        fit(title(module),sx+18,y+11.5f,9.5f,right-sx-20,ink());

        flat(sx,y+22,right-sx,.6f,line());
        if (!(module instanceof ClickGuiModule)) {
            activeRow = "module." + module.id;
            toggle(right-15,y+11,module.isEnabled(),()->mc.getHanabi().modules().setEnabled(module.id,!module.isEnabled()));
        }
        beginClip(p+1,y+24,x+W-p-2,H-49);
        try {
            if(module.id.equals("hud") && mc.getHanabi().hud.modernStyle()) drawHudSettings(sx,y+32,right);
            else controls.draw(module,sx,y+32,right);
        } finally { endClip(); }
        flat(sx,y+H-24,right-sx,.6f,line());
        int by=y+H-19;
        button(sx,by,73,tr("edit"),UiIcon.PANELS,()->{editing=true;selected=null;dropdown=materialsOpen=false;});
        int mw=Math.min(51,right-sx-77);
        if(mw>=35){
            materialsButton.setBounds(right-mw,by,mw,14);
            box(right-mw,by,mw,14,materialsOpen?highlight():well());
            if(mw>=46)icon(UiIcon.PALETTE,right-mw+4,by+3,8,muted());
            text(tr(FINISH_NAMES[material.ordinal()]),right-mw+(mw>=46?15:4),by+7,7.5f,ink());
            UiIcon.CHEVRON.draw(mc,right-9,by+4,6,muted(),materialsOpen?90:-90);
            hit(right-mw,by,mw,14,()->materialsOpen=!materialsOpen);
            hint(tr("material"),right-mw,by,mw,14);
        }else materialsButton.setBounds(0,0,0,0);
    }
    boolean materialCaptured;
    void materialPanel(int x,int y,int w,int h){
        int strength=material==BackdropMaterial.Finish.BLUR?col(150,180):col(184,205);
        backdrop.draw(x,y,w,h,RADIUS,material,(strength<<24)|(surface()&0xffffff));
    }
    Rectangle materialMenu(){
        int w=65,h=60,x=materialsButton.x+materialsButton.width-w;
        return new Rectangle(clamp(x,1,width-w-1),clamp(materialsButton.y-h-3,1,height-h-1),w,h);
    }
    void materialChoices(){
        Rectangle r=materialMenu();
        UiShape.box(r.x,r.y,r.width,r.height,RADIUS,surface(),line(),.7f);
        for(int i=0;i<4;i++){int y=r.y+2+i*14;boolean active=material.ordinal()==i;
            if(active||over(r.x+2,y,r.width-4,14))box(r.x+2,y,r.width-4,13,active?highlight():well());
            text(tr(FINISH_NAMES[i]),r.x+7,y+6.5f,8,ink());
            if(active)icon(UiIcon.CHECK,r.x+r.width-15,y+3,8,accent());
        }
    }
    void moduleGlyph(ClientModule m,int x,int y,int size,int tint){
        ModernSymbol glyph;
        switch(m.id){
            case "hud":glyph=ModernSymbol.LIST;break; case "scoreboard":glyph=ModernSymbol.BOARD;break;
            case "notifications":glyph=ModernSymbol.BELL;break;case "animations":glyph=ModernSymbol.SPARK;break;
            case "chat":glyph=ModernSymbol.CHAT;break;case "text_shadows":case "textshadows":glyph=ModernSymbol.TYPE;break;
            case "fullbright":glyph=ModernSymbol.SUN;break;case "chams":glyph=ModernSymbol.BOX;break;
            case "nameprotect":glyph=ModernSymbol.SHIELD;break;case "targethud":glyph=ModernSymbol.PERSON;break;
            case "norender":glyph=ModernSymbol.EYE_OFF;break;case "nametags":glyph=ModernSymbol.TAG;break;
            case "weapon_skins":case "knife_skins":icon(UiIcon.PACKAGE,x,y,size,tint);return;
            default:icon(moduleIcon(m),x,y,size,tint);return;
        }
        glyph.draw(mc,x,y,size,tint);
    }
    void section(String title,int x,int y,int right){
        text(title,x+1,y,7.5f,ink());
    }
    void drawHudSettings(int x,int top,int right){
        Item status=items.get(Part.STATUS);
        List<Setting<?>> extra=controls.hudSettings(mc.getHanabi().hud);
        int count=11+extra.size();
        int scroll=settingsOffset(count,17);
        for(int[] section:new int[][]{{1,4},{6,10}}){
            int y=top+section[0]*17-scroll-8;
            UiShape.box(x,y,right-x,(section[1]-section[0]+1)*17-1,RADIUS,
                    col(0x33252a31,0x43ffffff),col(0x294f5963,0x3689929e),.5f);
        }
        int inset=windowWidth>=300?7:3;x+=inset;right-=inset;
        Part[] pieces={Part.BRAND,Part.LIST,Part.BOARD,Part.STATUS};
        for(int row=Math.max(0,scroll/17);row<count;row++){
            int y=top+17*row-scroll;
            if(y-8>=wy+windowHeight-25) break;
            if(row>=11){controls.row(extra.get(row-11),x,y,right);continue;}
            if(row==0){section(tr("elements"),x,y,right);continue;}
            if(row<=4){
                Part p=pieces[row-1];
                controlRow(p.icon,tr(p.title),x,y);
                toggle(right-15,y,items.get(p).enabled,()->changeEnabled(p));
                continue;
            }
            switch(row){
                case 5: section(tr("appearance"),x,y,right);break;
                case 6: controlRow(UiIcon.GLOBE,tr("coordinates"),x,y);toggle(right-15,y,coords,()->{coords=!coords;save();});break;
                case 7: controlRow(UiIcon.GAUGE,tr("speed"),x,y);toggle(right-15,y,speed,()->{speed=!speed;save();});break;
                case 8: controlRow(UiIcon.SLIDERS,tr("layout"),x,y);layoutControl(right-36,y);break;
                case 9: controlRow(UiIcon.PALETTE,tr("opacity"),x,y);opacity(right-44,y,44,status);break;
                case 10: controlRow(UiIcon.EYE,tr("shadow"),x,y);toggle(right-15,y,status.shadow,()->{status.shadow=!status.shadow;save();});break;
            }
        }
    }
    int edgesAt(int x,int y){
        int r=wx+windowWidth,b=wy+windowHeight;
        if(x<wx-2||x>r+2||y<wy-2||y>b+2)return 0;
        int corner=5;
        boolean nearX=x<wx+corner || x>r-corner,nearY=y<wy+corner || y>b-corner;
        int area=(nearX && nearY)?corner:2;
        int edges=x<=wx+area?LEFT:x>=r-area?RIGHT:0;
        return edges|(y<=wy+area?TOP:y>=b-area?BOTTOM:0);
    }
    void resize(int x,int y){
        int l=dragOrigin.x,r=l+dragOrigin.width,t=dragOrigin.y,b=t+dragOrigin.height;
        int deltaX=x-downX,deltaY=y-downY;
        if((resizeEdges&LEFT)!=0)l=clamp(l+deltaX,0,r-MIN_W);
        if((resizeEdges&RIGHT)!=0)r=clamp(r+deltaX,l+MIN_W,width);
        if((resizeEdges&TOP)!=0)t=clamp(t+deltaY,0,b-MIN_H);
        if((resizeEdges&BOTTOM)!=0)b=clamp(b+deltaY,t+MIN_H,height);
        wx=l;wy=t;windowWidth=r-l;windowHeight=b-t;
    }
    void cursor(int edges){
        int shape;
        if(edges==0)shape=0;
        else if((edges&(LEFT|RIGHT))==0)shape=2;
        else if((edges&(TOP|BOTTOM))==0)shape=1;
        else shape=edges==(LEFT|TOP)||edges==(RIGHT|BOTTOM)?3:4;
        if(shape==activeCursor)return;
        if(shape!=0 && cursorHandles[shape]==0){
            int[] types={0,GLFW_HRESIZE_CURSOR,GLFW_VRESIZE_CURSOR,GLFW_RESIZE_NWSE_CURSOR,GLFW_RESIZE_NESW_CURSOR};
            cursorHandles[shape]=glfwCreateStandardCursor(types[shape]);
        }
        glfwSetCursor(glfwGetCurrentContext(),cursorHandles[shape]);activeCursor=shape;
    }
    void startWindowDrag(){windowDrag=true;dx=mx-wx;dy=my-wy;}
    private boolean movingWindow() { return windowDrag || resizeEdges != 0; }

    private void placeWindow(int x, int y) {
        if (resizeEdges != 0) {
            resize(x,y);
        } else if (windowDrag) {
            wx=clamp(x-dx,0,width-windowWidth);
            wy=clamp(y-dy,0,height-windowHeight);
        }
    }
    void changeEnabled(Part part){Item it=items.get(part);it.enabled=!it.enabled;save();}
    String fps(){return Minecraft.getDebugFPS()+" FPS";}
    String coordinateText(){if(mc.thePlayer==null)return "X —   Y —   Z —";return "X "+decimal.format(mc.thePlayer.posX)+"   Y "+decimal.format(mc.thePlayer.posY)+"   Z "+decimal.format(mc.thePlayer.posZ);}
    String velocity(){if(mc.thePlayer==null || mc.isGamePaused())return "0.0 BPS";double d=Math.hypot(mc.thePlayer.posX-mc.thePlayer.prevPosX,mc.thePlayer.posZ-mc.thePlayer.prevPosZ);return decimal.format(d*20*LocalRules.tickRate(mc))+" BPS";}
    void hudText(Item item,String label,float x,float y,int color) {
        font.label(mc,label,x,y,8,color,false,item.shadow);
    }
    int available(int size,int item){return Math.max(1,size-item-8);}
    private void position(Item item,int w,int h) {
        item.bounds.setBounds(4+Math.round(item.u*available(width,w)),4+Math.round(item.v*available(height,h)),w,h);
    }

    public static Rectangle anchor(Minecraft mc, Part part, int x, int y, int w, int h) {
        if (!mc.getHanabi().hud.modernStyle()) return new Rectangle(x,y,w,h);
        ModernClickGui gui = mc.getHanabi().clickGui().interfaceScreen(mc);
        net.minecraft.client.gui.ScaledResolution screen = new net.minecraft.client.gui.ScaledResolution(mc);
        Item item = gui.items.get(part);
        item.bounds.setBounds(4+Math.round(item.u*gui.available(screen.getScaledWidth(),w)),
                4+Math.round(item.v*gui.available(screen.getScaledHeight(),h)),w,h);
        return item.bounds;
    }

    public static boolean editingHud(Minecraft mc) {
        return mc.currentScreen instanceof ModernClickGui && ((ModernClickGui)mc.currentScreen).editing;
    }

    private void drawHud() {
        Item list=items.get(Part.LIST), board=items.get(Part.BOARD);
        boolean emptyBoard=boardNames.isEmpty() || mc.theWorld==null;
        boardWidth=emptyBoard ? 65 : tw(boardTitle,8)+12;
        if(!emptyBoard) for(int i=0;i<boardNames.size();i++)
            boardWidth=Math.max(boardWidth,tw(boardNames.get(i),8)+tw(boardScores.get(i),8)+20);
        boardWidth=Math.min(boardWidth,width-8);
        boardHeight=emptyBoard ? (editing ? 16 : 0) : Math.min(height-8,16+11*boardNames.size());
        if (!emptyBoard && mc.getHanabi().features().display.scoreboard.isEnabled()) {
            Rectangle size=customBoardSize(width-8,height-8);
            boardWidth=size.width; boardHeight=size.height;
        }
        position(board,boardWidth,boardHeight);
        drawModuleList(list, board);
        if (editing && mc.thePlayer != null) {
            mc.getHanabi().features().overlays.drawWidgets(mc,true);
            mc.getHanabi().features().display.previewTarget(mc);
        }
        for(Item it:items.values()){
            if (it.part.moduleId()!=null) {
                if (editing) {
                    if(mc.thePlayer==null || it.part==Part.COUNTER && !mc.getHanabi().modules().get("item_counter").isEnabled()){
                        position(it,it.part==Part.RADAR?50:92,it.part==Part.RADAR?50:16);
                        box(it.bounds.x,it.bounds.y,it.bounds.width,it.bounds.height,0x60000000);
                        hudText(it,tr(it.part.title),it.bounds.x+4,it.bounds.y+8,HUD_WHITE);
                    }
                    outline(it);
                }
                continue;
            }
            if (it.part != Part.LIST) hudItem(it);
            Rectangle b=it.bounds;
            if(it.enabled && b.height>0)mc.getHanabi().hud.reserveLowerCorner(b.x,b.y,b.width,b.height);
        }
        custom.draw(width, height, editing);
    }

    private void drawModuleList(Item list, Item board) {
        Rectangle bounds = list.bounds;
        if (!list.enabled && !editing) {
            bounds.setBounds(0,0,0,0);
            return;
        }
        HudOverlay hud = mc.getHanabi().hud;
        int count = hud.measureList(mc, width, bounds);
        int edge = hud.listMargin();
        if (editing && count == 0) bounds.width = Math.max(bounds.width, tw(tr(list.part.title),8)+8);
        listAnchorHeight = Math.min(Math.max(editing ? 14 : 0, bounds.height), height-2*edge);
        bounds.x = edge + Math.round(list.u * Math.max(0, width-2*edge-bounds.width));
        bounds.y = Math.max(list.u > .5f ? reservedTop : 0,
                edge + Math.round(list.v * Math.max(0, height-2*edge-listAnchorHeight)));
        Rectangle sidebar = board.bounds;
        boolean overlapping = board.enabled && sidebar.height > 0 && list.enabled
                && bounds.x < sidebar.x+sidebar.width && sidebar.x < bounds.x+bounds.width
                && bounds.y < sidebar.y+sidebar.height;
        int bottom = height-edge;
        if (overlapping) bottom = Math.min(bottom,height-4-sidebar.height-3);
        boolean folded = hud.drawList(mc,width,height,bounds,bottom,count);
        if (overlapping && bounds.height > 0) {
            int lowest = height-4-sidebar.height;
            sidebar.y = folded ? lowest : Math.min(lowest, Math.max(sidebar.y,bounds.y+bounds.height+3));
        }
        if (editing && bounds.height == 0) {
            bounds.height = 14;
            hudText(list,tr(list.part.title),bounds.x+2,bounds.y+7,HUD_MUTED);
        }
        outline(list);
    }

    private void hudItem(Item it) {
        String first="",second="";
        switch(it.part){
            case BRAND:first=showFps?"Hanabi   "+fps():"Hanabi";break;
            case STATUS:first=coords?coordinateText():"";second=speed?velocity():"";
                if(!stacked||first.isEmpty()||second.isEmpty()){
                    first=first.isEmpty()?second:second.isEmpty()?first:first+"   |   "+second;second="";
                }
                if(first.isEmpty() && !editing){it.bounds.setBounds(0,0,0,0);return;}
                break;
            default:break;
        }
        if(it.part==Part.STATUS || it.part==Part.BRAND) {
            if(first.isEmpty())first=tr(it.part.title);
            position(it,Math.max(24,Math.max(tw(first,8),tw(second,8))+12),second.isEmpty()?14:26);
        }
        Rectangle b=it.bounds;
        if((!it.enabled&&!editing) || b.height<=0)return;
        if (it.part==Part.BOARD && !boardNames.isEmpty() && mc.getHanabi().features().display.scoreboard.isEnabled()) {
            drawCustomBoard(b); outline(it); return;
        }
        box(b.x,b.y,b.width,b.height,Math.round(it.opacity*2.55f)<<24);
        int x=b.x+6,y=b.y+7;
        if(it.part==Part.BOARD){
            hudText(it,boardHeight==16?tr(it.part.title):boardTitle,x,y,HUD_WHITE);
            if(boardHeight>16)flat(x,y+6,b.width-12,.6f,0x45ffffff);
            for(int i=0;i<boardNames.size() && 16+11*(i+1)<=b.height;i++){
                String score=boardScores.get(i);
                String name=HanabiUi.fit(mc,boardNames.get(i),8,b.width-20-tw(score,8));
                hudText(it,name,x,y+13+i*11,HUD_WHITE);
                hudText(it,score,b.x+b.width-6-tw(score,8),y+13+i*11,HUD_WHITE);
            }
        }else{
            hudText(it,first,x,y,HUD_WHITE);
            if(!second.isEmpty())hudText(it,second,x,y+12,HUD_MUTED);
        }
        outline(it);
    }
    private void outline(Item it) {
        Rectangle b=it.bounds;
        if(editing && (it==selected || b.contains(mx,my)))
            UiShape.box(b.x-1,b.y-1,b.width+2,b.height+2,RADIUS,0,it==selected?0xffacd8f5:0xffdadde0,.8f);
    }
    void editor(){
        int tx=(width-212)/2;box(tx,5,212,17,surface());icon(UiIcon.PANELS,tx+5,9,9,accent());text(tr("editor"),tx+18,13.5f,8,ink());
        button(tx+70,7,36,tr("done"),UiIcon.CHECK,()->{editing=false;dropdown=false;selected=null;save();mc.displayGuiScreen(parent);});
        custom.toolbar(this, tx+110);
        if(selected==null||moved)return;
        Item it=selected;Rectangle b=it.bounds;
        int w=119,h=it.part==Part.STATUS?117:it.part==Part.BRAND?83:67;
        int cw=width,ch=height;int x=clamp(b.x,3,cw-w-3),y=b.y+b.height+4;
        if(y+h>ch-3)y=b.y-h-4;
        if(y<3){x=b.x+b.width+w+4<=cw?b.x+b.width+4:clamp(b.x-w-4,3,cw-w-3);y=clamp(b.y,3,ch-h-3);}
        if(x<tx+212 && x+w>tx && y<24)y=clamp(24,3,ch-h-3);
        popup.setBounds(x,y,w,h);materialPanel(x,y,w,h);UiShape.box(x,y,w,h,RADIUS,0,line(),.7f);
        icon(it.part.icon,x+6,y+5,9,accent());text(tr(it.part.title),x+20,y+9,9,ink());
        flat(x+6,y+18,w-12,.6f,line());
        if(it.part.moduleId()!=null) {
            ClientModule feature=mc.getHanabi().modules().get(it.part.moduleId());
            controlRow(UiIcon.EYE,tr("enabled"),x+6,y+28);
            toggle(x+w-21,y+28,feature.isEnabled(),()->mc.getHanabi().modules().setEnabled(feature.id,!feature.isEnabled()));
            for (Setting<?> setting:feature.settings()) {
                if(setting instanceof Setting.Mode || (it.part==Part.WAYPOINT && setting.id.equals("distance_label"))) {
                    controls.row(setting,x+6,y+44,x+w-6);
                    break;
                }
            }
        } else if(it.part==Part.LIST) {
            controls.row(mc.getHanabi().hud.style,x+6,y+28,x+w-6);
            controls.row(mc.getHanabi().hud.motion,x+6,y+44,x+w-6);
        } else {
            controlRow(UiIcon.EYE,tr("shadow"),x+6,y+28);toggle(x+w-21,y+28,it.shadow,()->{it.shadow=!it.shadow;save();});
            controlRow(UiIcon.PALETTE,tr("opacity"),x+6,y+44);opacity(x+w-48,y+44,42,it);
        }
        if(it.part==Part.STATUS){controlRow(UiIcon.SLIDERS,tr("layout"),x+6,y+60);layoutControl(x+w-42,y+60);
            controlRow(UiIcon.GLOBE,tr("coordinates"),x+6,y+92);toggle(x+w-21,y+92,coords,()->{coords=!coords;save();});controlRow(UiIcon.GAUGE,tr("speed"),x+6,y+76);toggle(x+w-21,y+76,speed,()->{speed=!speed;save();});}
        if(it.part==Part.BRAND){controlRow(UiIcon.GAUGE,tr("framerate"),x+6,y+60);toggle(x+w-21,y+60,showFps,()->{showFps=!showFps;save();});}
        int by=y+h-16;button(x+5,by,77,tr("reset"),UiIcon.RESET,()->{it.u=it.part.initialX;it.v=it.part.initialY;save();});
    }
    @Override public void drawScreen(int x,int y,float t){
        if (!editing && !mc.getHanabi().clickGui().modern()) { mc.displayGuiScreen(new ClickGui(parent)); return; }
        if(mc.theWorld==null) drawDefaultBackground();
        mx=x;my=y;tooltip=null;zones.clear();actions.clear();popup.setBounds(0,0,0,0);
        if (movingWindow()) {
            if (!Mouse.isButtonDown(0)) {
                // Losing focus clears the input queue, so a release event may never reach the screen.
                windowDrag=false;
                resizeEdges=0;
                save();
            } else if (!Mouse.hasPendingRelease(0)) {
                placeWindow(x,y);
            }
        }
        if (mc.getHanabi().hud.modernStyle() && (editing || (mc.thePlayer!=null && mc.getHanabi().hud.isEnabled()))) drawHud();
        else if (editing) custom.draw(width, height, true);
        cursor(editing||dropdown||controls.modal()?0:resizeEdges!=0?resizeEdges:edgesAt(mx,my));
        materialCaptured=material!=BackdropMaterial.Finish.SOLID && (!editing || (selected!=null && !moved)) && backdrop.capture();
        if(editing)editor();else{
            panel();
            int gx=wx+windowWidth-4,gy=wy+windowHeight-4;
            flat(gx,gy,1,1,muted());flat(gx-2,gy,1,1,muted());flat(gx,gy-2,1,1,muted());
        }
        if(editing && custom.modal())custom.dialog(this,space);else if(controls.modal())controls.overlay();else if(materialsOpen)materialChoices();else if(dropdown)drawChoices();
        else drawTooltip();
    }
    private void drawTooltip() {
        if (tooltip != null && !tooltip.equals(shownTip)) {
            shownTip=tooltip; tipSince=System.nanoTime(); tipFade=new Animation(0);
        }
        if (tooltip != null) {shownTipX=tipX; shownTipY=tipY;}
        if (shownTip==null) return;
        boolean ready=tooltip!=null && (!mc.getHanabi().animate() || System.nanoTime()-tipSince>100_000_000L);
        float alpha=tipFade.toward(mc,ready?1:0,36);
        if (alpha<.02f) {if(tooltip==null)shownTip=null;return;}
        int w=Math.min(width-4,tw(shownTip,7.5f)+8), x=clamp(shownTipX,2,width-w-2);
        float y=clamp(shownTipY,2,height-17)+(1-alpha)*3;
        UiShape.box(x,y,w,13,3,HanabiUi.alpha(surface(),alpha),HanabiUi.alpha(line(),alpha),.6f);
        text(shownTip,x+4,y+6.5f,7.5f,HanabiUi.alpha(ink(),alpha));
    }
    @Override protected void mouseClicked(int x,int y,int key){
        boolean details = !editing && module != null && x >= wx+RAIL+listWidth() && x < wx+windowWidth
                && y >= wy && y < wy+windowHeight-24;
        if (details && mc.getHanabi().animate() && System.nanoTime()-settingsChanged < mc.getHanabi().animations().halfLife(85)*1_000_000L) return;
        ClientModule before = module;
        java.util.BitSet previous = !editing && before != null ? visibleSettings(before) : null;
        clickControls(x,y,key);
        if (before == module && previous != null && !previous.equals(visibleSettings(before))) {
            transitionSettings(); zones.clear(); actions.clear();
        }
    }

    private static java.util.BitSet visibleSettings(ClientModule target) {
        java.util.BitSet mask = new java.util.BitSet();
        int i = 0;
        for (Setting<?> setting : target.settings()) mask.set(i++, setting.visible());
        return mask;
    }

    private void clickControls(int x,int y,int key){
        mx=x;my=y;if(editing || !searchBox.contains(x,y))search.focus(false);if(controls.click(x,y,key))return;
        if(key!=0)return;
        if(materialsOpen){
            Rectangle r=materialMenu();
            if(r.contains(x,y) && y>=r.y+2 && y<r.y+58){material=BackdropMaterial.Finish.values()[(y-r.y-2)/14];save();}
            materialsOpen=false;return;
        }
        if(dropdown){int ry=y-choicesY()-2;if(x>=choice.x && x<choice.x+36 && ry>=0 && ry<24){stacked=ry>=12;save();}dropdown=false;return;}
        resizeEdges=editing?0:edgesAt(x,y);
        if(resizeEdges!=0){downX=x;downY=y;dragOrigin.setBounds(wx,wy,windowWidth,windowHeight);return;}
        for(int i=zones.size()-1;i>=0;i--)if(zones.get(i).contains(x,y)){actions.get(i).run();return;}
        if(!editing||custom.modal()||popup.contains(x,y))return;
        if(custom.select(x,y)){selected=null;dragging=null;return;}
        if (!mc.getHanabi().hud.modernStyle()) return;
        Item[] all=items.values().toArray(new Item[0]);selected=null;
        for(int i=all.length-1;i>=0;i--)if(all[i].bounds.contains(x,y)){dragging=selected=all[i];downX=x;downY=y;dx=x-selected.bounds.x;dy=y-selected.bounds.y;moved=false;break;}
    }
    @Override protected void mouseClickMove(int x,int y,int key,long time){
        if(key!=0)return;

        if(editing && custom.drag(x,y,width,height))return;
        if(controls.drag(x,y))return;
        if(slider!=null){slide(x);return;}
        if(dragging==null)return;
        moved|=Math.abs(x-downX)+Math.abs(y-downY)>2;if(!moved)return;
        int edge = dragging.part==Part.LIST ? mc.getHanabi().hud.listMargin() : 4;
        int h = dragging.part==Part.LIST ? listAnchorHeight : dragging.bounds.height;
        int aw = Math.max(1,width-dragging.bounds.width-2*edge), ah = Math.max(1,height-h-2*edge);
        dragging.u=clamp(x-dx-edge,0,aw)/(float)aw;dragging.v=clamp(y-dy-edge,0,ah)/(float)ah;
    }
    @Override protected void mouseReleased(int x,int y,int key){
        if(key!=0)return;
        if(custom.release())save();
        controls.release();
        placeWindow(x,y);
        if(slider!=null||moved||movingWindow())save();
        resizeEdges=0;slider=dragging=null;moved=windowDrag=false;
    }
    @Override public void handleMouseInput()throws IOException{super.handleMouseInput();double wheel=-Mouse.getEventDWheel()/120.0;if(wheel==0 || controls.wheel(wheel) ||editing||dropdown||materialsOpen)return;
        if(over(wx+RAIL,wy+18,listWidth(),windowHeight-18))listScroll.wheel(wheel,32);
        else if(over(wx+RAIL+listWidth(),wy+18,windowWidth-RAIL-listWidth(),windowHeight-18))settingsScroll.wheel(wheel,32);}
    @Override protected void keyTyped(char ch,int key){if(editing && custom.key(this,ch,key))return;
        if(controls.key(ch,key))return;
        if(!editing && !dropdown && !materialsOpen){
            if(key==33 && isCtrlKeyDown()){search.focus(true);return;}
            if(search.focused()){
                if(key==1 || key==28){search.focus(false);if(key==1){search.replace("");filterModules();}return;}
                String before=search.text();
                search.key(ch,key);
                if(!before.equals(search.text())) {
                    ClientModule previous = module;
                    filterModules();
                    if (module != previous) transitionSettings();
                    zones.clear(); actions.clear();
                }
                return;
            }
        }
        if(editing && selected!=null && (key==200 || key==208 || key==203 || key==205)){
            int step=isShiftKeyDown()?8:1;
            int edge=selected.part==Part.LIST?mc.getHanabi().hud.listMargin():4;
            int h=selected.part==Part.LIST?listAnchorHeight:selected.bounds.height;
            selected.u=Math.max(0,Math.min(1,selected.u+(key==203?-step:key==205?step:0)/(float)Math.max(1,width-selected.bounds.width-2*edge)));
            selected.v=Math.max(0,Math.min(1,selected.v+(key==200?-step:key==208?step:0)/(float)Math.max(1,height-h-2*edge)));
            save();return;
        }
        if(key!=1 && !mc.getHanabi().clickGui().keybind.matches(key))return;if(materialsOpen)materialsOpen=false;else if(dropdown)dropdown=false;else if(editing){editing=false;selected=null;custom.clearSelection();save();if (!mc.getHanabi().clickGui().modern()) mc.displayGuiScreen(parent);}else mc.displayGuiScreen(parent);}
    @Override public void onGuiClosed(){shownTip=null;custom.clearSelection();parent=null;if(search!=null)search.focus(false);controls.reset();editing=dropdown=materialsOpen=false;selected=dragging=slider=null;backdrop.close();cursor(0);for(int i=1;i<cursorHandles.length;i++){if(cursorHandles[i]!=0)glfwDestroyCursor(cursorHandles[i]);cursorHandles[i]=0;}resizeEdges=0;windowDrag=false;save();}
    @Override public boolean doesGuiPauseGame(){return false;}
}
