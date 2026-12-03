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
        long now=System.nanoTime();
        for(int i=0;i<sites.size();i++){
            var site=sites.get(i);int x=L+i*(part+GAP),color=COLORS[Math.floorMod(site.index(),COLORS.length)];
            float share=site.maximum()<=0?0:Math.max(0,Math.min(1,site.health()/(float)site.maximum()));
            var anim=ANIMS.computeIfAbsent(site.index(),k->new Anim(share));
            anim.update(share,now);
            float hit=anim.hitAge(now);
            // Shake for the first 0.2 s after a hit.
            int shake=hit<.2f?Math.round((float)Math.sin(hit*90)*(1-hit/.2f)*1.5f):0;
            int bx=x+shake;
            // Outline: a black frame, then the tower colour dimmed as an inner edge.
            g.fill(bx-1,BAR_Y-1,bx+part+1,BAR_Y+BAR_H+1,0x80000000);
            g.fill(bx,BAR_Y,bx+part,BAR_Y+BAR_H,0x60141B23);
            // Trailing damage: the lost share lingers in light red, then drains towards the real value.
            int fillEnd=bx+Math.round(part*share),ghostEnd=bx+Math.round(part*anim.ghost);
            if(ghostEnd>fillEnd)g.fill(fillEnd,BAR_Y,ghostEnd,BAR_Y+BAR_H,0xFFFFB0A0);
            g.fill(bx,BAR_Y,fillEnd,BAR_Y+BAR_H,site.health()>0?color:0xFF3A3A3A);
            g.fill(bx,BAR_Y,fillEnd,BAR_Y+1,0x50FFFFFF);
            g.fill(bx,BAR_Y+BAR_H-1,fillEnd,BAR_Y+BAR_H,0x40000000);
            // White flash over the whole partition, fading in 0.3 s.
            if(hit<.3f)g.fill(bx,BAR_Y,bx+part,BAR_Y+BAR_H,((int)(0x90*(1-hit/.3f))<<24)|0xFFFFFF);
            outline(g,bx,BAR_Y,part,BAR_H,(color&0x00FFFFFF)|(hit<.3f?0xFF000000:0x90000000));
            // "[A] 300" with a smaller "/300".
            int textColor=site.health()>0?0xFFFFFFFF:0xFF9A9A9A;
            var font=Minecraft.getInstance().font;
            var big=HudText.gungang("["+(char)('A'+site.index())+"] "+site.health());var small=HudText.gungang("/"+site.maximum());
            float bigW=font.width(big)*.85f,smallW=font.width(small)*.72f,start=bx+part/2f-(bigW+smallW)/2;
            text(g,big,start,BAR_Y+.7f,.85f,textColor,-1);
            text(g,small,start+bigW,BAR_Y+1.9f,.72f,(textColor&0x00FFFFFF)|0xC0000000,-1);
        }
        ANIMS.keySet().removeIf(index->sites.stream().noneMatch(s->s.index()==index));
        int chanceMax=dev.gungang.acoustics.server.BaseDefenseObjectives.chanceLimit(sites.size());
        int chances=Math.max(0,chanceMax-(int)sites.stream().filter(s->s.health()<=0).count());
        text(g,HudText.gungang("기회 "+chances+"/"+chanceMax),L+24,15,.8f,chances>0?0xFFB7E9FF:0xFFFF6A6A,0);
        int slotWidth=12,slotGap=4,slotsX=L+24-(chanceMax*slotWidth+(chanceMax-1)*slotGap)/2;
        for(int i=0;i<chanceMax;i++){
            int slotX=slotsX+i*(slotWidth+slotGap);
            g.fill(slotX,28,slotX+slotWidth,35,i<chances?0xFF86D9FF:0xFF3B424B);
            if(i>=chances)g.fill(slotX+2,31,slotX+slotWidth-2,32,0xFFFF6A6A);
        }
        MatchTimerHud.drawAt(g,state,0,16,true);
        // Left of the clock: enemies on the field and total kills, each a small label over its number.
        FIELD.set(view.field(),now);KILLED.set(view.killed(),now);MONEY.set(view.money(),now);ROUND.set(view.wave(),now);
        text(g,HudText.gungang("필드 위 몹"),-100,14,.72f,0xFFAAA99E,0);
        text(g,HudText.gungang("총 처치"),-64,14,.72f,0xFFAAA99E,0);
        pop(g,HudText.gungang(String.valueOf(view.field())),-100,26,1.05f,FIELD,now,0xFFE9E5D8,0xFFFF8A6A);
        pop(g,HudText.gungang(String.valueOf(view.killed())),-64,26,1.05f,KILLED,now,0xFFE9E5D8,0xFF7BE08A);
        // Right of the clock: the team's money, large, flashing green/red on income/spending with a rising delta.
        text(g,HudText.gungang("팀 자금"),60,12,.72f,0xFFAAA99E,-1);
        pop(g,HudText.gungang("$"+String.format(java.util.Locale.ROOT,"%,d",view.money())),60,20,1.45f,MONEY,now,0xFFFFD25A,MONEY.delta>=0?0xFF7BE08A:0xFFFF6A6A,-1);
        float age=MONEY.age(now);
        if(MONEY.delta!=0&&age<1.1f){
            float fade=1-age/1.1f;int alpha=Math.max(4,(int)(255*fade));
            var delta=HudText.gungang((MONEY.delta>0?"+$":"-$")+String.format(java.util.Locale.ROOT,"%,d",Math.abs(MONEY.delta)));
            text(g,delta,62,12-age*10,.7f,(alpha<<24)|(MONEY.delta>0?0x7BE08A:0xFF6A6A),-1);
        }
        pop(g,HudText.gungang("ROUND "+view.wave()+"/"+view.waves()+(view.resting()?" · 준비":"")),0,34,.75f,ROUND,now,0xFFFFFFFF,0xFFFFD84A);
        int height=bosses(g,view,47);
        g.pose().popPose();
        roster(g,view);
        return top+Math.round(height*scale);
    }
    /** Boss bar colours, one per living boss in spawn order (the boss mark over its head uses the same). */
    private static final int[] BOSS_COLORS={0xFFE0464E,0xFFFF8C2A,0xFFE04ACB,0xFF39C6E0};
    private static final int BOSS_W=124,BOSS_H=9,BOSS_GAP=6,BOSS_ROW=3;
    /** The colour of boss {@code entity} in the current match, or the first colour if it is not listed. */
    static int bossColor(int entity){
        var state=MatchHud.state();var bosses=state==null||state.defense()==null||state.defense().bosses()==null?java.util.List.<dev.gungang.acoustics.server.BaseDefenseMatch.Boss>of():state.defense().bosses();
        for(int i=0;i<bosses.size();i++)if(bosses.get(i).entity()==entity)return BOSS_COLORS[i%BOSS_COLORS.length];
        return BOSS_COLORS[0];
    }
    /** Short boss bars side by side under the round ("메가 좀비: 1000" + a smaller, dimmer "/1000"), up to three a row. Returns the y below them. */
    private static int bosses(GuiGraphics g,dev.gungang.acoustics.server.BaseDefenseMatch.View view,int y){
        var bosses=view.bosses();if(bosses==null||bosses.isEmpty())return y-1;
        var mc=Minecraft.getInstance();var font=mc.font;
        for(int i=0;i<bosses.size();i++){
            var boss=bosses.get(i);int row=i/BOSS_ROW,inRow=Math.min(BOSS_ROW,bosses.size()-row*BOSS_ROW),col=i%BOSS_ROW;
            int x=-(inRow*BOSS_W+(inRow-1)*BOSS_GAP)/2+col*(BOSS_W+BOSS_GAP),by=y+row*(BOSS_H+4),color=BOSS_COLORS[i%BOSS_COLORS.length];
            int health=boss.health(),maximum=Math.max(1,boss.maximum());
            if(mc.level!=null&&mc.level.getEntity(boss.entity()) instanceof net.minecraft.world.entity.LivingEntity living)health=living.isAlive()?(int)Math.ceil(living.getHealth()):0;
            float share=Math.max(0,Math.min(1,health/(float)maximum));int fillEnd=x+Math.round(BOSS_W*share);
            // Translucent frame and background, so the world shows through the empty part.
            g.fill(x-1,by-1,x+BOSS_W+1,by+BOSS_H+1,0x50000000);
            g.fill(x,by,x+BOSS_W,by+BOSS_H,0x55141B23);
            g.fill(x,by,fillEnd,by+BOSS_H,(color&0x00FFFFFF)|0xD0000000);
            g.fill(x,by,fillEnd,by+1,0x50FFFFFF);
            outline(g,x,by,BOSS_W,BOSS_H,(color&0x00FFFFFF)|0x90000000);
            var big=HudText.gungang(boss.label()+": "+health);var small=HudText.gungang("/"+maximum);
            float bigW=font.width(big)*.78f,smallW=font.width(small)*.64f,start=x+BOSS_W/2f-(bigW+smallW)/2;
            text(g,big,start,by+1.2f,.78f,0xFFFFFFFF,-1);
            text(g,small,start+bigW,by+2.2f,.64f,0xA0D8D8D8,-1);
        }
        int rows=(bosses.size()+BOSS_ROW-1)/BOSS_ROW;
        return y+rows*(BOSS_H+4);
    }
    /** A shown number and when it last changed (for the pop and colour flash), with the size of the change. */
    private static final class Value {
        long value=Long.MIN_VALUE,delta;long changedAt=Long.MIN_VALUE;
        void set(long next,long now){if(value!=Long.MIN_VALUE&&next!=value){delta=next-value;changedAt=now;}value=next;}
        float age(long now){return changedAt==Long.MIN_VALUE?99:(now-changedAt)/1e9f;}
    }
    private static final Value FIELD=new Value(),KILLED=new Value(),MONEY=new Value(),ROUND=new Value();
    private static void pop(GuiGraphics g,Component text,float x,float y,float size,Value value,long now,int color,int flash){pop(g,text,x,y,size,value,now,color,flash,0);}
    /** Text that pops (grows, then settles over 0.3 s) and flashes {@code flash} for 0.6 s whenever its value changes. */
    private static void pop(GuiGraphics g,Component text,float x,float y,float size,Value value,long now,int color,int flash,int align){
        float age=value.age(now),grow=age<.3f?(1-age/.3f):0;float scale=size*(1+.35f*grow*grow);
        int shown=age<.6f?mix(flash,color,age/.6f):color;
        var font=Minecraft.getInstance().font;float w=font.width(text);
        // Grow about the text's own anchor (centre, or the aligned edge) and its vertical middle.
        float ax=align==0?x:align>0?x:x,dx=align==0?-w/2:align>0?-w:0;
        g.pose().pushPose();g.pose().translate(ax,y+4.5f*size,0);g.pose().scale(scale,scale,1);
        g.drawString(font,text,Math.round(dx)+1,-4+1,0xA0000000,false);g.drawString(font,text,Math.round(dx),-4,shown,false);
        g.pose().popPose();
    }
    private static int mix(int a,int b,float t){
        t=Math.max(0,Math.min(1,t));int out=0;
        for(int shift=0;shift<=24;shift+=8){int ca=a>>shift&255,cb=b>>shift&255;out|=Math.round(ca+(cb-ca)*t)<<shift;}
        return out;
    }
    private static void outline(GuiGraphics g,int x,int y,int w,int h,int color){
        g.fill(x,y,x+w,y+1,color);g.fill(x,y+h-1,x+w,y+h,color);g.fill(x,y,x+1,y+h,color);g.fill(x+w-1,y,x+w,y+h,color);
    }
    /** Per tower: when it was last hit and the trailing ("ghost") share that drains after the real one. */
    private static final java.util.Map<Integer,Anim> ANIMS=new java.util.HashMap<>();
    private static final class Anim {
        float ghost,last;long hitAt=Long.MIN_VALUE,drawnAt;
        Anim(float share){ghost=last=share;}
        void update(float share,long now){
            float dt=drawnAt==0?0:Math.min(.25f,(now-drawnAt)/1e9f);drawnAt=now;
            if(share<last-1e-4f)hitAt=now;
            if(share>ghost||share>last+1e-4f)ghost=share; // healed or repaired: no trail
            last=share;
            // The trail holds 0.35 s after the latest hit, then drains at 60% of the bar per second.
            if(ghost>share&&(now-hitAt)/1e9f>.35f)ghost=Math.max(share,ghost-.6f*dt);
        }
        float hitAge(long now){return hitAt==Long.MIN_VALUE?99:(now-hitAt)/1e9f;}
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
        long total=view.killReward()+view.waveReward()+view.missionReward()+view.sideReward();
        lines.add(new Line(HudText.gungang("총 몹 수"),HudText.gungang(String.valueOf(view.totalMobs())),0xFFFFFFFF));
        lines.add(new Line(HudText.gungang("처치 보상"),HudText.gungang(money(view.killReward())),0xFFAAA99E));
        lines.add(new Line(HudText.gungang("클리어 보너스"),HudText.gungang(money(view.waveReward())),0xFFAAA99E));
        lines.add(new Line(HudText.gungang("처치 임무"),HudText.gungang(money(view.missionReward())),0xFFAAA99E));
        lines.add(new Line(HudText.gungang("보조 임무"),HudText.gungang(money(view.sideReward())),0xFFAAA99E));
        lines.add(new Line(HudText.gungang("예상 합계"),HudText.gungang(money(total)),0xFFFFD25A));
        var title=HudText.gungang("ROUND "+view.wave()+" 편성"+(view.resting()?" · 다음":""));
        int inner=font.width(title);
        for(var l:lines)if(l!=null)inner=Math.max(inner,font.width(l.left())+12+font.width(l.right()));
        int rowH=10,height=14+lines.size()*rowH+4,width=inner+10;
        float scale=SIDE;int sw=Math.round(width*scale),sh=Math.round(height*scale);
        int x=g.guiWidth()-4-sw,y=Math.max(4,(g.guiHeight()-sh)/2);
        g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);
        g.fill(0,0,width,height,0x60141511);g.fill(0,0,width,12,0x80141511);g.fill(0,12,width,13,0xFFD0B75E);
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
