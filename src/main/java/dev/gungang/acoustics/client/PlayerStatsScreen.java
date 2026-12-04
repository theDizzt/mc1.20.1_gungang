package dev.gungang.acoustics.client;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import dev.gungang.acoustics.server.MatchHistory;
import dev.gungang.acoustics.server.ProgressionService.StatsView;

/**
 * A server-provided snapshot, also usable for offline players queried by name or UUID. The header holds the level, the
 * experience gauge and the total play time; below it two tabs:
 * <ul>
 * <li>전투 기록: one mode at a time (통합: the career record, with assists from the saved results; 일반, 숨바꼭질 and
 * 기지방어 from the saved match results) as tiles in three rows: matches, wins, losses (and 기지방어's best round);
 * kills, deaths, assists; damage and healing.</li>
 * <li>무기 기록: the most-picked primary and secondary (the weapon held longest in each match), their top five and each
 * map's top pick.</li>
 * </ul>
 * On the viewer's own stats a 닉네임 변경 button opens {@link NicknameChangeScreen}.
 */
public final class PlayerStatsScreen extends ArenaScreen {
    static final net.minecraft.resources.ResourceLocation STATS_FONT=new net.minecraft.resources.ResourceLocation("gungang_acoustics","stats");
    @Override Component screenText(Component text){return Component.literal(text.getString()).withStyle(s->s.withFont(STATS_FONT));}
    private Component text(String value){return screenText(Component.literal(value));}
    private static final int WINS=0xFF70B58E,LOSSES=0xFFCC5544,TIME=0xFF6FA3C7,KILLS=0xFFD9714E,DEATHS=0xFF9A8BC4,DAMAGE=0xFFCF6F95,HEAL=0xFF7BE08A,ASSISTS=0xFFD8B65A;
    private static final MatchHistory.ModeStats NONE=new MatchHistory.ModeStats(0,0,0,0,0,0,0,0);
    private static final MatchHistory.WeaponPicks NO_PICKS=new MatchHistory.WeaponPicks(0,java.util.List.of(),java.util.List.of());
    /** One mode: tab label, the card header's note, and its numbers. */
    private record Line(String label,String note,MatchHistory.ModeStats stats,boolean defense) {}
    /** One record tile: label, large value with a small unit, a derived note at the top right, and its colour. */
    private record Tile(String label,String value,String unit,String note,int color) {}
    private final StatsView stats;
    private final Line[] lines;
    private static boolean weaponTab;
    private static int mode;
    private int left,top,panelWidth;
    private final int[] mapScroll=new int[2];

    private PlayerStatsScreen(StatsView stats){
        super("GUNGANG / STATS");this.stats=stats;
        var d=stats.detail();
        // 통합 is the career record (admin corrections and matches from before results were saved included); assists
        // exist only in the saved results.
        var career=new MatchHistory.ModeStats((int)stats.matches(),(int)stats.wins(),(int)stats.kills(),(int)stats.deaths(),
                d==null?0:d.all().assists(),stats.damage(),stats.heal(),d==null?0:d.defense().bestRound());
        var defense=d==null?NONE:d.defense();
        lines=new Line[]{
            new Line("통합","누적 전적 기준 · 어시스트는 저장된 경기 결과 기준",career,false),
            new Line("일반","숨바꼭질·기지방어 외 모드 · 저장된 경기 결과 기준",d==null?NONE:d.normal(),false),
            new Line("숨바꼭질","저장된 경기 결과 기준",d==null?NONE:d.propHunt(),false),
            new Line("기지방어","저장된 경기 결과 기준",defense,true)
        };
    }
    public static void open(String json){
        var view=new com.google.gson.Gson().fromJson(json,StatsView.class);
        if(view!=null)Minecraft.getInstance().setScreen(new PlayerStatsScreen(view));
    }
    @Override protected void init(){
        left=left()+12;top=62;panelWidth=body()-24;
        int tabs=top+headerHeight()+6;
        tabButton("전투 기록",left,tabs,80,16,!weaponTab,()->{weaponTab=false;rebuildWidgets();});
        tabButton("무기 기록",left+84,tabs,80,16,weaponTab,()->{weaponTab=true;rebuildWidgets();});
        if(!weaponTab)for(int i=0;i<lines.length;i++){
            int index=i,w=64;
            tabButton(lines[i].label(),left+panelWidth-(lines.length-i)*(w+4)+4,tabs,w,16,mode==index,()->{mode=index;rebuildWidgets();});
        }
        if(own()){
            int w=Math.max(72,font.width(text("닉네임 변경"))+16);
            int nameRight=left+46+Math.round(font.width(text(stats.name()))*1.2f)+8;
            if(compact())button("닉네임 변경",nameRight,top+9,w,14,true,ACCENT,()->minecraft.setScreen(new NicknameChangeScreen(this,stats.name())));
            else button("닉네임 변경",left+64,top+48,w,14,true,ACCENT,()->minecraft.setScreen(new NicknameChangeScreen(this,stats.name())));
        }
        closeButton(left+panelWidth-80,height-48,80,22);
        int historyWidth=Math.max(100,font.width(text("전체 경기 기록"))+20);
        button("전체 경기 기록",left+panelWidth-80-6-historyWidth,height-48,historyWidth,22,true,ACCENT,
                ()->MatchHistoryScreen.open(this,stats.id()==null?"":stats.id(),stats.name()));
    }
    /** Whether these are the viewer's own stats (only they can rename themselves). */
    private boolean own(){var p=Minecraft.getInstance().player;return p!=null&&stats.id()!=null&&p.getUUID().toString().equalsIgnoreCase(stats.id());}
    /** Short windows (a 1080p screen at the automatic GUI scale is 270 high): a flatter header, records in two rows. */
    private boolean compact(){return height<340;}
    private int headerHeight(){return compact()?60:88;}
    private int contentTop(){return top+headerHeight()+26;}
    private int contentBottom(){return height-56;}

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partialTick){
        shell(g,"플레이어 전적 / 누적 경기 기록");
        header(g);
        if(weaponTab)weapons(g);else records(g);
        super.render(g,mouseX,mouseY,partialTick);
    }

    // ---- header: face, name, level, experience, play time ----
    private void header(GuiGraphics g){
        int right=left+panelWidth;
        card(g,left,top,right,top+headerHeight());
        TacticalStyle.band(g,left,top,right,3,ACCENT,PANEL);
        var skin=MatchHud.skin(stats.id()==null?"":stats.id());
        if(compact()){compactHeader(g,skin,right);return;}
        TacticalStyle.tile(g,left+10,top+12,42,42,TacticalStyle.TRACK,BORDER);
        net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g,skin,left+12,top+14,38,true,false);
        TacticalStyle.brackets(g,left+10,top+12,42,42,6,ACCENT);
        int timeWidth=playTime(g,right-10,top+12);
        var name=text(stats.name());
        float nameScale=Math.min(1.6f,Math.max(.5f,(panelWidth-76-timeWidth-16)/(float)Math.max(1,font.width(name))));
        g.pose().pushPose();g.pose().translate(left+64,top+16,0);g.pose().scale(nameScale,nameScale,1);
        g.drawString(font,name,0,0,INK,false);g.pose().popPose();
        if(stats.tag()!=null&&!stats.tag().isEmpty())g.drawString(font,text("#"+stats.tag()),left+64,top+35,MUTED,false);
        // Experience: the weapon stat bar's gauge, "current/required (percent)" on it, left-aligned.
        LevelEmblem.draw(g,stats.level(),left+10,top+61,20);
        boolean max=stats.level()>=91;
        double fraction=max?1:stats.required()>0?(double)stats.current()/stats.required():0;
        fraction=Math.max(0,Math.min(1,fraction));
        int barLeft=left+40,barTop=top+66;
        TacticalStyle.goldGauge(g,barLeft,barTop,right-12-barLeft,10,(float)fraction,(float)fraction,false);
        String xp=max?"MAX":String.format(Locale.ROOT,"%,d/%,d (%.2f%%)",stats.current(),stats.required(),fraction*100);
        TacticalStyle.gaugeText(g,xp,barLeft+3,barTop,INK);
    }
    /** The header in 60 px: face, name and tag in a row of their own, then level and experience. */
    private void compactHeader(GuiGraphics g,net.minecraft.resources.ResourceLocation skin,int right){
        TacticalStyle.tile(g,left+8,top+8,32,32,TacticalStyle.TRACK,BORDER);
        net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g,skin,left+9,top+9,30,true,false);
        TacticalStyle.brackets(g,left+8,top+8,32,32,5,ACCENT);
        playTime(g,right-10,top+8);
        g.pose().pushPose();g.pose().translate(left+46,top+10,0);g.pose().scale(1.2f,1.2f,1);
        g.drawString(font,text(stats.name()),0,0,INK,false);g.pose().popPose();
        if(stats.tag()!=null&&!stats.tag().isEmpty())g.drawString(font,text("#"+stats.tag()),left+46,top+26,MUTED,false);
        LevelEmblem.draw(g,stats.level(),left+8,top+44,12);
        boolean max=stats.level()>=91;
        double fraction=max?1:stats.required()>0?(double)stats.current()/stats.required():0;
        fraction=Math.max(0,Math.min(1,fraction));
        int barLeft=left+46,barTop=top+45;
        TacticalStyle.goldGauge(g,barLeft,barTop,right-12-barLeft,10,(float)fraction,(float)fraction,false);
        String xp=max?"MAX":String.format(Locale.ROOT,"%,d/%,d (%.2f%%)",stats.current(),stats.required(),fraction*100);
        TacticalStyle.gaugeText(g,xp,barLeft+3,barTop,INK);
    }
    /** Total play time at the top right, hours large; returns the width used. */
    private int playTime(GuiGraphics g,int right,int y){
        long seconds=stats.playSeconds();
        var label=text("통산 플레이 시간");
        var hours=text(String.format(Locale.ROOT,"%,d",seconds/3600));
        var rest=text(String.format(Locale.ROOT,"시간 %d분 %d초",seconds/60%60,seconds%60));
        float scale=2f;
        int width=Math.round(font.width(hours)*scale)+3+font.width(rest);
        int x=right-width;
        g.drawString(font,label,right-font.width(label),y,blend(MUTED,TIME,.75f),false);
        g.pose().pushPose();g.pose().translate(x,y+12,0);g.pose().scale(scale,scale,1);
        g.drawString(font,hours,0,0,INK,false);g.pose().popPose();
        g.drawString(font,rest,x+Math.round(font.width(hours)*scale)+3,y+20,MUTED,false);
        return Math.max(width,font.width(label));
    }

    // ---- 전투 기록 ----
    private void records(GuiGraphics g){
        int x1=left,x2=left+panelWidth,y1=contentTop(),y2=contentBottom();
        mode=Math.max(0,Math.min(lines.length-1,mode));
        var line=lines[mode];var s=line.stats();
        card(g,x1,y1,x2,y2);
        cardHeader(g,x1,y1,x2,line.label()+" 기록",ACCENT,line.note());
        long m=s.matches();int losses=(int)Math.max(0,m-s.wins());
        var first=new java.util.ArrayList<Tile>(java.util.List.of(
            new Tile("참전",String.format(Locale.ROOT,"%,d",m),"경기","",ACCENT),
            new Tile("승리",String.format(Locale.ROOT,"%,d",s.wins()),"승",m>0?String.format(Locale.ROOT,"승률 %.1f%%",s.wins()*100.0/m):"",WINS),
            new Tile("패배",String.format(Locale.ROOT,"%,d",losses),"패",m>0?String.format(Locale.ROOT,"%.1f%%",losses*100.0/m):"",LOSSES)));
        if(line.defense())first.add(new Tile("최고 라운드",s.bestRound()>0?Integer.toString(s.bestRound()):"—",s.bestRound()>0?"라운드":"","",TIME));
        Tile[][] rows={
            first.toArray(Tile[]::new),
            {new Tile("킬",String.format(Locale.ROOT,"%,d",s.kills()),"",m>0?String.format(Locale.ROOT,"경기당 %.1f",s.kills()/(double)m):"",KILLS),
             new Tile("데스",String.format(Locale.ROOT,"%,d",s.deaths()),"",String.format(Locale.ROOT,"K/D %.2f",s.kills()/(double)Math.max(1,s.deaths())),DEATHS),
             new Tile("어시스트",String.format(Locale.ROOT,"%,d",s.assists()),"",m>0?String.format(Locale.ROOT,"경기당 %.1f",s.assists()/(double)m):"",ASSISTS)},
            {new Tile("피해량",String.format(Locale.ROOT,"%,.0f",s.damage()),"",m>0?String.format(Locale.ROOT,"경기당 %,.0f",s.damage()/m):"",DAMAGE),
             new Tile("힐량",String.format(Locale.ROOT,"%,.0f",s.heal()),"",m>0?String.format(Locale.ROOT,"경기당 %,.0f",s.heal()/m):"",HEAL)}
        };
        if(compact()){
            // Two rows of four: every tile still fits above the footer.
            var all=new java.util.ArrayList<Tile>();for(var row:rows)all.addAll(java.util.List.of(row));
            int split=(all.size()+1)/2;
            rows=new Tile[][]{all.subList(0,split).toArray(Tile[]::new),all.subList(split,all.size()).toArray(Tile[]::new)};
        }
        int gap=4,gridTop=y1+20,gridLeft=x1+6,gridWidth=x2-x1-12;
        int tileHeight=Math.max(18,Math.min(58,(y2-6-gridTop-gap*(rows.length-1))/rows.length));
        for(int r=0;r<rows.length;r++){
            var row=rows[r];int y=gridTop+r*(tileHeight+gap);
            int tileWidth=(gridWidth-gap*(row.length-1))/row.length;
            for(int i=0;i<row.length;i++){
                int x=gridLeft+i*(tileWidth+gap),w=i==row.length-1?gridLeft+gridWidth-x:tileWidth;
                tile(g,row[i],x,y,w,tileHeight);
            }
        }
    }
    private void tile(GuiGraphics g,Tile t,int x,int y,int w,int h){
        TacticalStyle.tile(g,x,y,w,h,TacticalStyle.TRACK,TacticalStyle.HAIRLINE);
        // The tile's colour: side bar, a tint fading down from the top, and the label; values stay ivory to read.
        g.fill(x,y,x+2,y+h,t.color());
        g.fillGradient(x+2,y+1,x+w-1,y+h-1,blend(TacticalStyle.TRACK,t.color(),.13f),TacticalStyle.TRACK);
        g.fill(x+2,y+h-2,x+w-1,y+h-1,blend(TacticalStyle.TRACK,t.color(),.35f));
        var label=text(t.label());var note=text(t.note());
        int labelWidth=font.width(label),noteWidth=t.note().isEmpty()?0:font.width(note);
        boolean showNote=noteWidth>0&&labelWidth+noteWidth+22<=w;
        Marquee.draw(g,font,label,x+8,y+5,showNote?labelWidth:w-14,blend(MUTED,t.color(),.75f),false);
        if(showNote)g.drawString(font,note,x+w-7-noteWidth,y+5,TacticalStyle.DIM,false);
        if(h<30){ // Too short for a large value: label left, value right on one line.
            var value=text(t.value()+t.unit());
            if(!showNote&&labelWidth+font.width(value)+22<=w)g.drawString(font,value,x+w-7-font.width(value),y+5,INK,false);
            return;
        }
        var value=text(t.value());var unit=text(t.unit());
        int valueWidth=font.width(value),unitWidth=t.unit().isEmpty()?0:font.width(unit)+3;
        float scale=Math.max(1,Math.min(2f,Math.min((h-20)/9f,(w-16-unitWidth)/(float)Math.max(1,valueWidth))));
        int baseline=y+h-6;
        g.pose().pushPose();g.pose().translate(x+8,baseline-8*scale,0);g.pose().scale(scale,scale,1);
        g.drawString(font,value,0,0,INK,false);g.pose().popPose();
        if(unitWidth>0)Marquee.draw(g,font,unit,x+8+valueWidth*scale+3,baseline-8,Math.max(1,w-16-Math.round(valueWidth*scale)-3),MUTED,false);
    }

    // ---- 무기 기록 ----
    private void weapons(GuiGraphics g){
        var d=stats.detail();
        int x1=left,x2=left+panelWidth,mid=(x1+x2)/2;
        weaponCard(g,0,"주무기",d==null?NO_PICKS:d.primary(),x1,mid-3);
        weaponCard(g,1,"보조무기",d==null?NO_PICKS:d.secondary(),mid+3,x2);
    }
    private void weaponCard(GuiGraphics g,int index,String title,MatchHistory.WeaponPicks picks,int x1,int x2){
        int y1=contentTop(),y2=contentBottom();
        card(g,x1,y1,x2,y2);
        cardHeader(g,x1,y1,x2,title,ACCENT,picks.matches()>0?picks.matches()+"경기 기준":"");
        if(picks.top().isEmpty()){
            Marquee.draw(g,font,text("무기 기록이 있는 경기가 없습니다."),x1+8,y1+26,x2-x1-16,MUTED,false);return;
        }
        // Most picked: name large, share below.
        var best=picks.top().get(0);
        int y=y1+22;
        g.drawString(font,text("모스트 픽"),x1+8,y,TacticalStyle.DIM,false);
        var name=text(best.name());float scale=Math.max(1,Math.min(1.6f,(x2-x1-16)/(float)Math.max(1,font.width(name))));
        g.pose().pushPose();g.pose().translate(x1+8,y+11,0);g.pose().scale(scale,scale,1);g.drawString(font,name,0,0,ACCENT,false);g.pose().popPose();
        g.drawString(font,text(best.picks()+"경기 · "+percent(best.picks(),picks.matches())),x1+8,y+13+Math.round(8*scale),MUTED,false);
        y+=28+Math.round(8*scale);
        // Top 5 with a share bar each.
        subheading(g,"모스트 픽 Top 5",x1,x2,y);y+=13;
        int countW=font.width(text("000경기 · 100.0%")),barRight=x2-10-countW-6,barLeft=Math.max(x1+90,barRight-90);
        for(int i=0;i<picks.top().size();i++){
            var w=picks.top().get(i);
            g.drawString(font,text(Integer.toString(i+1)),x1+8,y,i==0?ACCENT:TacticalStyle.DIM,false);
            Marquee.draw(g,font,text(w.name()),x1+20,y,Math.max(1,barLeft-6-x1-20),INK,false);
            TacticalStyle.goldGauge(g,barLeft,y,barRight-barLeft,8,w.picks()/(float)Math.max(1,picks.matches()),w.picks()/(float)Math.max(1,picks.matches()),false);
            var count=text(w.picks()+"경기 · "+percent(w.picks(),picks.matches()));
            g.drawString(font,count,x2-10-font.width(count),y,MUTED,false);
            y+=12;
        }
        y+=4;
        // Each map's top pick, most played maps first; scrolled with the mouse wheel when they do not fit.
        subheading(g,"맵별 모스트 픽 Top 1",x1,x2,y);y+=13;
        int rows=Math.max(1,(y2-6-y)/12);
        var maps=picks.maps();
        mapScroll[index]=Math.max(0,Math.min(mapScroll[index],Math.max(0,maps.size()-rows)));
        int half=(x2-x1-16)*2/5;
        for(int i=0;i<rows&&i+mapScroll[index]<maps.size();i++){
            var m=maps.get(i+mapScroll[index]);
            Marquee.draw(g,font,text(m.map()),x1+8,y,half-6,MUTED,false);
            var count=text(m.picks()+"/"+m.matches());
            g.drawString(font,count,x2-10-font.width(count),y,TacticalStyle.DIM,false);
            Marquee.draw(g,font,text(m.name()),x1+8+half,y,Math.max(1,x2-10-font.width(count)-6-x1-8-half),INK,false);
            y+=12;
        }
        if(maps.size()>rows){
            int view=rows*12,thumb=Math.max(8,view*rows/maps.size()),top=y2-6-view+(view-thumb)*mapScroll[index]/Math.max(1,maps.size()-rows);
            g.fill(x2-5,top,x2-3,top+thumb,ACCENT);
        }
    }
    private void subheading(GuiGraphics g,String label,int x1,int x2,int y){
        g.fill(x1+6,y+10,x2-6,y+11,TacticalStyle.HAIRLINE);
        g.drawString(font,text(label),x1+8,y,blend(MUTED,ACCENT,.6f),false);
    }
    private static String percent(int part,int whole){return whole<=0?"—":String.format(Locale.ROOT,"%.1f%%",part*100.0/whole);}
    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(!weaponTab)return false;
        int index=x<left+panelWidth/2.0?0:1;
        mapScroll[index]=Math.max(0,mapScroll[index]-(int)Math.signum(delta));
        return true;
    }
    @Override public boolean isPauseScreen(){return false;}
}
