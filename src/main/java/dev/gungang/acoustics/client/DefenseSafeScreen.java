package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.GungangNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Four-digit safe keypad: digits are entered through the on-screen buttons. */
public final class DefenseSafeScreen extends Screen {
    private final GungangNetwork.DefenseSafe view;
    private String code="";
    private final java.util.List<Button> digits=new java.util.ArrayList<>();
    private Button unlock,backspace,clear;
    private DefenseSafeScreen(GungangNetwork.DefenseSafe view){super(Component.literal("와정규의 금고"));this.view=view;}
    public static void open(GungangNetwork.DefenseSafe view){Minecraft.getInstance().setScreen(new DefenseSafeScreen(view));}
    private int top(){return Math.max(4,(height-232)/2);}
    @Override protected void init(){
        int x=width/2-95,y=top();digits.clear();
        for(int n=1;n<=9;n++){final String digit=Integer.toString(n);digits.add(addRenderableWidget(Button.builder(Component.literal(digit),b->append(digit)).bounds(x+(n-1)%3*65,y+66+(n-1)/3*28,60,24).build()));}
        backspace=addRenderableWidget(Button.builder(Component.literal("지우기"),b->{if(!code.isEmpty())code=code.substring(0,code.length()-1);updateButtons();}).bounds(x,y+150,60,24).build());
        digits.add(addRenderableWidget(Button.builder(Component.literal("0"),b->append("0")).bounds(x+65,y+150,60,24).build()));
        clear=addRenderableWidget(Button.builder(Component.literal("초기화"),b->{code="";updateButtons();}).bounds(x+130,y+150,60,24).build());
        unlock=addRenderableWidget(Button.builder(Component.literal("잠금 해제"),b->submit()).bounds(x,y+184,190,20).build());
        addRenderableWidget(Button.builder(Component.literal("닫기"),b->onClose()).bounds(x,y+208,190,20).build());
        updateButtons();
    }
    private void append(String digit){if(code.length()<4)code+=digit;updateButtons();}
    private void updateButtons(){unlock.active=code.length()==4;backspace.active=clear.active=!code.isEmpty();for(var button:digits)button.active=code.length()<4;}
    private void submit(){if(code.length()==4){LobbyClient.action("defenseCode",code,view.session().toString());onClose();}}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g);int y=top();
        g.drawCenteredString(font,title,width/2,y,0xFFFFFF);
        g.drawCenteredString(font,"키패드로 4자리 암호를 입력하세요",width/2,y+16,0xCCCCCC);
        g.fill(width/2-95,y+32,width/2+95,y+58,0xFF17202C);
        String shown=String.join("  ",(code+"_".repeat(4-code.length())).split(""));
        g.drawCenteredString(font,shown,width/2,y+41,0xFFFFCC66);
        super.render(g,mx,my,partial);
    }
    @Override public void tick(){super.tick();if(minecraft.player==null||!minecraft.player.isAlive()||minecraft.player.isSpectator()||minecraft.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(view.pos()))>36)onClose();}
    @Override public boolean isPauseScreen(){return false;}
}
