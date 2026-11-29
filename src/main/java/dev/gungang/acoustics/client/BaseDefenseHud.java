package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.MatchSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 기지방어 HUD, laid out on the escort HUD's frame (360 wide, MatchRibbonHud scale, under the boss bars): a thin bar
 * split into one partition per broadcast tower, each in its tower's colour with "[A] 300/300"; below it enemies on the
 * field / killed, the match clock and the team's money; then the round. Lettering is the GUNGANG UI font (Galmuri for Hangul).
 */
final class BaseDefenseHud {
    /** Tower colours, as the towers' beacon beams (BroadcastTowerRenderer): A red, B green, C yellow, D purple. */
    static final int[] COLORS={0xFFE5322D,0xFF3FC94A,0xFFF2C01E,0xFFA23CF0};
    private static final int L=-180,R=180,BAR_Y=0,BAR_H=8,GAP=3;
    /** Returns the y below the HUD. */
    static int draw(GuiGraphics g,MatchSnapshot state){
        var view=state.defense();
        int top=Math.max(8,BossBarHud.bottom+7);
        if(view==null){MatchTimerHud.draw(g,state,top);return top+18;}
        float scale=MatchRibbonHud.scale(g);
        g.pose().pushPose();g.pose().translate(g.guiWidth()/2f,top,0);g.pose().scale(scale,scale,1);
        var sites=view.sites();int n=Math.max(1,sites.size()),part=(R-L-GAP*(n-1))/n;
        for(int i=0;i<sites.size();i++){
            var site=sites.get(i);int x=L+i*(part+GAP),color=COLORS[Math.floorMod(site.index(),COLORS.length)];
            float share=site.maximum()<=0?0:Math.max(0,Math.min(1,site.health()/(float)site.maximum()));
            g.fill(x,BAR_Y,x+part,BAR_Y+BAR_H,0xB0141B23);
            g.fill(x,BAR_Y,x+Math.round(part*share),BAR_Y+BAR_H,site.health()>0?color:0xFF3A3A3A);
            g.fill(x,BAR_Y,x+Math.round(part*share),BAR_Y+1,0x40FFFFFF);
            text(g,HudText.gungang("["+(char)('A'+site.index())+"] "+site.health()+"/"+site.maximum()),x+part/2f,BAR_Y+1.5f,.7f,site.health()>0?0xFFFFFFFF:0xFF9A9A9A,0);
        }
        MatchTimerHud.drawAt(g,state,0,16,true);
        text(g,HudText.gungang("필드 "+view.field()+" / 처치 "+view.killed()),-62,21,.9f,0xFFE9E5D8,1);
        text(g,HudText.gungang("$"+String.format(java.util.Locale.ROOT,"%,d",view.money())),62,21,.9f,0xFFFFD25A,-1);
        text(g,HudText.gungang("ROUND "+view.wave()+"/"+view.waves()+(view.resting()?" · 준비":"")),0,34,.6f,0xFFFFFFFF,0);
        g.pose().popPose();
        roster(g,view);
        return top+Math.round(44*scale);
    }
    private static final float SIDE=.8f;
    /**
     * Right-hand panel where the vanilla sidebar scoreboard sits: the shown round's enemy kinds with their spawn counts
     * (slimes also with every split unit), the total, and the money the round can pay.
     */
    private static void roster(GuiGraphics g,dev.gungang.acoustics.server.BaseDefenseMatch.View view){
        if(view.roster()==null||view.roster().isEmpty())return;
        var font=Minecraft.getInstance().font;
        record Line(Component left,Component right,int color){}
        var lines=new java.util.ArrayList<Line>();
        for(var r:view.roster())lines.add(new Line(HudText.gungang(r.label()),HudText.gungang("×"+r.count()+(r.units()!=r.count()?" ("+r.units()+")":"")),0xFFE9E5D8));
        lines.add(null);
        long total=view.killReward()+view.waveReward()+view.missionReward();
        lines.add(new Line(HudText.gungang("총 몹 수"),HudText.gungang(String.valueOf(view.totalMobs())),0xFFFFFFFF));
        lines.add(new Line(HudText.gungang("처치 보상"),HudText.gungang(money(view.killReward())),0xFFAAA99E));
        lines.add(new Line(HudText.gungang("웨이브 보상"),HudText.gungang(money(view.waveReward())),0xFFAAA99E));
        lines.add(new Line(HudText.gungang("임무 보상"),HudText.gungang(money(view.missionReward())),0xFFAAA99E));
        lines.add(new Line(HudText.gungang("예상 합계"),HudText.gungang(money(total)),0xFFFFD25A));
        var title=HudText.gungang("ROUND "+view.wave()+" 편성"+(view.resting()?" · 다음":""));
        int inner=font.width(title);
        for(var l:lines)if(l!=null)inner=Math.max(inner,font.width(l.left())+12+font.width(l.right()));
        int rowH=10,height=14+lines.size()*rowH+4,width=inner+10;
        float scale=SIDE;int sw=Math.round(width*scale),sh=Math.round(height*scale);
        int x=g.guiWidth()-4-sw,y=Math.max(4,(g.guiHeight()-sh)/2);
        g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);
        g.fill(0,0,width,height,0x90141511);g.fill(0,0,width,12,0xB0141511);g.fill(0,12,width,13,0xFFD0B75E);
        g.drawString(font,title,5,2,0xFFFFFFFF,false);
        int ly=16;
        for(var l:lines){
            if(l==null){g.fill(5,ly+3,width-5,ly+4,0x6655564C);ly+=rowH-2;continue;}
            g.drawString(font,l.left(),5,ly,l.color(),false);
            g.drawString(font,l.right(),width-5-font.width(l.right()),ly,l.color(),false);ly+=rowH;
        }
        g.pose().popPose();
    }
    private static String money(long value){return "$"+String.format(java.util.Locale.ROOT,"%,d",value);}
    /** Shadowed, scaled text; align 0 centres on x, 1 right-aligns to x, -1 starts at x. */
    private static void text(GuiGraphics g,Component text,float x,float y,float size,int color,int align){
        var font=Minecraft.getInstance().font;float w=font.width(text)*size;
        float sx=align==0?x-w/2:align>0?x-w:x;
        g.pose().pushPose();g.pose().translate(sx,y,0);g.pose().scale(size,size,1);
        g.drawString(font,text,1,1,0xA0000000,false);g.drawString(font,text,0,0,color,false);
        g.pose().popPose();
    }
    private BaseDefenseHud(){}
}
