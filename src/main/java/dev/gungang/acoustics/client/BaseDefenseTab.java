package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.BaseDefenseMatch;
import dev.gungang.acoustics.server.MapPreviewArea;
import dev.gungang.acoustics.server.MatchSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import java.util.Locale;

/**
 * 기지방어 TAB / result statistics: one defenders card (kills, deaths, assists, damage to enemies, healing) beside a
 * minimap with the towers (their colours, fallen ones grey), every defender (the viewer white) and the enemies.
 */
final class BaseDefenseTab {
    private static final int HEAD=28,COLS=13,ROW=18,FOOT=13;
    static boolean has(MatchSnapshot s){return s!=null&&s.defense()!=null&&s.defense().stats()!=null&&!s.defense().stats().isEmpty();}
    private static int capacity(int height){return Math.max(1,(height-HEAD-COLS-FOOT)/ROW);}
    static int pages(MatchSnapshot s,int height){return Math.max(1,(s.defense().stats().size()+capacity(height)-1)/capacity(height));}
    /** Statistics card; returns the page count. */
    static int table(GuiGraphics g,MatchSnapshot s,int x,int y,int width,int height,int requestedPage){
        var v=s.defense();var stats=v.stats();var mc=Minecraft.getInstance();var font=mc.font;
        int capacity=capacity(height),pages=pages(s,height),page=Math.max(0,Math.min(requestedPage,pages-1));
        int shown=Math.max(1,Math.min(capacity,stats.size()-page*capacity)),right=x+width,bottom=y+HEAD+COLS+shown*ROW+(pages>1?FOOT:4);
        int gold=TacticalStyle.GOLD;
        g.fill(right,y+2,right+2,bottom+2,0x40000000);g.fill(x+2,bottom,right,bottom+2,0x40000000);
        g.fillGradient(x,y,right,bottom,0xB01D1F18,0xB010110E);
        g.fillGradient(x,y,right,y+HEAD,(gold&0xFFFFFF)|0x50000000,(gold&0xFFFFFF)|0x08000000);
        g.fill(x,y,right,y+2,gold);
        g.drawString(font,HudText.gungang("DEFENDERS"),x+8,y+7,0xFFFFFFFF,false);
        long kills=stats.stream().mapToLong(BaseDefenseMatch.Stat::kills).sum();
        g.drawString(font,HudText.gungang(stats.size()+"명 · 처치 "+kills+" · ROUND "+v.wave()+"/"+v.waves()),x+8,y+17,TacticalStyle.MUTED,false);
        var money=HudText.gungang("$"+String.format(Locale.ROOT,"%,d",v.money()));
        g.pose().pushPose();g.pose().translate(right-8-font.width(money)*1.6f,y+7,0);g.pose().scale(1.6f,1.6f,1);
        g.drawString(font,money,0,0,0xFFFFD25A,false);g.pose().popPose();
        // Columns right-anchored; the name takes what is left.
        int heal=right-8,dmg=heal-50,assist=dmg-50,death=assist-24,kill=death-24,nameX=x+26,cy=y+HEAD;
        g.fill(x,cy,right,cy+COLS,0x30000000);g.fill(x,cy+COLS-1,right,cy+COLS,TacticalStyle.EDGE);
        g.drawString(font,"#",x+8,cy+3,TacticalStyle.DIM,false);
        g.drawString(font,HudText.gungang("플레이어"),nameX,cy+3,TacticalStyle.DIM,false);
        column(g,"K",kill,cy+3,TacticalStyle.DIM);column(g,"D",death,cy+3,TacticalStyle.DIM);column(g,"A",assist,cy+3,TacticalStyle.DIM);
        column(g,"DMG",dmg,cy+3,TacticalStyle.DIM);column(g,"HEAL",heal,cy+3,TacticalStyle.DIM);
        String self=mc.player==null?"":mc.player.getUUID().toString();
        for(int i=0;i<shown;i++){
            int index=page*capacity+i;if(index>=stats.size())break;
            var r=stats.get(index);int ry=cy+COLS+i*ROW;boolean me=r.id().equals(self);
            if(me)g.fill(x+1,ry,right-1,ry+ROW,0x40D0B75E);else if(i%2==1)g.fill(x+1,ry,right-1,ry+ROW,0x18FFFFFF);
            int text=r.dead()?TacticalStyle.DIM:me?0xFFFFFFFF:TacticalStyle.INK;
            g.drawString(font,String.valueOf(index+1),x+8,ry+5,TacticalStyle.DIM,false);
            String name=r.name()+(r.dead()?" ☠":"");
            Marquee.draw(g,font,name,nameX,ry+5,Math.max(10,kill-30-nameX),text,false);
            column(g,String.valueOf(r.kills()),kill,ry+5,text);column(g,String.valueOf(r.deaths()),death,ry+5,text);column(g,String.valueOf(r.assists()),assist,ry+5,text);
            column(g,String.format(Locale.ROOT,"%,d",Math.round(r.damage())),dmg,ry+5,text);
            column(g,String.format(Locale.ROOT,"%,d",Math.round(r.healing())),heal,ry+5,r.healing()>0?0xFF7BE08A:text);
        }
        if(pages>1)g.drawCenteredString(font,(page+1)+" / "+pages,x+width/2,bottom-FOOT+2,TacticalStyle.DIM);
        return pages;
    }
    private static void column(GuiGraphics g,String text,int right,int y,int color){
        var font=Minecraft.getInstance().font;var c=HudText.gungang(text);g.drawString(font,c,right-font.width(c),y,color,false);
    }
    /** Square minimap of the map's preview area (or a frame around towers, defenders and enemies). */
    static void minimap(GuiGraphics g,MatchSnapshot s,int x,int y,int size){
        var v=s.defense();if(v==null||size<40)return;
        double[] b=bounds(v);if(b==null)return;
        var mc=Minecraft.getInstance();var font=mc.font;
        double spanX=b[2]-b[0],spanZ=b[3]-b[1],scale=size/Math.max(spanX,spanZ);
        int w=(int)Math.round(spanX*scale),h=(int)Math.round(spanZ*scale),left=x+(size-w)/2,top=y+(size-h)/2;
        g.fill(left-2,top-13,left+w+2,top+h+2,0xC00B121C);g.fill(left-2,top+h+1,left+w+2,top+h+2,TacticalStyle.GOLD);
        g.drawString(font,HudText.gungang("미니맵"),left,top-11,0xFF9AAABD,false);
        background(g,v.mapId(),v.previewArea(),left,top,w,h);
        g.enableScissor(left,top,left+w,top+h);
        for(var e:v.enemies()==null?java.util.List.<BaseDefenseMatch.Enemy>of():v.enemies()){
            int px=sx(e.x(),b,left,scale),pz=sz(e.z(),b,top,scale),r=e.boss()?3:1;
            g.fill(px-r-1,pz-r-1,px+r+2,pz+r+2,0xFF000000);g.fill(px-r,pz-r,px+r+1,pz+r+1,0xFFFF4A4A);
        }
        for(var site:v.sites()){
            if(site.x()==0&&site.z()==0)continue;
            int px=sx(site.x(),b,left,scale),pz=sz(site.z(),b,top,scale);
            int color=site.health()>0?BaseDefenseHud.COLORS[Math.floorMod(site.index(),BaseDefenseHud.COLORS.length)]:0xFF6A6A6A;
            g.fill(px-5,pz-5,px+5,pz+5,0xFF000000);g.fill(px-4,pz-4,px+4,pz+4,color);
            outlined(g,String.valueOf((char)('A'+site.index())),px,pz-4);
        }
        String self=mc.player==null?"":mc.player.getUUID().toString();
        for(var m:v.players()==null?java.util.List.<BaseDefenseMatch.Marker>of():v.players()){
            int px=sx(m.x(),b,left,scale),pz=sz(m.z(),b,top,scale);boolean me=m.id().equals(self);
            int color=me?0xFFFFFFFF:0xFF5FC8E0;
            g.fill(px-3,pz-3,px+3,pz+3,0xFF000000);g.fill(px-2,pz-2,px+2,pz+2,color);
            double yaw=Math.toRadians(m.yaw());int dx=(int)Math.round(-Math.sin(yaw)*5),dz=(int)Math.round(Math.cos(yaw)*5);
            g.fill(px+dx-1,pz+dz-1,px+dx+1,pz+dz+1,color);
        }
        g.disableScissor();
    }
    private static double[] bounds(BaseDefenseMatch.View v){
        var a=v.previewArea();
        if(a!=null)return new double[]{a.minX(),a.minZ(),a.maxX()+1,a.maxZ()+1};
        double minX=Double.MAX_VALUE,minZ=Double.MAX_VALUE,maxX=-Double.MAX_VALUE,maxZ=-Double.MAX_VALUE;boolean any=false;
        for(var s:v.sites())if(s.x()!=0||s.z()!=0){minX=Math.min(minX,s.x());maxX=Math.max(maxX,s.x());minZ=Math.min(minZ,s.z());maxZ=Math.max(maxZ,s.z());any=true;}
        if(v.players()!=null)for(var m:v.players()){minX=Math.min(minX,m.x());maxX=Math.max(maxX,m.x());minZ=Math.min(minZ,m.z());maxZ=Math.max(maxZ,m.z());any=true;}
        if(!any)return null;
        double margin=24;return new double[]{minX-margin,minZ-margin,maxX+margin,maxZ+margin};
    }
    private static int sx(double x,double[] b,int left,double scale){return left+(int)Math.round((x-b[0])*scale);}
    private static int sz(double z,double[] b,int top,double scale){return top+(int)Math.round((z-b[1])*scale);}
    private static void outlined(GuiGraphics g,String text,int x,int y){
        var font=Minecraft.getInstance().font;int left=x-font.width(text)/2;
        for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)if(dx!=0||dy!=0)g.drawString(font,text,left+dx,y+dy,0xFF000000,false);
        g.drawString(font,text,left,y,0xFFFFFFFF,false);
    }
    /** The generated preview image's map region, as BombMinimap draws it, or a plain surface. */
    private static void background(GuiGraphics g,String mapId,MapPreviewArea a,int left,int top,int w,int h){
        var image=a==null||mapId==null||mapId.isEmpty()?null:PreviewCache.image(mapId);
        if(image==null||image.texture()==null){g.fill(left,top,left+w,top+h,0xFF1A222C);return;}
        int dx=a.maxX()-a.minX()+1,dz=a.maxZ()-a.minZ()+1;double scale=Math.min(1,256.0/Math.max(dx,dz));
        int width=Math.max(1,(int)Math.ceil(dx*scale)),height=Math.max(1,(int)Math.ceil(dz*scale)),unit=Math.max(2,(int)Math.ceil(256.0/Math.max(width,height)));
        g.blit(image.texture(),left,top,w,h,0,0,width*unit,height*unit,image.width(),image.height());
    }
    private BaseDefenseTab(){}
}
