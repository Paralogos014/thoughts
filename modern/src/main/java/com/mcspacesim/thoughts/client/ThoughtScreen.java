package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.BriefingDesk;
import com.mcspacesim.thoughts.CanvasEdits;
import com.mcspacesim.thoughts.CanvasLayout;
import com.mcspacesim.thoughts.CanvasLayout.Bounds;
import com.mcspacesim.thoughts.Notebook;
import com.mcspacesim.thoughts.ObservationNotes;
import com.mcspacesim.thoughts.FileMemories;
import com.mcspacesim.thoughts.Notebook.*;
import com.mcspacesim.thoughts.Thoughts;
import static com.mcspacesim.thoughts.client.Folio.*;
import java.io.IOException;
import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import static com.mcspacesim.thoughts.client.ThoughtClient.*;

final class ThoughtScreen extends FolioScreen {
    private enum Section { NOTES, DECISIONS, FALLACIES }
    private enum View { INDEX, MAP, NAME, CARD, ICONS, LINK, LINKS, REFERENCES, RECALL, MAIL, TEMPLATES, READ, REMOVE }
    private final CanvasEdits edits=new CanvasEdits();
    private boolean moved;
    private Set<Cell> selection=Set.of();
    private CanvasMenu menu;
    private boolean rightDown,boxing,additive;
    private double startX,startY,endX,endY;
    private int insertX,insertY;
    private Set<Cell> preview=Set.of();
    private final Screen parent;
    private Notebook book;
    private BriefingDesk privateDesk;
    private boolean centerOnOpen;
    private boolean fromPlanDetails;
    private Section section;
    private Stage filter, progress;
    private String topic="", period="", entryType="", fallacyQuery="";
    private int notesOffset;
    private View view=View.INDEX, returnView=View.INDEX;
    private Page page, previous;
    private Cell chosen, target, dragging;
    private Kind kind;
    private int offset, indexOffset;
    private String draft="",icon="",minutes="",query="",reader="";
    private boolean todo, linking, panning, creating;
    private String letterId="";
    private int letterOffset;
    private double zoom=1, panX=16, panY=12, grabX,grabY;
    private final Map<String,ItemStack> icons=new HashMap<>();
    private List<ItemStack> catalogue;
    private static final int W=CanvasLayout.WIDTH,H=CanvasLayout.HEIGHT;
    private int TOP;
    private final List<Folio> rowThemes=new ArrayList<>();
    private final List<String> suffixes=new ArrayList<>();
    private final Map<Integer,Page> forgetRows=new HashMap<>();
    private Notebook.Forget forgetting;
    private int forgetOffset;
    private final List<Runnable> ink=new ArrayList<>();
    private GuiGraphicsExtractor canvas;
    private List<Runnable> actions;
    private List<ItemStack> choices=List.of();
    private List<String> rows;
    private Edge hoveredRelation;
    private String hoveredCell;
    private int graphMouseX,graphMouseY;
    private EditBox input;

    ThoughtScreen(Screen parent,boolean decisions) {
        super("思绪");
        this.parent=parent;
        section=decisions?Section.DECISIONS:Section.NOTES;
        book=ThoughtClient.book;
    }
    static ThoughtScreen observations(Screen parent) {
        ThoughtClient.collectObservations(false);
        var screen = new ThoughtScreen(parent, false);
        for (var p : screen.book.pages.values()) {
            if (ObservationNotes.isPage(p)) screen.page = p;
        }
        if (screen.page != null) {
            screen.edits.open(screen.page);
            screen.view = View.MAP;
            screen.centerOnOpen = true;
        }
        return screen;
    }
    /** Reuse the canvas and its input handling, never copy private pages to the ordinary notebook. */
    static ThoughtScreen plan(BriefingScreen parent,BriefingDesk desk,Page page){
        var screen=new ThoughtScreen(parent,true);
        screen.privateDesk=desk;
        screen.book=desk.book();
        screen.page=page;
        screen.edits.open(page);
        screen.view=View.MAP;
        screen.centerOnOpen=true;
        return screen;
    }
    static ThoughtScreen forgetDraft(BriefingScreen parent,BriefingDesk desk,Page page){
        var screen=plan(parent,desk,page);
        screen.forgetting=desk.book().previewForget(page,null);
        screen.fromPlanDetails=true;
        screen.centerOnOpen=false;
        screen.view=View.REMOVE;
        return screen;
    }
    private void changed(){
        if(privateDesk==null)ThoughtClient.changed();
        else ThoughtClient.deskChanged();
    }
    private void select(Collection<Cell> cells){
        selection=Set.copyOf(cells);
        chosen=selection.size()==1?selection.iterator().next():null;
    }
    private void choose(Cell c){select(c==null?List.of():List.of(c));}
    private void modify(Runnable change){
        edits.edit(selection,change);
        changed();
    }
    @Override public void removed(){flush();}
    @Override public void onClose(){
        if(menu!=null || rightDown){resetPointer();return;}
        switch(view){
            case INDEX -> {
                if(section==Section.FALLACIES){
                    section=Section.NOTES;offset=notesOffset;tip="";refresh();
                }else minecraft.setScreen(parent);
            }
            case MAP -> {
                if(linking) {linking=false;refresh();}
                else if(privateDesk!=null)minecraft.setScreen(parent);
                else if(previous!=null) {Page p=previous;previous=null;open(p);}
                else {edits.open(null);offset=indexOffset;view=View.INDEX;refresh();}
            }
            case ICONS -> go(View.CARD);
            case READ -> {
                if(letterId.isEmpty())go(returnView);
                else closeLetter();
            }
            case REMOVE -> {
                if(fromPlanDetails)minecraft.setScreen(parent);
                else {
                    forgetting=null;
                    view=returnView;offset=forgetOffset;tip="";refresh();
                }
            }
            case TEMPLATES,MAIL -> go(View.INDEX);
            case NAME -> go(creating?View.INDEX:View.MAP);
            default -> go(View.MAP);
        }
    }
    void letterChanged(){
        if(privateDesk!=null){
            revoked();
        }else if(view==View.INDEX && section!=Section.FALLACIES || view==View.READ && !letterId.isEmpty())refresh();
    }
    private boolean revoked(){
        if(privateDesk==null){
            if(book!=null&&book==ThoughtClient.book)return false;
            edits.clear();return true;
        }
        if(privateDesk==desk())return false;
        edits.clear();
        clearWidgets();setFocused(null);
        if(minecraft.screen==this)minecraft.setScreen(((BriefingScreen)parent).index());
        return true;
    }
    private Thoughts.Letter currentLetter(){
        if(!letterId.isEmpty())for(var entry:letters())if(entry.id().equals(letterId))return entry;
        return null;
    }
    private void closeLetter(){
        letterId="";offset=letterOffset;view=View.INDEX;tip="";refresh();
    }
    private void resetPointer(){
        menu=null;rightDown=boxing=panning=false;preview=Set.of();dragging=null;
    }
    private void go(View v){offset=0;view=v;linking=false;resetPointer();tip="";refresh();}
    private void open(Page p){
        page=p;choose(null);target=null;edits.open(p);
        go(View.MAP);centerBoard();
    }
    private void centerBoard(){center(page.cells.values());}
    private void center(Collection<Cell> cells){
        Bounds b=cells.isEmpty()?new Bounds(0,0,W,H):Bounds.of(cells);
        zoom=Math.clamp(Math.min((panel-14.0)/(b.right()-b.left()),(bottom()-TOP-16.0)/(b.bottom()-b.top())),.32,1);
        panX=(panel-(b.left()+b.right())*zoom)/2;
        panY=(bottom()-TOP-5-(b.top()+b.bottom())*zoom)/2;
    }
    private void refresh(){clearWidgets();setFocused(null);init();}
    private void box(int x,int y,int w,int len,String value,java.util.function.Consumer<String> update){
        var f=field(heading,x,y,w,len,value,update);
        if(input==null){input=f;setInitialFocus(f);}
    }
    private void label(String s,int x,int y,int color){
        ink.add(()->canvas.text(font,fit(s,right-x),x,y,color,false));
    }
    private void row(String text,Runnable click){row(theme,text,"",click);}
    private void row(Folio t,String text,String suffix,Runnable click){
        rowThemes.add(t);rows.add(text);suffixes.add(suffix);actions.add(click);
    }
    private void pagination(int count,int size){
        int last=(Math.max(1,count)-1)/size;
        offset=Math.clamp(offset,0,last);
        if(last==0)return;
        btn("<",right-94,bottom(),21,()->{offset--;refresh();}).active=offset>0;
        btn(">",right-21,bottom(),21,()->{offset++;refresh();}).active=offset<last;
        ink.add(()->centered(canvas,(offset+1)+"/"+(last+1),right-47,bottom()+5,FADED));
    }
    private void list(int y){list(left,y,panel);}
    private void list(int x,int y,int w){
        int size=Math.max(1,(bottom()-y-4)/22);
        pagination(rows.size(),size);
        for(int i=offset*size;i<Math.min(rows.size(),(offset+1)*size);i++){
            String suffix=suffixes.get(i);
            Page local=forgetRows.get(i);
            int line=y+22*(i%size), width=local==null?w:w-40;
            var button=key(rowThemes.get(i),rows.get(i),x,line,width,21,Style.ENTRY,true,actions.get(i));
            if(width-font.width(suffix)>=110)button.suffix(suffix);
            if(font.width(rows.get(i))+font.width(suffix)>width-48 || width-font.width(suffix)<110)
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(rows.get(i)+" "+suffix)));
            if(local!=null)btn("遗忘",x+width+3,line+1,37,()->askForget(local,null))
                    .setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("遗忘「"+local.title+"」")));
        }
        if(rows.isEmpty())empty(x,y,w,view!=View.INDEX?"这里还没有记录":
            section!=Section.FALLACIES?"从左侧开始新的一页":
            filter==null&&fallacyQuery.isBlank()?"记下第一次意外，往后再来解释。":"没有符合条件的谬误");
    }
    private void empty(int x,int y,int w,String text){
        int center=x+w/2,cy=(y+bottom()-5)/2;
        ink.add(()->{
            theme.book(canvas,center-48,cy-40);
            centered(canvas,fit(text,w-6),center,cy+28,theme.ink);
        });
    }
    private Folio activeTheme(){
        return switch(view){
            case INDEX -> section==Section.DECISIONS?DECISION:NOTE;
            case READ -> !letterId.isEmpty()?LISTEN:of(page.kind);
            case TEMPLATES -> DECISION;
            case MAIL -> LISTEN;
            case NAME -> of(kind);
            case REMOVE -> of(forgetting.page.kind);
            default -> of(page.kind);
        };
    }
    private void calculator(){
        if(view==View.CARD){
            minecraft.setScreen(new CalculatorScreen(this,"附到内容",text->{
                String appended=draft.isBlank()?text:draft+"  "+text;
                if(appended.length()>1024)throw new IllegalArgumentException("单元格剩余空间不足");
                draft=appended;
            }));
        }else if(view==View.MAP){
            minecraft.setScreen(new CalculatorScreen(this,"记入本页",text->{
                modify(()->{choose(page.add(text,"",false,0,0));place();});linking=false;
            }));
        }else minecraft.setScreen(new CalculatorScreen(this,"存为手记",ThoughtClient::saveCalculation));
    }
    @Override protected void init(){
        if(revoked())return;
        menu=null;
        ink.clear(); rows=new ArrayList<>(); actions=new ArrayList<>(); input=null;
        rowThemes.clear();suffixes.clear();forgetRows.clear();
        // A letter may have been withdrawn while another screen covered the reader.
        var mail=currentLetter();
        if(view==View.READ&&!letterId.isEmpty()&&mail==null){
            letterId="";offset=letterOffset;view=View.INDEX;tip="";
        }
        heading=switch(view) {
            case INDEX -> switch(section){case NOTES->"我的思绪";case DECISIONS->"决策树";case FALLACIES->"谬误";};
            case NAME -> (creating?"新建":"编辑")+" · "+(namingFallacy()?"谬误":kind.label);
            case MAP -> page.fallacy==null?page.title:page.fallacy.stage().label+" · "+page.title;
            case CARD -> entryType.isEmpty()?"单元格":"续记";
            case ICONS -> "物品图标";
            case LINK -> "关系说明";
            case LINKS -> "管理连线 · "+page.edges.size()+" 条";
            case REFERENCES -> "引用已有任务";
            case MAIL -> "聆听预设";
            case TEMPLATES -> "使用可编辑的决策模板";
            case RECALL -> "回忆 · 按文字或时间检索";
            case REMOVE -> forgetting.wholePage()?"遗忘整页":forgetting.cells()>1?"遗忘所选":"遗忘单元格";
            case READ -> mail==null?"阅读":mail.title();
        };
        layout(activeTheme(),heading);TOP=top+23;
        if(privateDesk==null&&mail==null&&view!=View.REMOVE)
            key(CALC,"计算器",right-57,by+13,57,18,Style.RIBBON,true,this::calculator);
        if(centerOnOpen){centerBoard();centerOnOpen=false;}
        switch(view){
            case INDEX -> home();
            case NAME -> name();
            case MAP -> toolbar();
            case CARD -> card();
            case ICONS -> picker();
            case LINK -> relation();
            case LINKS -> {
                for(Edge edge:page.edges)row(description(edge),()->selectEdge(edge));
                list(top);
            }
            case REFERENCES -> {
                for(var p:book.pages.values())if(p.kind!=Kind.DECISION)
                    row((p.fallacy==null?p.kind.label:"谬误")+"   "+p.title+"   "+p.count(),()->{
                        modify(()->{choose(book.reference(page,p,0,0));place();});go(View.MAP);
                    });
                list(top);
            }
            case TEMPLATES -> {
                try {
                    for(var t:com.mcspacesim.thoughts.PlanTemplate.read(
                            net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("thoughts-templates.json")))
                        row(t.title(),()->{previous=null;open(t.instantiate(book));changed();});
                    if(rows.isEmpty())tip="请配置 config/thoughts-templates.json";
                }catch(IOException|RuntimeException bad){tip="本地模板格式有误";}
                list(top);
            }
            case MAIL -> {
                try{
                    for(var p:presets())row(p.title(),()->{previous=null;open(listen("local:"+p.id(),p.title(),p.text()));});
                    if(rows.isEmpty())tip="预设放在 config/thoughts-messages.json";
                }catch(IOException|RuntimeException bad){tip="本地预设格式有误";}
                list(top);
            }
            case RECALL -> {
                search();
                if(query.isBlank())tip="点选一条存入回忆，支持输入日期或时分";
                for(String s:book.recall(query))row(s,()->{
                    modify(()->{choose(page.add(s,"",false,0,0));place();});go(View.MAP);
                });
                list(top+24); if(!book.recording)tip="日志记录已关，可在思绪首页开启";
            }
            case READ -> {
                var lines=font.split(Component.literal(mail==null?reader:mail.text()),panel-8);
                int size=Math.max(1,(bottom()-top-6)/14);
                pagination(lines.size(),size);
                for(int i=offset*size;i<Math.min(lines.size(),(offset+1)*size);i++){
                    int n=i;ink.add(()->canvas.text(font,lines.get(n),left+4,top+3+(n%size)*14,INK,false));
                }
            }
            case REMOVE -> confirmForget();
        }
    }

    private void askForget(Page p,Cell cell){
        if(revoked())return;
        forgetting=book.previewForget(p,cell);
        returnView=view;forgetOffset=offset;go(View.REMOVE);
    }
    private void askForgetSelection(){
        if(view!=View.MAP||revoked())return;
        forgetting=book.previewForgetSelection(page,selection);
        returnView=view;forgetOffset=offset;go(View.REMOVE);
    }
    private void confirmForget(){
        var request=forgetting;
        Page source=request.page;
        Cell cell=request.wholePage()?null:request.targets.getFirst();
        boolean group=request.targets.size()>1;
        int x=left+4;
        String name=cell==null||group?source.title:cell.text.isBlank()?cell.item:cell.text.replace('\n',' ');
        label("「"+name+"」",x,top+7,theme.ink);
        label("将移除 "+request.cells()+" 个单元格，共 "+request.links()+" 条相关连线。",x,top+26,INK);
        if(group){
            long outside=request.externalLinks();
            label("选区内 "+(request.links()-outside)+" 条，与其余格子相连 "+outside+" 条。",x,top+42,INK);
            label("保留本页、未选中的格子和引用的原任务。",x,top+56,INK);
            String sample=source.cells.values().stream().filter(request.targets::contains)
                    .limit(3).map(c->fit(endpoint(c),(panel-52)/3))
                    .collect(java.util.stream.Collectors.joining("、"));
            label(sample+(request.cells()>3?" 等":""),x,top+73,FADED);
        }else if(request.references()>0){
            label("另有 "+request.decisions()+" 棵决策树中的 "+request.references()+" 张引用卡",x,top+42,RED);
            label("会连同卡上的批注一起移除。",x,top+56,RED);
        }else if(cell!=null&&!cell.ref.isEmpty()){
            label("只移除这张引用卡，原任务保留。",x,top+42,INK);
        }else if(cell==null&&source.kind==Kind.DECISION){
            label("引用的原任务和其他决策树均保留。",x,top+42,INK);
        }else if(cell==null&&source.kind==Kind.MEMORY){
            label("原始回忆日志保留。",x,top+42,INK);
        }else if(cell==null&&!source.origin.isEmpty()){
            label("只遗忘本机副本，原始资料保留。",x,top+42,INK);
        }
        if(request.reminder())label("本页的定时提醒也会取消。",x,top+73,RED);
        if(cell==null&&privateDesk!=null&&(privateDesk.selected(true)==source||privateDesk.selected(false)==source))
            label("同时清空这份草稿的目标选择。",x,top+73,RED);
        label("遗忘后无法在手记中撤销。",x,top+89,RED);
        // A second click at the original settings button must never confirm deletion.
        int confirmY=returnView==View.NAME?bottom()-21:top+108;
        main("取消",x,confirmY,65,this::onClose);
        key(theme,"确认遗忘",x+76,confirmY,86,18,Style.DANGER,false,()->{
            if(revoked()||view!=View.REMOVE||request!=forgetting)return;
            if(privateDesk==null)book.forget(request);
            else privateDesk.forget(request);
            // Confirmed forgetting must also discard any earlier copies or snapshots of the content.
            edits.clear();
            if(cell!=null)edits.open(page);
            changed();flush();
            forgetting=null;choose(null);target=dragging=null;reader=draft=icon="";
            if(cell!=null)go(View.MAP);
            else if(privateDesk!=null)minecraft.setScreen(parent);
            else if(previous!=null){Page tree=previous;previous=null;open(tree);}
            else{
                page=null;view=View.INDEX;
                offset=returnView==View.INDEX?forgetOffset:indexOffset;
                tip="";refresh();
            }
        }).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                group?"遗忘选中的 "+request.cells()+" 格":"遗忘「"+Notebook.cut(name,128)+"」")));
    }

    private void home(){
        if(section==Section.FALLACIES){fallacies();return;}
        boolean decisions=section==Section.DECISIONS;
        int side=Math.min(116,panel/3),start=left+side+15;
        int step=Math.min(28,(bottom()-top-20)/6);
        label(decisions?"规划":"新建任务",left+2,top+2,theme.ink);
        label(decisions?"决策目录":"手记目录",start,top+2,theme.ink);
        ink.add(()->{
            fill(canvas,start-8,top,1,bottom()-top-7,0x75522e1a);
            fill(canvas,start-7,top,1,bottom()-top-7,0x88fff5df);
            String count=rows.size()+" 篇";
            canvas.text(font,count,right-font.width(count),top+2,FADED,false);
        });
        if(decisions){
            key(DECISION,"新决策",left,top+16,side,step-2,Style.INDEX,true,()->newPage(Kind.DECISION));
            btn("用模板",left,top+16+step,side,()->go(View.TEMPLATES));
            if(side>=96)ink.add(()->DECISION.book(canvas,left+(side-96)/2,top+16+step*2));
        }else{
            int y=top+16;
            for(Kind type:List.of(Kind.NOTE,Kind.TIMER,Kind.MEMORY,Kind.LISTEN)){
                key(of(type),"＋"+type.label,left,y,side,step-2,Style.INDEX,true,()->newPage(type));y+=step;
            }
            btn("读预设",left,y,side,()->go(View.MAIL));
            btn(book.recording?"日志记录 开":"日志记录 关",left,y+step,side,()->{
                book.recording=!book.recording;changed();refresh();
                tip=book.recording?"仅本机保留最近 512 条可见聊天和事件":"已停止记录，已有回忆保留";
            });
        }
        var packet=briefing();
        if(!packet.scope().isEmpty()&&desk()!=null){
            if(!packet.peopleTitle().isBlank()&&!packet.people().isEmpty())
                row(MEMORY,packet.peopleTitle(),"私密",()->minecraft.setScreen(new BriefingScreen(this,false)));
            if(!packet.plans().isEmpty())
                row(DECISION,packet.plansTitle(),"私密",()->minecraft.setScreen(new BriefingScreen(this,true)));
        }
        if(!decisions)for(var message:letters()){
            String id=message.id();
            row(LISTEN,message.title(),"临时",()->{
                letterOffset=offset;letterId=id;reader="";go(View.READ);
            });
        }
        for(Page p:book.pages.values())if(p.fallacy==null && decisions==(p.kind==Kind.DECISION)){
            String extra=ObservationNotes.isPage(p)?"观察 / "+p.cells.size()+" 格":
                    FileMemories.isFile(p)?"文件 / 已读":p.origin.startsWith("book:")?"书本 / "+p.cells.size()+" 格":
                    p.dueAt==0?p.count():time(p.dueAt);
            forgetRows.put(rows.size(),p);
            row(of(p.kind),p.title,extra.isEmpty()?p.cells.size()+" 格":extra,
                ()->{previous=null;indexOffset=offset;open(p);});
        }
        int w=decisions?side:(side-3)/2;
        key(decisions?NOTE:DECISION,decisions?"思绪":"决策",left,bottom(),w,18,Style.ACTION,decisions,()->{
            section=decisions?Section.NOTES:Section.DECISIONS;go(View.INDEX);
        });
        if(!decisions)main("谬误",left+w+3,bottom(),side-w-3,()->{
            notesOffset=offset;section=Section.FALLACIES;go(View.INDEX);
        });
        list(start,top+16,right-start);
    }
    private void fallacies(){
        main("＋谬误",left,top,58,()->newPage(Kind.NOTE));
        int step=(panel-62)/(Stage.values().length+1);
        stageFilter(null,left+62,step-2);
        for(Stage stage:Stage.values())stageFilter(stage,left+62+(stage.ordinal()+1)*step,step-2);
        box(left,top+23,panel-55,100,fallacyQuery,s->fallacyQuery=s);
        btn("检索",right-50,top+23,50,()->{offset=0;refresh();});
        for(Page p:book.fallacies(filter,fallacyQuery)){
            forgetRows.put(rows.size(),p);
            String attribute=p.fallacy.topic();
            String suffix=(attribute.isEmpty()?"":fit(attribute,panel/4)+" · ")+p.fallacy.stage().label;
            row(NOTE,p.title,suffix,()->{previous=null;indexOffset=offset;open(p);});
        }
        list(top+46);
    }
    private void stageFilter(Stage stage,int x,int width){
        key(NOTE,stage==null?"全部":stage.label,x,top,width,18,filter==stage?Style.ACTION:Style.PAPER,false,()->{
            filter=stage;offset=0;refresh();
        });
    }
    private String time(long millis){
        return millis<=System.currentTimeMillis()?"已到期":DateTimeFormatter.ofPattern("MM-dd HH:mm")
            .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }
    private void read(String s){reader=s;letterId="";returnView=view;go(View.READ);}
    private void newPage(Kind k){
        kind=k;creating=true;draft=topic=period="";minutes="30";indexOffset=offset;go(View.NAME);
    }
    private boolean namingFallacy(){return creating?section==Section.FALLACIES:page.fallacy!=null;}
    private void name(){
        int x=left;
        if(panel>365){
            ink.add(()->theme.book(canvas,left,top+17));
            x+=108;
        }
        boolean inquiry=namingFallacy();
        label(!inquiry?theme.hint:creating?"先记下现象。解释可以留到以后。":"改变状态会保留原有线索和解释。",x,top+2,theme.ink);
        label(inquiry&&creating?"初见的现象（作为名称）":"名称",x,top+24,FADED);box(x,top+38,right-x,64,draft,s->draft=s);
        if(inquiry){
            int second=right-Math.max(120,(right-x)/2);
            label("属性（如红石）",x,top+66,FADED);
            box(x,top+81,second-x-6,24,topic,s->topic=s);
            if(creating){
                label("初见时期（可空）",second,top+66,FADED);
                box(second,top+81,right-second,24,period,s->period=s);
            }else{
                label("研究状态",second,top+66,FADED);
                int step=(right-second)/Stage.values().length;
                for(Stage stepStage:Stage.values())
                    key(NOTE,stepStage.label,second+step*stepStage.ordinal(),top+81,step-2,18,
                        progress==stepStage?Style.ACTION:Style.PAPER,false,()->{progress=stepStage;refresh();});
            }
        }else if(kind==Kind.TIMER) {
            label(creating?"多少分钟后提醒":"留空保留原时间，填 0 取消，正数重新计时",x,top+66,FADED);
            box(x,top+81,92,6,minutes,s->minutes=s);
            if(!creating && page.dueAt>0)label(time(page.dueAt),x+104,top+86,theme.ink);
        }
        main("保存",x,top+113,62,()->{
            int delay=-1;
            if(kind==Kind.TIMER && (creating||!minutes.isBlank())){
                try{delay=Integer.parseInt(minutes);}
                catch(NumberFormatException e){throw new IllegalArgumentException("请填写分钟数");}
                if(delay<(creating?1:0)||delay>525600)throw new IllegalArgumentException("时间范围 1～525600 分钟");
            }
            if(creating){
                previous=null;
                page=inquiry?book.createFallacy(draft,topic,period):book.create(kind,draft);
                if(inquiry){filter=null;fallacyQuery="";indexOffset=0;}
            }else{
                Fallacy info=inquiry?new Fallacy(topic,progress):null;
                page.rename(draft);
                page.fallacy=info;
            }
            if(delay>0)page.remind(System.currentTimeMillis(),delay);
            if(delay==0)page.dueAt=0;
            changed();flush();
            if(creating)open(page);else go(View.MAP);
        });
        if(!creating)btn("遗忘本页",x+70,top+113,70,()->askForget(page,null));
    }

    private void toolbar(){
        int step=Math.min(45,(panel-110)/5);
        int x=left+52;
        main("＋单元格",left,top,49,()->{choose(null);edit();});
        boolean preset=privateDesk!=null&&privateDesk.fixed(page);
        boolean editable=chosen!=null&&(privateDesk==null||!privateDesk.fixed(chosen));
        btn("编辑",x,top,step-2,this::edit).active=editable;
        btn(linking?"取消":"连线",x+step,top,step-2,()->{linking=!linking;refresh();}).active=chosen!=null;
        btn("整理",x+step*2,top,step-2,this::arrange);
        btn(preset?"原文":page.kind==Kind.TIMER?"计时":"设置",x+step*3,top,step-2,()->{
            if(preset){read(page.title+"\n"+privateDesk.description(page));return;}
            if(page.fallacy!=null){topic=page.fallacy.topic();progress=page.fallacy.stage();}
            creating=false;draft=page.title;kind=page.kind;minutes="";go(View.NAME);
        });
        btn("定位",x+step*4,top,step-2,()->{
            if(selection.isEmpty())centerBoard();else center(selection);
        });
        if(privateDesk!=null)btn("方案页",right-54,top,54,()->minecraft.setScreen(parent));
        else if(page.kind==Kind.DECISION)btn("引用任务",right-54,top,54,()->go(View.REFERENCES));
        else if(page.fallacy!=null)main("＋续记",right-54,top,54,()->{choose(null);edit("线索");});
        if(FileMemories.isFile(page))btn("添加笔记",right-54,top,54,()->{choose(null);edit();});
        else if(page.kind==Kind.MEMORY)btn("检索日志",right-54,top,54,()->{query="";go(View.RECALL);});
        if(page.cells.isEmpty())empty(left,TOP,panel,FileMemories.isFile(page)?"已读文件只留下标题。添加笔记，写下自己的想法。":theme.hint);
        if(!page.edges.isEmpty())btn("管理连线",left,bottom(),56,()->go(View.LINKS))
                .setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("按方向查找、编辑或删除连线")));
        if(selection.size()>1){
            btn("复制所选",right-123,bottom(),60,this::copySelection).active=copyable();
            btn("取消选择",right-59,bottom(),59,()->{choose(null);refresh();});
        }else if(chosen!=null){
            if(editable)btn("遗忘此格",right-59,bottom(),59,()->askForget(page,chosen));
            btn(chosen.ref.isEmpty()?"全文":"打开原页",right-(editable?123:60),bottom(),60,this::readChosen);
        }else if(!preset)btn("遗忘本页",right-64,bottom(),64,()->askForget(page,null));
    }
    private void arrange(){modify(page::arrange);centerBoard();}
    private void readChosen(){
        if(chosen.ref.isEmpty())read(chosen.text+(chosen.item.isEmpty()?"":"\n"+chosen.item));
        else {previous=page;open(book.pages.get(chosen.ref));}
    }
    private void place(){
        place(centerX(),centerY());
    }
    private int centerX(){return (int)((panel/2.0-panX)/zoom);}
    private int centerY(){return (int)(((bottom()-TOP-5)/2.0-panY)/zoom);}
    private void place(int x,int y){
        x-=W/2;y-=H/2;
        var c=chosen;
        // A pasted card should remain reachable even at the edge of the canvas or after
        // panning outside it. Try the same column in the direction with most room.
        int dy=y>0?-(H+8):H+8;
        y=Math.clamp(y,-30000,30000);
        for(int i=0;i<2*page.cells.size();i++){
            c.move(x,y+i*dy);
            if(page.cells.values().stream().noneMatch(o->o!=c && Math.abs(o.x-c.x)<W+3 && Math.abs(o.y-c.y)<H+3))break;
        }
        keepVisible();
    }
    private void keepVisible(){
        if(selection.isEmpty())return;
        var b=Bounds.of(selection);
        if(b.left()*zoom+panX<0 || b.right()*zoom+panX>panel ||
                b.top()*zoom+panY<0 || b.bottom()*zoom+panY>bottom()-TOP-5)center(selection);
    }
    private void edit(){edit("");}
    private void edit(String type){
        entryType=type; period="";
        insertX=centerX();insertY=centerY();
        draft=chosen==null?"":chosen.text;icon=chosen==null?"":chosen.item;todo=chosen!=null&&chosen.todo;
        go(View.CARD);
    }
    private void card(){
        boolean entry=!entryType.isEmpty();
        label(entry?"写在新卡上，保留早先的解释":chosen!=null&&!chosen.ref.isEmpty()?"引用注释（原任务不变）":"写下内容或选择一个物品图标",left,top+3,theme.ink);
        box(left,top+18,panel,1024,draft,s->draft=s);
        btn(todo?"待办  开":"待办  关",left,top+46,61,()->{todo=!todo;refresh();});
        btn("选图标",left+66,top+46,54,()->{query="";go(View.ICONS);});
        btn("清除图标",left+125,top+46,61,()->{icon="";refresh();});
        if(!icon.isBlank())ink.add(()->canvas.item(stack(icon),left+195,top+47));
        if(entry){
            int x=left;
            for(String type:List.of("旧解释","线索","新解释","再遇")){
                key(NOTE,type,x,top+70,panel/4-3,18,type.equals(entryType)?Style.ACTION:Style.PAPER,false,
                    ()->{entryType=type;refresh();});
                x+=panel/4;
            }
            label("时期（可空）",left,top+98,FADED);
            box(left+74,top+93,panel-74,24,period,s->period=s);
        }
        main("保存",left,top+(entry?118:78),64,()->{
            modify(()->{
                String content=entry?Fallacy.entry(entryType,period,draft):draft;
                if(chosen==null){choose(page.add(content,icon,todo,0,0));place(insertX,insertY);}
                else chosen.edit(draft,icon,todo);
            });
            go(View.MAP);
            if(entry)centerBoard();
        });
        if(!entry)label("移动和改连线会保留勾选。改动待办内容会重置。",left,top+110,FADED);
    }
    private String endpoint(Cell c){
        return Notebook.cut((c.text.isBlank()?c.item:c.text).replace('\n',' '),24);
    }
    private String description(Edge e){
        return endpoint(page.cells.get(e.from()))+" → "+endpoint(page.cells.get(e.to()))
                +(e.label().isEmpty()?"":"  ·  "+e.label());
    }
    private void selectEdge(Edge edge){
        choose(page.cells.get(edge.from()));target=page.cells.get(edge.to());
        draft=edge.label();go(View.LINK);
    }
    private void relation(){
        int half=(panel-22)/2;
        label(fit(endpoint(chosen),half)+" → "+fit(endpoint(target),half),left,top+4,theme.ink);
        box(left,top+20,panel,24,draft,s->draft=s);
        main("保存连线",left,top+48,65,()->{modify(()->page.link(chosen.id,target.id,draft));go(View.MAP);});
        connection().ifPresent(edge->{
            key(theme,"删除连线",left+70,top+48,65,18,Style.DANGER,false,()->removeEdge(edge));
            label("只删除这个方向的连线，保留两端的单元格。",left,top+80,FADED);
        });
    }
    private Optional<Edge> connection(){
        return page.edges.stream().filter(e->e.from().equals(chosen.id)&&e.to().equals(target.id)).findFirst();
    }
    private ItemStack stack(String item){
        return icons.computeIfAbsent(item,id->{
            var loc=Identifier.tryParse(id);
            return loc==null?ItemStack.EMPTY:BuiltInRegistries.ITEM.getOptional(loc).map(ItemStack::new).orElse(ItemStack.EMPTY);
        });
    }
    private void search(){
        box(left,top,panel-56,100,query,s->query=s);
        btn("检索",right-51,top,51,()->{offset=0;refresh();});
    }
    private void removeEdge(Edge edge){
        modify(()->page.edges.remove(edge));go(View.MAP);tip="已删除连线，可按 Ctrl+Z 撤销";
    }
    private boolean copyable(){
        return !selection.isEmpty() && selection.stream().noneMatch(c->c.id.startsWith("@"));
    }
    private void copySelection(){
        edits.copy(selection);tip="已复制 "+selection.size()+" 格，按 Ctrl+V 粘贴";
    }
    private void cutSelection(){
        edits.cut(book,selection);tip="";linking=false;refresh();
    }
    private String cutHint(){
        long outside=edits.externalLinks();
        return "待剪切 "+edits.cutCount()+" 格"+(outside>0?" · 跨页断开 "+outside+" 条线":"")+" · Ctrl+V 移至此页";
    }
    private void pasteAt(int x,int y){
        boolean transfer=edits.movingAcrossPages();
        select(edits.paste(book,x,y,selection));target=null;
        changed();keepVisible();go(View.MAP);
        if(transfer)tip="已移入 "+selection.size()+" 格 · Ctrl+Z 同时还原两页";
    }
    private void step(boolean forward){
        select(edits.step(selection,forward));target=null;
        keepVisible();changed();go(View.MAP);
        tip=forward?"已重做":"已撤销，按 Ctrl+Y 重做";
    }
    private void all(){
        select(page.cells.values());go(View.MAP);
    }
    private void checkSelection(boolean done){
        modify(()->{for(var c:selection)if(c.todo)c.done=done;});
    }
    private void openMenu(double mx,double my){
        int x=(int)Math.floor((mx-left-panX)/zoom),y=(int)Math.floor((my-TOP-panY)/zoom);
        Cell cell=cellAt(x,y);
        Edge edge=cell==null?edgeAt(x,y):null;
        if(cell!=null && !selection.contains(cell))choose(cell);
        linking=false;refresh();
        if(cell!=null){
            boolean group=selection.size()>1;
            menu=new CanvasMenu(group?"已选 "+selection.size()+" 个单元格":endpoint(cell));
            if(group){
                menu.add("复制所选","Ctrl+C",copyable(),this::copySelection);
                menu.add("剪切所选","Ctrl+X",copyable(),this::cutSelection);
                menu.add("仅选此格",()->{choose(cell);refresh();});
                menu.add("定位所选",()->center(selection));
            }else{
                menu.add("编辑单元格","",copyable(),this::edit);
                menu.add(cell.ref.isEmpty()?"查看全文":"打开原页",this::readChosen);
                menu.add("从此格连线",()->{linking=true;refresh();});
                menu.add("复制单元格","Ctrl+C",copyable(),this::copySelection);
                menu.add("剪切单元格","Ctrl+X",copyable(),this::cutSelection);
            }
            menu.add("粘贴到这里","Ctrl+V",edits.canPaste(),()->pasteAt(x,y));
            if(selection.stream().anyMatch(c->c.todo&&!c.done))
                menu.add(group?"勾选全部待办":"勾选待办",()->checkSelection(true));
            if(selection.stream().anyMatch(c->c.todo&&c.done))
                menu.add(group?"取消全部勾选":"取消勾选",()->checkSelection(false));
            if(group)menu.add("取消选择",()->{choose(null);refresh();});
            menu.add(group?"遗忘所选":"遗忘此格…","Delete",copyable(),this::askForgetSelection);
        }else if(edge!=null){
            menu=new CanvasMenu(description(edge));
            menu.add("编辑连线",()->selectEdge(edge));
            menu.add("选中两端",()->{select(List.of(page.cells.get(edge.from()),page.cells.get(edge.to())));refresh();});
            menu.add("管理连线",()->go(View.LINKS));
            menu.add("删除连线",()->removeEdge(edge));
        }else{
            menu=new CanvasMenu("画布操作");
            menu.add("在此新建单元格",()->{choose(null);edit();insertX=x;insertY=y;});
            menu.add("粘贴到这里","Ctrl+V",edits.canPaste(),()->pasteAt(x,y));
            menu.add("全选","Ctrl+A",!page.cells.isEmpty(),this::all);
            menu.add("定位全图",this::centerBoard);
            menu.add("整理布局","",!page.cells.isEmpty(),this::arrange);
            menu.add("撤销","Ctrl+Z",edits.canStep(false),()->step(false));
            menu.add("重做","Ctrl+Y",edits.canStep(true),()->step(true));
            if(selection.size()>1){
                menu.add("剪切所选","Ctrl+X",copyable(),this::cutSelection);
                menu.add("遗忘所选","Delete",copyable(),this::askForgetSelection);
            }
        }
        if(edits.cutting())menu.add("取消剪切",()->{edits.cancelCut();tip="已取消剪切";});
        menu.place((int)mx,(int)my,width,height);
    }
    private void invokeMenu(){
        Runnable action=menu.action();menu=null;
        if(action==null||revoked())return;
        try{action.run();}catch(IllegalArgumentException e){tip=e.getMessage();}
    }
    @Override public void mouseMoved(double x,double y){
        if(menu!=null)menu.hover(x,y);
        else super.mouseMoved(x,y);
    }
    @Override public boolean keyPressed(KeyEvent event){
        int key=event.key(), mods=event.modifiers();
        if(menu!=null){
            switch(key){
                case GLFW.GLFW_KEY_ESCAPE -> {menu=null;return true;}
                case GLFW.GLFW_KEY_DOWN,GLFW.GLFW_KEY_UP -> {menu.navigate(key==GLFW.GLFW_KEY_DOWN?1:-1);return true;}
                case GLFW.GLFW_KEY_ENTER,GLFW.GLFW_KEY_KP_ENTER -> {invokeMenu();return true;}
            }
            if(key!=GLFW.GLFW_KEY_DELETE&&!event.hasControlDown()&&(mods&GLFW.GLFW_MOD_CONTROL)==0)return true;
            menu=null;
        }
        if(rightDown){
            if(key==GLFW.GLFW_KEY_ESCAPE)resetPointer();
            return true;
        }
        boolean ctrl=event.hasControlDown()||(mods&GLFW.GLFW_MOD_CONTROL)!=0;
        if(view==View.MAP && !event.hasAltDown() && (ctrl||key==GLFW.GLFW_KEY_DELETE)){
            if(dragging!=null||panning)return true;
            if(revoked())return true;
            try{
                if(key==GLFW.GLFW_KEY_DELETE){
                    if(!ctrl)askForgetSelection();
                    return true;
                }
                switch(key){
                    case GLFW.GLFW_KEY_A -> {all();return true;}
                    case GLFW.GLFW_KEY_C -> {copySelection();return true;}
                    case GLFW.GLFW_KEY_X -> {cutSelection();return true;}
                    case GLFW.GLFW_KEY_V -> {pasteAt(centerX(),centerY());return true;}
                    case GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_Y -> {
                        step(key==GLFW.GLFW_KEY_Y || (mods&GLFW.GLFW_MOD_SHIFT)!=0);return true;
                    }
                }
            }catch(IllegalArgumentException ex){tip=ex.getMessage();return true;}
        }
        if((key==257 || key==335) && (view==View.ICONS || view==View.RECALL ||
                view==View.INDEX && section==Section.FALLACIES && input!=null && input.isFocused())){
            offset=0;refresh();return true;
        }
        return super.keyPressed(event);
    }
    private String itemId(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    private void picker(){
        search();
        if(catalogue==null)catalogue=BuiltInRegistries.ITEM.stream().map(ItemStack::new).filter(s->!s.isEmpty()).toList();
        String key=query.strip().toLowerCase(Locale.ROOT);
        choices=catalogue.stream().filter(s->itemId(s).contains(key)||s.getHoverName().getString().toLowerCase(Locale.ROOT).contains(key)).toList();
        int cols=panel/22,size=Math.max(1,(bottom()-top-29)/21)*cols;
        pagination(choices.size(),size);
        for(int i=offset*size;i<Math.min(choices.size(),(offset+1)*size);i++){
            var stack=choices.get(i);
            int x=left+22*(i%cols),y=top+24+21*(i%size/cols);
            var b=key(theme,"",x,y,21,19,Style.SLOT,false,()->{icon=itemId(stack);go(View.CARD);});
            b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(stack.getHoverName()));
            ink.add(()->canvas.item(stack,x+2,y+1));
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt){
        if(revoked())return;
        sheet(g);
        String status=tip;
        if(view==View.MAP){
            g.enableScissor(left,TOP,right,bottom()-5);
            g.pose().pushMatrix();g.pose().translate((float)(left+panX),(float)(TOP+panY));
            g.pose().scale((float)zoom,(float)zoom);
            hoveredCell=null;
            graphMouseX=(int)((mx-left-panX)/zoom);
            graphMouseY=(int)((my-TOP-panY)/zoom);
            hoveredRelation=linking||panning||rightDown||menu!=null||dragging!=null||mx<left||mx>=right||my<TOP||my>=bottom()-5
                    ?null:edgeAt((mx-left-panX)/zoom,(my-TOP-panY)/zoom);
            for(var e:page.edges)drawEdge(g,e);
            for(var c:page.cells.values())drawCard(g,c);
            g.pose().popMatrix();
            if(boxing){
                int x=(int)Math.min(startX,endX),y=(int)Math.min(startY,endY);
                int w=(int)Math.abs(endX-startX)+1,h=(int)Math.abs(endY-startY)+1;
                fill(g,x,y,w,h,0x385380bc);
                g.outline(x,y,w,h,0xff244a87);
            }
            g.disableScissor();
            if(page.kind==Kind.TIMER && page.dueAt!=0){
                long remain=Math.max(0,(page.dueAt-System.currentTimeMillis()+999)/1000);
                String clock=remain==0?"到时间":(remain/60)+":"+(remain%60<10?"0":"")+(remain%60);
                centered(g,fit(clock,54),right-27,top+5,remain==0?RED:theme.ink);
            }
            if(status.isBlank())status=linking?"选择目标，也可编辑已有连线":
                boxing?"框选 "+preview.size()+" 格 · 松开右键确认":
                edits.cutting()?cutHint():
                selection.size()>1?"已选 "+selection.size()+" 格 · 左键拖动 · 右键操作":
                page.kind==Kind.TIMER && page.dueAt!=0?"提醒  "+time(page.dueAt):
                page.fallacy!=null?"「设置」修改属性和状态 · 「续记」补充线索或解释":
                page.cells.isEmpty()?"点「＋单元格」或右键新建":
                (page.count().isEmpty()?"":page.count()+"   ")+"右键拖动框选 · 单击右键打开菜单 · Ctrl+C/V 复制粘贴";
        }
        super.extractRenderState(g,menu==null?mx:-1,menu==null?my:-1,dt);
        canvas=g;for(var render:ink)render.run();canvas=null;
        if(!error.isBlank())status=error;
        int free=panel-(view==View.MAP?(!selection.isEmpty()?127:68):100);
        if(view==View.INDEX){
            if(status.isBlank()&&edits.cutting())status="待剪切 "+edits.cutCount()+" 格 · 打开目标页后按 Ctrl+V";
            boolean cases=section==Section.FALLACIES;
            int start=cases?left:left+Math.min(116,panel/3)+10;
            if(cases&&status.isEmpty())hint(g,"检索名称、属性、时期和线索",panel-100,FADED,mx,my);
            if(!status.isEmpty()){
                int space=right-start-(rows.size()>(bottom()-top-(cases?50:20))/22?97:0);
                g.text(font,fit(status,space),start,bottom()+5,RED,false);
                if(font.width(status)>space)g.setTooltipForNextFrame(font,font.split(Component.literal(status),220),mx,my);
            }
        }else {
            int inset=view==View.MAP&&!page.edges.isEmpty()?60:0;
            hint(g,status,left+inset,free-inset,tip.isBlank()&&error.isBlank()?FADED:RED,menu==null?mx:-1,my);
        }
        if(menu!=null)menu.render(g,font,theme);
        else if(view==View.MAP && my>=TOP && my<bottom()-5 && mx>=left && mx<right && !rightDown && !panning && dragging==null){
            if(hoveredCell!=null)g.setTooltipForNextFrame(font,font.split(Component.literal(hoveredCell),Math.min(panel-12,224)),mx,my);
            else if(hoveredRelation!=null)g.setTooltipForNextFrame(font,font.split(Component.literal(description(hoveredRelation)
                    +"\n点击编辑或删除连线"),Math.min(panel-12,224)),mx,my);
        }
    }
    private EdgePath path(Edge e){
        return EdgePath.between(page.cells.get(e.from()),page.cells.get(e.to()),W,H);
    }
    private Edge edgeAt(double x,double y){
        // Match the topmost stroke, but never pick through a card that covers a line.
        for(Cell c:page.cells.values())if(x>=c.x && x<c.x+W && y>=c.y && y<c.y+H)return null;
        for(Edge e:page.edges.reversed()){
            EdgePath p=path(e);
            int pad=e.label().isEmpty()?0:font.width(font.plainSubstrByWidth(e.label(),p.captionWidth()))/2+2;
            if(p.hit(x,y,zoom,pad))return e;
        }
        return null;
    }
    private void drawEdge(GuiGraphicsExtractor g,Edge e){
        EdgePath p=path(e);
        int x=p.x(),y=p.y(),tx=p.tx(),ty=p.ty(),mid=p.mid(),dir=p.dir();
        var picked=boxing?preview:selection;
        boolean from=picked.contains(page.cells.get(e.from())),to=picked.contains(page.cells.get(e.to()));
        int color=hoveredRelation==e || (picked.size()==1?from||to:from&&to)?RED:theme.ink;
        g.horizontalLine(x,mid,y,color);g.verticalLine(mid,Math.min(y,ty)-1,Math.max(y,ty)+1,color);g.horizontalLine(mid,tx,ty,color);
        for(int i=1;i<=4;i++)g.fill(tx-i*dir,ty-i,tx-i*dir+1,ty+i+1,color);
        if(!e.label().isEmpty()) {
            int at=p.captionY()+7;
            // Keep branch captions inside the gap even when two adjacent cards are close together.
            String s=font.plainSubstrByWidth(e.label(),p.captionWidth());
            int pad=font.width(s)/2+2;
            g.fill(mid-pad,at-13,mid+pad,at-1,theme.paper);
            centered(g,s,mid,at-11,color);
        }
    }
    private void drawCard(GuiGraphicsExtractor g,Cell c){
        int x=c.x,y=c.y;
        if(x*zoom+panX>panel || (x+W)*zoom+panX<0 || y*zoom+panY>bottom()-TOP || (y+H)*zoom+panY<0)return;
        boolean picked=(boxing?preview:selection).contains(c);
        int color=picked?RED:c.done?NOTE.cloth:theme.cloth;
        clipped(g,x+2,y+3,W,H,0x55412d1d);
        if(picked)clipped(g,x-2,y-2,W+4,H+4,RED);
        clipped(g,x,y,W,H,picked?RED:0xff93653c);
        fill(g,x+1,y+1,W-2,H-2,c.done?0xffe4eabb:0xfffff2d1);
        fill(g,x+2,y+1,W-4,1,0xfffffff0);
        fill(g,x+1,y+2,3,H-4,color);
        fill(g,x+4,y+H-4,W-6,3,0xffe1c190);
        for(int j=0;j<5;j++)fill(g,x+W-2-j,y+H-1-j,j+1,1,0xffc59459);
        if(!c.item.isEmpty()){
            clipped(g,x+7,y+6,20,20,0xffe0c198);
            g.item(stack(c.item),x+9,y+8);
        }
        int sx=x+(c.item.isEmpty()?9:31);
        if(c.todo){
            clipped(g,x+117,y+5,16,16,c.done?NOTE.ink:theme.ink);
            fill(g,x+119,y+7,12,12,c.done?NOTE.cloth:theme.paper);
            if(c.done){
                for(int j=0;j<4;j++)fill(g,x+120+j,y+12+j,2,2,CREAM);
                for(int j=0;j<7;j++)fill(g,x+123+j,y+15-j,2,2,CREAM);
            }
        }
        int i=0;
        var src=book.pages.get(c.ref);
        int visibleLines=src==null?4:3;
        var lines=font.split(Component.literal(c.text),x+(c.todo?114:132)-sx);
        if((zoom<.78 || lines.size()>visibleLines) && graphMouseX>=x && graphMouseX<x+W &&
                graphMouseY>=y && graphMouseY<y+H && !c.text.isBlank()){
            hoveredCell=fit(c.text.replace('\n',' '),440);
        }
        for(var l:lines){
            if(i>=visibleLines)break;
            g.text(font,l,sx,y+7+(i++)*11,c.done?NOTE.ink:INK,false);
        }
        if(src!=null)g.text(font,font.plainSubstrByWidth("↗ "+src.count()+"  "+src.title,W-12),x+7,y+43,theme.ink,false);
    }
    private Cell cellAt(double x,double y){
        for(var c:new ArrayList<>(page.cells.values()).reversed())
            if(x>=c.x && y>=c.y && x<c.x+W && y<c.y+H)return c;
        return null;
    }
    private void updateBox(double x,double y){
        // Measure the gesture in screen pixels, independent of the board zoom.
        if(!boxing && Math.hypot(x-startX,y-startY)<4)return;
        boxing=true;
        endX=Math.clamp(x,left,right);endY=Math.clamp(y,TOP,bottom()-5);
        var hits=CanvasLayout.inside(page.cells.values(),(startX-left-panX)/zoom,(startY-TOP-panY)/zoom,
                (endX-left-panX)/zoom,(endY-TOP-panY)/zoom);
        preview=new HashSet<>(hits);
        if(additive)preview.addAll(selection);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick){
        double mx=event.x(), my=event.y();
        int button=event.button();
        if(menu!=null){
            if(button==0){menu.hover(mx,my);invokeMenu();return true;}
            menu=null;
            if(button!=1)return true;
        }
        if(rightDown)return true;
        if(view!=View.MAP||mx<left||mx>=right||my<TOP||my>=bottom()-5||button>1)return super.mouseClicked(event,doubleClick);
        if(revoked())return true;
        tip="";
        if(button==1){
            resetPointer();rightDown=true;startX=mx;startY=my;
            additive=event.hasShiftDown()||event.hasControlDown();
            return true;
        }
        double x=(mx-left-panX)/zoom,y=(my-TOP-panY)/zoom;
        var c=cellAt(x,y);
        if(c!=null){
            if(linking){
                if(c==chosen){tip="请选择另一个单元格";return true;}
                target=c;draft=connection().map(Edge::label).orElse("");go(View.LINK);return true;
            }
            if(event.hasControlDown()||event.hasShiftDown()){
                var next=new HashSet<>(selection);
                if(!next.add(c))next.remove(c);
                select(next);refresh();return true;
            }
            if(!selection.contains(c))choose(c);
            if(c.todo && x-c.x>=115 && y-c.y<=23)modify(()->c.done=!c.done);
            else{dragging=c;moved=false;grabX=x-c.x;grabY=y-c.y;}
            refresh();return true;
        }
        Edge edge=linking?null:edgeAt(x,y);
        if(edge!=null){selectEdge(edge);return true;}
        panning=true;
        if(!linking){choose(null);refresh();}
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent event,double dx,double dy){
        double x=event.x(), y=event.y();
        int button=event.button();
        if(menu!=null)return true;
        if(rightDown){
            if(button==1)updateBox(x,y);
            return true;
        }
        if(view==View.MAP && button==0){
            if(panning){panX+=dx;panY+=dy;return true;}
            if(dragging!=null){
                Bounds b=Bounds.of(selection);
                int moveX=b.dx(Math.round((x-left-panX)/zoom-grabX)-dragging.x);
                int moveY=b.dy(Math.round((y-TOP-panY)/zoom-grabY)-dragging.y);
                if(moveX==0 && moveY==0)return true;
                // Only the first actual movement opens an undo entry for the entire drag.
                if(!moved){edits.edit(selection,()->CanvasLayout.translate(selection,moveX,moveY));moved=true;}
                else CanvasLayout.translate(selection,moveX,moveY);
                changed();return true;
            }
        }
        return super.mouseDragged(event,dx,dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent event){
        double x=event.x(), y=event.y();
        int button=event.button();
        if(rightDown && button==1){
            if(revoked()){resetPointer();return true;}
            updateBox(x,y);rightDown=false;
            if(boxing){
                select(preview);resetPointer();linking=false;refresh();
            }else openMenu(startX,startY);
            return true;
        }
        if(button==0 && dragging!=null && !moved && selection.size()>1){choose(dragging);refresh();}
        dragging=null;panning=false;
        return super.mouseReleased(event);
    }
    @Override public boolean mouseScrolled(double x,double y,double sx,double sy){
        if(menu!=null||rightDown||dragging!=null)return true;
        if(view!=View.MAP)return super.mouseScrolled(x,y,sx,sy);
        double old=zoom;
        zoom=Math.clamp(old*Math.pow(1.15,sy),.32,2.0);
        panX=x-left-(x-left-panX)*zoom/old;panY=y-TOP-(y-TOP-panY)*zoom/old;return true;
    }
}
