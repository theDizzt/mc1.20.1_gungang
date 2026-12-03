package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import java.util.*;

/**
 * 기지방어 shop. Grid view (default, remembered for the session) or list view, switched by the two icons beside the
 * search box as in the weapon selection screen. A tile or row's price buys it; a facility also has a place button.
 */
public final class BaseDefenseShopScreen extends ArenaScreen {
    private BaseDefenseShop.View view;
    private String category="primary",query="";
    private int page,waitTicks,refresh;
    private EditBox search;
    private boolean pending;
    /** The row whose "봇" button was pressed: the bot picker is open for it. */
    private BaseDefenseShop.Row botFor;
    /** Grid view is the default; the list view is one click away and kept for the rest of the session. */
    private static boolean grid=true;
    private static final int VIEW_BUTTON=22,TOP=107,GAP=4,TILE_MIN=78;
    private BaseDefenseShopScreen(BaseDefenseShop.View view){super("기지방어 상점");this.view=view;}
    public static void receive(String json){
        var next=ServerFiles.GSON.fromJson(json,BaseDefenseShop.View.class);if(next==null)return;
        BaseDefensePlacement.receive(next);
        var mc=Minecraft.getInstance();
        if(!next.active()){if(mc.screen instanceof BaseDefenseShopScreen s&&s.view.session().equals(next.session()))mc.setScreen(null);return;}
        if(mc.screen instanceof BaseDefenseShopScreen s&&s.view.session().equals(next.session())){s.view=next;s.pending=false;s.waitTicks=0;s.rebuildWidgets();}
        else if(next.open())mc.setScreen(new BaseDefenseShopScreen(next));
    }
    private int areaLeft(){return left()+12;}
    private int areaWidth(){return body()-24;}
    private int areaBottom(){return height-54;}
    // ---- list view ----
    private int listCapacity(){return Math.max(1,(areaBottom()-TOP+2)/42);}
    // ---- grid view: square-ish tiles, as many columns as fit ----
    private int columns(){return Math.max(2,(areaWidth()+GAP)/(TILE_MIN+GAP));}
    private int tileWidth(){return (areaWidth()-GAP*(columns()-1))/columns();}
    private int tileHeight(){return Math.max(56,Math.min(tileWidth(),90));}
    private int gridRows(){return Math.max(1,(areaBottom()-TOP+GAP)/(tileHeight()+GAP));}
    private int capacity(){return modules()?moduleColumns()*moduleRows():grid?columns()*gridRows():listCapacity();}
    // ---- tower module tab: wide cards with level pips and the next / current effect, whatever the view toggle says ----
    private static final int MODULE_MIN=188,MODULE_H=50,BOT_MIN=176,BOT_H=46;
    private boolean modules(){return category.equals("upgrade");}
    private int moduleColumns(){return Math.max(1,Math.min(3,(areaWidth()+GAP)/(MODULE_MIN+GAP)));}
    private int moduleWidth(){return (areaWidth()-GAP*(moduleColumns()-1))/moduleColumns();}
    private int moduleRows(){return Math.max(1,(areaBottom()-TOP+GAP)/(MODULE_H+GAP));}
    private List<BaseDefenseShop.Row> rows(){String needle=query.toLowerCase(Locale.ROOT);return view.rows().stream().filter(r->(r.kind().equals(category)||category.equals("secondary")&&r.kind().equals("supply"))&&(r.name().toLowerCase(Locale.ROOT).contains(needle)||r.id().contains(needle))).toList();}
    // ---- scrolling list: one grid row (or list row) per wheel step, with a scrollbar instead of pages ----
    private int scroll;
    private int perRow(){return modules()?moduleColumns():grid?columns():1;}
    private int visibleRows(){return modules()?moduleRows():grid?gridRows():listCapacity();}
    private int totalRows(){return (rows().size()+perRow()-1)/perRow();}
    private int maxScroll(){return Math.max(0,totalRows()-visibleRows());}
    private void scrollTo(int next){next=Math.max(0,Math.min(maxScroll(),next));if(next!=scroll){scroll=next;rebuildWidgets();}}
    /**
     * Buying does not lock the shop: every click is its own purchase (the server checks money and limits each time),
     * so blocks, grenades and magazines can be bought in quick succession. Shift-click buys five at once.
     * Weapons, bought only once, still wait for the answer.
     */
    private void buy(BaseDefenseShop.Row row){
        if(weaponRow(row)){pending=true;waitTicks=0;BaseDefensePlacement.request("buy",row.kind(),row.id());rebuildWidgets();return;}
        int times=hasShiftDown()?5:1;
        for(int i=0;i<times;i++)BaseDefensePlacement.request("buy",row.kind(),row.id());
    }
    /** Buy / equip / equipped, under a primary's tile or row. */
    private void equipButton(BaseDefenseShop.Row row,int x,int y,int w,int h){
        if(row.equipped())button("장착 중",x,y,w,h,false,TacticalStyle.GOLD,()->{});
        else if(row.owned())button("장착",x,y,w,h,!pending,READY,()->{pending=true;waitTicks=0;BaseDefensePlacement.request("equip",row.kind(),row.id());rebuildWidgets();});
        else button(pending?"대기":"구매 $"+row.price(),x,y,w,h,!pending&&row.available(),ACCENT,()->buy(row));
    }
    /** Weapons are bought once and then equipped; supplies (blocks, grenades ...) can be bought again up to their limit. */
    /** Why a row cannot be bought right now ("" when it can), so a greyed-out button always says why. */
    private String blocked(BaseDefenseShop.Row row){
        if(row.available())return "";
        if(row.kind().equals("upgrade")&&row.owned())return "최대 레벨";
        if(weaponRow(row)&&row.owned())return row.equipped()?"장착 중":"보유 중 · 장착 버튼으로 착용";
        if(!taken(row).isEmpty())return taken(row)+" 님이 보유한 무기";
        if(view.wave()<row.unlock())return row.unlock()+"웨이브부터 구매 가능";
        if(!view.near())return "송신탑 12블록 안에서 살아 있을 때만 구매 가능";
        if(view.money()<row.price())return "팀 자금 부족 · $"+(row.price()-view.money())+" 더 필요";
        return "보유 한도 도달 또는 지금 살 수 없음";
    }
    private static boolean weaponRow(BaseDefenseShop.Row row){return row.kind().equals("primary")||row.kind().equals("secondary");}
    private List<BaseDefenseShop.BotView> bots(){return view.bots()==null?List.of():view.bots();}
    /** Weapons and supplies (not the default pistol or body armor) can go to a defending bot. */
    private boolean botTarget(BaseDefenseShop.Row row){
        return !bots().isEmpty()&&(weaponRow(row)||row.kind().equals("supply"))&&!row.id().equals("default")&&!row.id().equals("60");
    }
    private void botButton(BaseDefenseShop.Row row,int x,int y,int w,int h){
        button("봇",x,y,w,h,!pending,TacticalStyle.GOLD,()->{botFor=row;rebuildWidgets();});
    }
    /** The bot picker: the item on a header strip, then one card per defending bot; the choice buys (or hands over) the item. */
    private static final int PICK_TOP=TOP+50;
    private int botColumns(){return Math.max(1,Math.min(3,(areaWidth()+GAP)/(BOT_MIN+GAP)));}
    private void initBotPicker(int l,int w){
        button("취소",l+w-74,TOP+8,66,18,true,MUTED,()->{botFor=null;rebuildWidgets();});
        int cols=botColumns(),cw=(w-GAP*(cols-1))/cols,i=0;
        for(var bot:bots()){
            int x=l+(i%cols)*(cw+GAP),y=PICK_TOP+(i/cols)*(BOT_H+GAP);
            if(y+BOT_H>areaBottom())break;
            var card=new BotCard(x,y,cw,BOT_H,bot,botFor);card.active=!pending;addRenderableWidget(card);i++;
        }
    }
    private void place(BaseDefenseShop.Row row){BaseDefensePlacement.select(row.id());minecraft.setScreen(null);}
    @Override protected void init(){
        boolean focused=search!=null&&search.isFocused();int l=areaLeft(),w=areaWidth();
        String[] keys={"primary","secondary","ammo","upgrade","receipt"},names={"주무기","보조무기","탄약","송신탑 모듈","영수증"};
        for(int i=0;i<keys.length;i++){String key=keys[i];tabButton(names[i],l+i*(w/keys.length),58,w/keys.length-3,20,category.equals(key),()->{category=key;page=0;scroll=0;rebuildWidgets();});}
        if(receipt()){closeButton(l+w-67,82,67,18);initReceipt(l,w);return;}
        int toggles=modules()?-6:VIEW_BUTTON*2+4;
        search=new TacticalEditBox(font,l,82,w-72-toggles-6,18,Component.literal("이름 / ID 검색"));search.setMaxLength(64);search.setValue(query);
        search.setResponder(value->{query=value;scroll=0;rebuildWidgets();});addRenderableWidget(search);if(focused)setFocused(search);
        int toggleX=l+w-72-toggles;
        if(!modules())button(Component.empty(),toggleX,82,VIEW_BUTTON,18,true,grid?MUTED:ACCENT,()->{grid=false;scroll=0;rebuildWidgets();});
        if(!modules())button(Component.empty(),toggleX+VIEW_BUTTON+4,82,VIEW_BUTTON,18,true,grid?ACCENT:MUTED,()->{grid=true;scroll=0;rebuildWidgets();});
        closeButton(l+w-67,82,67,18);
        if(botFor!=null&&!bots().isEmpty()){initBotPicker(l,w);return;}
        botFor=null;
        var rows=rows();scroll=Math.min(scroll,maxScroll());
        int capacity=capacity(),first=scroll*perRow();
        for(int i=0;i<capacity&&first+i<rows.size();i++){
            var row=rows.get(first+i);
            if(modules()){
                int cols=moduleColumns(),cw=moduleWidth(),x=l+(i%cols)*(cw+GAP),y=TOP+(i/cols)*(MODULE_H+GAP);
                var card=new ModuleCard(x,y,cw,MODULE_H,row);card.active=!pending&&row.available();addRenderableWidget(card);
            }else if(grid){
                int cols=columns(),x=l+(i%cols)*(tileWidth()+GAP),y=TOP+(i/cols)*(tileHeight()+GAP);
                boolean facility=row.kind().equals("facility")||row.kind().equals("supply"),weapon=row.kind().equals("primary")||row.kind().equals("secondary");
                var tile=new Tile(x,y,tileWidth(),facility||weapon?tileHeight()-18:tileHeight(),row);
                tile.active=!pending&&row.available()&&!(weapon&&row.owned());addRenderableWidget(tile);
                // Primaries: the price buys (into the owned list), the button under the tile puts an owned one in hand.
                int spare=botTarget(row)?24:0;
                if(spare>0)botButton(row,x+tileWidth()-22,y+tileHeight()-16,22,16);
                if(weapon)equipButton(row,x,y+tileHeight()-16,tileWidth()-spare,16);
                if(facility)button((row.kind().equals("supply")?"장착 (":"배치 (")+row.stock()+")",x,y+tileHeight()-16,tileWidth()-spare,16,!pending&&row.stock()>0&&!row.id().equals("60"),READY,()->{if(row.kind().equals("supply"))BaseDefensePlacement.request("equip","supply",row.id());else place(row);});
            }else{
                int y=TOP+i*42;
                button(pending?"대기":row.owned()&&(row.kind().equals("primary")||row.kind().equals("secondary"))?"보유":"$"+row.price(),l+w-70,y+3,70,18,!pending&&row.available()&&!(weaponRow(row)&&row.owned()),ACCENT,()->buy(row));
                if(row.kind().equals("primary")||row.kind().equals("secondary"))equipButton(row,l+w-70,y+23,70,16);
                if(row.kind().equals("facility")||row.kind().equals("supply"))button((row.kind().equals("supply")?"장착 (":"배치 (")+row.stock()+")",l+w-70,y+23,70,16,!pending&&row.stock()>0&&!row.id().equals("60"),READY,()->{if(row.kind().equals("supply"))BaseDefensePlacement.request("equip","supply",row.id());else place(row);});
                if(botTarget(row))botButton(row,l+w-98,y+23,26,16);
            }
        }
    }
    @Override public void tick(){
        super.tick();if(search!=null)search.tick();
        if(pending&&++waitTicks>80){pending=false;rebuildWidgets();}
        if(++refresh>=40&&!pending){refresh=0;BaseDefensePlacement.request("refresh","","");}
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(receipt()){int next=Math.max(0,Math.min(receiptPages()-1,page+(delta<0?1:-1)));if(next!=page){page=next;rebuildWidgets();}return true;}
        scrollTo(scroll+(delta<0?1:-1));return true;
    }
    private static String taken(BaseDefenseShop.Row row){return row.takenBy()==null?"":row.takenBy();}
    private String status(BaseDefenseShop.Row row){return row.kind().equals("upgrade")&&row.id().startsWith("module:")?(row.owned()?"MAX":row.stock()>0?"Lv."+row.stock():""):view.wave()<row.unlock()?"W"+row.unlock()+" 해금":row.equipped()?"장착 중":row.owned()?"보유":!taken(row).isEmpty()?"선점됨":"";}
    // ---- receipt tab: purchases (newest first) on the left, totals and the items spent on most on the right ----
    private boolean receipt(){return category.equals("receipt");}
    private static final int RECEIPT_ROW=13;
    private int receiptCapacity(){return Math.max(1,(areaBottom()-TOP)/RECEIPT_ROW-1);}
    private int receiptPages(){var r=view.receipt();int n=r==null?0:r.entries().size();return Math.max(1,(n+receiptCapacity()-1)/receiptCapacity());}
    private void initReceipt(int l,int w){
        page=Math.min(page,receiptPages()-1);
        button("‹",l,height-48,28,18,page>0,MUTED,()->{page--;rebuildWidgets();});
        button("›",l+w-28,height-48,28,18,page+1<receiptPages(),MUTED,()->{page++;rebuildWidgets();});
    }
    private static String money(long value){return "$"+String.format(Locale.ROOT,"%,d",value);}
    private void renderReceipt(GuiGraphics g,int l,int w){
        var r=view.receipt();
        int listW=Math.round(w*.62f),sideX=l+listW+10,sideW=w-listW-10,itemX=l+44+Math.round(listW*.28f);
        g.fill(l,TOP-2,l+listW,areaBottom(),0xFF191C16);
        g.drawString(font,HudText.gungang("시간"),l+5,TOP+1,DIM,false);
        g.drawString(font,HudText.gungang("구매자"),l+44,TOP+1,DIM,false);
        g.drawString(font,HudText.gungang("품목"),itemX,TOP+1,DIM,false);
        var amount=HudText.gungang("금액");g.drawString(font,amount,l+listW-5-font.width(amount),TOP+1,DIM,false);
        g.fill(l+4,TOP+11,l+listW-4,TOP+12,0x6655564C);
        if(r==null||r.entries().isEmpty())g.drawString(font,HudText.gungang("아직 구매 기록이 없습니다."),l+5,TOP+16,MUTED,false);
        else{
            int cap=receiptCapacity();
            for(int i=0;i<cap&&page*cap+i<r.entries().size();i++){
                var e=r.entries().get(page*cap+i);int y=TOP+15+i*RECEIPT_ROW;
                if(i%2==1)g.fill(l,y-2,l+listW,y+RECEIPT_ROW-2,0xFF1E211A);
                g.drawString(font,HudText.gungang(e.time()),l+5,y,MUTED,false);
                g.drawString(font,HudText.gungang(HudText.fitGungang(e.player(),itemX-l-48)),l+44,y,INK,false);
                var price=HudText.gungang("-"+money(e.price()));
                g.drawString(font,price,l+listW-5-font.width(price),y,0xFFE07A5F,false);
                String item=e.item()+(e.count()>1?" ×"+e.count():"");
                g.drawString(font,HudText.gungang(HudText.fitGungang(item,Math.max(1,l+listW-10-font.width(price)-itemX))),itemX,y,INK,false);
            }
        }
        g.drawCenteredString(font,(page+1)+" / "+receiptPages(),l+listW/2,height-44,MUTED);
        g.fill(sideX,TOP-2,sideX+sideW,areaBottom(),0xFF191C16);
        int y=TOP+2;
        long earned=r==null?0:r.earned(),spent=r==null?0:r.spent();
        y=summary(g,sideX,sideW,y,"총 수입",money(earned),READY);
        y=summary(g,sideX,sideW,y,"총 지출",money(spent),0xFFE07A5F);
        y=summary(g,sideX,sideW,y,"현재 팀 자금",money(view.money()),0xFFFFD25A);
        g.fill(sideX+4,y+2,sideX+sideW-4,y+3,0x6655564C);y+=8;
        g.drawString(font,HudText.gungang("지출 상위 품목"),sideX+5,y,ACCENT,false);y+=13;
        if(r==null||r.top().isEmpty())g.drawString(font,HudText.gungang("-"),sideX+5,y,MUTED,false);
        else{
            long most=Math.max(1,r.top().get(0).spent());int rank=1;
            for(var t:r.top()){
                var cost=HudText.gungang(money(t.spent()));
                g.drawString(font,HudText.gungang(HudText.fitGungang(rank+". "+t.item()+" ×"+t.count(),Math.max(1,sideW-14-font.width(cost)))),sideX+5,y,INK,false);
                g.drawString(font,cost,sideX+sideW-5-font.width(cost),y,MUTED,false);
                int bar=Math.round((sideW-10)*t.spent()/(float)most);
                g.fill(sideX+5,y+10,sideX+sideW-5,y+12,0xFF23241D);g.fill(sideX+5,y+10,sideX+5+bar,y+12,ACCENT);
                y+=18;rank++;if(y>areaBottom()-14)break;
            }
        }
    }
    private int summary(GuiGraphics g,int x,int w,int y,String label,String value,int color){
        g.drawString(font,HudText.gungang(label),x+5,y,MUTED,false);
        var v=HudText.gungang(value);g.pose().pushPose();g.pose().translate(x+w-5-font.width(v)*1.3f,y-1,0);g.pose().scale(1.3f,1.3f,1);
        g.drawString(font,v,0,0,color,false);g.pose().popPose();
        return y+16;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        shell(g,"팀 자금 $"+view.money()+" · 웨이브 "+view.wave()+"/"+BaseDefenseMatch.WAVES+" · "+(view.near()?"구매 가능":"구매: 기지 반경 12블록으로 이동"));
        int l=areaLeft(),w=areaWidth();
        if(receipt()){renderReceipt(g,l,w);super.render(g,mx,my,partial);return;}
        if(botFor!=null&&!bots().isEmpty()){renderBotHeader(g,l,w);super.render(g,mx,my,partial);return;}
        // Out of range (or dead): every buy button is off, so say so above the list instead of leaving them grey.
        if(!view.near()){
            g.fill(l,areaBottom()+4,l+w,areaBottom()+15,0xC05A1414);
            g.drawCenteredString(font,"송신탑 12블록 밖이거나 사망 상태입니다 · 송신탑 근처에서 구매할 수 있습니다",l+w/2,areaBottom()+6,0xFFFFB0A0);
        }
        if(!grid&&!modules()){
            var rows=rows();int capacity=capacity();
            for(int i=0;i<capacity&&scroll+i<rows.size();i++){
                var row=rows.get(scroll+i);int y=TOP+i*42;
                g.fill(l,y,l+w,y+40,i%2==0?0xFF20231B:0xFF191C16);
                String suffix=status(row).isEmpty()?"":" · "+status(row)+(taken(row).isEmpty()?"":" ("+taken(row)+")");
                g.drawString(font,font.plainSubstrByWidth(row.name()+suffix,w-83),l+6,y+5,view.wave()<row.unlock()?MUTED:INK,false);
                String why=blocked(row);boolean info=why.isEmpty()||why.startsWith("장착")||why.startsWith("보유");
                g.drawString(font,font.plainSubstrByWidth(info?row.description():"· "+why,w-83),l+6,y+23,info?MUTED:0xFFE07A5F,false);
            }
        }
        // Scrollbar at the list's right edge.
        if(maxScroll()>0){
            int top=TOP,track=areaBottom()-TOP,total=totalRows(),thumb=Math.max(12,track*visibleRows()/Math.max(1,total)),ty=top+(track-thumb)*scroll/maxScroll();
            g.fill(l+w+4,top,l+w+6,top+track,TacticalStyle.TRACK);TacticalStyle.round(g,l+w+3,ty,4,thumb,ACCENT);
        }
        // The server supplies the mission list when there is no purchase result to show.
        if(!view.message().isEmpty()){
            g.pose().pushPose();g.pose().translate(l,height-24,0);
            Marquee.draw(g,font,HudText.gungang(view.message()),0,0,w,ACCENT,false);
            g.pose().popPose();
        }
        super.render(g,mx,my,partial);
        if(!modules())viewIcons(g,l+w-72-VIEW_BUTTON*2-4);
    }
    /** Bot picker header: the item's icon and name, what it costs, and which slot it fills. */
    private void renderBotHeader(GuiGraphics g,int l,int w){
        var row=botFor;
        TacticalStyle.surface(g,l,TOP-2,w,36,0xFF23251C,0xFF181912,BORDER);
        g.fill(l+1,TOP-1,l+3,TOP+33,ACCENT);
        TacticalStyle.round(g,l+8,TOP+3,26,26,0xFF0F100C);
        var stack=stack(row);
        if(stack!=null&&!stack.isEmpty())g.renderItem(stack,l+13,TOP+8);
        int tx=l+42,room=Math.max(1,w-42-84);
        var label=HudText.gungang("봇에게 배정");
        g.drawString(font,label,tx,TOP+4,ACCENT,false);
        Marquee.draw(g,font,HudText.gungang(row.name()),tx+font.width(label)+8,TOP+4,Math.max(1,room-font.width(label)-8),INK,false);
        boolean free=weaponRow(row)&&row.owned(),poor=!free&&view.money()<row.price();
        String slot=row.kind().equals("primary")?"주무기 슬롯":"보조 슬롯";
        String cost=free?"보유한 무기 · 무료 전달":"팀 자금 $"+String.format(Locale.ROOT,"%,d",row.price())+" 사용"+(poor?" · 자금 부족":"");
        g.drawString(font,HudText.gungang(slot+" · "+cost),tx,TOP+18,free?READY:poor?0xFFE07A5F:MUTED,false);
        g.drawString(font,HudText.gungang("받을 봇을 선택하세요 · "+bots().size()+"명"),l+2,PICK_TOP-11,DIM,false);
    }
    /** List icon (three bars) and grid icon (2×2 squares) over the two view buttons, as in the weapon selection. */
    private void viewIcons(GuiGraphics g,int x){
        int listX=x+6,gridX=x+VIEW_BUTTON+4+7,top=82+4;
        int listColor=grid?MUTED:ACCENT,gridColor=grid?ACCENT:MUTED;
        g.pose().pushPose();g.pose().translate(0,0,400);
        for(int i=0;i<3;i++){g.fill(listX,top+i*4,listX+2,top+i*4+2,listColor);g.fill(listX+3,top+i*4,listX+10,top+i*4+2,listColor);}
        for(int i=0;i<2;i++)for(int j=0;j<2;j++)g.fill(gridX+i*6,top+j*6-1,gridX+i*6+4,top+j*6+3,gridColor);
        g.pose().popPose();
    }
    /** Grid tile: the weapon (or a kind mark), price at the top right, name over a dark strip at the bottom. Click buys. */
    private final class Tile extends Button {
        private final BaseDefenseShop.Row row;
        Tile(int x,int y,int w,int h,BaseDefenseShop.Row row){
            super(x,y,w,h,Component.literal(row.name()),b->buy(row),DEFAULT_NARRATION);this.row=row;
            String why=blocked(row);
            setTooltip(Tooltip.create(Component.literal(row.name()+(row.description().isEmpty()?"":"\n"+row.description())+(why.isEmpty()?"":"\n· "+why))));
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=width,h=height;boolean hover=isHoveredOrFocused()&&active;
            boolean locked=view.wave()<row.unlock();
            TacticalStyle.round(g,x,y,w,h,0xFF1A1B15);
            g.fillGradient(x+1,y+1,x+w-1,y+h-1,hover?0xFF2E3024:0xFF24261D,0xFF11120E);
            icon(g,x,y,w,h-10);
            g.pose().pushPose();g.pose().translate(0,0,300);
            int edge=row.owned()?TacticalStyle.GOLD:hover?ACCENT:0;
            if(edge!=0){g.fill(x,y,x+w,y+1,edge);g.fill(x,y+h-1,x+w,y+h,edge);g.fill(x,y,x+1,y+h,edge);g.fill(x+w-1,y,x+w,y+h,edge);}
            var price=HudText.gungang(pending?"대기":"$"+row.price());
            g.drawString(font,price,x+w-3-font.width(price),y+3,row.available()&&!pending?0xFFFFD25A:DIM,false);
            String state=status(row);if(!state.isEmpty()&&taken(row).isEmpty())g.drawString(font,HudText.gungang(state),x+3,y+3,locked?0xFFE07A5F:TacticalStyle.GOLD,false);
            if(row.kind().equals("facility")&&row.stock()>0){var stock=HudText.gungang("x"+row.stock());g.drawString(font,stock,x+w-3-font.width(stock),y+13,READY,false);}
            g.fill(x+1,y+h-11,x+w-1,y+h-1,0x99000000);
            var name=HudText.gungang(HudText.fitGungang(row.name(),w-6));
            g.drawString(font,name,x+3,y+h-10,locked?MUTED:row.owned()?TacticalStyle.GOLD:INK,false);
            if(locked||!row.available()&&!row.owned())g.fill(x+1,y+1,x+w-1,y+h-11,0x70101418);
            // A teammate already holds this weapon: red frame and a tag with the holder, as in the weapon selection.
            if(!taken(row).isEmpty()&&!row.owned()){
                int red=0xFFB83A3A;g.fill(x,y,x+w,y+1,red);g.fill(x,y+h-1,x+w,y+h,red);g.fill(x,y,x+1,y+h,red);g.fill(x+w-1,y,x+w,y+h,red);
                int mid=y+(h-11)/2;g.fill(x+1,mid-6,x+w-1,mid+14,0xCC5A1414);
                g.drawCenteredString(font,"선점됨",x+w/2,mid-4,0xFFFF8A8A);
                var who=HudText.gungang(HudText.fitGungang(taken(row),w-6));g.drawString(font,who,x+(w-font.width(who))/2,mid+5,0xFFFFC4C4,false);
            }
            g.pose().popPose();
        }
        /** Weapons show their item (fetched as in the weapon selection); other kinds a large mark. */
        private void icon(GuiGraphics g,int x,int y,int w,int h){
            boolean weapon=row.kind().equals("primary")||row.kind().equals("secondary")||row.kind().equals("supply");
            var stack=stack(row);
            if(stack!=null&&!stack.isEmpty()){
                float scale=Math.max(1,Math.min((w-8)/16f,(h-14)/16f));
                g.pose().pushPose();g.pose().translate(x+w/2f-8*scale,y+6+(h-6)/2f-8*scale,0);g.pose().scale(scale,scale,1);
                g.renderItem(stack,0,0);g.pose().popPose();return;
            }
            String mark=switch(row.kind()){case "ammo"->"AMMO";case "facility"->"BUILD";case "upgrade"->row.id().startsWith("module:")&&row.name().startsWith("[")&&row.name().length()>3?row.name().substring(1,3):"FIX";default->weapon?"…":"?";};
            var text=HudText.gungang(mark);
            g.pose().pushPose();float scale=1.6f;g.pose().translate(x+w/2f-font.width(text)*scale/2,y+h/2f-2,0);g.pose().scale(scale,scale,1);
            g.drawString(font,text,0,0,0xFF8C8A78,false);g.pose().popPose();
        }
    }
    /** The item a weapon or supply row stands for (fetched as in the weapon selection), or null for other kinds. */
    private net.minecraft.world.item.ItemStack stack(BaseDefenseShop.Row row){
        boolean weapon=weaponRow(row)||row.kind().equals("supply");
        if(row.kind().equals("supply")&&row.id().equals("60"))return new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
        if(row.kind().equals("supply")&&row.id().equals("61"))return new net.minecraft.world.item.ItemStack(GadgetItems.DEFENSE_BLOCK.get());
        // The default row (laser pistol, a sub-weapon entry) is previewed from the secondary catalog in either tab.
        return weapon?PreviewCache.item(row.id().equals("default")?"82":row.id(),row.kind().equals("primary")&&!row.id().equals("default")):null;
    }
    private static void outline(GuiGraphics g,int x,int y,int w,int h,int color){
        g.fill(x,y,x+w,y+1,color);g.fill(x,y+h-1,x+w,y+h,color);g.fill(x,y,x+1,y+h,color);g.fill(x+w-1,y,x+w,y+h,color);
    }
    private static final java.util.regex.Pattern MODULE_NAME=java.util.regex.Pattern.compile("^\\[(\\d+)\\]\\s*(.*?)\\s*Lv\\.(\\d+)/(\\d+)$");
    private static final String BLACKOUT="정전 중 · 전력 복구 후 효과 적용 · ";
    /**
     * Tower module card: number badge and name, price (or MAX) at the top right, one pip per level, then the next
     * level's effect and the current one. The server sends the name as "[NN] name Lv.a/b" and the description as
     * "다음 Lv.n: effect · 현재: effect" (or "최대 레벨 · ..."), so they are split apart here. A row that is not a module
     * (the emergency repair) keeps its name and whole description. Click buys the next level.
     */
    private final class ModuleCard extends Button {
        private final BaseDefenseShop.Row row;
        private final String number,title,next,current;
        private final int level,max;
        private final boolean blackout;
        /** Module art from assets/gungang/textures/gui/module/&lt;id&gt;.png; null for the repair row. */
        private final net.minecraft.resources.ResourceLocation icon;
        ModuleCard(int x,int y,int w,int h,BaseDefenseShop.Row row){
            super(x,y,w,h,Component.literal(row.name()),b->buy(row),DEFAULT_NARRATION);this.row=row;
            String why=blocked(row);
            setTooltip(Tooltip.create(Component.literal(row.name()+(row.description().isEmpty()?"":"\n"+row.description())+(why.isEmpty()?"":"\n· "+why))));
            var m=MODULE_NAME.matcher(row.name());
            String text=row.description();blackout=text.startsWith(BLACKOUT);if(blackout)text=text.substring(BLACKOUT.length());
            if(row.id().startsWith("module:")&&m.matches()){
                number=m.group(1);title=m.group(2);level=Integer.parseInt(m.group(3));max=Math.max(1,Integer.parseInt(m.group(4)));
                int cut=text.lastIndexOf(" · ");
                String head=cut<0?text:text.substring(0,cut),tail=cut<0?"":text.substring(cut+3);
                next=head.startsWith("최대 레벨")?"":head.replaceFirst("^다음 Lv\\.\\d+:\\s*","");
                current=tail.replaceFirst("^현재:\\s*","");
            }else{number="FIX";title=row.name();level=0;max=0;next=text;current="";}
            var art=new net.minecraft.resources.ResourceLocation("gungang","textures/gui/module/"+row.id().substring(row.id().indexOf(':')+1)+".png");
            icon=max>0&&Minecraft.getInstance().getResourceManager().getResource(art).isPresent()?art:null;
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=width,h=height;boolean hover=isHovered()&&active,maxed=max>0&&level>=max;
            int edge=maxed?blend(BORDER,TacticalStyle.GOLD,.7f):hover?ACCENT:BORDER;
            TacticalStyle.surface(g,x,y,w,h,hover?0xFF2A2C21:0xFF22241B,0xFF15160F,edge);
            if(maxed)g.fill(x+2,y+1,x+w-2,y+2,TacticalStyle.GOLD);
            // Icon well on the left (module art, or a FIX mark), with the shop number on its corner.
            int is=h-8;
            TacticalStyle.round(g,x+4,y+4,is,is,0xFF0E0F0B);
            if(icon!=null){
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                // Not yet bought: the art is dimmed so owned modules stand out.
                float shade=level>0||max==0?1f:.55f;
                g.setColor(shade,shade,shade,1f);
                g.blit(icon,x+6,y+6,is-4,is-4,0,0,128,128,128,128);
                g.setColor(1f,1f,1f,1f);
                com.mojang.blaze3d.systems.RenderSystem.disableBlend();
            }else{var fix=HudText.gungang(number);g.drawString(font,fix,x+4+(is-font.width(fix))/2,y+4+is/2-4,0xFFE07A5F,false);}
            int badgeColor=maxed?TacticalStyle.GOLD:level>0?ACCENT:DIM;
            if(icon!=null){
                var badge=HudText.gungang(number);int bw=font.width(badge)+4;
                TacticalStyle.round(g,x+3,y+3,bw,10,blend(PANEL,badgeColor,maxed?.9f:.45f));
                g.drawString(font,badge,x+5,y+4,maxed?0xFF1A1B15:INK,false);
            }
            x+=is+6;w-=is+6;
            int bw=-5;
            var price=HudText.gungang(maxed?"MAX":pending?"대기":"$"+String.format(Locale.ROOT,"%,d",row.price()));
            int priceColor=maxed?TacticalStyle.GOLD:row.available()&&!pending?0xFFFFD25A:view.money()<row.price()?0xFFE07A5F:DIM;
            int pw=font.width(price);
            g.drawString(font,price,x+w-6-pw,y+6,priceColor,false);
            int nameX=x+5+bw+5;
            Marquee.draw(g,font,HudText.gungang(title),nameX,y+6,Math.max(1,x+w-6-pw-6-nameX),maxed?TacticalStyle.GOLD:INK,false);
            int labelW=Math.max(font.width(HudText.gungang("다음")),font.width(HudText.gungang("현재")))+6;
            if(max==0){
                // Not a module (emergency repair): its description over two lines' worth of room.
                Marquee.draw(g,font,HudText.gungang(next),x+6,y+20,w-12,MUTED,false);
                if(!row.available()){String why=blocked(row);Marquee.draw(g,font,HudText.gungang(why),x+6,y+h-11,w-12,0xFFE07A5F,false);}
            }else{
                // Level pips: owned levels lit, the next one outlined on hover.
                int line=y+19;
                var lv=HudText.gungang("Lv."+level+"/"+max);int lw=font.width(lv);
                g.drawString(font,lv,x+6,line,level>0?ACCENT:DIM,false);
                int tagW=blackout?font.width("정전")+12:0,px=x+6+lw+6,room=x+w-6-tagW-px,pip=Math.max(4,(room-(max-1)*2)/max);
                for(int i=0;i<max;i++){
                    int sx=px+i*(pip+2);
                    if(i<level)TacticalStyle.round(g,sx,line+1,pip,5,maxed?TacticalStyle.GOLD:ACCENT);
                    else{TacticalStyle.round(g,sx,line+1,pip,5,TacticalStyle.TRACK);if(i==level&&hover)outline(g,sx,line+1,pip,5,ACCENT);}
                }
                if(blackout)badge(g,"정전",x+w-6-tagW+4,line-1,0xFFE07A5F);
                // Next and current effect.
                if(maxed)g.drawString(font,HudText.gungang("최대 레벨 달성"),x+6,y+h-22,TacticalStyle.GOLD,false);
                else{
                    g.drawString(font,HudText.gungang("다음"),x+6,y+h-22,ACCENT,false);
                    Marquee.draw(g,font,HudText.gungang(next),x+6+labelW,y+h-22,Math.max(1,w-12-labelW),INK,false);
                }
                g.drawString(font,HudText.gungang("현재"),x+6,y+h-11,DIM,false);
                Marquee.draw(g,font,HudText.gungang(current.isEmpty()?"미설치":current),x+6+labelW,y+h-11,Math.max(1,w-12-labelW),level>0?MUTED:DIM,false);
            }
            if(!active&&!maxed)g.fill(getX()+1,y+1,getX()+width-1,y+h-1,0x38000000);
        }
    }
    /** Bot picker card: name and state, the two slots, and the slot the chosen item fills marked "now → item". */
    private final class BotCard extends Button {
        private final BaseDefenseShop.BotView bot;
        private final BaseDefenseShop.Row row;
        BotCard(int x,int y,int w,int h,BaseDefenseShop.BotView bot,BaseDefenseShop.Row row){
            super(x,y,w,h,Component.literal(bot.name()),b->{BaseDefensePlacement.request("bot",row.kind(),row.id()+"@"+bot.slot());botFor=null;rebuildWidgets();},DEFAULT_NARRATION);
            this.bot=bot;this.row=row;
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=width,h=height;boolean hover=isHovered()&&active;
            int state=bot.alive()?READY:0xFFE07A5F;
            TacticalStyle.surface(g,x,y,w,h,hover?0xFF2A2C21:0xFF22241B,0xFF15160F,hover?ACCENT:BORDER);
            g.fill(x+1,y+2,x+3,y+h-2,state);
            String tag=bot.alive()?"전투 중":"사망";int tw=font.width(tag)+8;
            badge(g,tag,x+w-6-tw,y+4,state);
            Marquee.draw(g,font,HudText.gungang(bot.name()),x+8,y+6,Math.max(1,w-20-tw),bot.alive()?INK:MUTED,false);
            boolean primary=row.kind().equals("primary");
            String second=bot.secondary().isEmpty()?"":bot.secondary()+(bot.stock()>0?" x"+bot.stock():"");
            slot(g,x,y+20,w,"주",bot.primary(),primary,hover);
            slot(g,x,y+32,w,"보조",second,!primary,hover);
            if(!active)g.fill(x+1,y+1,x+w-1,y+h-1,0x38000000);
        }
        /** One slot line; the target slot gets a tinted band and "now → item". */
        private void slot(GuiGraphics g,int x,int y,int w,String label,String now,boolean target,boolean hover){
            if(target)g.fill(x+5,y-2,x+w-5,y+10,blend(PANEL,ACCENT,hover?.3f:.15f));
            var l=HudText.gungang(label);int lx=x+8+Math.max(font.width(HudText.gungang("보조")),font.width(l))+6,room=x+w-8-lx;
            g.drawString(font,l,x+8,y,target?ACCENT:DIM,false);
            String text=now.isEmpty()?"없음":now;int color=now.isEmpty()?DIM:MUTED;
            if(!target){Marquee.draw(g,font,HudText.gungang(text),lx,y,Math.max(1,room),color,false);return;}
            var arrow=HudText.gungang("→ "+row.name());int aw=Math.min(font.width(arrow),room*3/5);
            Marquee.draw(g,font,HudText.gungang(text),lx,y,Math.max(1,room-aw-4),color,false);
            Marquee.draw(g,font,arrow,x+w-8-aw,y,Math.max(1,aw),ACCENT,false);
        }
    }
}
