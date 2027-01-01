package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.*;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid=Thoughts.ID,value=Dist.CLIENT)
public final class ThoughtClient {
    private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(Identifier.parse("thoughts:general"));
    private static final KeyMapping DISMISS = new KeyMapping("key.thoughts.dismiss",GLFW.GLFW_KEY_Y,CATEGORY);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static NotebookStore store;
    private static ObservationNotes observations;
    private static MemoryText glossary=new MemoryText();
    static Notebook book;
    static String error="";
    private static final java.util.Map<String,Thoughts.Letter> inbox=new java.util.LinkedHashMap<>();
    private static Briefing publication=Briefing.EMPTY;
    private static BriefingDesk desk;
    private static BriefingDesk.Pending pending;
    private static NotebookStore privateStore;
    private static boolean privateDirty;
    private static String namespace;
    private static java.util.UUID profile;
    static List<Thoughts.Letter> letters(){return List.copyOf(inbox.values());}
    static Briefing briefing(){return publication;}
    static BriefingDesk desk(){return desk;}
    private static boolean dirty;
    private static int ticks;
    private static Notebook.Page alarm;
    private static String dimension="";
    @SubscribeEvent public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(DISMISS);
        var optional=net.neoforged.fml.ModList.get().getModContainerById("wenjian");
        if(optional.isPresent() && optional.get().getModInfo().getVersion().compareTo(
                new org.apache.maven.artifact.versioning.DefaultArtifactVersion("0.3.0"))>=0)
            WenjianTitles.install();
    }

    // Client-only listeners run on the main thread. Ignore stale messages after changing servers.
    @SubscribeEvent public static void registerHandlers(RegisterClientPayloadHandlersEvent event) {
        event.register(Thoughts.Observation.TYPE, (note, ctx) -> {
            if (Minecraft.getInstance().getConnection() == ctx.listener()) receive(note);
        });
        event.register(Thoughts.Publication.TYPE, (publication, ctx) -> {
            if (Minecraft.getInstance().getConnection() == ctx.listener()) receive(publication.value());
        });
        event.register(Thoughts.Letter.TYPE, (letter, ctx) -> {
            if (Minecraft.getInstance().getConnection() == ctx.listener()) receive(letter);
        });
    }

    static void rememberFile(java.util.UUID key,String title) {
        if(store==null || book==null || profile==null || namespace==null)return;
        // This callback is delivered on the first rendered frame. Reuse the normal
        // journal autosave/logout flush, rather than writing a whole notebook during a draw.
        if(FileMemories.remember(book,key,title)) { changed();refreshReaders(); }
        else if(!book.hasOrdinarySpace() &&
                book.pages.values().stream().noneMatch(p->p.origin.equals("wenjian:"+key)))
            tell("思绪已满，未收录新标题。可先遗忘不需要的内容。");
    }

    @SubscribeEvent public static void login(ClientPlayerNetworkEvent.LoggingIn event) {
        close();
        var mc=Minecraft.getInstance();
        String space=mc.getSingleplayerServer()!=null
            ? "local:"+mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
            : "server:"+(mc.getCurrentServer()!=null ? mc.getCurrentServer().ip : event.getConnection().getRemoteAddress());
        namespace=space;
        profile=event.getPlayer().getUUID();
        store = new NotebookStore(mc.gameDirectory.toPath(),profile,space);
        try { glossary=MemoryText.load(FMLPaths.CONFIGDIR.get().resolve("thoughts-glossary.json")); }
        catch(IOException | RuntimeException invalid){ glossary=new MemoryText();tell("思绪本地词表格式有误，已用内置词表"); }
        try { book=store.load(); observations=new ObservationNotes(book); }
        catch(IOException | RuntimeException ex){
            // Keep a temporary index for reading letters and the independently stored desk.
            // Never write this empty replacement over the damaged or newer notebook.
            book=new Notebook();store=null;
            error="原手记已保护，普通手记仅临时可用";
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){close();}
    private static void close() {
        collectObservations(false);
        observations=null;
        flush();
        store=null; book=null; alarm=null; dirty=false; ticks=0; dimension=""; error="";
        profile=null; namespace=null; inbox.clear();
        publication=Briefing.EMPTY; desk=null; pending=null; privateStore=null; privateDirty=false;
    }
    static void changed() {
        dirty=store!=null;
        // A forgotten timer no longer owns the alarm, even before the next half-second poll.
        if (alarm!=null && (alarm.dueAt<=0 || book==null || book.pages.get(alarm.id)!=alarm)) alarm=null;
    }
    static void deskChanged() { privateDirty=true; }
    static void flush() {
        String warning=book!=null && store==null?"原手记已保护，普通手记仅临时可用":"";
        if(book!=null && store!=null && dirty) {
            try { store.save(book); dirty=false; }
            catch(IOException | RuntimeException failed){ warning="普通手记未写入，请检查磁盘空间及权限"; }
        }
        // Independent stores: either may be blocked while the other remains writable.
        if(privateStore!=null && privateDirty) {
            try {
                if(desk!=null) desk.save(privateStore);
                else if(pending!=null) pending.save(privateStore);
                privateDirty=false;pending=null;
            } catch(IOException | RuntimeException failed){ warning="私密改动未写入，将在本次连接内重试"; }
        }
        if(desk!=null && privateStore==null)warning="旧批注已保护，本次资料改动仅临时保留";
        error=warning;
    }
    private static void refreshReaders() {
        var screen=Minecraft.getInstance().screen;
        if (screen instanceof ThoughtScreen s) s.letterChanged();
        else if (screen instanceof BriefingScreen s) s.letterChanged();
    }
    public static void receive(Briefing value) {
        if(profile==null || value.equals(publication))return;
        flush();
        if(privateDirty && desk!=null){
            // Retry only the user's own edits. Even a broken local file cannot delay revocation.
            try { pending=desk.pending(); }
            catch(RuntimeException invalid){ pending=null;error="私密改动未能保留，请检查手记"; }
        }
        publication=value;
        desk=null;
        if(pending==null || !value.scope().isEmpty() && !pending.scope().equals(value.scope())){
            pending=null;privateStore=null;privateDirty=false;
        }
        if(!value.scope().isEmpty()){
            try {
                if(pending!=null)desk=pending.resume(value);
                else {
                    var local=new NotebookStore(Minecraft.getInstance().gameDirectory.toPath(),profile,
                            namespace+"\npublication:"+value.scope());
                    desk=BriefingDesk.open(value,local);
                    privateStore=local;
                }
            } catch(IOException | RuntimeException invalid) {
                desk=new BriefingDesk(value);
                privateStore=null;privateDirty=false;
                error="旧批注已保护，本次资料改动仅临时保留";
            }
            pending=null;
        }
        refreshReaders();
    }
    static List<Thoughts.Preset> presets() throws IOException {
        return Thoughts.Preset.read(FMLPaths.CONFIGDIR.get().resolve("thoughts-messages.json"));
    }
    static Notebook.Page listen(String key,String title,String text) {
        for (var p:book.pages.values()) if (p.kind==Notebook.Kind.LISTEN && p.origin.equals(key)) return p;
        Notebook.Page p=book.create(Notebook.Kind.LISTEN,title);
        p.add(text,"",false,0,0);
        p.origin=key;
        changed();flush();
        return p;
    }
    public static void receive(Thoughts.Letter mail) {
        if (mail.ephemeral()) {
            // Revocation clears the open reader as well. No letter content enters the chat, journal or backup.
            if (mail.id().isBlank()) return;
            if (mail.text().isEmpty()) inbox.remove(mail.id());
            else if(!mail.title().isBlank() && (inbox.size()<64 || inbox.containsKey(mail.id()))) inbox.put(mail.id(),mail);
            refreshReaders();
            return;
        }
        if (book==null || mail.id().isBlank() || mail.title().isBlank() || mail.text().isBlank()) return;
        try {
            listen("server:"+mail.id(),mail.title(),mail.text());
            if(Minecraft.getInstance().screen instanceof ThoughtScreen s)s.letterChanged();
            tell("收到聆听任务，请在背包中打开思绪");
        } catch(IllegalArgumentException full) { tell("思绪已满，请先整理任务再请求补发"); }
    }
    public static void receive(Thoughts.Observation note) {
        if (observations!=null) observations.receive(note);
    }
    static void collectObservations(boolean notify) {
        if (observations==null || !observations.pending()) return;
        var batch=observations.collect();
        if (batch.added()>0) changed();
        if (!notify) return;
        if (batch.full()) tell("手记或观察索引已满，部分观察未收录");
        else if (batch.added()>0) tell("生物观察新增 "+batch.added()+" 格，在思绪中选中卡片可查看全文");
    }
    private static void tell(String text){
        var player=Minecraft.getInstance().player;
        if(player!=null) Minecraft.getInstance().gui.setOverlayMessage(Component.literal(text),false);
    }

    @SubscribeEvent public static void inventory(ScreenEvent.Init.Post e) {
        var screen=e.getScreen();
        VanillaBooks.attach(e);
        boolean creative=screen instanceof CreativeModeInventoryScreen;
        if(!creative && !(screen instanceof InventoryScreen)) return;
        var inventory=(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)screen;
        for(Folio t:List.of(Folio.NOTE,Folio.DECISION,Folio.CALC)){
            String label=t==Folio.CALC?"计算器":t==Folio.DECISION?"决策":"思绪";
            int y=screen.height/2-36+(t==Folio.NOTE?0:t==Folio.DECISION?21:42);
            var tab=new Folio.Key(t,label,0,y,60,19,Folio.Style.INDEX,true,b->{
                var mc=Minecraft.getInstance();
                if(t==Folio.CALC)mc.setScreen(new CalculatorScreen(screen,"存为手记",book==null?null:ThoughtClient::saveCalculation));
                else if(book==null)tell(error);
                else mc.setScreen(new ThoughtScreen(screen,t==Folio.DECISION));
            }){
                @Override public void extractContents(net.minecraft.client.gui.GuiGraphicsExtractor g,int mx,int my,float dt){
                    // The vanilla recipe book shifts the inventory without reinitializing this screen.
                    int right=inventory.getLeftPos()+inventory.getImageWidth()+2;
                    int free=screen.width-right-1;
                    int wide=free>=55?Math.min(60,free):20;
                    setWidth(wide);setX(right);
                    super.extractContents(g,mx,my,dt);
                }
            };
            tab.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(label)));
            e.addListener(tab);
        }
    }

    static void saveCalculation(String text){
        var page=book.pages.values().stream().filter(p->p.kind==Notebook.Kind.NOTE && p.fallacy==null && p.title.equals("计算手记")
            && p.cells.size()<Notebook.MAX_CELLS).findFirst().orElseGet(()->book.create(Notebook.Kind.NOTE,"计算手记"));
        int slot=0;
        // Existing cards may have been moved manually. Keep them in place and choose an unused patch.
        while(true){
            int x=slot%3*164,y=slot/3*78;
            if(page.cells.values().stream().noneMatch(c->Math.abs(c.x-x)<141 && Math.abs(c.y-y)<60)){
                page.add(text,"",false,x,y);break;
            }
            slot++;
        }
        changed();flush();
    }

    // Capture only text already delivered to this client, after vanilla locale substitution.
    // Never tail shared launcher logs, inaccessible chat, debug console, files or other players' screens.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void chat(ClientChatReceivedEvent event) {
        if(book==null || !book.recording || event instanceof ClientChatReceivedEvent.System s && s.isOverlay())return;
        String line=event.getMessage().getString();
        if(line.isBlank())return;
        // Never translate a player's quote as if it were a system event.
        log(event instanceof ClientChatReceivedEvent.System ? glossary.translate(line) : line);
    }
    private static void log(String text) {
        book.record(LocalDateTime.now().format(TIME)+"  "+text);
        changed();
    }
    static void silence(){
        if(alarm!=null && alarm.dueAt<=System.currentTimeMillis()){alarm.dueAt=0;alarm=null;changed();flush();}
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        var mc=Minecraft.getInstance();
        if(book==null || mc.player==null)return;
        // A calculator may temporarily cover an active canvas and its undo history.
        if (!(mc.screen instanceof FolioScreen)) collectObservations(true);
        while(DISMISS.consumeClick()) if(alarm!=null) silence();
        if(++ticks%10!=0)return;
        String level=mc.player.level().dimension().identifier().toString();
        if (!level.equals(dimension)) {
            dimension=level;
            if(book.recording) log("进入 "+level);
        }
        var due=book.due(System.currentTimeMillis());
        if(due!=null && (due!=alarm || ticks%100==0))
            mc.player.playSound(SoundEvents.NOTE_BLOCK_BELL.value(),0.45f,1f);
        alarm=due;
        if(ticks%100==0)flush();
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post e) {
        if(alarm==null || book==null || !book.pages.containsKey(alarm.id) || alarm.dueAt==0 || alarm.dueAt>System.currentTimeMillis())return;
        var g=e.getGuiGraphics();
        var f=Minecraft.getInstance().font;
        int cx=g.guiWidth()/2;
        String message=f.plainSubstrByWidth("提醒 · "+alarm.title,g.guiWidth()-118)+"   ["+DISMISS.getTranslatedKeyMessage().getString()+"] 关闭";
        int half=f.width(message)/2+18;
        Folio.clipped(g,cx-half,6,half*2,22,Folio.EDGE);
        Folio.clipped(g,cx-half+1,7,half*2-2,20,Folio.TIMER.cloth);
        Folio.TIMER.seal(g,cx-half+4,9);
        Folio.centered(g,message,cx+7,13,Folio.CREAM);
    }
}
