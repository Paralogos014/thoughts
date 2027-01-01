package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.Briefing;
import com.mcspacesim.thoughts.BriefingDesk;
import com.mcspacesim.thoughts.Notebook;
import com.mcspacesim.thoughts.Notebook.Page;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import static com.mcspacesim.thoughts.client.Folio.*;

/** Private, session-scoped inserts in the journal. Only the reader's own edits go to the desk. */
final class BriefingScreen extends FolioScreen {
    private enum View { PEOPLE, SOURCE, NOTE, EDIT, FORGET_NOTE, PLANS, PLAN, NEW }
    private final ThoughtScreen index;
    private BriefingDesk desk;
    private Briefing source;
    private View view;
    private Briefing.Subject person;
    private Page plan;
    private BriefingDesk.NoteForget forgetting;
    private View noteReturn;
    private String draft="",help="";
    private int offset,peoplePage,plansPage,last,bodyTop,perPage;
    private List<FormattedCharSequence> lines=List.of();

    BriefingScreen(ThoughtScreen index,boolean plans){
        super("私密手记");
        this.index=index;
        source=ThoughtClient.briefing();
        desk=ThoughtClient.desk();
        view=plans?View.PLANS:View.PEOPLE;
    }
    ThoughtScreen index(){return index;}
    void letterChanged(){
        // Unlocking plans mid-annotation can replace the desk. Keep only the live editor
        // when the exact same subject remains readable. Saving still needs a click.
        if(desk!=ThoughtClient.desk() && ThoughtClient.desk()!=null && view==View.EDIT
                && desk.canKeepDraft(ThoughtClient.briefing(),person)){
            desk=ThoughtClient.desk();
            source=ThoughtClient.briefing();
            plan=null;
            person=source.people().stream().filter(person::equals).findFirst().orElseThrow();
            return;
        }
        revoked();
    }
    private boolean revoked(){
        if(desk==ThoughtClient.desk())return false;
        clearWidgets();setFocused(null);
        draft="";lines=List.of();person=null;plan=null;forgetting=null;
        if(minecraft.screen==this)minecraft.setScreen(index);
        return true;
    }
    @Override public void removed(){ThoughtClient.flush();}
    @Override public void onClose(){
        switch(view){
            case PEOPLE,PLANS -> minecraft.setScreen(index);
            case SOURCE,NOTE -> show(View.PEOPLE);
            case EDIT -> show(View.NOTE);
            case FORGET_NOTE -> {forgetting=null;show(noteReturn);}
            case PLAN,NEW -> show(View.PLANS);
        }
    }
    private void show(View next){
        if(view==View.PEOPLE)peoplePage=offset;
        if(view==View.PLANS)plansPage=offset;
        offset=next==View.PEOPLE?peoplePage:next==View.PLANS?plansPage:0;
        view=next;
        rebuild();
    }
    private void rebuild(){
        tip="";setFocused(null);clearWidgets();init();
    }
    private Key tab(Folio type,String label,int x,int w,boolean active,Runnable action){
        var button=key(type,label,x,top,w,18,active?Style.ACTION:Style.PAPER,false,action);
        if(font.width(label)>w-6)button.setTooltip(Tooltip.create(Component.literal(label)));
        return button;
    }
    private void pager(int count,int size){
        perPage=Math.max(1,size);
        last=Math.max(0,count-1)/perPage;
        offset=Math.clamp(offset,0,last);
        if(last==0)return;
        btn("<",right-96,bottom(),21,()->{offset--;rebuild();}).active=offset>0;
        btn(">",right-21,bottom(),21,()->{offset++;rebuild();}).active=offset<last;
    }
    @Override public boolean mouseScrolled(double x,double y,double sx,double sy){
        if(last==0||sy==0)return super.mouseScrolled(x,y,sx,sy);
        int next=Math.clamp(offset+(sy>0?-1:1),0,last);
        if(next!=offset){offset=next;rebuild();}
        return true;
    }
    @Override protected void init(){
        if(revoked())return;
        // Returning from the canvas can include deleting the local draft.
        if(view==View.PLAN&&desk.book().pages.get(plan.id)!=plan){view=View.PLANS;offset=plansPage;plan=null;}
        help="";last=0;lines=List.of();
        switch(view){
            case PEOPLE -> directory(false);
            case PLANS -> directory(true);
            case SOURCE,NOTE -> subject();
            case EDIT -> annotate();
            case FORGET_NOTE -> confirmForgetNote();
            case PLAN -> detail();
            case NEW -> create();
        }
    }

    private void directory(boolean plans){
        layout(plans?DECISION:MEMORY,"私密手记");
        int w=panel-(plans?71:0);
        boolean both=!source.people().isEmpty()&&!source.plans().isEmpty();
        if(!source.people().isEmpty())
            tab(MEMORY,source.peopleTitle(),left,both?w/2-2:w,!plans,()->show(View.PEOPLE));
        if(!source.plans().isEmpty()){
            int split=both?w/2+2:0;
            tab(DECISION,source.plansTitle(),left+split,w-split,plans,()->show(View.PLANS));
        }
        int y=top+24;
        if(plans){
            main("＋新草稿",right-66,top,66,()->{draft="";show(View.NEW);});
            int half=(panel-4)/2;
            selection(true,left,y,half);
            selection(false,left+half+4,y,panel-half-4);
            y+=24;
        }
        int count=plans?desk.book().pages.size():source.people().size();
        pager(count,(bottom()-y-3)/22);
        int first=offset*perPage;
        if(plans){
            int i=0;
            for(var page:desk.book().pages.values()){
                if(i>=first+perPage)break;
                if(i>=first){
                    String state=desk.fixed(page)?"预设":"草稿";
                    entry(page.title,state+"  "+page.count(),y+22*(i-first),()->{plan=page;show(View.PLAN);});
                }
                i++;
            }
            help="选择和勾选仅自己可见";
        }else{
            for(int i=first;i<Math.min(count,first+perPage);i++){
                var subject=source.people().get(i);
                entry(subject.title(),desk.note(subject.id()).isBlank()?"":"有批注",
                        y+22*(i-first),()->{person=subject;show(View.SOURCE);});
            }
            help="原文只读 · 批注留在本机";
        }
    }
    private void entry(String title,String suffix,int y,Runnable action){
        var row=key(theme,title,left,y,panel,21,Style.ENTRY,true,action).suffix(suffix);
        if(font.width(title)+font.width(suffix)>panel-48)
            row.setTooltip(Tooltip.create(Component.literal(title)));
    }
    private String label(boolean primary){return primary?source.primaryLabel():source.secondaryLabel();}
    private void selection(boolean primary,int x,int y,int w){
        var page=desk.selected(primary);
        String title=label(primary)+" · "+(page==null?"未选":page.title);
        var link=btn(title,x,y,page==null?w:w-22,()->{plan=page;show(View.PLAN);});
        link.active=page!=null;
        if(font.width(title)>link.getWidth()-6)link.setTooltip(Tooltip.create(Component.literal(title)));
        if(page!=null)btn("×",x+w-20,y,20,()->{
            desk.choose(primary,null);ThoughtClient.deskChanged();rebuild();
        }).setTooltip(Tooltip.create(Component.literal("清空"+label(primary)+"，保留决策树")));
    }
    private void read(String text){
        bodyTop=top+26;
        lines=font.split(Component.literal(text),panel-18);
        pager(lines.size(),(bottom()-bodyTop-7)/14);
    }
    private void subject(){
        boolean note=view==View.NOTE;
        layout(note?NOTE:MEMORY,person.title());
        boolean hasNote=note&&!desk.note(person.id()).isBlank();
        int half=(panel-76-(hasNote?69:0))/2;
        tab(MEMORY,"原文",left,half,!note,()->show(View.SOURCE));
        tab(NOTE,"我的批注",left+half+4,half,note,()->show(View.NOTE));
        main("写批注",right-64,top,64,()->{draft=desk.note(person.id());show(View.EDIT);});
        if(hasNote)btn("遗忘批注",right-133,top,64,this::askForgetNote);
        String text=note?desk.note(person.id()):person.text();
        read(person.title()+"\n\n"+(text.isBlank()?"还没有写下批注。":text));
        help=note?"批注仅保存在本机":"原文只读";
    }
    private void annotate(){
        layout(NOTE,"我的批注");
        var editor=addRenderableWidget(MultiLineEditBox.builder()
                .setX(left).setY(top+20).setShowBackground(false)
                .setPlaceholder(Component.literal("写下自己的想法…")).setTextColor(CREAM)
                .build(font,panel-8,bottom()-top-41,Component.literal("批注")));
        editor.setCharacterLimit(1024);editor.setValue(draft);
        editor.setValueListener(text->draft=text);setInitialFocus(editor);
        main("保存批注",right-70,bottom(),70,()->{
            if(draft.isBlank()&&!desk.note(person.id()).isBlank()){askForgetNote();return;}
            desk.note(person.id(),draft);ThoughtClient.deskChanged();show(View.NOTE);
        });
        help="只保存自己的文字";
    }
    private void askForgetNote(){
        if(revoked())return;
        forgetting=desk.previewForgetNote(person.id());
        noteReturn=view;
        show(View.FORGET_NOTE);
    }
    private void confirmForgetNote(){
        layout(NOTE,"遗忘批注");
        var request=forgetting;
        read("「"+person.title()+"」\n\n只遗忘你写下的批注，原文保留。\n遗忘后无法在手记中撤销。");
        main("取消",left,bottom(),60,this::onClose);
        key(NOTE,"确认遗忘",left+67,bottom(),75,18,Style.DANGER,false,()->{
            if(revoked()||view!=View.FORGET_NOTE||request!=forgetting)return;
            desk.forgetNote(request);
            ThoughtClient.deskChanged();ThoughtClient.flush();
            forgetting=null;draft="";show(View.NOTE);
        });
    }
    private void create(){
        layout(DECISION,"新草稿");
        var title=field("草稿名称",left,top+25,panel,64,draft,text->draft=text);
        setInitialFocus(title);
        main("新建并打开",left,top+54,92,()->{
            plan=desk.book().create(Notebook.Kind.DECISION,draft);
            ThoughtClient.deskChanged();show(View.PLAN);openTree();
        });
        help="每份草稿都有独立的决策树";
    }
    private void openTree(){minecraft.setScreen(ThoughtScreen.plan(this,desk,plan));}
    private void detail(){
        layout(DECISION,plan.title);
        int half=(panel-84)/2;
        main("打开决策树",left,top,76,this::openTree);
        choice(true,left+80,half);
        choice(false,left+84+half,panel-84-half);
        var text=new StringBuilder(plan.title);
        String description=desk.description(plan);
        if(!description.isBlank())text.append("\n\n").append(description);
        int ordinal=0;
        for(var cell:plan.cells.values()){
            text.append("\n\n").append(++ordinal).append(". ");
            if(cell.todo)text.append(cell.done?"[x] ":"[ ] ");
            text.append(cell.text.isBlank()?cell.item:cell.text);
        }
        if(ordinal==0)text.append("\n\n打开决策树，添加单元格和连线。");
        read(text.toString());
        if(!desk.fixed(plan))btn("遗忘草稿",right-(last>0?166:66),bottom(),66,()->{
            if(!revoked())minecraft.setScreen(ThoughtScreen.forgetDraft(this,desk,plan));
        });
        help=desk.fixed(plan)?"预设文字只读 · 可勾选、连线或添加单元格":"个人草稿 · 可在树中编辑";
    }
    private void choice(boolean primary,int x,int w){
        var selected=desk.selected(primary);
        boolean active=selected==plan;
        String action=(active?"清空":"设为")+label(primary);
        var option=tab(primary?DECISION:LISTEN,action,x,w,active,()->{
            desk.choose(primary,active?null:plan);ThoughtClient.deskChanged();rebuild();
        });
        if(desk.selected(!primary)==plan){
            option.active=false;
            option.setTooltip(Tooltip.create(Component.literal("请先清空"+label(!primary))));
        }else if(!active&&selected!=null){
            option.setTooltip(Tooltip.create(Component.literal(action+"，替换「"+selected.title+"」")));
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt){
        if(revoked())return;
        sheet(g);
        if(!lines.isEmpty()){
            fill(g,left,bodyTop-3,panel,bottom()-bodyTop-1,0x5cfff6db);
            fill(g,left,bodyTop-3,2,bottom()-bodyTop-1,theme.cloth);
            for(int i=0,first=offset*perPage;i<perPage&&first+i<lines.size();i++)
                g.text(font,lines.get(first+i),left+9,bodyTop+3+i*14,INK,false);
        }
        if(view==View.NEW)g.text(font,"草稿名称",left,top+6,theme.ink,false);
        if(view==View.EDIT) {
            g.text(font,fit(person.title(),panel-2),left,top+4,theme.ink,false);
            clipped(g,left-1,top+19,panel-6,bottom()-top-39,NOTE.cloth);
            fill(g,left,top+20,panel-8,bottom()-top-41,0xff583c30);
        }
        if(last>0)centered(g,(offset+1)+" / "+(last+1),right-48,bottom()+5,FADED);
        super.extractRenderState(g,mx,my,dt);
        String warning=ThoughtClient.error.isEmpty()?tip:ThoughtClient.error;
        int free=panel-(last>0?100:view==View.EDIT?76:0);
        if(view==View.PLAN&&!desk.fixed(plan))free-=70;
        if(view==View.FORGET_NOTE)free=0;
        if(free>0)hint(g,warning.isEmpty()?help:warning,free,warning.isEmpty()?FADED:RED,mx,my);
        else if(!warning.isEmpty())g.text(font,fit(warning,panel-4),left,top,RED,false);
    }
}
