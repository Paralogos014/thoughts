package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.Calculator;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static com.mcspacesim.thoughts.client.Folio.*;

/** Local scratch pad. Only an explicit write copies a snapshot to a page. No recipe or world access. */
final class CalculatorScreen extends FolioScreen {
    private static final String[] TABS={"算式","合成","收集","产能"};
    private static final String[][] LABELS={
        {"算式"},{"目标成品","每批产出","每批耗料","已有原料"},
        {"目标数量","已收集","每组上限"},{"单机每轮产出","每轮秒数","机器台数","运行分钟"}
    };
    private static final String[] HELP={
        "支持括号、% 求余、ceil、floor、round、abs、min、max",
        "按整批向上取整。每次核算一种原料，可输入算式。",
        "按缺口折算整组和散件。每组上限可以改成 16 或 1。",
        "按指定时长内每台完成的整轮计数。每分为理论产速。"
    };
    private static final String[] KEYS={
        "7","8","9","÷","(","4","5","6","×",")","1","2","3","−","退格","0",".","%","+","="
    };
    private final String[][] entries={{""},{"64","4","3","0"},{"320","48","64"},{"2","15","4","10"}};
    private final Screen parent;
    private final Consumer<String> write;
    private final String writeLabel;
    private int mode,section,split,step,labelWidth;
    private EditBox expression;
    private Calculator.Result result;
    private String problem="",lastFormula="";
    private Key copy,save,reuse,convert;
    private boolean converting;
    CalculatorScreen(Screen parent,String label,Consumer<String> write){
        super("计算器");this.parent=parent;this.write=write;this.writeLabel=label;
    }
    @Override public void onClose(){
        if(converting){converting=false;switchMode(mode);}
        else minecraft.setScreen(parent);
    }
    private void switchMode(int next){
        mode=next;tip="";clearWidgets();setFocused(null);init();
    }
    @Override protected void init(){
        layout(CALC,converting?TABS[mode]+" · 换算":"计算器");
        if(converting){
            btn("复制换算",left,bottom(),63,()->{minecraft.keyboardHandler.setClipboard(converted());tip="已复制换算结果";});
            save=main(writeLabel,right-74,bottom(),74,()->{write.accept(converted());minecraft.setScreen(parent);});
            save.active=write!=null && converted().length()<=1024;
            return;
        }
        int tab=(panel+3)/4;
        for(int i=0;i<4;i++){
            int k=i,x=left+tab*i;
            key(theme,TABS[i],x,top,i<3?tab-3:right-x,19,i==mode?Style.ACTION:Style.PAPER,false,()->switchMode(k));
        }
        section=top+26;
        split=left+panel*56/100;
        int inner=split-left-6;
        int free=bottom()-section-6;
        step=Math.min(28,(free-23)/4);
        expression=null;labelWidth=0;
        if(mode!=0)for(String name:LABELS[mode])labelWidth=Math.max(labelWidth,font.width(name)+6);
        for(int i=0;i<LABELS[mode].length;i++){
            int k=i;
            int y=section+(mode==0?0:i*(step+4));
            int title=labelWidth;
            var box=field(LABELS[mode][i],left+title,y,inner-title,mode==0?512:80,entries[mode][i],v->{
                entries[mode][k]=v;tip="";if(mode==0)lastFormula="";compute();
            });
            if(i==0){expression=box;setInitialFocus(box);}
        }
        if(mode==0){
            expression.setHint(Component.literal("如 (64+16)×3"));
            int kw=(inner+2)/5;
            for(int i=0;i<KEYS.length;i++){
                String s=KEYS[i];int x=left+(i%5)*kw;
                key(theme,s,x,section+23+(i/5)*step,i%5==4?left+inner-x:kw-2,step-2,
                    s.equals("=")?Style.ACTION:Style.PAPER,false,()->press(s));
            }
        }
        int wide=right-split-6;
        int x=split+6;
        convert=btn("组 / cb",right-47,section+2,45,()->{converting=true;switchMode(mode);});
        convert.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("1 组 = 64 件，1 cb = 27 组 = 1728 件")));
        reuse=btn(mode==0?"清空":"代入算式",x,bottom()-66,wide,()->{
            lastFormula="";entries[0][0]=mode==0?"":result.value();switchMode(0);
        });
        copy=btn("复制"+switch(mode){case 1 -> "批数";case 2 -> "缺口";case 3 -> "产量";default -> "结果";},
            x,bottom()-45,wide,()->{minecraft.keyboardHandler.setClipboard(result.value());tip="已复制到剪贴板";});
        save=main(writeLabel,x,bottom()-24,wide,()->{write.accept(snapshot());onClose();});
        compute();
    }
    private void press(String symbol){
        setFocused(expression);
        if(symbol.equals("=")){
            if(result==null){compute();return;}
            String source=lastFormula.isEmpty()?entries[0][0]:lastFormula;
            String answer=result.value();
            expression.setValue(answer);
            lastFormula=source;
            compute();
        }else if(symbol.equals("退格"))expression.deleteChars(-1);
        else expression.insertText(symbol);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick){
        double mx=event.x(), my=event.y();
        int button=event.button();
        boolean used=super.mouseClicked(event,doubleClick);
        // A keypad click would otherwise leave the button focused, swallowing the next typed digit.
        if(used && !converting && minecraft.screen==this && (mode==0 || !children().contains(getFocused())))setFocused(expression);
        return used;
    }
    @Override public boolean keyPressed(KeyEvent event){
        int key=event.key(), mods=event.modifiers();
        if(!converting && (key==257||key==335)){
            if(mode==0)press("=");else compute();
            return true;
        }
        return super.keyPressed(event);
    }
    private void compute(){
        String[] a=entries[mode];problem="";result=null;
        try{
            result=switch(mode){
                case 1 -> Calculator.craft(a[0],a[1],a[2],a[3]);
                case 2 -> Calculator.collect(a[0],a[1],a[2]);
                case 3 -> Calculator.production(a[0],a[1],a[2],a[3]);
                default -> Calculator.arithmetic(a[0]);
            };
        }catch(IllegalArgumentException e){problem=e.getMessage();}
        convert.active=copy.active=result!=null;
        reuse.active=mode==0||result!=null;
        save.active=result!=null&&write!=null&&snapshot().length()<=1024;
    }
    private String converted(){
        StringBuilder text=new StringBuilder(snapshot());
        for(var q:result.quantities())text.append('\n').append(q.line());
        return text.toString();
    }
    private void renderUnits(GuiGraphicsExtractor g,int mx,int my,float dt){
        g.text(font,"1 组 = 64 件     1 cb = 27 组 = 1728 件",left,top+2,theme.ink,false);
        int row=Math.min(62,(bottom()-top-21)/result.quantities().size());
        int y=top+17;
        String hover="";
        for(var q:result.quantities()){
            clipped(g,left,y,panel,row-3,0xcbfff1c8);
            g.text(font,fit(q.label()+"  "+q.items()+"件",panel-14),left+7,y+4,theme.ink,false);
            g.text(font,fit(q.summary(),panel-14),left+7,y+16,INK,false);
            if(!q.packed().isEmpty())g.text(font,fit(q.packed(),panel-14),left+7,y+28,FADED,false);
            if(mx>=left && mx<right && my>=y && my<y+row && (font.width(q.summary())>panel-14
                    || font.width(q.items())>panel-55 || font.width(q.packed())>panel-14))hover=q.line();
            y+=row;
        }
        super.extractRenderState(g,mx,my,dt);
        String message=!tip.isBlank()?tip:!save.active?"无法写入手记":"可输入 1cb+2组+3";
        hint(g,message,left+68,panel-147,FADED,mx,my);
        if(!hover.isBlank())g.setTooltipForNextFrame(font,font.split(Component.literal(hover),Math.min(panel-12,240)),mx,my);
    }
    private String snapshot(){
        if(mode==0)return (lastFormula.isEmpty()?entries[0][0]:lastFormula)+" = "+result.value();
        var a=entries[mode];
        String assumptions=switch(mode){
            case 1 -> "目标"+a[0]+"，已有料"+a[3]+"\n每批用"+a[2]+"，产出"+a[1];
            case 2 -> "目标"+a[0]+"，已有"+a[1]+"\n每组"+a[2]+"件";
            default -> a[2]+"台，运行"+a[3]+"分钟\n单机"+a[1]+"秒产"+a[0];
        };
        return TABS[mode]+" · "+result.main()+"\n"+result.detail()+"\n"+assumptions;
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt){
        sheet(g);
        if(converting){renderUnits(g,mx,my,dt);return;}
        if(mode!=0)for(int i=0;i<LABELS[mode].length;i++)
            g.text(font,LABELS[mode][i],left,section+i*(step+4)+5,INK,false);
        fill(g,split,section,1,bottom()-section-6,0x68593c2a);
        int x=split+6,w=right-x;
        int h=bottom()-section-70;
        clipped(g,x,section,w,h,0x32552612);
        clipped(g,x+1,section+1,w-2,h-2,0xcbfff1c8);
        g.text(font,"计算结果",x+6,section+6,theme.ink,false);
        fill(g,x+5,section+21,w-10,1,0x68593c2a);
        if(h>=136)theme.book(g,x+(w-96)/2,section+h-68);
        String primary=result!=null?result.main():problem;
        String secondary=result!=null?(mode==0?lastFormula:result.detail()):"";
        g.text(font,fit(primary,w-12),x+6,section+24,result==null?RED:INK,false);
        g.text(font,fit(secondary,w-12),x+6,section+38,FADED,false);
        if(result!=null && h>=67){
            var first=result.quantities().getFirst();
            g.text(font,fit(first.label()+"  "+first.summary(),w-12),x+6,section+52,theme.ink,false);
        }
        super.extractRenderState(g,mx,my,dt);
        String message=tip.isEmpty()?HELP[mode]:tip;
        if(result!=null&&!save.active)message=write==null?"请先打开手记再保存":"算式过长，缩短后可以记入手记";
        hint(g,message,panel,FADED,mx,my);
        if(mx>=x && mx<right && my>=section+22 && my<section+h && result!=null)
            g.setTooltipForNextFrame(font,font.split(Component.literal(fit(snapshot().replace('\n',' '),Math.min(2300,panel*6))),Math.min(panel-20,240)),mx,my);
    }
}
