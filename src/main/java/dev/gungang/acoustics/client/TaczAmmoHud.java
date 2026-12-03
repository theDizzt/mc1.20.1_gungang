package dev.gungang.acoustics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.gungang.acoustics.GungangAcoustics;
import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Replaces TaCZ's ammo overlay with a minimal one: gun silhouette, current magazine and weapon name.
 * TaCZ is optional and reached by reflection; if its API differs, TaCZ's own overlay is left untouched.
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID,value=Dist.CLIENT)
public final class TaczAmmoHud {
    private static final ResourceLocation OVERLAY=new ResourceLocation("tacz","tac_gun_hud_overlay");
    /** Fixed units, like ShooterHud: two framebuffer pixels each, independent of GUI scale. */
    private static final int MARGIN=18,ICON_W=39,ICON_H=13,BAR_GAP=1,BAR_H=2,SHADOW=0x66000000;
    private static final float ICON_SCALE=2f,ICON_ALPHA=.7f;
    static final float AMMO_SCALE=2.5f;
    /** Shared gun/prop/melee coordinates in fixed two-pixel HUD units. */
    record Layout(int right,int countW,int countTop,int barTop,int rowTop,int iconX,int iconY){}
    static Layout layout(int places){
        var mc=Minecraft.getInstance();int right=mc.getWindow().getWidth()/2-MARGIN,bottom=mc.getWindow().getHeight()/2-MARGIN;
        int w=Math.round(places*digitCell(mc.font)*AMMO_SCALE),countH=Math.round(8*AMMO_SCALE);
        int iconW=Math.round(ICON_W*ICON_SCALE),iconH=Math.round(ICON_H*ICON_SCALE),rowH=Math.max(countH,iconH);
        int countTop=(rowH-countH)/2,barTop=countTop+Math.round(7*AMMO_SCALE)+BAR_GAP+1;
        int rowTop=bottom-Math.max(rowH,barTop+BAR_H);
        return new Layout(right,w,countTop+rowTop,barTop+rowTop,rowTop,right-w-6-iconW,rowTop+(rowH-iconH)/2);
    }
    /** The ammo panel's box in GUI coordinates (the three-digit count and the silhouette beside it), for {@link HudTilt}. */
    static float[] tiltBox(){
        var mc=Minecraft.getInstance();var l=layout(3);float scale=(float)(2.0/mc.getWindow().getGuiScale());
        return new float[]{(l.iconX()-8)*scale,l.rowTop()*scale,(l.right()+4)*scale,(l.barTop()+BAR_H)*scale};
    }
    static void bar(GuiGraphics g,Layout l,float ratio,int color){
        int left=l.right()-l.countW(),fill=Math.round(l.countW()*Math.max(0,Math.min(1,ratio)));
        g.fill(left+1,l.barTop()+1,l.right()+1,l.barTop()+BAR_H+1,SHADOW);
        g.fill(left,l.barTop(),l.right(),l.barTop()+BAR_H,0x803A3B32);
        g.fill(left,l.barTop(),left+fill,l.barTop()+BAR_H,color);
    }
    /**
     * Guns without a real magazine (capacity Integer.MAX_VALUE) whose pack defines heat: the count shows heat in
     * percent instead. LAS-5 (27) and LAS-16 'Trident' (36, gun id las13).
     */
    private static final java.util.Set<String> HEAT_GAUGE=java.util.Set.of("zeta:las_5",dev.gungang.acoustics.server.Trident.GUN);
    private static Api api;
    /** Same fixed-pixel position and number styling as ammo; independent of TaCZ being installed. */
    public static void rapier(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int screenWidth,int screenHeight){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui)return;
        if(PropAbilityHud.ammo(g,partial))return;
        if(mc.player.isSpectator())return;
        if(dev.gungang.acoustics.server.BaseDefenseDurability.managed(mc.player.getMainHandItem())){drawDurability(g,mc.player.getMainHandItem());return;}
        var stack=mc.player.getMainHandItem();if(!(stack.getItem() instanceof dev.gungang.acoustics.server.RapierItem))return;
        drawRapier(g,dev.gungang.acoustics.server.RapierItem.gauge(stack),dev.gungang.acoustics.server.RapierItem.cost(stack));
    }
    static void drawRapier(GuiGraphics g,int amount){drawRapier(g,amount,dev.gungang.acoustics.server.RapierEnergy.DEFAULT_COST);}
    private static void drawDurability(GuiGraphics g,ItemStack stack){
        var mc=Minecraft.getInstance();int left=dev.gungang.acoustics.server.BaseDefenseDurability.remaining(stack),max=dev.gungang.acoustics.server.BaseDefenseDurability.maximum(stack);
        boolean rechargeable=dev.gungang.acoustics.server.BaseDefenseDurability.rechargeable(stack);
        int shown=rechargeable?(int)((long)left*100/max):left;
        String count=String.format(java.util.Locale.ROOT,"%03d",shown);var l=layout(count.length());
        int color=left==0?0xFFFF5555:rechargeable?0xFF86D9FF:0xFFFFFFFF;
        float scale=(float)(2.0/mc.getWindow().getGuiScale());g.pose().pushPose();g.pose().scale(scale,scale,1);
        bar(g,l,left/(float)max,color);
        g.pose().pushPose();g.pose().translate(l.right()-l.countW(),l.countTop(),0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        digits(g,mc.font,count,0,color);g.pose().popPose();
        g.pose().pushPose();g.pose().translate(l.iconX(),l.iconY(),0);g.pose().scale(2,2,1);g.renderItem(stack,0,0);g.pose().popPose();
        String label=(rechargeable?"충전 ":"내구도 ")+left+"/"+max+(left==0?(rechargeable?" · 사용 불가":" · 공격력 -60%"):rechargeable?" · %":"");
        textMarquee(g,mc.font,label,Math.max(MARGIN,l.right()-240),l.rowTop()-13,240,color);
        g.pose().popPose();
    }
    /** {@code cost}: energy one dash spends; the bar is ticked every {@code cost} points. */
    static void drawRapier(GuiGraphics g,int amount,int cost){
        var mc=Minecraft.getInstance();amount=Math.max(0,Math.min(100,amount));
        final int DASH_COST=Math.max(1,Math.min(100,cost));
        // White like the gun count; red while too low for a dash, as an empty magazine is.
        boolean alert=amount<DASH_COST;int color=alert?0xFFFF5555:0xFFFFFFFF;
        var l=layout(3);int right=l.right(),w=l.countW(),top=l.countTop(),x0=right-w;
        double clock=System.nanoTime()/1e9;
        // Drawing it again after a weapon switch snaps instead of animating from the stale value.
        if(clock-rapierFrame>.25){RAPIER_BAR.reset();lastGauge=amount;dashAt=readyAt=-10;}
        rapierFrame=clock;
        if(amount!=lastGauge){
            // A drop is a dash; crossing the dash cost or filling up is the "reload".
            if(amount<lastGauge)dashAt=clock;
            else if(lastGauge<DASH_COST&&amount>=DASH_COST||amount==100&&lastGauge<100)readyAt=clock;
            lastGauge=amount;
        }
        float scale=(float)(2.0/mc.getWindow().getGuiScale());g.pose().pushPose();g.pose().scale(scale,scale,1);
        rapierSilhouette(g,l.iconX(),l.iconY()+6,alert?0xB3FF4D4D:0xB3FFFFFF);
        String title=Lang.tr("레이피어 · 대시 ")+DASH_COST;
        text(g,mc.font,title,right-mc.font.width(title),l.rowTop()-11,0xFFE2E8F0);
        // Bar: eased fill with the same spent/gained flash and refill sheen as gun magazines.
        float shown=RAPIER_BAR.update(amount/100f);int fill=Math.round(w*shown),barTop=l.barTop();
        g.fill(x0+1,barTop+1,right+1,barTop+BAR_H+1,SHADOW);
        g.fill(x0,barTop,right,barTop+BAR_H,0x803A3B32);
        g.fill(x0,barTop,x0+fill,barTop+BAR_H,color);
        float flash=RAPIER_BAR.flash();
        if(flash>0&&!RAPIER_BAR.rising()){
            int lo=x0+Math.round(w*RAPIER_BAR.flashLow()),hi=x0+Math.round(w*RAPIER_BAR.flashHigh());
            if(hi>lo)g.fill(lo,barTop-1,hi,barTop+BAR_H+1,Math.round(230*flash)<<24|0xFFFFFF);
        }
        double sinceReady=clock-readyAt;
        if(sinceReady>=0&&sinceReady<.5&&fill>0){
            float t=(float)(sinceReady/.5);int sweep=x0+Math.round((w+16)*t)-16;
            int a=Math.max(x0,sweep),b=Math.min(x0+fill,sweep+10);
            if(b>a)g.fill(a,barTop,b,barTop+BAR_H,Math.round(170*(1-t))<<24|0xFFFFFF);
        }
        // A tick every dash's worth of energy: count at a glance how many dashes are available.
        for(int step=DASH_COST;step<100;step+=DASH_COST){int mark=x0+Math.round(w*step/100f);g.fill(mark,barTop-1,mark+1,barTop+BAR_H+1,0xFFE2E8F0);}
        // Dash: upward kick and white flash. Dash ready again / full: a green pulse that settles.
        float kick=pulse(clock-dashAt,.14),pop=pulse(clock-readyAt,.38);
        float grow=1+.10f*kick+.18f*pop;int digitColor=color;
        if(kick>0)digitColor=ArenaScreen.blend(digitColor,0xFFFFFFFF,.6f*kick);
        if(pop>0&&!alert)digitColor=ArenaScreen.blend(digitColor,0xFF9CF2B0,.75f*pop);
        String value=String.valueOf(amount),padding="0".repeat(3-value.length());
        float cx=x0+w/2f,cy=top+3.5f*AMMO_SCALE;
        g.pose().pushPose();g.pose().translate(cx,cy-2.5f*kick,0);g.pose().scale(grow,grow,1);g.pose().translate(-cx,-cy,0);
        g.pose().translate(x0,top,0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        digits(g,mc.font,padding,0,ArenaScreen.blend(0xFF1A2230,color,.35f));digits(g,mc.font,value,padding.length(),digitColor);g.pose().popPose();
        g.pose().popPose();
    }
    /** 33 shuriken: magazine count and bar like a gun (purple reload progress while reloading), and its fire modes. */
    public static void shuriken(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int screenWidth,int screenHeight){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||mc.player.isSpectator()||mc.level==null)return;
        if(PropHuntClient.hider())return;
        var stack=mc.player.getMainHandItem();if(!dev.gungang.acoustics.server.ShurikenItem.is(stack))return;
        int actual=dev.gungang.acoustics.server.ShurikenItem.ammo(stack),capacity=dev.gungang.acoustics.server.ShurikenItem.capacity(stack);
        long end=dev.gungang.acoustics.server.ShurikenItem.reloadEnd(stack);
        boolean reloading=end>0;
        double clock=System.nanoTime()/1e9;
        String key=mc.player.getInventory().selected+"|shuriken";
        if(!key.equals(animatedGun)){animatedGun=key;BAR.reset();lastAmmo=actual;shotAt=reloadAt=-10;shurikenStepAt=clock;}
        // A throw spends several rounds at once; the count runs down one at a time, quickly. A reload snaps up.
        if(actual>lastAmmo){lastAmmo=actual;reloadAt=clock;}
        else if(actual<lastAmmo&&clock-shurikenStepAt>=SHURIKEN_STEP){lastAmmo--;shotAt=shurikenStepAt=clock;}        int ammo=lastAmmo;
        // Red while reloading or at a quarter or less, yellow at half or less.
        boolean alert=reloading||ammo<=capacity*.25;
        int color=alert?0xFFFF5555:ammo<=capacity*.5?0xFFFFFF55:0xFFFFFFFF;
        var font=mc.font;String count=String.valueOf(ammo);int places=Math.max(3,count.length());
        String padding="0".repeat(places-count.length());
        var l=layout(places);int right=l.right(),w=l.countW(),x0=right-w;
        float scale=(float)(2.0/mc.getWindow().getGuiScale());g.pose().pushPose();g.pose().scale(scale,scale,1);
        star(g,l.iconX()+48,l.iconY()+13,alert?0xB3FF4D4D:0xB3FFFFFF);
        float ratio;
        if(reloading){
            int total=dev.gungang.acoustics.server.ShurikenItem.reloadTicks(stack);
            float left=Math.max(0,end-(mc.level.getGameTime()+partial));
            ratio=1-Math.min(1,left/total);
        }else ratio=capacity>0?Math.max(0,Math.min(1,ammo/(float)capacity)):0;
        float shown=reloading?ratio:BAR.update(ratio);
        if(reloading)BAR.reset();
        int fill=Math.round(w*shown),barTop=l.barTop();
        g.fill(x0+1,barTop+1,right+1,barTop+BAR_H+1,SHADOW);
        g.fill(x0,barTop,right,barTop+BAR_H,0x803A3B32);
        g.fill(x0,barTop,x0+fill,barTop+BAR_H,color);
        float kick=pulse(clock-shotAt,.14),pop=pulse(clock-reloadAt,.38);
        float grow=1+.10f*kick+.18f*pop;int digitColor=color;
        if(kick>0)digitColor=ArenaScreen.blend(digitColor,0xFFFFFFFF,.6f*kick);
        if(pop>0&&!alert)digitColor=ArenaScreen.blend(digitColor,0xFF9CF2B0,.75f*pop);
        float cx=x0+w/2f,cy=l.countTop()+3.5f*AMMO_SCALE;
        g.pose().pushPose();g.pose().translate(cx,cy-2.5f*kick,0);g.pose().scale(grow,grow,1);g.pose().translate(-cx,-cy,0);
        g.pose().translate(x0,l.countTop(),0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        digits(g,font,padding,0,alert?color:ArenaScreen.blend(0xFF1A2230,color,.35f));digits(g,font,count,padding.length(),digitColor);g.pose().popPose();
        var current=dev.gungang.acoustics.server.ShurikenItem.mode(stack);var modes=dev.gungang.acoustics.server.ShurikenItem.Mode.values();
        int x=right;
        for(int i=modes.length-1;i>=0;i--){
            String mode=modes[i].label.toUpperCase(java.util.Locale.ROOT);x-=font.width(mode);
            text(g,font,mode,x,l.rowTop()-11,modes[i]==current?0xFFFFFFFF:0xFF5A6474);
            if(i>0)x-=font.width(" ");
        }
        String name=stack.getHoverName().getString();int room=Math.max(1,mc.getWindow().getWidth()/4-MARGIN-(right-x+8));
        textMarquee(g,font,name,x-8-Math.min(room,font.width(name)),l.rowTop()-11,room,0xFFE2E8F0);
        g.pose().popPose();
    }
    /**
     * 38 magic book: mana count and bar (no reload), the five elements with the current one lit, and the current
     * element's left / right cooldowns.
     */
    public static void magicBook(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int screenWidth,int screenHeight){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||mc.player.isSpectator()||mc.level==null)return;
        if(PropHuntClient.hider())return;
        var stack=mc.player.getMainHandItem();if(!dev.gungang.acoustics.server.MagicBookItem.is(stack))return;
        int mana=dev.gungang.acoustics.server.MagicBookItem.mana(stack),capacity=dev.gungang.acoustics.server.MagicBookItem.capacity(stack);
        var current=dev.gungang.acoustics.server.MagicBookItem.element(stack);
        var font=mc.font;String count=String.valueOf(mana);int places=Math.max(3,count.length());
        String padding="0".repeat(places-count.length());
        var l=layout(places);int right=l.right(),w=l.countW(),x0=right-w;
        float scale=(float)(2.0/mc.getWindow().getGuiScale());g.pose().pushPose();g.pose().scale(scale,scale,1);
        boolean low=mana<=capacity*.2;int color=low?0xFFFF5555:0xFF8FD3FF;
        float ratio=capacity>0?Math.max(0,Math.min(1,mana/(float)capacity)):0;
        int fill=Math.round(w*ratio),barTop=l.barTop();
        g.fill(x0+1,barTop+1,right+1,barTop+BAR_H+1,SHADOW);
        g.fill(x0,barTop,right,barTop+BAR_H,0x803A3B32);
        g.fill(x0,barTop,x0+fill,barTop+BAR_H,color);
        g.pose().pushPose();g.pose().translate(x0,l.countTop(),0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        digits(g,font,padding,0,ArenaScreen.blend(0xFF1A2230,color,.35f));digits(g,font,count,padding.length(),low?color:0xFFFFFFFF);g.pose().popPose();
        var elements=dev.gungang.acoustics.server.MagicBookItem.Element.values();int x=right;
        for(int i=elements.length-1;i>=0;i--){
            String label=elements[i].label;x-=font.width(label);
            text(g,font,label,x,l.rowTop()-11,elements[i]==current?elements[i].color:ArenaScreen.blend(0xFF2A303A,elements[i].color,.35f));
            if(i>0)x-=font.width(" ");
        }
        long now=mc.level.getGameTime();
        String cooldowns="L "+seconds(dev.gungang.acoustics.server.MagicBookItem.cooldown(stack,current,false)-now)
                +"  R "+seconds(dev.gungang.acoustics.server.MagicBookItem.cooldown(stack,current,true)-now);
        text(g,font,cooldowns,right-font.width(cooldowns),l.rowTop()-22,0xFFB8C2D0);
        String name=stack.getHoverName().getString();int room=Math.max(1,mc.getWindow().getWidth()/4-MARGIN-(right-x+8));
        textMarquee(g,font,name,x-8-Math.min(room,font.width(name)),l.rowTop()-11,room,0xFFE2E8F0);
        g.pose().popPose();
    }
    /**
     * 41 moon staff: the beamed ally's health as the count (000 with no target) and as the bar (white, yellow at half
     * health, red when 위급), their name where a gun shows its fire modes, and the 조정관 (근접 / 위급) and the right-click
     * cure cooldown above.
     */
    public static void moonStaff(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int screenWidth,int screenHeight){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||mc.player.isSpectator()||mc.level==null||PropHuntClient.hider())return;
        var stack=mc.player.getMainHandItem();if(!dev.gungang.acoustics.server.MoonStaffItem.is(stack))return;
        int id=dev.gungang.acoustics.server.MoonStaffItem.target(stack);
        var target=id<0?null:mc.level.getEntity(id) instanceof net.minecraft.world.entity.LivingEntity living&&living.isAlive()?living:null;
        int health=target==null?0:(int)Math.ceil(target.getHealth());float max=target==null?1:Math.max(1,target.getMaxHealth());
        var font=mc.font;String count=String.valueOf(health);int places=Math.max(3,count.length());
        String padding="0".repeat(places-count.length());
        var l=layout(places);int right=l.right(),w=l.countW(),x0=right-w;
        float scale=(float)(2.0/mc.getWindow().getGuiScale());g.pose().pushPose();g.pose().scale(scale,scale,1);
        var colors=dev.gungang.acoustics.server.EffectColors.client(mc.player.getUUID(),"moon_staff");
        int beam=0xFF000000|dev.gungang.acoustics.server.EffectColors.pulse(colors,mc.level.getGameTime()/20.0);
        int color=target==null?0xFF5A6474:dev.gungang.acoustics.server.MoonStaff.critical(target)?0xFFFF5555:target.getHealth()<=max*.5f?0xFFFFD84A:0xFFFFFFFF;
        int fill=target==null?0:Math.round(w*Math.max(0,Math.min(1,target.getHealth()/max))),barTop=l.barTop();
        g.fill(x0+1,barTop+1,right+1,barTop+BAR_H+1,SHADOW);
        g.fill(x0,barTop,right,barTop+BAR_H,0x803A3B32);
        g.fill(x0,barTop,x0+fill,barTop+BAR_H,color);
        g.pose().pushPose();g.pose().translate(x0,l.countTop(),0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        digits(g,font,padding,0,ArenaScreen.blend(0xFF1A2230,color,.35f));digits(g,font,count,padding.length(),target==null?0xFF5A6474:0xFFFFFFFF);g.pose().popPose();
        String who=target==null?"—":target.getName().getString();int x=right-font.width(who);
        text(g,font,who,x,l.rowTop()-11,target==null?0xFF5A6474:beam);
        long now=mc.level.getGameTime();
        boolean critical=dev.gungang.acoustics.server.MoonStaffItem.critical(stack);
        String mode=critical?"위급":"근접",cooldowns="  R "+seconds(dev.gungang.acoustics.server.MoonStaffItem.cureReady(stack)-now);
        int modeX=right-font.width(cooldowns)-font.width(mode);
        text(g,font,mode,modeX,l.rowTop()-22,critical?0xFFFF5555:0xFF39FF14);
        text(g,font,cooldowns,modeX+font.width(mode),l.rowTop()-22,0xFFB8C2D0);
        String name=stack.getHoverName().getString();int room=Math.max(1,mc.getWindow().getWidth()/4-MARGIN-(right-x+8));
        textMarquee(g,font,name,x-8-Math.min(room,font.width(name)),l.rowTop()-11,room,0xFFE2E8F0);
        g.pose().popPose();
    }
    /**
     * 38 vampire knives: magazine count and bar like a gun (crimson reload progress while reloading), a fan of knives
     * as the icon, and the dark orb's cooldown and health cost above.
     */
    public static void vampireKnives(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int screenWidth,int screenHeight){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||mc.player.isSpectator()||mc.level==null||PropHuntClient.hider())return;
        var stack=mc.player.getMainHandItem();if(!dev.gungang.acoustics.server.VampireKnivesItem.is(stack))return;
        int actual=dev.gungang.acoustics.server.VampireKnivesItem.ammo(stack),capacity=dev.gungang.acoustics.server.VampireKnivesItem.capacity(stack);
        long end=dev.gungang.acoustics.server.VampireKnivesItem.reloadEnd(stack),now=mc.level.getGameTime();
        boolean reloading=end>0;
        double clock=System.nanoTime()/1e9;
        String key=mc.player.getInventory().selected+"|vampire_knives";
        if(!key.equals(animatedGun)){animatedGun=key;BAR.reset();lastAmmo=actual;shotAt=reloadAt=-10;shurikenStepAt=clock;}
        // Like the shuriken: a throw spends a round per knife at once, the count runs down one at a time. A reload snaps up.
        if(actual>lastAmmo){lastAmmo=actual;reloadAt=clock;}
        else if(actual<lastAmmo&&clock-shurikenStepAt>=SHURIKEN_STEP){lastAmmo--;shotAt=shurikenStepAt=clock;}
        int ammo=lastAmmo;
        boolean alert=reloading||ammo<=capacity*.25;
        int color=alert?0xFFFF5555:ammo<=capacity*.5?0xFFFFFF55:0xFFFFFFFF;
        var font=mc.font;String count=String.valueOf(ammo);int places=Math.max(3,count.length());
        String padding="0".repeat(places-count.length());
        var l=layout(places);int right=l.right(),w=l.countW(),x0=right-w;
        float scale=(float)(2.0/mc.getWindow().getGuiScale());g.pose().pushPose();g.pose().scale(scale,scale,1);
        var colors=dev.gungang.acoustics.server.EffectColors.client(mc.player.getUUID(),dev.gungang.acoustics.server.VampireKnives.KNIFE_COLORS);
        int crimson=0xFF000000|colors[0];
        int fan=dev.gungang.acoustics.server.VampireKnivesItem.fanLevel(stack),levels=dev.gungang.acoustics.server.VampireKnivesItem.FAN_LEVELS;
        knifeFan(g,l.iconX()+48,l.iconY()+14,alert?0xB3FF4D4D:(0xB3000000|colors[0]),8+5*fan);
        // The picked fan width: five pips under the icon, lit up to the level.
        for(int i=0;i<levels;i++){int px=l.iconX()+48-(levels*4-1)/2+i*4;g.fill(px,l.iconY()+20,px+3,l.iconY()+22,i<=fan?crimson:0x803A3B32);}
        float ratio;
        if(reloading){
            float left=Math.max(0,end-(now+partial));
            ratio=1-Math.min(1,left/dev.gungang.acoustics.server.VampireKnivesItem.reloadTicks(stack));
        }else ratio=capacity>0?Math.max(0,Math.min(1,ammo/(float)capacity)):0;
        float shown=reloading?ratio:BAR.update(ratio);
        if(reloading)BAR.reset();
        int fill=Math.round(w*shown),barTop=l.barTop();
        g.fill(x0+1,barTop+1,right+1,barTop+BAR_H+1,SHADOW);
        g.fill(x0,barTop,right,barTop+BAR_H,0x803A3B32);
        g.fill(x0,barTop,x0+fill,barTop+BAR_H,reloading?crimson:color);
        float kick=pulse(clock-shotAt,.14),pop=pulse(clock-reloadAt,.38);
        float grow=1+.10f*kick+.18f*pop;int digitColor=color;
        if(kick>0)digitColor=ArenaScreen.blend(digitColor,0xFFFFFFFF,.6f*kick);
        if(pop>0&&!alert)digitColor=ArenaScreen.blend(digitColor,crimson,.6f*pop);
        float cx=x0+w/2f,cy=l.countTop()+3.5f*AMMO_SCALE;
        g.pose().pushPose();g.pose().translate(cx,cy-2.5f*kick,0);g.pose().scale(grow,grow,1);g.pose().translate(-cx,-cy,0);
        g.pose().translate(x0,l.countTop(),0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        digits(g,font,padding,0,alert?color:ArenaScreen.blend(0xFF1A2230,color,.35f));digits(g,font,count,padding.length(),digitColor);g.pose().popPose();
        long orbLeft=dev.gungang.acoustics.server.VampireKnivesItem.orbReady(stack)-now;
        boolean affordable=mc.player.getHealth()>dev.gungang.acoustics.server.VampireKnivesItem.orbCost(stack);
        String orb="암흑 구체 "+seconds(orbLeft)+"  ♥"+Math.round(dev.gungang.acoustics.server.VampireKnivesItem.orbCost(stack));
        int x=right-font.width(orb);
        text(g,font,orb,x,l.rowTop()-11,orbLeft>0?0xFF8A93A3:affordable?crimson:0xFFFF5555);
        String name=stack.getHoverName().getString();int room=Math.max(1,mc.getWindow().getWidth()/4-MARGIN-(right-x+8));
        textMarquee(g,font,name,x-8-Math.min(room,font.width(name)),l.rowTop()-11,room,0xFFE2E8F0);
        g.pose().popPose();
    }
    /** Five thin knives fanned up from one grip at (cx, cy). */
    private static void knifeFan(GuiGraphics g,int cx,int cy,int color,double spread){
        for(int k=-2;k<=2;k++){
            double angle=Math.toRadians(k*spread);double dx=Math.sin(angle),dy=-Math.cos(angle);
            for(int i=2;i<=12;i++){int px=cx+(int)Math.round(dx*i),py=cy+(int)Math.round(dy*i);int half=i<9?1:0;g.fill(px-half,py,px+half+1,py+1,color);}
        }
        g.fill(cx-2,cy,cx+3,cy+4,color);
    }
    public static void toe(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int screenWidth,int screenHeight){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||mc.player.isSpectator()||PropHuntClient.hider())return;
        var stack=mc.player.getMainHandItem();if(!dev.gungang.acoustics.server.ToeItem.is(stack))return;
        var tag=stack.getOrCreateTag();int length=tag.contains("ToeLength")?tag.getInt("ToeLength"):8;
        int maximum=tag.contains("ToeMaximum")?tag.getInt("ToeMaximum"):100;
        var l=layout(3);int right=l.right(),left=right-l.countW();
        float scale=(float)(2.0/mc.getWindow().getGuiScale());g.pose().pushPose();g.pose().scale(scale,scale,1);
        var colors=dev.gungang.acoustics.server.EffectColors.client(mc.player.getUUID(),"toe");int color=0xFF000000|colors[0];
        toeSilhouette(g,l.iconX(),l.iconY()+6,0xB3FFFFFF);
        g.fill(left+1,l.barTop()+1,right+1,l.barTop()+BAR_H+1,SHADOW);
        g.fill(left,l.barTop(),right,l.barTop()+BAR_H,0x803A3B32);
        g.fill(left,l.barTop(),left+Math.round(l.countW()*Math.min(1,length/(float)Math.max(1,maximum))),l.barTop()+BAR_H,color);
        String count=Integer.toString(length),padding="0".repeat(Math.max(0,3-count.length()));
        g.pose().pushPose();g.pose().translate(left,l.countTop(),0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        digits(g,mc.font,padding,0,ArenaScreen.blend(0xFF1A2230,0xFFFFFFFF,.35f));digits(g,mc.font,count,padding.length(),0xFFFFFFFF);g.pose().popPose();
        // Maximum length where a gun shows its fire modes, the weapon name to its left.
        var font=mc.font;String max="MAX "+maximum;int x=right-font.width(max);
        text(g,font,max,x,l.rowTop()-11,color);
        String name=stack.getHoverName().getString();int room=Math.max(1,mc.getWindow().getWidth()/4-MARGIN-(right-x+8));
        textMarquee(g,font,name,x-8-Math.min(room,font.width(name)),l.rowTop()-11,room,0xFFE2E8F0);
        g.pose().popPose();
    }
    /** Foot with toes pointing right, trailing a row of spikes that grow toward it. */
    private static void toeSilhouette(GuiGraphics g,int x,int y,int color){
        // Spike trail on the ground line (y+13).
        for(int i=0;i<6;i++){int sx=x+4+i*8,h=2+i;
            for(int r=0;r<h;r++){int half=Math.max(0,(h-r)*3/h);g.fill(sx+3-half,y+12-r,sx+4+half,y+13-r,color);}}
        g.fill(x+2,y+12,x+52,y+13,color);
        // Ankle, heel, sole and the toes.
        g.fill(x+55,y-2,x+63,y+7,color);
        g.fill(x+52,y+5,x+70,y+13,color);
        g.fill(x+70,y+7,x+74,y+13,color);g.fill(x+74,y+9,x+77,y+13,color);
        g.fill(x+53,y+4,x+55,y+5,color);
    }
    /** 37 glue gun: magazine count and bar like a gun (reload progress while swapping the stick), name and silhouette. */
    public static void glueGun(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int screenWidth,int screenHeight){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||mc.player.isSpectator()||mc.level==null||PropHuntClient.hider())return;
        var stack=mc.player.getMainHandItem();if(!dev.gungang.acoustics.server.GlueGunItem.is(stack))return;
        int ammo=dev.gungang.acoustics.server.GlueGunItem.ammo(stack),capacity=dev.gungang.acoustics.server.GlueGunItem.capacity(stack);
        long end=dev.gungang.acoustics.server.GlueGunItem.reloadEnd(stack);boolean reloading=end>0;
        double clock=System.nanoTime()/1e9;
        String key=mc.player.getInventory().selected+"|glue_gun";
        if(!key.equals(animatedGun)){animatedGun=key;BAR.reset();lastAmmo=ammo;shotAt=reloadAt=-10;}
        if(ammo!=lastAmmo){if(ammo<lastAmmo)shotAt=clock;else reloadAt=clock;lastAmmo=ammo;}
        // Red while reloading or empty, yellow at a quarter or less, like a gun.
        boolean alert=reloading||ammo<=0;
        int color=alert?0xFFFF5555:ammo<=capacity*.25?0xFFFFFF55:0xFFFFFFFF;
        var font=mc.font;String count=String.valueOf(ammo);int places=Math.max(3,count.length());
        String padding="0".repeat(places-count.length());
        var l=layout(places);int right=l.right(),w=l.countW(),x0=right-w;
        float scale=(float)(2.0/mc.getWindow().getGuiScale());g.pose().pushPose();g.pose().scale(scale,scale,1);
        glueGunSilhouette(g,l.iconX()+2,l.iconY()+4,alert?0xB3FF4D4D:0xB3FFFFFF);
        float ratio;
        if(reloading){
            int total=dev.gungang.acoustics.server.GlueGunItem.reloadTicks(stack);
            float left=Math.max(0,end-(mc.level.getGameTime()+partial));
            ratio=1-Math.min(1,left/total);BAR.reset();
        }else ratio=BAR.update(capacity>0?Math.max(0,Math.min(1,ammo/(float)capacity)):0);
        int fill=Math.round(w*ratio),barTop=l.barTop();
        g.fill(x0+1,barTop+1,right+1,barTop+BAR_H+1,SHADOW);
        g.fill(x0,barTop,right,barTop+BAR_H,0x803A3B32);
        g.fill(x0,barTop,x0+fill,barTop+BAR_H,color);
        float kick=pulse(clock-shotAt,.14),pop=pulse(clock-reloadAt,.38);
        float grow=1+.10f*kick+.18f*pop;int digitColor=color;
        if(kick>0)digitColor=ArenaScreen.blend(digitColor,0xFFFFFFFF,.6f*kick);
        if(pop>0&&!alert)digitColor=ArenaScreen.blend(digitColor,0xFF9CF2B0,.75f*pop);
        float cx=x0+w/2f,cy=l.countTop()+3.5f*AMMO_SCALE;
        g.pose().pushPose();g.pose().translate(cx,cy-2.5f*kick,0);g.pose().scale(grow,grow,1);g.pose().translate(-cx,-cy,0);
        g.pose().translate(x0,l.countTop(),0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        digits(g,font,padding,0,alert?color:ArenaScreen.blend(0xFF1A2230,color,.35f));digits(g,font,count,padding.length(),digitColor);g.pose().popPose();
        // Where a gun lists its fire modes: the right-click zoom, then the name.
        String mode="ZOOM";int x=right-font.width(mode);
        text(g,font,mode,x,l.rowTop()-11,0xFF5A6474);
        String name=stack.getHoverName().getString();int room=Math.max(1,mc.getWindow().getWidth()/4-MARGIN-(right-x+8));
        textMarquee(g,font,name,x-8-Math.min(room,font.width(name)),l.rowTop()-11,room,0xFFE2E8F0);
        g.pose().popPose();
    }
    /** Hot glue gun side view, nozzle to the right: stick out the back, body, nozzle, slanted grip and trigger. */
    private static void glueGunSilhouette(GuiGraphics g,int x,int y,int color){
        g.fill(x+6,y+3,x+24,y+6,color);
        g.fill(x+24,y+1,x+28,y+8,color);g.fill(x+28,y,x+62,y+9,color);
        g.fill(x+62,y+2,x+68,y+7,color);g.fill(x+68,y+3,x+72,y+6,color);g.fill(x+72,y+4,x+74,y+5,color);
        for(int i=0;i<11;i++){int shift=i/2;g.fill(x+31-shift,y+9+i,x+42-shift,y+10+i,color);}
        g.fill(x+46,y+9,x+49,y+14,color);g.fill(x+42,y+15,x+50,y+16,color);g.fill(x+49,y+12,x+51,y+16,color);
    }
    private static String seconds(long ticks){return ticks<=0?"OK":String.format(java.util.Locale.ROOT,"%.1fs",ticks/20.0);}
    /** Seconds per round of the shuriken count's run-down, and when it last stepped. */
    private static final double SHURIKEN_STEP=.045;
    private static double shurikenStepAt=-10;
    /** Four-pointed star silhouette centred on (cx, cy). */
    private static void star(GuiGraphics g,int cx,int cy,int color){
        for(int i=0;i<=11;i++){int half=Math.max(0,(11-i)/4);
            g.fill(cx-half,cy-i,cx+half+1,cy-i+1,color);g.fill(cx-half,cy+i,cx+half+1,cy+i+1,color);
            if(i>0){g.fill(cx-i,cy-half,cx-i+1,cy+half+1,color);g.fill(cx+i,cy-half,cx+i+1,cy+half+1,color);}}
        g.fill(cx-3,cy-3,cx+4,cy+4,color);
    }
    private static final BarTween RAPIER_BAR=new BarTween(.32,.07);
    private static double rapierFrame=-10;
    private static int lastGauge;
    private static double dashAt=-10,readyAt=-10;
    private static boolean unavailable;
    private static void rapierSilhouette(GuiGraphics g,int x,int y,int color){
        // Long tapered blade, swept knuckle guard, grip and pommel.
        g.fill(x+24,y+5,x+70,y+7,color);g.fill(x+70,y+5,x+77,y+6,color);
        g.fill(x+18,y,x+20,y+13,color);g.fill(x+9,y+5,x+24,y+8,color);
        g.fill(x+5,y+4,x+9,y+9,color);
        g.fill(x+11,y+1,x+18,y+2,color);g.fill(x+9,y+2,x+11,y+5,color);
        g.fill(x+11,y+11,x+18,y+12,color);g.fill(x+9,y+8,x+11,y+11,color);
        g.fill(x+20,y+2,x+25,y+3,color);g.fill(x+24,y+3,x+26,y+10,color);g.fill(x+20,y+10,x+25,y+11,color);
    }
    private record Api(Method getIGun,Method current,Method barrel,Method gunId,Method display,Method hud,Method hudEmpty,
                       Method index,Method gunData,Method bolt,Method capacity,Object hudEnabled,Method inventoryAmmo,Method refresh,Method fireMode,Method fireModes,Heat heat) {
        boolean enabled() throws ReflectiveOperationException {return hudEnabled==null||(Boolean)hudEnabled.getClass().getMethod("get").invoke(hudEnabled);}
    }
    /** TaCZ heat API; null on builds without it, which keep the ammo count. */
    private record Heat(Method amount,Method locked,Method data,Method max) { }
    private static Api api() {
        if(api!=null||unavailable)return api;
        try {
            Class<?> gun=Class.forName("com.tacz.guns.api.item.IGun"),timeless=Class.forName("com.tacz.guns.api.TimelessAPI");
            Class<?> display=Class.forName("com.tacz.guns.client.resource.GunDisplayInstance"),index=Class.forName("com.tacz.guns.client.resource.index.ClientGunIndex");
            Class<?> data=Class.forName("com.tacz.guns.resource.pojo.data.gun.GunData"),attachments=Class.forName("com.tacz.guns.util.AttachmentDataUtils");
            Object hudEnabled=null;
            try {hudEnabled=Class.forName("com.tacz.guns.config.client.RenderConfig").getField("GUN_HUD_ENABLE").get(null);} catch(ReflectiveOperationException ignored) { }
            Method refresh=null;
            try {
                // TaCZ refreshes the displayed count of inventory-fed guns inside its overlay; keep doing that.
                refresh=Class.forName("com.tacz.guns.client.gui.overlay.GunHudOverlay").getDeclaredMethod("handleCacheCount",
                        net.minecraft.client.player.LocalPlayer.class,ItemStack.class,data,gun,boolean.class);
                refresh.setAccessible(true);
            } catch(ReflectiveOperationException|RuntimeException ignored) {refresh=null;}
            Heat heat=null;
            try {
                heat=new Heat(gun.getMethod("getHeatAmount",ItemStack.class),gun.getMethod("isOverheatLocked",ItemStack.class),data.getMethod("getHeatData"),
                        Class.forName("com.tacz.guns.resource.pojo.data.gun.GunHeatData").getMethod("getHeatMax"));
            } catch(ReflectiveOperationException|LinkageError ignored) {heat=null;}
            api=new Api(gun.getMethod("getIGunOrNull",ItemStack.class),gun.getMethod("getCurrentAmmoCount",ItemStack.class),gun.getMethod("hasBulletInBarrel",ItemStack.class),
                    gun.getMethod("getGunId",ItemStack.class),timeless.getMethod("getGunDisplay",ItemStack.class),display.getMethod("getHUDTexture"),display.getMethod("getHudEmptyTexture"),
                    timeless.getMethod("getClientGunIndex",ResourceLocation.class),index.getMethod("getGunData"),data.getMethod("getBolt"),
                    attachments.getMethod("getAmmoCountWithAttachment",ItemStack.class,data),hudEnabled,gun.getMethod("useInventoryAmmo",ItemStack.class),refresh,
                    gun.getMethod("getFireMode",ItemStack.class),data.getMethod("getFireModeSet"),heat);
        } catch(ReflectiveOperationException|LinkageError missing) {unavailable=true;}
        return api;
    }
    @SubscribeEvent public static void overlay(RenderGuiOverlayEvent.Pre event) {
        if(!event.getOverlay().id().equals(OVERLAY))return;
        var player=Minecraft.getInstance().player;
        if(player!=null&&dev.gungang.acoustics.server.BaseDefenseDurability.managed(player.getMainHandItem())){event.setCanceled(true);return;}
        if(PropHuntClient.hider()){event.setCanceled(true);return;}
        var api=api();if(api==null)return;
        try {
            event.setCanceled(true);
            if(api.enabled()){
                boolean tilted=HudTilt.beginRight(event.getGuiGraphics());
                try{draw(event.getGuiGraphics(),api);}finally{HudTilt.endRight(event.getGuiGraphics(),tilted);}
            }
        } catch(ReflectiveOperationException|RuntimeException failure) {
            // Unexpected TaCZ build: stop replacing and let its own overlay draw from the next frame.
            unavailable=true;TaczAmmoHud.api=null;
            com.mojang.logging.LogUtils.getLogger().warn("[GunGang] TaCZ ammo HUD replacement disabled: {}",failure.toString());
        }
    }
    private static void draw(GuiGraphics g,Api api) throws ReflectiveOperationException {
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui)return;
        ItemStack stack=mc.player.getMainHandItem();
        Object gun=api.getIGun().invoke(null,stack);if(gun==null)return;
        Optional<?> display=(Optional<?>)api.display().invoke(null,stack);if(display.isEmpty())return;
        Object gunId=api.gunId().invoke(gun,stack);
        Optional<?> index=(Optional<?>)api.index().invoke(null,gunId);
        Object data=index.isPresent()?api.gunData().invoke(index.get()):null;
        if(data!=null&&api.refresh()!=null)api.refresh().invoke(null,mc.player,stack,data,gun,api.inventoryAmmo().invoke(gun,stack));
        int ammo,capacity,color;boolean alert;
        Object heatData=data!=null&&api.heat()!=null&&HEAT_GAUGE.contains(String.valueOf(gunId))?api.heat().data().invoke(data):null;
        if(heatData!=null) {
            // Heat gauge: 000-100 percent, yellow from 75, red while overheat-locked.
            float max=((Number)api.heat().max().invoke(heatData)).floatValue(),heat=((Number)api.heat().amount().invoke(gun,stack)).floatValue();
            ammo=max>0?Math.round(Math.max(0,Math.min(1,heat/max))*100):0;capacity=100;
            alert=(Boolean)api.heat().locked().invoke(gun,stack);
            color=alert?0xFFFF5555:ammo>=75?0xFFFFFF55:0xFFFFFFFF;
        } else {
            // A round chambered in a closed-bolt gun counts toward the magazine, as in TaCZ's own HUD.
            boolean openBolt=data!=null&&"OPEN_BOLT".equals(String.valueOf(api.bolt().invoke(data)));
            ammo=(Integer)api.current().invoke(gun,stack)+((Boolean)api.barrel().invoke(gun,stack)&&!openBolt?1:0);
            capacity=data==null?0:(Integer)api.capacity().invoke(null,stack,data);
            if(dev.gungang.acoustics.server.PropAwn.is(stack))capacity=1;
            alert=ammo<=0;
            color=alert?0xFFFF5555:capacity>0&&ammo<=capacity*.25?0xFFFFFF55:0xFFFFFFFF;
        }
        // Most gun packs define no empty silhouette (null), e.g. while a reload has emptied the magazine: use the normal one tinted red.
        var texture=(ResourceLocation)api.hud().invoke(display.get());
        if(alert){var empty=(ResourceLocation)api.hudEmpty().invoke(display.get());if(empty!=null)texture=empty;}

        float scale=(float)(2.0/mc.getWindow().getGuiScale());
        int width=mc.getWindow().getWidth()/2,height=mc.getWindow().getHeight()/2,right=width-MARGIN,bottom=height-MARGIN;
        // An unlimited magazine (e.g. the laser pistol's 9999) reads "∞" in both the count and the total.
        boolean infinite=heatData==null&&ammo>=9000;
        var font=mc.font;String count=infinite?"":String.valueOf(ammo);
        // Always three digits so the number keeps one width from full to empty.
        int places=Math.max(3,count.length());
        String padding="0".repeat(places-count.length());
        var layout=layout(places);int countW=layout.countW(),countTop=layout.countTop(),barTop=layout.barTop(),rowTop=layout.rowTop();
        int iconW=Math.round(ICON_W*ICON_SCALE),iconH=Math.round(ICON_H*ICON_SCALE);
        // Total rounds left (magazine + reserve, counting down with every shot) small between the silhouette and the
        // count, in the GUNGANG font, for guns that carry their reserve on the stack (기지방어's bought ammunition).
        net.minecraft.network.chat.Component mags=null;boolean empty=false,magsInfinite=infinite;
        if(!infinite&&heatData==null&&stack.hasTag()&&stack.getTag().contains("DummyAmmo")){
            int reserve=stack.getTag().getInt("DummyAmmo");
            empty=ammo+reserve<=0;
            if(reserve>=9999)magsInfinite=true;else mags=HudText.gungang(String.valueOf(Math.max(0,ammo)+reserve));
        }
        float magScale=1.4f;
        int magW=magsInfinite?Math.round(INFINITY_W*magScale)+6:mags==null?0:Math.round(font.width(mags)*magScale)+6;
        g.pose().pushPose();g.pose().scale(scale,scale,1);
        if(mags!=null||magsInfinite){
            float mx=right-countW-6-magW+3,my=rowTop+Math.max(0,(Math.round(ICON_H*ICON_SCALE)-Math.round(8*magScale))/2f);
            g.pose().pushPose();g.pose().translate(mx,my,0);g.pose().scale(magScale,magScale,1);
            int magColor=empty?0xFFFF7A7A:0xFFD8D8D0;
            if(magsInfinite)infinity(g,0,1,magColor);
            else{g.drawString(font,mags,1,1,SHADOW,false);g.drawString(font,mags,0,0,magColor,false);}
            g.pose().popPose();
        }
        if(texture!=null) {
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            if(alert)RenderSystem.setShaderColor(1,.3f,.3f,ICON_ALPHA);else RenderSystem.setShaderColor(1,1,1,ICON_ALPHA);
            int ix=layout.iconX()-magW,iy=layout.iconY();
            g.blit(texture,ix,iy,iconW,iconH,0,0,ICON_W,ICON_H,ICON_W,ICON_H);
            RenderSystem.setShaderColor(1,1,1,1);
        }
        float ratio=capacity>0?Math.max(0,Math.min(1,ammo/(float)capacity)):ammo>0?1:0;
        // Switching weapons (or slots) snaps; firing and reloading on the same gun animate.
        String key=mc.player.getInventory().selected+"|"+gunId;
        if(!key.equals(animatedGun)){animatedGun=key;BAR.reset();lastAmmo=ammo;shotAt=reloadAt=-10;}
        boolean heat=heatData!=null;double clock=System.nanoTime()/1e9;
        if(ammo!=lastAmmo){
            // Heat climbs while firing, so for the heat gauge a rise is the shot.
            if(ammo<lastAmmo!=heat)shotAt=clock;else reloadAt=clock;
            lastAmmo=ammo;
        }
        float shown=BAR.update(ratio);
        int x0=right-countW,fill=Math.round(countW*shown);
        g.fill(x0+1,barTop+1,right+1,barTop+BAR_H+1,SHADOW);
        g.fill(x0,barTop,right,barTop+BAR_H,0x803A3B32);
        g.fill(x0,barTop,x0+fill,barTop+BAR_H,color);
        float flash=BAR.flash();
        if(flash>0){
            // The rounds just spent linger white and fade; reloaded rounds glow as the bar fills.
            int lo=x0+Math.round(countW*BAR.flashLow()),hi=x0+Math.round(countW*BAR.flashHigh());
            int alpha=Math.round((BAR.rising()?150:230)*flash);
            if(hi>lo)g.fill(lo,barTop-(BAR.rising()?0:1),hi,barTop+BAR_H+(BAR.rising()?0:1),alpha<<24|0xFFFFFF);
        }
        double sinceReload=clock-reloadAt;
        if(sinceReload>=0&&sinceReload<.5&&fill>0){
            // A sheen sweeps across the refilled bar.
            float t=(float)(sinceReload/.5);int sweep=x0+Math.round((countW+16)*t)-16;
            int a=Math.max(x0,sweep),b=Math.min(x0+fill,sweep+10);
            if(b>a)g.fill(a,barTop,b,barTop+BAR_H,Math.round(170*(1-t))<<24|0xFFFFFF);
        }
        // Shot: a quick upward kick and white flash. Reload: a larger pulse that settles, tinted green.
        float kick=pulse(clock-shotAt,.14),pop=pulse(clock-reloadAt,.38);
        float grow=1+.10f*kick+.18f*pop;
        int digitColor=color;
        if(kick>0)digitColor=ArenaScreen.blend(digitColor,0xFFFFFFFF,.6f*kick);
        if(pop>0&&!alert)digitColor=ArenaScreen.blend(digitColor,0xFF9CF2B0,.75f*pop);
        float cx=x0+countW/2f,cy=countTop+3.5f*AMMO_SCALE;
        g.pose().pushPose();g.pose().translate(cx,cy-2.5f*kick,0);g.pose().scale(grow,grow,1);g.pose().translate(-cx,-cy,0);
        g.pose().translate(x0,countTop,0);g.pose().scale(AMMO_SCALE,AMMO_SCALE,1);
        if(infinite){
            // One large pixel-drawn infinity sign centred in the count's three-digit box (the HUD fonts have no ∞ glyph).
            float box=countW/AMMO_SCALE,size=1.4f;
            g.pose().translate(box/2-INFINITY_W*size/2,0,0);g.pose().scale(size,size,1);
            infinity(g,0,0,digitColor);
        }else{
            // An empty magazine shows a solid red "000" instead of dimmed padding.
            digits(g,font,padding,0,alert?color:ArenaScreen.blend(0xFF1A2230,color,.35f));
            digits(g,font,count,padding.length(),digitColor);
        }
        g.pose().popPose();
        // Fire selector to the right of the name: every mode the gun has, the current one lit.
        String current=String.valueOf(api.fireMode().invoke(gun,stack));
        var modes=new java.util.ArrayList<String>();
        if(data!=null&&api.fireModes().invoke(data) instanceof java.util.List<?> set)for(Object mode:set)if(!"UNKNOWN".equals(String.valueOf(mode)))modes.add(String.valueOf(mode));
        if(modes.isEmpty()&&!"UNKNOWN".equals(current))modes.add(current);
        int x=right;
        for(int i=modes.size()-1;i>=0;i--) {
            String mode=modes.get(i);x-=font.width(mode);
            text(g,font,mode,x,rowTop-11,mode.equals(current)?0xFFFFFFFF:0xFF5A6474);
            if(i>0)x-=font.width(" ");
        }
        int nameRight=modes.isEmpty()?right:x-8;
        String name=stack.getHoverName().getString();int room=Math.max(1,width/2-MARGIN-(right-nameRight));
        textMarquee(g,font,name,nameRight-Math.min(room,font.width(name)),rowTop-11,room,0xFFE2E8F0);
        g.pose().popPose();
    }
    /** Ammo bar easing and the last count seen, per held gun. */
    private static final BarTween BAR=new BarTween(.32,.07);
    private static String animatedGun;
    private static int lastAmmo;
    private static double shotAt=-10,reloadAt=-10;
    /** An "8" lying on its side: two loops touching in the middle, drawn in pixels since no HUD font has "∞". */
    private static final String[] INFINITY={
        ".###...###.",
        "#...#.#...#",
        "#....#....#",
        "#...#.#...#",
        ".###...###."};
    private static final int INFINITY_W=INFINITY[0].length();
    private static void infinity(GuiGraphics g,int x,int y,int color){
        for(int pass=0;pass<2;pass++){
            int c=pass==0?SHADOW:color,o=pass==0?1:0;
            for(int row=0;row<INFINITY.length;row++)for(int col=0;col<INFINITY_W;col++)
                if(INFINITY[row].charAt(col)=='#')g.fill(x+col+o,y+row+o,x+col+o+1,y+row+o+1,c);
        }
    }
    /** 1 at the start of an effect lasting {@code seconds}, easing out to 0. */
    private static float pulse(double elapsed,double seconds){
        if(elapsed<0||elapsed>=seconds)return 0;float t=(float)(elapsed/seconds);return (1-t)*(1-t);
    }
    /** Width of the widest number-font digit, so every digit gets the same cell. */
    private static int digitCell(net.minecraft.client.gui.Font font) {
        int cell=0;for(char c='0';c<='9';c++)cell=Math.max(cell,HudText.numberWidth(String.valueOf(c)));return cell;
    }
    /**
     * Tabular digits: each character centred in a fixed cell so the count does not shift as it changes.
     * Drawn with the black HUD number shadow (HudText.drawNumber).
     */
    static void digits(GuiGraphics g,net.minecraft.client.gui.Font font,String text,int firstCell,int color) {
        int cell=digitCell(font);
        for(int i=0;i<text.length();i++) {
            String c=String.valueOf(text.charAt(i));int x=(firstCell+i)*cell+(cell-HudText.numberWidth(c))/2;
            HudText.drawNumber(g,HudText.number(c),x,0,color);
        }
    }
    /** Text with a translucent drop shadow instead of vanilla's opaque one. */
    /** {@link #text} in a box {@code width} wide, scrolling when longer (Marquee); shadow and text move together. */
    static void textMarquee(GuiGraphics g,net.minecraft.client.gui.Font font,String text,int x,int y,int width,int color) {
        if(font.width(text)<=width){text(g,font,text,x,y,color);return;}
        Marquee.draw(g,font,text,x+1,y+1,width,SHADOW,false);
        Marquee.draw(g,font,text,x,y,width,color,false);
    }
    static void text(GuiGraphics g,net.minecraft.client.gui.Font font,String text,int x,int y,int color) {
        // Black text (the "은신" tag) would vanish into its shadow: a light outline instead.
        if((color&0xFFFFFF)==0){for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)if(dx!=0||dy!=0)g.drawString(font,text,x+dx,y+dy,0xFFC8CED6,false);g.drawString(font,text,x,y,color,false);return;}
        g.drawString(font,text,x+1,y+1,SHADOW,false);
        g.drawString(font,text,x,y,color,false);
    }
    private TaczAmmoHud() { }
}
