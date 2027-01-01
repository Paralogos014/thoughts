package com.mcspacesim.thoughts.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.ArrayDeque;
import org.lwjgl.glfw.GLFW;
import static com.mcspacesim.thoughts.client.Folio.*;

/** Shared measurements keep the writing area, button bounds and board input in the same coordinates. */
abstract class FolioScreen extends Screen {
    protected Folio theme;
    protected int bx,by,bw,bh,left,right,panel,top;
    protected String tip="", heading;
    protected FolioScreen(String title){super(Component.literal(title));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float t){}
    protected int bottom(){return by+bh-28;}
    protected void layout(Folio type,String title){
        theme=type;heading=title;
        bw=Math.min(width-12,610);bh=Math.min(height-12,366);
        bx=(width-bw)/2;by=(height-bh)/2;
        left=bx+21;panel=bw-36;right=left+panel;top=by+44;
        key(theme,"< 返回",left,by+13,44,18,Style.RIBBON,false,this::onClose);
    }
    protected void sheet(GuiGraphicsExtractor g) {
        theme.frame(g,g.guiWidth(),g.guiHeight(),bx,by,bw,bh);
        String title=fit(heading,panel-140);
        int x=(left+right-font.width(title)-20)/2;
        theme.seal(g,x,by+14);
        g.text(font,title,x+21,by+18,CREAM,true);
    }
    protected Key key(Folio t,String label,int x,int y,int w,int h,Style style,boolean symbol,Runnable action){
        return addRenderableWidget(new Key(t,label,x,y,w,h,style,symbol,b->{
            tip="";
            try { action.run(); }
            catch(IllegalArgumentException ex){tip=ex.getMessage();}
        }));
    }
    protected Key btn(String label,int x,int y,int w,Runnable action){
        return key(theme,label,x,y,w,18,Style.PAPER,false,action);
    }
    protected Key main(String label,int x,int y,int w,Runnable action){
        return key(theme,label,x,y,w,18,Style.ACTION,false,action);
    }
    protected EditBox field(String name,int x,int y,int w,int len,String value,java.util.function.Consumer<String> update){
        // Keep vanilla cursor, selection, clipboard and IME handling. Draw a recessed ink well underneath.
        var f=addRenderableWidget(new EditBox(font,x+4,y+5,w-8,10,Component.literal(name)){
            private final ArrayDeque<String> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
            private String last=value;
            private boolean restoring;
            @Override public void setResponder(java.util.function.Consumer<String> listener){
                super.setResponder(ignored->{
                    String next=getValue();
                    // Vanilla also calls the responder on cursor movement and selection changes.
                    if(next.equals(last))return;
                    if(!restoring){
                        if(undo.size()==50)undo.removeFirst();
                        undo.addLast(last);redo.clear();
                    }
                    last=next;
                    listener.accept(next);
                });
            }
            @Override public boolean keyPressed(KeyEvent event){
                int key=event.key(), mods=event.modifiers();
                if(isFocused() && (event.hasControlDown() || (mods&GLFW.GLFW_MOD_CONTROL)!=0)
                        && (key==GLFW.GLFW_KEY_Z || key==GLFW.GLFW_KEY_Y)){
                    boolean forward=key==GLFW.GLFW_KEY_Y || (mods&GLFW.GLFW_MOD_SHIFT)!=0;
                    var from=forward?redo:undo;
                    if(!from.isEmpty()){
                        (forward?undo:redo).addLast(last);
                        restoring=true;
                        try{setValue(from.removeLast());}finally{restoring=false;}
                    }
                    return true;
                }
                return super.keyPressed(event);
            }
            @Override public void extractWidgetRenderState(GuiGraphicsExtractor g,int mx,int my,float dt){
                int x=getX()-4,y=getY()-5;
                clipped(g,x,y,w,18,isFocused()?theme.cloth:0xff9f744c);
                fill(g,x+1,y+1,w-2,16,0xff402923);
                fill(g,x+2,y+2,w-4,14,0xff583c30);
                fill(g,x+2,y+2,w-4,1,0xff35201b);
                fill(g,x+2,y+16,w-4,1,isFocused()?theme.light:0xffb38854);
                super.extractWidgetRenderState(g,mx,my,dt);
            }
            @Override public boolean isMouseOver(double mx,double my){
                return mx>=getX()-4 && mx<getX()+getWidth()+4 && my>=getY()-5 && my<getY()+13;
            }
        });
        f.setBordered(false);f.setMaxLength(len);f.setValue(value);f.setResponder(update);f.setTextColor(CREAM);
        return f;
    }
    protected void hint(GuiGraphicsExtractor g,String text,int w,int color,int mx,int my){
        hint(g,text,left,w,color,mx,my);
    }
    protected void hint(GuiGraphicsExtractor g,String text,int x,int w,int color,int mx,int my){
        g.text(font,fit(text,w),x,bottom()+5,color,false);
        if(font.width(text)>w && mx>=x && mx<x+w && my>=bottom() && my<bottom()+18)
            g.setTooltipForNextFrame(font,font.split(Component.literal(text),Math.min(240,panel-8)),mx,my);
    }
}
