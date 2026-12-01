package dev.gungang.acoustics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.gungang.acoustics.server.StatusBarEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 빙결 on the client: frozen bodies (players and bots, from the synced health-bar statuses) stand inside a block of
 * ice; the frozen local player cannot walk, jump or use keys, and sees the world through frosted ice.
 */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID,value=Dist.CLIENT)
public final class CryoClient {
    static void init(){dev.gungang.acoustics.server.Cryo.clientFrozen=CryoClient::frozen;}
    static boolean frozen(LivingEntity entity){return entity!=null&&(StatusDamageClient.effects(entity)&StatusBarEffects.FROZEN)!=0;}
    private static boolean self(){var mc=Minecraft.getInstance();return mc.player!=null&&mc.player.isAlive()&&frozen(mc.player);}

    /** No walking, jumping or sneaking while frozen (the server also stops the body; it still falls). */
    @SubscribeEvent public static void movement(MovementInputUpdateEvent event){
        if(!self())return;
        var input=event.getInput();
        input.forwardImpulse=0;input.leftImpulse=0;input.up=input.down=input.left=input.right=false;input.jumping=false;input.shiftKeyDown=false;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST,receiveCanceled=true) public static void keys(InputEvent.InteractionKeyMappingTriggered event){
        if(self()){event.setCanceled(true);event.setSwingHand(false);}
    }

    /** The ice block around a frozen body: a translucent ice cube a little larger than its hitbox. */
    @SubscribeEvent public static void encase(RenderLivingEvent.Post<?,?> event){
        var entity=event.getEntity();if(!frozen(entity))return;
        var mc=Minecraft.getInstance();
        // The local player's own body in first person is not drawn; their screen shows the ice instead.
        if(entity==mc.player&&mc.options.getCameraType().isFirstPerson())return;
        float w=entity.getBbWidth()+.35f,h=entity.getBbHeight()+.25f;
        var pose=event.getPoseStack();pose.pushPose();
        pose.translate(-w/2,-.05,-w/2);pose.scale(w,h,w);
        mc.getBlockRenderer().renderSingleBlock(Blocks.ICE.defaultBlockState(),pose,event.getMultiBufferSource(),event.getPackedLight(),OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /**
     * The frozen player's screen: a cold blue tint, frost thickening toward the edges, crystals growing in from the
     * corners and a few cracks across the glass.
     */
    static void screen(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int width,int height){
        var mc=Minecraft.getInstance();if(mc.options.hideGui&&!self()||!self())return;
        RenderSystem.enableBlend();
        g.fill(0,0,width,height,0x3A9AD8FF);
        // Frost vignette: bands of fading white-blue from each edge.
        int depth=Math.max(24,Math.min(width,height)/5);
        for(int i=0;i<depth;i+=2){
            int alpha=(int)(150*Math.pow(1-i/(double)depth,2.2));if(alpha<=0)continue;int color=alpha<<24|0xDDF3FF;
            g.fill(i,i,width-i,i+2,color);g.fill(i,height-i-2,width-i,height-i,color);
            g.fill(i,i+2,i+2,height-i-2,color);g.fill(width-i-2,i+2,width-i,height-i-2,color);
        }
        // Ice crystals: branching strokes from the corners and edges, fixed for the screen size.
        long seed=width*92821L+height;
        for(int k=0;k<26;k++){
            seed=seed*6364136223846793005L+1442695040888963407L;
            int side=(int)((seed>>>60)&3);double t=((seed>>>20)&0xFFFF)/65535.0;
            double x=side==0?0:side==1?width:t*width,y=side==2?0:side==3?height:t*height;
            double angle=side==0?0:side==1?Math.PI:side==2?Math.PI/2:-Math.PI/2;angle+=(((seed>>>8)&0xFF)/255.0-.5)*1.2;
            crystal(g,x,y,angle,depth*(.6+((seed>>>40)&0xFF)/255.0*.9),3,seed);
        }
        // Cracks across the glass.
        for(int k=0;k<4;k++){
            seed=seed*6364136223846793005L+1442695040888963407L;
            double x=width*(.15+.7*(((seed>>>16)&0xFFFF)/65535.0)),y=height*(.15+.7*(((seed>>>32)&0xFFFF)/65535.0));
            for(int b=0;b<5;b++){
                double angle=b*Math.PI*2/5+((seed>>>(b*7))&0x3F)/64.0;double cx=x,cy=y;
                for(int s=0;s<14;s++){
                    double nx=cx+Math.cos(angle)*9,ny=cy+Math.sin(angle)*9;line(g,cx,cy,nx,ny,0x70FFFFFF);
                    cx=nx;cy=ny;angle+=(((seed>>>((s+b)%50))&3)-1.5)*.18;
                }
            }
        }
        RenderSystem.disableBlend();
    }
    private static void crystal(GuiGraphics g,double x,double y,double angle,double length,int depth,long seed){
        double ex=x+Math.cos(angle)*length,ey=y+Math.sin(angle)*length;
        line(g,x,y,ex,ey,0x90F2FBFF);
        if(depth<=0||length<8)return;
        for(int i=1;i<=3;i++){
            double f=i/4.0,bx=x+(ex-x)*f,by=y+(ey-y)*f,spread=.75+((seed>>>(i*5+depth))&7)/20.0;
            crystal(g,bx,by,angle+spread,length*.38,depth-1,seed*31+i);
            crystal(g,bx,by,angle-spread,length*.38,depth-1,seed*17+i);
        }
    }
    private static void line(GuiGraphics g,double x0,double y0,double x1,double y1,int color){
        int steps=(int)Math.max(1,Math.max(Math.abs(x1-x0),Math.abs(y1-y0)));
        for(int i=0;i<=steps;i++){int x=(int)Math.round(x0+(x1-x0)*i/steps),y=(int)Math.round(y0+(y1-y0)*i/steps);g.fill(x,y,x+1,y+1,color);}
    }
    private CryoClient(){}
}
