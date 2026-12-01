package dev.gungang.acoustics.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Mouse picking for the HUD choice cards (숨바꼭질 block choice, 랜덤 무기 choice): while a choice is open, holding Alt
 * frees the cursor without opening a screen, so movement keys still work, and a left click takes the card under it.
 * Each frame the open choice registers its cards' GUI rectangles through {@link #offer}.
 */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID,value=Dist.CLIENT)
public final class ChoiceCursor {
    /** {x, y, w, h, index} in GUI pixels; index is 0-based. */
    private static final List<int[]> CARDS=new ArrayList<>();
    private static IntConsumer pick;
    private static long drawn;
    /** The cursor was freed here (so only this class grabs it back). */
    private static boolean freed;

    /** Called while drawing: replaces the clickable cards for this frame. */
    static void offer(List<int[]> cards,IntConsumer onPick){CARDS.clear();CARDS.addAll(cards);pick=onPick;drawn=net.minecraft.Util.getMillis();}
    private static boolean open(){return pick!=null&&!CARDS.isEmpty()&&net.minecraft.Util.getMillis()-drawn<300;}
    private static boolean altDown(){
        long window=Minecraft.getInstance().getWindow().getWindow();
        return GLFW.glfwGetKey(window,GLFW.GLFW_KEY_LEFT_ALT)==GLFW.GLFW_PRESS||GLFW.glfwGetKey(window,GLFW.GLFW_KEY_RIGHT_ALT)==GLFW.GLFW_PRESS;
    }
    /** Whether the cursor is free for picking (cards draw a hover outline). */
    static boolean active(){return freed&&open();}
    /** The card index under the cursor, or -1. */
    static int hovered(){
        if(!active())return -1;
        var mc=Minecraft.getInstance();var w=mc.getWindow();
        double x=mc.mouseHandler.xpos()*w.getGuiScaledWidth()/w.getScreenWidth(),y=mc.mouseHandler.ypos()*w.getGuiScaledHeight()/w.getScreenHeight();
        for(int[] c:CARDS)if(x>=c[0]&&x<c[0]+c[2]&&y>=c[1]&&y<c[1]+c[3])return c[4];
        return -1;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        boolean want=mc.screen==null&&mc.player!=null&&open()&&altDown();
        if(want&&mc.mouseHandler.isMouseGrabbed()){mc.mouseHandler.releaseMouse();freed=true;}
        else if(!want&&freed){freed=false;if(mc.screen==null&&!mc.mouseHandler.isMouseGrabbed())mc.mouseHandler.grabMouse();}
        if(!open()){CARDS.clear();pick=null;}
    }
    /** From the mouse mixin: a left click on a card picks it; any click while freed stays out of the game. */
    public static boolean mouse(int button,int action){
        var mc=Minecraft.getInstance();
        if(!freed||mc.screen!=null)return false;
        if(button==GLFW.GLFW_MOUSE_BUTTON_LEFT&&action==GLFW.GLFW_PRESS){int i=hovered();if(i>=0&&pick!=null)pick.accept(i);}
        return true;
    }
    private ChoiceCursor(){}
}
