package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.Calculator;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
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
    private Key copy,save,reuse;
    CalculatorScreen(Screen parent,String label,Consumer<String> write){
        super("计算器");this.parent=parent;this.write=write;this.writeLabel=label;
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    private void switchMode(int next){
        mode=next;tip="";clearWidgets();setFocused(null);init();
    }
    @Override protected void init(){
        layout(CALC,"计算器");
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
    @Override public boolean mouseClicked(double mx,double my,int button){
        boolean used=super.mouseClicked(mx,my,button);
        // A keypad click would otherwise leave the button focused, swallowing the next typed digit.
        if(used && minecraft.screen==this && (mode==0 || !children().contains(getFocused())))setFocused(expression);
        return used;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==257||key==335){
            if(mode==0)press("=");else compute();
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    private void compute(){
        String[] a=entries[mode];problem="";result=null;
        try{
            result=switch(mode){
                case 1 -> Calculator.craft(a[0],a[1],a[2],a[3]);
                case 2 -> Calculator.collect(a[0],a[1],a[2]);
                case 3 -> Calculator.production(a[0],a[1],a[2],a[3]);
                default -> {
                    String value=Calculator.evaluate(a[0]);
                    yield new Calculator.Result("= "+value,"",value);
                }
            };
        }catch(IllegalArgumentException e){problem=e.getMessage();}
        copy.active=result!=null;
        reuse.active=mode==0||result!=null;
        save.active=result!=null&&write!=null&&snapshot().length()<=1024;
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
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        sheet(g);
        if(mode!=0)for(int i=0;i<LABELS[mode].length;i++)
            g.drawString(font,LABELS[mode][i],left,section+i*(step+4)+5,INK,false);
        fill(g,split,section,1,bottom()-section-6,0x68593c2a);
        int x=split+6,w=right-x;
        int h=bottom()-section-70;
        clipped(g,x,section,w,h,0x32552612);
        clipped(g,x+1,section+1,w-2,h-2,0xcbfff1c8);
        g.drawString(font,"计算结果",x+6,section+5,theme.ink,false);
        fill(g,x+5,section+17,w-10,1,0x68593c2a);
        if(h>=116)theme.book(g,x+(w-96)/2,section+h-68);
        String primary=result!=null?result.main():problem;
        String secondary=result!=null?(mode==0?lastFormula:result.detail()):"";
        g.drawString(font,fit(primary,w-12),x+6,section+24,result==null?RED:INK,false);
        g.drawString(font,fit(secondary,w-12),x+6,section+38,FADED,false);
        super.render(g,mx,my,dt);
        String message=tip.isEmpty()?HELP[mode]:tip;
        if(result!=null&&!save.active)message=write==null?"请先打开手记再保存":"算式过长，缩短后可以记入手记";
        hint(g,message,panel,FADED,mx,my);
        if(mx>=x && mx<right && my>=section && my<section+h && result!=null)
            g.renderTooltip(font,font.split(Component.literal(fit(snapshot().replace('\n',' '),Math.min(2300,panel*6))),Math.min(panel-20,240)),mx,my);
    }
}
