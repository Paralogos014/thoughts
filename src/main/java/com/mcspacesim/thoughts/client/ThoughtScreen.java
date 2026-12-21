package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.BriefingDesk;
import com.mcspacesim.thoughts.Notebook;
import com.mcspacesim.thoughts.FileMemories;
import com.mcspacesim.thoughts.Notebook.*;
import com.mcspacesim.thoughts.Thoughts;
import static com.mcspacesim.thoughts.client.Folio.*;
import java.io.IOException;
import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import static com.mcspacesim.thoughts.client.ThoughtClient.*;

final class ThoughtScreen extends FolioScreen {
    private enum View { INDEX, MAP, NAME, CARD, ICONS, LINK, REFERENCES, RECALL, MAIL, TEMPLATES, READ, REMOVE }
    private final Screen parent;
    private Notebook book;
    private BriefingDesk privateDesk;
    private boolean centerOnOpen;
    private boolean fromPlanDetails;
    private boolean decisions;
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
    private static final int W=138,H=57;
    private int TOP;
    private final List<Folio> rowThemes=new ArrayList<>();
    private final List<String> suffixes=new ArrayList<>();
    private final Map<Integer,Page> forgetRows=new HashMap<>();
    private Notebook.Forget forgetting;
    private int forgetOffset;
    private final List<Runnable> ink=new ArrayList<>();
    private GuiGraphics canvas;
    private List<Runnable> actions;
    private List<ItemStack> choices=List.of();
    private List<String> rows;
    private String hoveredRelation,hoveredCell;
    private int graphMouseX,graphMouseY;
    private EditBox input;

    ThoughtScreen(Screen parent,boolean decisions) {
        super("思绪");
        this.parent=parent;
        this.decisions=decisions;
        book=ThoughtClient.book;
    }
    /** Reuse the canvas and its input handling, never copy private pages to the ordinary notebook. */
    static ThoughtScreen plan(BriefingScreen parent,BriefingDesk desk,Page page){
        var screen=new ThoughtScreen(parent,true);
        screen.privateDesk=desk;
        screen.book=desk.book();
        screen.page=page;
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
    @Override public void removed(){flush();}
    @Override public void onClose(){
        switch(view){
            case INDEX -> minecraft.setScreen(parent);
            case MAP -> {
                if(linking) {linking=false;refresh();}
                else if(privateDesk!=null)minecraft.setScreen(parent);
                else if(previous!=null) {Page p=previous;previous=null;open(p);}
                else {offset=indexOffset;view=View.INDEX;refresh();}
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
        }else if(view==View.INDEX || view==View.READ && !letterId.isEmpty())refresh();
    }
    private boolean revoked(){
        if(privateDesk==null)return book==null||book!=ThoughtClient.book;
        if(privateDesk==desk())return false;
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
    private void go(View v){offset=0;view=v;linking=false;dragging=null;panning=false;tip="";refresh();}
    private void open(Page p){
        page=p;chosen=null;
        go(View.MAP);centerBoard();
    }
    private void centerBoard(){
        int lowX=0,lowY=0,highX=W,highY=H;
        if(!page.cells.isEmpty()){
            lowX=lowY=Integer.MAX_VALUE;
            highX=highY=Integer.MIN_VALUE;
            for(Cell c:page.cells.values()){
                lowX=Math.min(lowX,c.x);lowY=Math.min(lowY,c.y);
                highX=Math.max(highX,c.x+W);highY=Math.max(highY,c.y+H);
            }
        }
        zoom=Math.clamp(Math.min((panel-14.0)/(highX-lowX),(bottom()-TOP-16.0)/(highY-lowY)),.32,1);
        panX=(panel-(lowX+highX)*zoom)/2;
        panY=(bottom()-TOP-5-(lowY+highY)*zoom)/2;
    }
    private void refresh(){clearWidgets();setFocused(null);init();}
    private void box(int x,int y,int w,int len,String value,java.util.function.Consumer<String> update){
        var f=field(heading,x,y,w,len,value,update);
        if(input==null){input=f;setInitialFocus(f);}
    }
    private void label(String s,int x,int y,int color){
        ink.add(()->canvas.drawString(font,fit(s,right-x),x,y,color,false));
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
        if(rows.isEmpty())empty(x,y,w,view==View.INDEX?"从左侧开始新的一页":"这里还没有记录");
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
            case INDEX -> decisions?DECISION:NOTE;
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
                chosen=page.add(text,"",false,0,0);place();linking=false;changed();
            }));
        }else minecraft.setScreen(new CalculatorScreen(this,"存为手记",ThoughtClient::saveCalculation));
    }
    @Override protected void init(){
        if(revoked())return;
        ink.clear(); rows=new ArrayList<>(); actions=new ArrayList<>(); input=null;
        rowThemes.clear();suffixes.clear();forgetRows.clear();
        // A letter may have been withdrawn while another screen covered the reader.
        var mail=currentLetter();
        if(view==View.READ&&!letterId.isEmpty()&&mail==null){
            letterId="";offset=letterOffset;view=View.INDEX;tip="";
        }
        heading=switch(view) {
            case INDEX -> decisions?"决策树":"我的思绪";
            case NAME -> (creating?"新建":"编辑")+" · "+kind.label;
            case MAP -> page.title;
            case CARD -> "单元格";
            case ICONS -> "物品图标";
            case LINK -> "关系说明";
            case REFERENCES -> "引用已有任务";
            case MAIL -> "聆听预设";
            case TEMPLATES -> "使用可编辑的决策模板";
            case RECALL -> "回忆 · 按文字或时间检索";
            case REMOVE -> forgetting.cell==null?"遗忘整页":"遗忘单元格";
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
            case REFERENCES -> {
                for(var p:book.pages.values())if(p.kind!=Kind.DECISION)
                    row(p.kind.label+"   "+p.title+"   "+p.count(),()->{
                        chosen=book.reference(page,p,0,0);place();changed();go(View.MAP);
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
                    chosen=page.add(s,"",false,0,0);place();changed();go(View.MAP);
                });
                list(top+24); if(!book.recording)tip="日志记录已关，可在思绪首页开启";
            }
            case READ -> {
                var lines=font.split(Component.literal(mail==null?reader:mail.text()),panel-8);
                int size=Math.max(1,(bottom()-top-6)/14);
                pagination(lines.size(),size);
                for(int i=offset*size;i<Math.min(lines.size(),(offset+1)*size);i++){
                    int n=i;ink.add(()->canvas.drawString(font,lines.get(n),left+4,top+3+(n%size)*14,INK,false));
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
    private void confirmForget(){
        var request=forgetting;
        Page source=request.page;
        Cell cell=request.cell;
        int x=left+4;
        String name=cell==null?source.title:cell.text.isBlank()?cell.item:cell.text.replace('\n',' ');
        label("「"+name+"」",x,top+7,theme.ink);
        label("将移除 "+request.cells()+" 个单元格，共 "+request.links()+" 条相关连线。",x,top+26,INK);
        if(request.references()>0){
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
            changed();flush();
            forgetting=null;chosen=target=dragging=null;reader=draft=icon="";
            if(cell!=null)go(View.MAP);
            else if(privateDesk!=null)minecraft.setScreen(parent);
            else if(previous!=null){Page tree=previous;previous=null;open(tree);}
            else{
                page=null;view=View.INDEX;
                offset=returnView==View.INDEX?forgetOffset:indexOffset;
                tip="";refresh();
            }
        }).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("遗忘「"+Notebook.cut(name,128)+"」")));
    }

    private void home(){
        int side=Math.min(116,panel/3),start=left+side+15;
        int step=Math.min(28,(bottom()-top-20)/6);
        label(decisions?"规划":"新建任务",left+2,top+2,theme.ink);
        label(decisions?"决策目录":"手记目录",start,top+2,theme.ink);
        ink.add(()->{
            fill(canvas,start-8,top,1,bottom()-top-7,0x75522e1a);
            fill(canvas,start-7,top,1,bottom()-top-7,0x88fff5df);
            String count=rows.size()+" 篇";
            canvas.drawString(font,count,right-font.width(count),top+2,FADED,false);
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
        for(Page p:book.pages.values())if(decisions==(p.kind==Kind.DECISION)){
            String extra=FileMemories.isFile(p)?"文件 / 已读":p.dueAt==0?p.count():time(p.dueAt);
            forgetRows.put(rows.size(),p);
            row(of(p.kind),p.title,extra.isEmpty()?p.cells.size()+" 格":extra,
                ()->{previous=null;indexOffset=offset;open(p);});
        }
        key(decisions?NOTE:DECISION,decisions?"思绪":"决策",left,bottom(),side,18,Style.ACTION,true,()->{
            decisions=!decisions;go(View.INDEX);
        });
        list(start,top+16,right-start);
    }
    private String time(long millis){
        return millis<=System.currentTimeMillis()?"已到期":DateTimeFormatter.ofPattern("MM-dd HH:mm")
            .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }
    private void read(String s){reader=s;letterId="";returnView=view;go(View.READ);}
    private void newPage(Kind k){kind=k;creating=true;draft="";minutes="30";go(View.NAME);}
    private void name(){
        int x=left;
        if(panel>365){
            ink.add(()->theme.book(canvas,left,top+17));
            x+=108;
        }
        label(theme.hint,x,top+2,theme.ink);
        label("名称",x,top+24,FADED);box(x,top+38,right-x,64,draft,s->draft=s);
        if(kind==Kind.TIMER) {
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
            if(creating){previous=null;page=book.create(kind,draft);} else page.rename(draft);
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
        main("＋单元格",left,top,49,()->{chosen=null;edit();});
        boolean preset=privateDesk!=null&&privateDesk.fixed(page);
        boolean editable=chosen!=null&&(privateDesk==null||!privateDesk.fixed(chosen));
        btn("编辑",x,top,step-2,this::edit).active=editable;
        btn(linking?"取消":"连线",x+step,top,step-2,()->{linking=!linking;refresh();}).active=chosen!=null;
        btn("整理",x+step*2,top,step-2,()->{page.arrange();centerBoard();changed();});
        btn(preset?"原文":page.kind==Kind.TIMER?"计时":"设置",x+step*3,top,step-2,()->{
            if(preset){read(page.title+"\n"+privateDesk.description(page));return;}
            creating=false;draft=page.title;kind=page.kind;minutes="";go(View.NAME);
        });
        btn("定位",x+step*4,top,step-2,()->{
            if(chosen==null)centerBoard();
            else {zoom=1;panX=(panel-W)/2.0-chosen.x;panY=(bottom()-TOP-5-H)/2.0-chosen.y;}
        });
        if(privateDesk!=null)btn("方案页",right-54,top,54,()->minecraft.setScreen(parent));
        else if(page.kind==Kind.DECISION)btn("引用任务",right-54,top,54,()->go(View.REFERENCES));
        if(FileMemories.isFile(page))btn("添加笔记",right-54,top,54,()->{chosen=null;edit();});
        else if(page.kind==Kind.MEMORY)btn("检索日志",right-54,top,54,()->{query="";go(View.RECALL);});
        if(page.cells.isEmpty())empty(left,TOP,panel,FileMemories.isFile(page)?"已读文件只留下标题。添加笔记，写下自己的想法。":theme.hint);
        if(chosen!=null){
            if(editable)btn("遗忘此格",right-59,bottom(),59,()->askForget(page,chosen));
            btn(chosen.ref.isEmpty()?"全文":"打开原页",right-(editable?123:60),bottom(),60,()->{
                if(chosen.ref.isEmpty())read(chosen.text+(chosen.item.isEmpty()?"":"\n"+chosen.item));
                else {previous=page;open(book.pages.get(chosen.ref));}
            });
        }else if(!preset)btn("遗忘本页",right-64,bottom(),64,()->askForget(page,null));
    }
    private void place(){
        int x=(int)((panel/2.0-panX)/zoom-W/2.0);
        int y=(int)(((bottom()-TOP)/2.0-panY)/zoom-H/2.0);
        var c=chosen;
        for(int i=0;i<page.cells.size();i++){
            c.move(x,y);
            if(page.cells.values().stream().noneMatch(o->o!=c && Math.abs(o.x-c.x)<W+3 && Math.abs(o.y-c.y)<H+3))break;
            y+=H+8;
        }
        if(c.y*zoom+panY+H*zoom>bottom()-TOP)panY=bottom()-TOP-(c.y+H)*zoom-6;
    }
    private void edit(){
        draft=chosen==null?"":chosen.text;icon=chosen==null?"":chosen.item;todo=chosen!=null&&chosen.todo;
        go(View.CARD);
    }
    private void card(){
        label(chosen!=null&&!chosen.ref.isEmpty()?"引用注释（原任务不变）":"写下内容或选择一个物品图标",left,top+3,theme.ink);
        box(left,top+18,panel,1024,draft,s->draft=s);
        btn(todo?"待办  开":"待办  关",left,top+46,61,()->{todo=!todo;refresh();});
        btn("选图标",left+66,top+46,54,()->{query="";go(View.ICONS);});
        btn("清除图标",left+125,top+46,61,()->{icon="";refresh();});
        if(!icon.isBlank())ink.add(()->canvas.renderItem(stack(icon),left+195,top+47));
        main("保存",left,top+78,64,()->{
            if(chosen==null){chosen=page.add(draft,icon,todo,0,0);place();}
            else chosen.edit(draft,icon,todo);
            changed();go(View.MAP);
        });
        label("移动和改连线会保留勾选。改动待办内容会重置。",left,top+110,FADED);
    }
    private void relation(){
        label("从所选单元格指向目标，可选填关系或条件",left,top+4,theme.ink);
        box(left,top+20,panel,24,draft,s->draft=s);
        main("保存连线",left,top+48,65,()->{page.link(chosen.id,target.id,draft);changed();go(View.MAP);});
        btn("移除连线",left+70,top+48,65,()->{
            page.edges.removeIf(e->e.from().equals(chosen.id)&&e.to().equals(target.id));
            changed();go(View.MAP);
        }).active=connection().isPresent();
    }
    private Optional<Edge> connection(){
        return page.edges.stream().filter(e->e.from().equals(chosen.id)&&e.to().equals(target.id)).findFirst();
    }
    private ItemStack stack(String item){
        return icons.computeIfAbsent(item,id->{
            var loc=ResourceLocation.tryParse(id);
            return loc==null?ItemStack.EMPTY:BuiltInRegistries.ITEM.getOptional(loc).map(ItemStack::new).orElse(ItemStack.EMPTY);
        });
    }
    private void search(){
        box(left,top,panel-56,100,query,s->query=s);
        btn("检索",right-51,top,51,()->{offset=0;refresh();});
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if((key==257 || key==335) && (view==View.ICONS || view==View.RECALL)){
            offset=0;refresh();return true;
        }
        return super.keyPressed(key,scan,mods);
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
            ink.add(()->canvas.renderItem(stack,x+2,y+1));
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        if(revoked())return;
        sheet(g);
        String status=tip;
        if(view==View.MAP){
            g.enableScissor(left,TOP,right,bottom()-5);
            g.pose().pushPose();g.pose().translate(left+panX,TOP+panY,0);
            g.pose().scale((float)zoom,(float)zoom,1);
            hoveredRelation=null;hoveredCell=null;
            graphMouseX=(int)((mx-left-panX)/zoom);
            graphMouseY=(int)((my-TOP-panY)/zoom);
            for(var e:page.edges)drawEdge(g,e);
            for(var c:page.cells.values())drawCard(g,c);
            g.pose().popPose();g.disableScissor();
            if(page.kind==Kind.TIMER && page.dueAt!=0){
                long remain=Math.max(0,(page.dueAt-System.currentTimeMillis()+999)/1000);
                String clock=remain==0?"到时间":(remain/60)+":"+(remain%60<10?"0":"")+(remain%60);
                centered(g,fit(clock,54),right-27,top+5,remain==0?RED:theme.ink);
            }
            if(status.isBlank())status=linking?"选择目标，也可编辑已有连线":
                page.kind==Kind.TIMER && page.dueAt!=0?"提醒  "+time(page.dueAt):
                page.cells.isEmpty()?"点「＋单元格」开始记录":
                (page.count().isEmpty()?"":page.count()+"   ")+"拖动平移 · 滚轮缩放 · 点方框勾选";
        }
        super.render(g,mx,my,dt);
        canvas=g;for(var render:ink)render.run();canvas=null;
        if(!error.isBlank())status=error;
        int free=panel-(view==View.MAP?(chosen!=null?127:68):100);
        if(view==View.INDEX){
            int start=left+Math.min(116,panel/3)+10;
            if(!status.isEmpty()){
                int space=right-start-(rows.size()>(bottom()-top-20)/22?97:0);
                g.drawString(font,fit(status,space),start,bottom()+5,RED,false);
                if(font.width(status)>space)g.renderTooltip(font,font.split(Component.literal(status),220),mx,my);
            }
        }else hint(g,status,free,tip.isBlank()&&error.isBlank()?FADED:RED,mx,my);
        if(view==View.MAP && my>=TOP && my<bottom()-5 && mx>=left && mx<right && !panning && dragging==null){
            if(hoveredCell!=null)g.renderTooltip(font,font.split(Component.literal(hoveredCell),Math.min(panel-12,224)),mx,my);
            else if(hoveredRelation!=null)g.renderTooltip(font,Component.literal(hoveredRelation),mx,my);
        }
    }
    private void drawEdge(GuiGraphics g,Edge e){
        Cell a=page.cells.get(e.from()),b=page.cells.get(e.to());
        int dir=b.x>=a.x?1:-1;
        int x=a.x+(dir==1?W:0),y=a.y+H/2,tx=b.x+(dir==1?0:W),ty=b.y+H/2;
        int mid=Math.abs(b.x-a.x)<W?a.x+W+9:(x+tx)/2;
        if(Math.abs(b.x-a.x)<W){tx=b.x+W;x=a.x+W;dir=-1;}
        int color=chosen==a||chosen==b?RED:theme.ink;
        g.hLine(x,mid,y,color);g.vLine(mid,Math.min(y,ty)-1,Math.max(y,ty)+1,color);g.hLine(mid,tx,ty,color);
        for(int i=1;i<=4;i++)g.fill(tx-i*dir,ty-i,tx-i*dir+1,ty+i+1,color);
        if(!e.label().isEmpty()) {
            int at=(y+ty)/2;
            // Keep branch captions inside the gap even when two adjacent cards are close together.
            int space=Math.clamp(Math.abs(tx-x)-4,20,112);
            String s=font.plainSubstrByWidth(e.label(),space);
            int pad=font.width(s)/2+2;
            g.fill(mid-pad,at-13,mid+pad,at-1,theme.paper);
            centered(g,s,mid,at-11,color);
            if(Math.abs(graphMouseX-mid)<=pad && Math.abs(graphMouseY-at+7)<=7)hoveredRelation=e.label();
        }
    }
    private void drawCard(GuiGraphics g,Cell c){
        int x=c.x,y=c.y;
        if(x*zoom+panX>panel || (x+W)*zoom+panX<0 || y*zoom+panY>bottom()-TOP || (y+H)*zoom+panY<0)return;
        boolean picked=c==chosen;
        int color=picked?RED:c.done?NOTE.cloth:theme.cloth;
        clipped(g,x+2,y+3,W,H,0x55412d1d);
        clipped(g,x,y,W,H,picked?RED:0xff93653c);
        fill(g,x+1,y+1,W-2,H-2,c.done?0xffe4eabb:0xfffff2d1);
        fill(g,x+2,y+1,W-4,1,0xfffffff0);
        fill(g,x+1,y+2,3,H-4,color);
        fill(g,x+4,y+H-4,W-6,3,0xffe1c190);
        for(int j=0;j<5;j++)fill(g,x+W-2-j,y+H-1-j,j+1,1,0xffc59459);
        if(!c.item.isEmpty()){
            clipped(g,x+7,y+6,20,20,0xffe0c198);
            g.renderItem(stack(c.item),x+9,y+8);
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
            g.drawString(font,l,sx,y+7+(i++)*11,c.done?NOTE.ink:INK,false);
        }
        if(src!=null)g.drawString(font,font.plainSubstrByWidth("↗ "+src.count()+"  "+src.title,W-12),x+7,y+43,theme.ink,false);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(view!=View.MAP||mx<left||mx>=right||my<TOP||my>=bottom()-5||button!=0)return super.mouseClicked(mx,my,button);
        double x=(mx-left-panX)/zoom,y=(my-TOP-panY)/zoom;
        for(var c:new ArrayList<>(page.cells.values()).reversed()){
            if(x<c.x||y<c.y||x>=c.x+W||y>=c.y+H)continue;
            if(linking){
                if(c==chosen){tip="请选择另一个单元格";return true;}
                target=c;draft=connection().map(Edge::label).orElse("");go(View.LINK);return true;
            }
            chosen=c;
            if(c.todo && x-c.x>=115 && y-c.y<=23){c.done=!c.done;changed();}
            else{dragging=c;grabX=x-c.x;grabY=y-c.y;}
            refresh();return true;
        }
        panning=true;
        if(!linking){chosen=null;refresh();}
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(view==View.MAP && button==0){
            if(panning){panX+=dx;panY+=dy;return true;}
            if(dragging!=null){
                dragging.move((int)Math.round((x-left-panX)/zoom-grabX),(int)Math.round((y-TOP-panY)/zoom-grabY));
                changed();return true;
            }
        }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        dragging=null;panning=false;
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double sx,double sy){
        if(view!=View.MAP)return super.mouseScrolled(x,y,sx,sy);
        double old=zoom;
        zoom=Math.clamp(old*Math.pow(1.15,sy),.32,2.0);
        panX=x-left-(x-left-panX)*zoom/old;panY=y-TOP-(y-TOP-panY)*zoom/old;return true;
    }
}
