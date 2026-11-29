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
    private int capacity(){return grid?columns()*gridRows():listCapacity();}
    private List<BaseDefenseShop.Row> rows(){String needle=query.toLowerCase(Locale.ROOT);return view.rows().stream().filter(r->(r.kind().equals(category)||category.equals("secondary")&&r.kind().equals("supply"))&&(r.name().toLowerCase(Locale.ROOT).contains(needle)||r.id().contains(needle))).toList();}
    private int pages(){return Math.max(1,(rows().size()+capacity()-1)/capacity());}
    private void buy(BaseDefenseShop.Row row){pending=true;waitTicks=0;BaseDefensePlacement.request("buy",row.kind(),row.id());rebuildWidgets();}
    private void place(BaseDefenseShop.Row row){BaseDefensePlacement.select(row.id());minecraft.setScreen(null);}
    @Override protected void init(){
        boolean focused=search!=null&&search.isFocused();int l=areaLeft(),w=areaWidth();
        button("임무",l+w-60,23,60,16,true,ACCENT,()->BaseDefensePlacement.request("mission","",""));
        String[] keys={"primary","secondary","ammo","facility","upgrade"},names={"주무기","보조무기","탄약","배치 시설","기지 강화"};
        for(int i=0;i<keys.length;i++){String key=keys[i];tabButton(names[i],l+i*(w/keys.length),58,w/keys.length-3,20,category.equals(key),()->{category=key;page=0;rebuildWidgets();});}
        int toggles=VIEW_BUTTON*2+4;
        search=new EditBox(font,l,82,w-72-toggles-6,18,Component.literal("이름 / ID 검색"));search.setMaxLength(64);search.setValue(query);
        search.setResponder(value->{query=value;page=0;rebuildWidgets();});addRenderableWidget(search);if(focused)setFocused(search);
        int toggleX=l+w-72-toggles;
        button(Component.empty(),toggleX,82,VIEW_BUTTON,18,true,grid?MUTED:ACCENT,()->{grid=false;page=0;rebuildWidgets();});
        button(Component.empty(),toggleX+VIEW_BUTTON+4,82,VIEW_BUTTON,18,true,grid?ACCENT:MUTED,()->{grid=true;page=0;rebuildWidgets();});
        closeButton(l+w-67,82,67,18);
        var rows=rows();page=Math.min(page,pages()-1);
        int capacity=capacity();
        for(int i=0;i<capacity&&page*capacity+i<rows.size();i++){
            var row=rows.get(page*capacity+i);
            if(grid){
                int cols=columns(),x=l+(i%cols)*(tileWidth()+GAP),y=TOP+(i/cols)*(tileHeight()+GAP);
                boolean facility=row.kind().equals("facility")||row.kind().equals("supply");
                var tile=new Tile(x,y,tileWidth(),facility?tileHeight()-18:tileHeight(),row);
                tile.active=!pending&&row.available();addRenderableWidget(tile);
                if(facility)button((row.kind().equals("supply")?"장착 (":"배치 (")+row.stock()+")",x,y+tileHeight()-16,tileWidth(),16,!pending&&row.stock()>0&&!row.id().equals("60"),READY,()->{if(row.kind().equals("supply"))BaseDefensePlacement.request("equip","supply",row.id());else place(row);});
            }else{
                int y=TOP+i*42;
                button(pending?"대기":"$"+row.price(),l+w-70,y+3,70,18,!pending&&row.available(),ACCENT,()->buy(row));
                if(row.kind().equals("facility")||row.kind().equals("supply"))button((row.kind().equals("supply")?"장착 (":"배치 (")+row.stock()+")",l+w-70,y+23,70,16,!pending&&row.stock()>0&&!row.id().equals("60"),READY,()->{if(row.kind().equals("supply"))BaseDefensePlacement.request("equip","supply",row.id());else place(row);});
            }
        }
        button("‹",l,height-48,28,18,page>0,MUTED,()->{page--;rebuildWidgets();});
        button("›",l+w-28,height-48,28,18,page+1<pages(),MUTED,()->{page++;rebuildWidgets();});
    }
    @Override public void tick(){
        super.tick();if(search!=null)search.tick();
        if(pending&&++waitTicks>80){pending=false;rebuildWidgets();}
        if(++refresh>=40&&!pending){refresh=0;BaseDefensePlacement.request("refresh","","");}
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        int next=Math.max(0,Math.min(pages()-1,page+(delta<0?1:-1)));if(next!=page){page=next;rebuildWidgets();}return true;
    }
    private String status(BaseDefenseShop.Row row){return view.wave()<row.unlock()?"W"+row.unlock()+" 해금":row.owned()?"보유":"";}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        shell(g,"팀 자금 $"+view.money()+" · 웨이브 "+view.wave()+"/16 · "+(view.near()?"구매 가능":"구매: 기지 반경 12블록으로 이동"));
        int l=areaLeft(),w=areaWidth();
        if(!grid){
            var rows=rows();int capacity=capacity();
            for(int i=0;i<capacity&&page*capacity+i<rows.size();i++){
                var row=rows.get(page*capacity+i);int y=TOP+i*42;
                g.fill(l,y,l+w,y+40,i%2==0?0xFF20231B:0xFF191C16);
                String suffix=status(row).isEmpty()?"":" · "+status(row);
                g.drawString(font,font.plainSubstrByWidth(row.name()+suffix,w-83),l+6,y+5,view.wave()<row.unlock()?MUTED:INK,false);
                g.drawString(font,font.plainSubstrByWidth(row.description(),w-83),l+6,y+23,MUTED,false);
            }
        }
        g.drawCenteredString(font,(page+1)+" / "+pages(),width/2,height-44,MUTED);
        g.drawString(font,font.plainSubstrByWidth(view.message().isEmpty()?"시설: 배치 선택 → 바닥 우클릭 · 회수: 설치자 웅크리고 우클릭":view.message(),w),l,height-24,ACCENT,false);
        super.render(g,mx,my,partial);
        viewIcons(g,l+w-72-VIEW_BUTTON*2-4);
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
            setTooltip(Tooltip.create(Component.literal(row.name()+(row.description().isEmpty()?"":"\n"+row.description()))));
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
            String state=status(row);if(!state.isEmpty())g.drawString(font,HudText.gungang(state),x+3,y+3,locked?0xFFE07A5F:TacticalStyle.GOLD,false);
            if(row.kind().equals("facility")&&row.stock()>0){var stock=HudText.gungang("x"+row.stock());g.drawString(font,stock,x+w-3-font.width(stock),y+13,READY,false);}
            g.fill(x+1,y+h-11,x+w-1,y+h-1,0x99000000);
            var name=HudText.gungang(HudText.fitGungang(row.name(),w-6));
            g.drawString(font,name,x+3,y+h-10,locked?MUTED:row.owned()?TacticalStyle.GOLD:INK,false);
            if(locked||!row.available()&&!row.owned())g.fill(x+1,y+1,x+w-1,y+h-11,0x70101418);
            g.pose().popPose();
        }
        /** Weapons show their item (fetched as in the weapon selection); other kinds a large mark. */
        private void icon(GuiGraphics g,int x,int y,int w,int h){
            boolean weapon=row.kind().equals("primary")||row.kind().equals("secondary")||row.kind().equals("supply");
            var stack=row.kind().equals("supply")&&row.id().equals("60")?new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE):row.kind().equals("supply")&&row.id().equals("61")?new net.minecraft.world.item.ItemStack(GadgetItems.DEFENSE_BLOCK.get()):weapon?PreviewCache.item(row.id().equals("default")?"82":row.id(),row.kind().equals("primary")):null;
            if(stack!=null&&!stack.isEmpty()){
                float scale=Math.max(1,Math.min((w-8)/16f,(h-14)/16f));
                g.pose().pushPose();g.pose().translate(x+w/2f-8*scale,y+6+(h-6)/2f-8*scale,0);g.pose().scale(scale,scale,1);
                g.renderItem(stack,0,0);g.pose().popPose();return;
            }
            String mark=switch(row.kind()){case "ammo"->"AMMO";case "facility"->"BUILD";case "upgrade"->"BASE";default->weapon?"…":"?";};
            var text=HudText.gungang(mark);
            g.pose().pushPose();float scale=1.6f;g.pose().translate(x+w/2f-font.width(text)*scale/2,y+h/2f-2,0);g.pose().scale(scale,scale,1);
            g.drawString(font,text,0,0,0xFF8C8A78,false);g.pose().popPose();
        }
    }
}
