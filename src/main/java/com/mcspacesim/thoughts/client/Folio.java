package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.Notebook.Kind;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Texture sizes are in logical GUI pixels. The atlas is local to the mod and resource-pack replaceable. */
enum Folio {
    NOTE("note",0x29432D,0x487344,0x87AD54,0xC8D97C,0xF3E6C0,"随手记下一个想法，再把它们连起来。"),
    TIMER("timer",0x61351D,0xA54925,0xDE832F,0xFFCA59,0xF8E5BD,"设个提醒，合上手记后也会计时。"),
    MEMORY("memory",0x463061,0x77538D,0xAA7EBC,0xEDB1E1,0xF3E1D4,"从往事中拾起线索，按日期或关键词查找。"),
    LISTEN("listen",0x154847,0x217977,0x3AA8A6,0x9BDFCD,0xE6E6C8,"收录听来的故事，写下自己的回应。"),
    DECISION("decision",0x28365A,0x3F5A93,0x638FC1,0x98CDF2,0xEEE3CA,"引用任务，连出条件、选择和结果。"),
    CALC("calc",0x5D2C2F,0x91413E,0xC56449,0xF8BB69,0xF5E4C8,"算清材料和工时，把结果留在手记里。");

    static final int INK=0xff402b23, FADED=0xff70513a, RED=0xff932e1f, CREAM=0xfffff5d4,
        GOLD=0xffffd466, COPPER=0xffc68740, EDGE=0xff4b2c1e;
    private static final ResourceLocation DESK=texture("desk"),SEALS=texture("seals");
    final ResourceLocation paperTile,clothTile,etch,front;
    final int ink,cloth,trim,light,paper;
    final String hint;
    Folio(String name,int dark,int body,int edge,int pale,int sheet,String hint){
        ink=dark|0xff000000;cloth=body|0xff000000;trim=edge|0xff000000;
        light=pale|0xff000000;paper=sheet|0xff000000;this.hint=hint;
        paperTile=texture(name+"_paper");clothTile=texture(name+"_cloth");
        etch=texture(name+"_etch");front=texture(name+"_front");
    }
    static Folio of(Kind k){return valueOf(k.name());}
    private static ResourceLocation texture(String id){return ResourceLocation.parse("thoughts:textures/gui/"+id+".png");}
    static void fill(GuiGraphics g,int x,int y,int w,int h,int c){if(w>0&&h>0)g.fill(x,y,x+w,y+h,c);}
    static void clipped(GuiGraphics g,int x,int y,int w,int h,int c){
        fill(g,x+2,y,w-4,h,c);fill(g,x+1,y+1,w-2,h-2,c);fill(g,x,y+2,w,h-4,c);
    }
    static void tile(GuiGraphics g,ResourceLocation id,int x,int y,int w,int h,int tw,int th){
        for(int v=0;v<h;v+=th)for(int u=0;u<w;u+=tw)
            g.blit(id,x+u,y+v,0f,0f,Math.min(w-u,tw),Math.min(h-v,th),tw,th);
    }
    void seal(GuiGraphics g,int x,int y) {
        RenderSystem.enableBlend();
        g.blit(SEALS,x,y,ordinal()*16f,0f,16,16,96,16);
        RenderSystem.disableBlend();
    }
    void book(GuiGraphics g,int x,int y){
        RenderSystem.enableBlend();
        g.blit(front,x,y,0f,0f,96,64,96,64);
        RenderSystem.disableBlend();
    }
    /** Leather cover, layered paper, sewn colour band and brass spine loops. */
    void frame(GuiGraphics g,int width,int height,int x,int y,int w,int h){
        tile(g,DESK,0,0,width,height,128,128);
        g.fillGradient(0,0,width,height,0x2008000e,0x680c040b);
        clipped(g,x+3,y+5,w,h,0x940f0711);
        clipped(g,x,y,w,h,0xff211318);
        clipped(g,x+2,y+2,w-4,h-4,0xffad6940);
        clipped(g,x+3,y+3,w-6,h-6,0xff653929);
        fill(g,x+4,y+3,4,h-6,0xff864b2e);
        int px=x+11, py=y+6, pw=w-18, ph=h-13;
        clipped(g,px-2,py-2,pw+4,ph+6,EDGE);
        clipped(g,px,py,pw+2,ph+3,0xffc99560);
        fill(g,px,py+ph+1,pw,1,CREAM);
        fill(g,px+pw,py+3,1,ph-2,0xff946637);
        tile(g,paperTile,px,py,pw,ph,128,128);
        fill(g,px,py,2,ph,0xffbb905a);
        fill(g,px+2,py,3,ph,0x292f1400);
        fill(g,px+5,py,2,ph,0x162f1400);
        fill(g,px+pw-1,py,1,ph,0x58ffffff);
        RenderSystem.enableBlend();
        g.blit(etch,px+pw-115,py+ph-93,0f,0f,112,68,112,68);
        RenderSystem.disableBlend();
        tile(g,clothTile,px,py,pw,32,128,32);
        fill(g,px,py,pw,1,trim);fill(g,px,py+31,pw,1,ink);
        fill(g,px,py+32,pw,2,0x39572916);
        fill(g,px+5,py+ph-25,pw-9,1,0x604b2c1e);
        fill(g,px+5,py+ph-24,pw-9,1,0x64ffffff);
        for(int pos:new int[]{y+20,y+h/3,y+2*h/3,y+h-23}){
            clipped(g,px-2,pos-1,8,8,EDGE);
            fill(g,x+1,pos,px-x+3,6,0xff47282a);
            fill(g,x+2,pos+1,px-x+1,4,COPPER);
            fill(g,x+3,pos+1,px-x,1,GOLD);
            fill(g,x+6,pos+1,3,2,CREAM);
        }
        for(int cy:new int[]{y+2,y+h-7}){
            int cx=x+w-7;
            fill(g,cx-7,cy,11,4,COPPER);
            fill(g,cx,cy==y+2?cy:cy-7,4,11,COPPER);
            fill(g,cx,cy,3,3,GOLD);fill(g,cx,cy,1,1,CREAM);
        }
    }

    static String fit(String s,int width) {
        var f=Minecraft.getInstance().font;
        if(f.width(s)<=width)return s;
        return width<7?"":f.plainSubstrByWidth(s,width-f.width("…"))+"…";
    }
    static void centered(GuiGraphics g,String text,int x,int y,int color){
        var font=Minecraft.getInstance().font;
        g.drawString(font,text,x-font.width(text)/2,y,color,false);
    }
    enum Style { PAPER, RIBBON, ACTION, SLOT, ENTRY, INDEX, DANGER }
    static class Key extends Button {
        private final Folio theme;
        private final Style style;
        private final boolean symbol;
        private String extra="";
        Key(Folio t,String label,int x,int y,int w,int h,Style style,boolean symbol,OnPress press) {
            super(x,y,w,h,Component.literal(label),press,DEFAULT_NARRATION);
            theme=t;this.style=style;this.symbol=symbol;
        }
        Key suffix(String s){extra=s;return this;}
        @Override public void renderWidget(GuiGraphics g,int mx,int my,float dt) {
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            int ty=y+(h-9)/2;
            boolean hot=active&&isHoveredOrFocused();
            var f=Minecraft.getInstance().font;
            if(style==Style.ENTRY){
                fill(g,x,y,w,h-1,hot?0xfffef0ba:0x66fff6d8);
                fill(g,x,y,3,h-1,theme.cloth);fill(g,x,y+h-1,w,1,0x5451391d);
                int tx=x+8;
                if(symbol){theme.seal(g,x+7,y+(h-16)/2);tx+=21;}
                int right=x+w-12-f.width(extra);
                g.drawString(f,fit(getMessage().getString(),right-tx-6),tx,ty,hot?theme.ink:INK,false);
                g.drawString(f,extra,right,ty,theme.ink,false);
                g.drawString(f,">",x+w-8,ty,hot?INK:theme.cloth,false);
                return;
            }
            boolean dark=style==Style.ACTION||style==Style.INDEX||style==Style.DANGER;
            int rim=hot?0xff51220e:style==Style.RIBBON?0xff341f23:dark?theme.ink:0xff885c38;
            int face=dark?(style==Style.DANGER?RED:theme.cloth):style==Style.SLOT?0xffc3a575:0xffebd4a6;
            int text=dark?CREAM:INK,hi=dark?theme.trim:0xfffff1c8,lo=dark?theme.ink:0xffaf7a47;
            if(!active){face=0xffcebb99;hi=0xffdfcba3;lo=0xffb79a72;rim=0xffaa8e69;text=0xff826d54;}
            if(hot){face=0xffffda7e;hi=CREAM;lo=0xffc88c39;text=INK;}
            if(style==Style.SLOT&&!hot){hi=0xff916238;lo=0xffffefd3;}
            clipped(g,x,y,w,h,rim);
            fill(g,x+1,y+1,w-2,h-2,face);
            fill(g,x+1,y+1,w-2,1,hi);fill(g,x+1,y+2,1,h-4,hi);
            fill(g,x+1,y+h-3,w-2,2,lo);fill(g,x+w-2,y+2,1,h-4,lo);
            if(symbol&&w<42){theme.seal(g,x+(w-16)/2,y+(h-16)/2);return;}
            if(symbol)theme.seal(g,x+4,y+(h-16)/2-1);
            String label=fit(getMessage().getString(),w-(symbol?25:6));
            int tx=symbol?x+22:x+(w-f.width(label))/2;
            g.drawString(f,label,tx,ty,text,false);
        }
    }
}
