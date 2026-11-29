package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.*;

public final class BaseDefenseShopScreen extends ArenaScreen {
    private BaseDefenseShop.View view;
    private String category="primary",query="";
    private int page,waitTicks,refresh;
    private EditBox search;
    private boolean pending;
    private BaseDefenseShopScreen(BaseDefenseShop.View view){super("기지방어 상점");this.view=view;}
    public static void receive(String json){
        var next=ServerFiles.GSON.fromJson(json,BaseDefenseShop.View.class);if(next==null)return;
        BaseDefensePlacement.receive(next);
        var mc=Minecraft.getInstance();
        if(!next.active()){if(mc.screen instanceof BaseDefenseShopScreen s&&s.view.session().equals(next.session()))mc.setScreen(null);return;}
        if(mc.screen instanceof BaseDefenseShopScreen s&&s.view.session().equals(next.session())){s.view=next;s.pending=false;s.waitTicks=0;s.rebuildWidgets();}
        else if(next.open())mc.setScreen(new BaseDefenseShopScreen(next));
    }
    private int capacity(){return Math.max(1,(height-159)/42);}
    private List<BaseDefenseShop.Row> rows(){String needle=query.toLowerCase(Locale.ROOT);return view.rows().stream().filter(r->r.kind().equals(category)&&(r.name().toLowerCase(Locale.ROOT).contains(needle)||r.id().contains(needle))).toList();}
    @Override protected void init(){
        boolean focused=search!=null&&search.isFocused();int l=left()+12,w=body()-24;
        button("임무",l+w-60,23,60,16,true,ACCENT,()->BaseDefensePlacement.request("mission","",""));
        String[] keys={"primary","secondary","ammo","facility","upgrade"},names={"주무기","보조무기","탄약","배치 시설","기지 강화"};
        for(int i=0;i<keys.length;i++){String key=keys[i];tabButton(names[i],l+i*(w/keys.length),58,w/keys.length-3,20,category.equals(key),()->{category=key;page=0;rebuildWidgets();});}
        search=new EditBox(font,l,82,w-72,18,Component.literal("이름 / ID 검색"));search.setMaxLength(64);search.setValue(query);
        search.setResponder(value->{query=value;page=0;rebuildWidgets();});addRenderableWidget(search);if(focused)setFocused(search);
        closeButton(l+w-67,82,67,18);
        var rows=rows();int pages=Math.max(1,(rows.size()+capacity()-1)/capacity());page=Math.min(page,pages-1);
        for(int i=0;i<capacity()&&page*capacity()+i<rows.size();i++){
            var row=rows.get(page*capacity()+i);int y=107+i*42;
            button(pending?"대기":"$"+row.price(),l+w-70,y+3,70,18,!pending&&row.available(),ACCENT,()->{pending=true;waitTicks=0;BaseDefensePlacement.request("buy",row.kind(),row.id());rebuildWidgets();});
            if(row.kind().equals("facility"))button("배치 ("+row.stock()+")",l+w-70,y+23,70,16,!pending&&row.stock()>0,READY,()->{BaseDefensePlacement.select(row.id());minecraft.setScreen(null);});
        }
        button("‹",l,height-48,28,18,page>0,MUTED,()->{page--;rebuildWidgets();});
        button("›",l+w-28,height-48,28,18,page+1<pages,MUTED,()->{page++;rebuildWidgets();});
    }
    @Override public void tick(){
        super.tick();if(search!=null)search.tick();
        if(pending&&++waitTicks>80){pending=false;rebuildWidgets();}
        if(++refresh>=40&&!pending){refresh=0;BaseDefensePlacement.request("refresh","","");}
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        int pages=Math.max(1,(rows().size()+capacity()-1)/capacity());int next=Math.max(0,Math.min(pages-1,page+(delta<0?1:-1)));if(next!=page){page=next;rebuildWidgets();}return true;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        shell(g,"팀 자금 $"+view.money()+" · 웨이브 "+view.wave()+"/16 · "+(view.near()?"구매 가능":"구매: 기지 반경 12블록으로 이동"));
        int l=left()+12,w=body()-24;var rows=rows();
        for(int i=0;i<capacity()&&page*capacity()+i<rows.size();i++){
            var row=rows.get(page*capacity()+i);int y=107+i*42;
            g.fill(l,y,l+w,y+40,i%2==0?0xFF20231B:0xFF191C16);
            String suffix=view.wave()<row.unlock()?" · W"+row.unlock()+" 해금":row.owned()?" · 보유":"";
            g.drawString(font,font.plainSubstrByWidth(row.name()+suffix,w-83),l+6,y+5,view.wave()<row.unlock()?MUTED:INK,false);
            g.drawString(font,font.plainSubstrByWidth(row.description(),w-83),l+6,y+23,MUTED,false);
        }
        int pages=Math.max(1,(rows.size()+capacity()-1)/capacity());g.drawCenteredString(font,(page+1)+" / "+pages,width/2,height-44,MUTED);
        g.drawString(font,font.plainSubstrByWidth(view.message().isEmpty()?"시설: 배치 선택 → 바닥 우클릭 · 회수: 설치자 웅크리고 우클릭":view.message(),w),l,height-24,ACCENT,false);
        super.render(g,mx,my,partial);
    }
}
