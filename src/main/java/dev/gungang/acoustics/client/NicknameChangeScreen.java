package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.GungangNetwork;
import dev.gungang.acoustics.server.PlayerRecord;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 닉네임 변경 from the player's own stats screen: the same rules as the first nickname (PlayerRecord.validateNickname),
 * checked here and again on the server, which answers by re-opening the stats screen with the new name.
 */
final class NicknameChangeScreen extends ArenaScreen {
    @Override Component screenText(Component text){return Component.literal(text.getString()).withStyle(s->s.withFont(PlayerStatsScreen.STATS_FONT));}
    private final Screen parent;
    private final String current;
    private EditBox input;
    private String error="";
    private boolean sent;
    private int boxLeft,boxTop,boxWidth,boxHeight;

    NicknameChangeScreen(Screen parent,String current){super("GUNGANG / NICKNAME");this.parent=parent;this.current=current;}
    @Override protected void init(){
        parent.init(minecraft,width,height); // drawn behind the dialog: keep its layout in step with the window
        boxWidth=Math.min(320,width-40);boxHeight=128;boxLeft=(width-boxWidth)/2;boxTop=(height-boxHeight)/2;
        String old=input==null?current:input.getValue();
        input=addRenderableWidget(new TacticalEditBox(font,boxLeft+16,boxTop+46,boxWidth-32,20,Component.literal("닉네임")));
        input.setMaxLength(32);input.setValue(old);input.setResponder(v->{error="";sent=false;});setInitialFocus(input);
        int w=(boxWidth-32-6)/2;
        button("변경",boxLeft+16,boxTop+boxHeight-30,w,20,true,ACCENT,this::submit);
        button("취소",boxLeft+16+w+6,boxTop+boxHeight-30,w,20,true,MUTED,this::onClose);
    }
    private void submit(){
        if(sent)return;
        try{
            String value=PlayerRecord.validateNickname(input.getValue());
            if(value.equals(current)){error="현재 닉네임과 같습니다.";return;}
            GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action("changeNickname",value,""));
            sent=true;error="저장 중…";
        }catch(IllegalArgumentException e){error=e.getMessage();}
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==257||key==335){submit();return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public void tick(){input.tick();}
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partialTick){
        parent.render(g,-1,-1,partialTick);
        g.pose().pushPose();g.pose().translate(0,0,400);
        g.fill(0,0,width,height,0xA0000000);
        card(g,boxLeft,boxTop,boxLeft+boxWidth,boxTop+boxHeight);
        TacticalStyle.band(g,boxLeft,boxTop,boxLeft+boxWidth,3,ACCENT,PANEL);
        g.drawString(font,screenText(Component.literal("닉네임 변경")),boxLeft+16,boxTop+12,ACCENT,false);
        g.drawString(font,screenText(Component.literal("한글·영문 등 1~8글자 · 태그(#0000)는 그대로 유지됩니다")),boxLeft+16,boxTop+26,MUTED,false);
        if(!error.isEmpty())g.drawString(font,screenText(Component.literal(error)),boxLeft+16,boxTop+72,sent?MUTED:0xFFFF8866,false);
        g.pose().popPose();
        g.pose().pushPose();g.pose().translate(0,0,400);
        super.render(g,mouseX,mouseY,partialTick);
        g.pose().popPose();
    }
    @Override public boolean isPauseScreen(){return false;}
}
