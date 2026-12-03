package dev.gungang.acoustics.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * Vanilla editing, selection and narration in the GunGang look: a recessed charcoal well with a soft rounded edge that
 * turns gold while focused, instead of vanilla's black box with a white frame.
 */
final class TacticalEditBox extends EditBox {
    TacticalEditBox(Font font,int x,int y,int width,int height,Component title){
        super(font,x,y,width,height,title);setTextColor(TacticalStyle.INK);setTextColorUneditable(TacticalStyle.DIM);
    }
    @Override public void renderWidget(GuiGraphics g,int mx,int my,float partial){
        if(!isVisible())return;
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        boolean focus=isFocused(),hover=isHovered()&&active;
        int edge=!active?0xFF2C2D28:focus?TacticalStyle.GOLD:hover?ArenaScreen.blend(TacticalStyle.EDGE,TacticalStyle.INK,.35f):TacticalStyle.EDGE;
        TacticalStyle.round(g,x-1,y-1,w+2,h+2,edge);
        g.fillGradient(x,y,x+w,y+h,0xFF0C0D0A,focus?0xFF1A1B14:0xFF15160F);
        // Recessed: a shadow under the top edge, a faint light along the bottom.
        g.fill(x,y,x+w,y+1,0x50000000);
        g.fill(x+1,y+h-1,x+w-1,y+h,focus?0x30D0B75E:0x14FFFFFF);
        // Vanilla text, cursor and selection, laid out as in a bordered box but without its chrome.
        setBordered(false);
        setX(x+4);setY(y+(h-8)/2);setWidth(w-8);
        try{super.renderWidget(g,mx,my,partial);}
        finally{setX(x);setY(y);setWidth(w);setBordered(true);}
    }
}
