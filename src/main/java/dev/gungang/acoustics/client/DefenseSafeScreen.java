package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.GungangNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class DefenseSafeScreen extends Screen {
    private final GungangNetwork.DefenseSafe view;
    private EditBox code;
    private DefenseSafeScreen(GungangNetwork.DefenseSafe view){super(Component.literal("와정규의 금고"));this.view=view;}
    public static void open(GungangNetwork.DefenseSafe view){Minecraft.getInstance().setScreen(new DefenseSafeScreen(view));}
    @Override protected void init(){
        int x=width/2-100,y=height/2-10;
        code=new EditBox(font,x,y,200,20,Component.literal("4자리 암호"));code.setMaxLength(4);code.setFilter(s->s.matches("[0-9]{0,4}"));addRenderableWidget(code);setInitialFocus(code);
        addRenderableWidget(Button.builder(Component.literal("잠금 해제"),b->submit()).bounds(x,y+30,96,20).build());
        addRenderableWidget(Button.builder(Component.literal("닫기"),b->onClose()).bounds(x+104,y+30,96,20).build());
    }
    private void submit(){if(code.getValue().matches("[0-9]{4}")){LobbyClient.action("defenseCode",code.getValue(),view.session().toString());onClose();}}
    @Override public boolean keyPressed(int key,int scan,int modifiers){if(key==257||key==335){submit();return true;}return super.keyPressed(key,scan,modifiers);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){renderBackground(g);g.drawCenteredString(font,title,width/2,height/2-55,0xFFFFFF);g.drawCenteredString(font,"바닥에서 찾은 4자리 암호를 입력하세요",width/2,height/2-35,0xCCCCCC);super.render(g,mx,my,partial);}
    @Override public void tick(){super.tick();if(minecraft.player==null||!minecraft.player.isAlive()||minecraft.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(view.pos()))>36)onClose();}
    @Override public boolean isPauseScreen(){return false;}
}
