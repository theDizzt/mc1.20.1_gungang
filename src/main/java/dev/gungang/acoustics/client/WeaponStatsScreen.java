package dev.gungang.acoustics.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import dev.gungang.acoustics.server.GungangNetwork;
import dev.gungang.acoustics.server.MatchHistory;

/**
 * Primary weapon pick and win rates per map, from the saved match results (server: {@link MatchHistory#weaponStats}).
 * Maps on the left ("전체 맵" first), the selected map's weapons on the right, sorted by pick rate or win rate.
 */
public final class WeaponStatsScreen extends ArenaScreen {
    @Override Component screenText(Component text){return Component.literal(text.getString()).withStyle(s->s.withFont(PlayerStatsScreen.STATS_FONT));}
    private Component text(String value){return screenText(Component.literal(value));}
    private static final int MAP_ROW=26,ROW=14,WIN=0xFF70B58E,LOSS=0xFFCC5544;
    private final Screen parent;
    private final String target;
    private List<MatchHistory.MapWeapons> maps;
    private int selected,mapScroll,weaponScroll,waited;
    private boolean byWinRate;
    private int left,top,panelWidth,bottom,listWidth;

    private WeaponStatsScreen(Screen parent,String target){super("GUNGANG / WEAPONS");this.parent=parent;this.target=target;}
    static void open(Screen parent,String target){
        var screen=new WeaponStatsScreen(parent,target);
        Minecraft.getInstance().setScreen(screen);
        screen.request();
    }
    /** The statistics packet; ignored unless this screen is still open. */
    static void receive(List<MatchHistory.MapWeapons> value){
        if(!(Minecraft.getInstance().screen instanceof WeaponStatsScreen screen))return;
        screen.maps=new ArrayList<>(value);
        screen.selected=Math.min(screen.selected,Math.max(0,screen.maps.size()-1));
    }
    private void request(){waited=0;GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action("matchHistory","weapons",target));}
    @Override public void tick(){
        // The server drops actions sent too close together; ask again if an answer never came.
        if(maps==null&&++waited>=12)request();
    }
    @Override protected void init(){
        left=left()+12;top=78;panelWidth=body()-24;bottom=height-56;
        listWidth=Math.max(150,Math.min(210,panelWidth/3));
        tabButton("픽률순",left+listWidth+8,58,60,16,!byWinRate,()->{byWinRate=false;weaponScroll=0;rebuildWidgets();});
        tabButton("승률순",left+listWidth+72,58,60,16,byWinRate,()->{byWinRate=true;weaponScroll=0;rebuildWidgets();});
        closeButton(left+panelWidth-80,height-48,80,22);
        button("← 경기 기록",left+panelWidth-80-6-96,height-48,96,22,true,MUTED,()->minecraft.setScreen(parent));
    }
    @Override public void onClose(){minecraft.setScreen(parent);}

    private MatchHistory.MapWeapons current(){return maps==null||maps.isEmpty()?null:maps.get(selected);}
    private List<MatchHistory.WeaponRow> rows(){
        var m=current();if(m==null)return List.of();
        var rows=new ArrayList<>(m.weapons());
        if(byWinRate)rows.sort(Comparator.comparingDouble((MatchHistory.WeaponRow r)->winRate(r)).reversed().thenComparing(Comparator.comparingInt(MatchHistory.WeaponRow::picks).reversed()));
        return rows;
    }
    private static double winRate(MatchHistory.WeaponRow r){return r.picks()==0?0:(double)r.wins()/r.picks();}
    private int mapTop(){return top+18;}
    private int mapRows(){return Math.max(1,(bottom-6-mapTop())/MAP_ROW);}
    private int maxMapScroll(){return maps==null?0:Math.max(0,maps.size()-mapRows());}
    private int detailLeft(){return left+listWidth+8;}
    private int tableTop(){return top+44;}
    private int weaponRows(){return Math.max(1,(bottom-6-tableTop())/ROW);}
    private int maxWeaponScroll(){return Math.max(0,rows().size()-weaponRows());}
    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(x<detailLeft())mapScroll=Math.max(0,Math.min(maxMapScroll(),mapScroll-(int)Math.signum(delta)*3));
        else weaponScroll=Math.max(0,Math.min(maxWeaponScroll(),weaponScroll-(int)Math.signum(delta)*3));
        return true;
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(super.mouseClicked(x,y,button))return true;
        if(maps==null||button!=0||x<left+4||x>=left+listWidth-6||y<mapTop())return false;
        int index=(int)(y-mapTop())/MAP_ROW;
        if(index>=mapRows())return false;
        index+=mapScroll;
        if(index<maps.size()){selected=index;weaponScroll=0;return true;}
        return false;
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partialTick){
        shell(g,maps==null?"맵별 무기 통계 · 불러오는 중...":"맵별 무기 통계 · 경기마다 가장 오래 든 주무기 기준");
        mapList(g,mouseX,mouseY);
        weapons(g);
        super.render(g,mouseX,mouseY,partialTick);
    }

    private void mapList(GuiGraphics g,int mouseX,int mouseY){
        int x1=left,x2=left+listWidth;
        card(g,x1,top,x2,bottom);
        cardHeader(g,x1,top,x2,"맵",ACCENT,maps==null?"":Math.max(0,maps.size()-1)+"개");
        if(maps==null){g.drawString(font,text("불러오는 중..."),x1+8,mapTop()+8,MUTED,false);return;}
        mapScroll=Math.min(mapScroll,maxMapScroll());
        for(int i=0;i<mapRows()&&i+mapScroll<maps.size();i++){
            int index=i+mapScroll;var m=maps.get(index);
            int y=mapTop()+i*MAP_ROW,rx1=x1+4,rx2=x2-7;
            boolean on=index==selected,hover=mouseX>=rx1&&mouseX<rx2&&mouseY>=y&&mouseY<y+MAP_ROW-2;
            g.fill(rx1,y,rx2,y+MAP_ROW-2,on?blend(TacticalStyle.TRACK,ACCENT,.16f):hover?blend(TacticalStyle.TRACK,INK,.05f):TacticalStyle.TRACK);
            if(on)TacticalStyle.frame(g,rx1,y,rx2-rx1,MAP_ROW-2,blend(PANEL,ACCENT,.7f));
            Marquee.draw(g,font,text(m.map().isEmpty()?"전체 맵":m.map()),rx1+6,y+4,Math.max(1,rx2-rx1-12),on?ACCENT:INK,false);
            g.drawString(font,text(m.matches()+"경기 · "+m.entries()+"명"),rx1+6,y+14,MUTED,false);
        }
        if(maxMapScroll()>0){
            int view=mapRows()*MAP_ROW,thumb=Math.max(10,view*mapRows()/maps.size());
            int y=mapTop()+(view-thumb)*mapScroll/maxMapScroll();
            g.fill(x2-5,y,x2-3,y+thumb,ACCENT);
        }
    }

    private void weapons(GuiGraphics g){
        int x1=detailLeft(),x2=left+panelWidth;
        card(g,x1,top,x2,bottom);
        TacticalStyle.band(g,x1,top,x2,3,ACCENT,PANEL);
        var m=current();
        if(m==null||m.weapons().isEmpty()){
            g.drawString(font,text(maps==null?"불러오는 중...":"무기 기록이 있는 경기가 없습니다. (이 기능 추가 이후 경기부터 집계됩니다)"),x1+10,top+12,MUTED,false);return;
        }
        Marquee.draw(g,font,text(m.map().isEmpty()?"전체 맵":m.map()),x1+10,top+10,Math.max(1,x2-x1-20),INK,false);
        g.drawString(font,text(m.matches()+"경기 · 참가 "+m.entries()+"명 · 무기 "+m.weapons().size()+"종"),x1+10,top+21,MUTED,false);
        // Columns, right to left: games, win rate, pick rate (with a bar); the name takes the rest.
        int gamesX=x2-10,winX=gamesX-44,barRight=winX-52,barLeft=Math.max(x1+150,barRight-110),pickX=barLeft-6;
        int hy=top+33;
        var gh=text("사용");var wh=text("승률");var ph=text("픽률");
        g.drawString(font,gh,gamesX-font.width(gh),hy,TacticalStyle.DIM,false);
        g.drawString(font,wh,winX-font.width(wh),hy,byWinRate?ACCENT:TacticalStyle.DIM,false);
        g.drawString(font,ph,pickX-font.width(ph),hy,byWinRate?TacticalStyle.DIM:ACCENT,false);
        g.drawString(font,text("무기"),x1+30,hy,TacticalStyle.DIM,false);
        var rows=rows();
        int most=rows.stream().mapToInt(MatchHistory.WeaponRow::picks).max().orElse(1);
        weaponScroll=Math.min(weaponScroll,maxWeaponScroll());
        for(int i=0;i<weaponRows()&&i+weaponScroll<rows.size();i++){
            int rank=i+weaponScroll;var r=rows.get(rank);
            int y=tableTop()+i*ROW;
            if(rank%2==0)g.fill(x1+6,y-2,x2-6,y+ROW-3,TacticalStyle.TRACK);
            g.drawString(font,text(Integer.toString(rank+1)),x1+10,y,TacticalStyle.DIM,false);
            Marquee.draw(g,font,text(r.name()),x1+30,y,Math.max(1,pickX-font.width(text("00.0%"))-8-x1-30),INK,false);
            double pick=m.entries()==0?0:(double)r.picks()/m.entries(),win=winRate(r);
            var pt=text(percent(pick));
            g.drawString(font,pt,pickX-font.width(pt),y,INK,false);
            g.fill(barLeft,y+2,barRight,y+6,blend(PANEL,INK,.08f));
            g.fill(barLeft,y+2,barLeft+Math.max(1,(barRight-barLeft)*r.picks()/Math.max(1,most)),y+6,ACCENT);
            var wt=text(percent(win));
            // Under five games a win rate says little: dimmed instead of coloured.
            int color=r.picks()<5?MUTED:win>.5?WIN:win<.5?LOSS:INK;
            g.drawString(font,wt,winX-font.width(wt),y,color,false);
            var gt=text(Integer.toString(r.picks()));
            g.drawString(font,gt,gamesX-font.width(gt),y,MUTED,false);
        }
        if(maxWeaponScroll()>0){
            int view=weaponRows()*ROW,thumb=Math.max(10,view*weaponRows()/rows.size());
            int y=tableTop()+(view-thumb)*weaponScroll/maxWeaponScroll();
            g.fill(x2-5,y,x2-3,y+thumb,ACCENT);
        }
    }
    private static String percent(double value){return String.format(Locale.ROOT,"%.1f%%",value*100);}
    @Override public boolean isPauseScreen(){return false;}
}
