package dev.gungang.acoustics.client;

import dev.gungang.acoustics.GungangAcoustics;
import dev.gungang.acoustics.server.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=GungangAcoustics.ID,value=Dist.CLIENT)
/** The first nickname, asked once per player: a GunGang dialog over the dimmed game that cannot be dismissed. */
public final class NicknameScreen extends ArenaScreen {
    private static boolean required;
    private static String error="";
    private EditBox input;
    private Button save;
    private int boxLeft,boxTop,boxWidth,boxHeight;
    private NicknameScreen(){super(Component.literal(Lang.tr("닉네임 설정")));}
    @Override public void onClose(){}
    public static void receive(GungangNetwork.Nickname packet){
        required=packet.required();error=packet.error();
        var mc=Minecraft.getInstance();
        if(!required&&mc.screen instanceof NicknameScreen)mc.setScreen(null);
        else if(mc.screen instanceof NicknameScreen s)s.save.active=true;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        var mc=Minecraft.getInstance();
        if(e.phase==TickEvent.Phase.END&&required&&mc.player!=null&&mc.level!=null&&!(mc.screen instanceof NicknameScreen))mc.setScreen(new NicknameScreen());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){required=false;error="";}
    @Override protected void init(){
        String old=input==null?"":input.getValue();
        boxWidth=Math.min(320,width-40);boxHeight=122;boxLeft=(width-boxWidth)/2;boxTop=(height-boxHeight)/2;
        input=addRenderableWidget(new TacticalEditBox(font,boxLeft+16,boxTop+46,boxWidth-32,20,Component.literal(Lang.tr("닉네임"))));
        input.setMaxLength(64);input.setValue(old);setInitialFocus(input);
        save=button(Lang.tr("저장"),boxLeft+16,boxTop+boxHeight-30,boxWidth-32,20,true,ACCENT,this::submit);
    }
    private void submit(){
        if(!save.active)return;
        try {String value=PlayerRecord.validateNickname(input.getValue());error=Lang.tr("저장 중…");save.active=false;GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.SetNickname(value));}
        catch(IllegalArgumentException e){error=e.getMessage();}
    }
    @Override public boolean keyPressed(int key,int scan,int mods){if(key==257||key==335){submit();return true;}return super.keyPressed(key,scan,mods);}
    @Override public void tick(){input.tick();}
    @Override public boolean shouldCloseOnEsc(){return false;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        g.fillGradient(0,0,width,height,0xB00B0C09,0xD00F100D);
        card(g,boxLeft,boxTop,boxLeft+boxWidth,boxTop+boxHeight);
        TacticalStyle.band(g,boxLeft,boxTop,boxLeft+boxWidth,3,ACCENT,PANEL);
        g.drawString(font,title,boxLeft+16,boxTop+12,ACCENT,false);
        g.drawString(font,Lang.tr("한글·영문 등 최대 8글자"),boxLeft+16,boxTop+26,MUTED,false);
        if(!error.isEmpty())g.drawString(font,error,boxLeft+16,boxTop+72,save.active?0xFFFF8866:MUTED,false);
        super.render(g,x,y,partial);
    }
}
