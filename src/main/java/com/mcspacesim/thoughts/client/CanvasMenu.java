package com.mcspacesim.thoughts.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import static com.mcspacesim.thoughts.client.Folio.*;

/** A transient menu over the board. Mouse actions use the press location, even if the
 * menu had to open to the left of the pointer to stay inside the window. */
final class CanvasMenu {
    private static final int WIDTH=144, HEADER=21, ROW=17;
    private record Entry(String label, String shortcut, boolean enabled, Runnable action) {}
    private final List<Entry> entries=new ArrayList<>();
    private final String title;
    private int x,y,highlight=-1;

    CanvasMenu(String title){this.title=title;}
    void add(String label,Runnable action){add(label,"",true,action);}
    void add(String label,String shortcut,boolean enabled,Runnable action){
        entries.add(new Entry(label,shortcut,enabled,action));
    }
    private int height(){return HEADER+entries.size()*ROW+4;}
    void place(int mx,int my,int width,int height){
        x=Math.clamp(mx+WIDTH+6<=width?mx:mx-WIDTH,4,width-WIDTH-4);
        y=Math.clamp(my,4,height-height()-4);
    }
    private int index(double mx,double my){
        if(mx<x+2||mx>=x+WIDTH-2||my<y+HEADER||my>=y+height()-4)return -1;
        return (int)(my-y-HEADER)/ROW;
    }
    void hover(double mx,double my){highlight=index(mx,my);}
    void navigate(int direction){
        int start=highlight<0 && direction<0?0:highlight;
        for(int i=1;i<=entries.size();i++){
            int next=Math.floorMod(start+i*direction,entries.size());
            if(entries.get(next).enabled){highlight=next;return;}
        }
    }
    Runnable action(){
        if(highlight<0)return null;
        var entry=entries.get(highlight);
        return entry.enabled?entry.action:null;
    }
    void render(GuiGraphics g,Font font,Folio theme){
        g.pose().pushPose();g.pose().translate(0,0,400);
        clipped(g,x+3,y+4,WIDTH,height(),0x6232221a);
        clipped(g,x,y,WIDTH,height(),EDGE);
        clipped(g,x+1,y+1,WIDTH-2,height()-2,0xffffedc5);
        clipped(g,x+1,y+1,WIDTH-2,HEADER-2,theme.cloth);
        theme.seal(g,x+4,y+2);
        g.drawString(font,fit(title,WIDTH-30),x+23,y+6,CREAM,false);
        for(int i=0;i<entries.size();i++){
            var entry=entries.get(i);
            int top=y+HEADER+i*ROW;
            boolean hot=highlight==i && entry.enabled;
            if(hot){
                fill(g,x+3,top,WIDTH-6,ROW,0xffffd586);
                fill(g,x+3,top,2,ROW,theme.cloth);
            }
            int color=!entry.enabled?0xff94846c:entry.label.startsWith("遗忘")||entry.label.startsWith("删除")?RED:INK;
            g.drawString(font,entry.label,x+9,top+4,color,false);
            g.drawString(font,entry.shortcut,x+WIDTH-8-font.width(entry.shortcut),top+4,entry.enabled?FADED:color,false);
        }
        g.pose().popPose();
    }
}
