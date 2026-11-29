package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.MatchSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 기지방어 HUD: a top bar split into one partition per broadcast tower, each in its tower's colour with
 * "[A] 300/300"; below it enemies on the field / killed, the match clock and the team's money; then the round.
 * Lettering is the GUNGANG UI font (Galmuri for Hangul).
 */
final class BaseDefenseHud {
    /** Tower colours, as the towers' beacon beams (BroadcastTowerRenderer): A red, B green, C yellow, D purple. */
    static final int[] COLORS={0xFFE5322D,0xFF3FC94A,0xFFF2C01E,0xFFA23CF0};
    private static final int BAR_H=13,GAP=3;
    /** Returns the y below the HUD. */
    static int draw(GuiGraphics g,MatchSnapshot state){
        var view=state.defense();int cx=g.guiWidth()/2;
        if(view==null){MatchTimerHud.draw(g,state,42);return 60;}
        var font=Minecraft.getInstance().font;
        int width=Math.min(420,g.guiWidth()-24),left=cx-width/2,top=6;
        var sites=view.sites();int n=Math.max(1,sites.size()),part=(width-GAP*(n-1))/n;
        for(int i=0;i<sites.size();i++){
            var site=sites.get(i);int x=left+i*(part+GAP),color=COLORS[Math.floorMod(site.index(),COLORS.length)];
            float share=site.maximum()<=0?0:Math.max(0,Math.min(1,site.health()/(float)site.maximum()));
            g.fill(x-1,top-1,x+part+1,top+BAR_H+1,0xB0000000);
            g.fill(x,top,x+part,top+BAR_H,dim(color));
            g.fill(x,top,x+Math.round(part*share),top+BAR_H,site.health()>0?color:0xFF3A3A3A);
            g.fill(x,top,x+Math.round(part*share),top+1,0x40FFFFFF);
            String label="["+(char)('A'+site.index())+"] "+site.health()+"/"+site.maximum();
            var text=HudText.gungang(HudText.fitGungang(label,part-4));
            int tx=x+(part-font.width(text))/2;
            g.drawString(font,text,tx+1,top+3,0xA0000000,false);
            g.drawString(font,text,tx,top+2,site.health()>0?0xFFFFFFFF:0xFF9A9A9A,false);
        }
        int row=top+BAR_H+8;
        MatchTimerHud.draw(g,state,row);
        var enemies=HudText.gungang("필드 "+view.field()+" / 처치 "+view.killed());
        int side=row+3;
        shadowed(g,enemies,cx-46-font.width(enemies),side,0xFFE9E5D8);
        shadowed(g,HudText.gungang("$"+String.format(java.util.Locale.ROOT,"%,d",view.money())),cx+46,side,0xFFFFD25A);
        var round=HudText.gungang("ROUND "+view.wave()+"/"+view.waves()+(view.resting()?" · 준비":""));
        shadowed(g,round,cx-font.width(round)/2,row+20,0xFFFFFFFF);
        return row+32;
    }
    private static void shadowed(GuiGraphics g,net.minecraft.network.chat.Component text,int x,int y,int color){
        var font=Minecraft.getInstance().font;g.drawString(font,text,x+1,y+1,0xA0000000,false);g.drawString(font,text,x,y,color,false);
    }
    private static int dim(int color){return 0xFF000000|((color>>16&255)/4)<<16|((color>>8&255)/4)<<8|(color&255)/4;}
    private BaseDefenseHud(){}
}
