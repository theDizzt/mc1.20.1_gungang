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

    /**
     * The ice around a frozen body: whole Minecraft ice blocks (1x1x1 tiles of the ice texture, like placed ice) stacked
     * over its hitbox, e.g. 1x2 blocks for a player. Faces between the blocks are left out so it reads as one block of ice.
     */
    @SubscribeEvent public static void encase(RenderLivingEvent.Post<?,?> event){
        var entity=event.getEntity();if(!frozen(entity))return;
        var mc=Minecraft.getInstance();
        // The local player's own body in first person is not drawn; their screen shows the ice instead.
        if(entity==mc.player&&mc.options.getCameraType().isFirstPerson())return;
        int cols=Math.max(1,(int)Math.ceil(entity.getBbWidth()+.2f)),rows=Math.max(1,(int)Math.ceil(entity.getBbHeight()+.15f));
        var sprite=mc.getBlockRenderer().getBlockModel(Blocks.ICE.defaultBlockState()).getParticleIcon(net.minecraftforge.client.model.data.ModelData.EMPTY);
        var buffer=event.getMultiBufferSource().getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucentCull(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
        var pose=event.getPoseStack();pose.pushPose();
        // Centred on the body, sunk a hair into the floor; a little larger than whole blocks so it never z-fights the ground.
        pose.translate(-cols/2f,-.02f,-cols/2f);pose.scale(1.002f,1.002f,1.002f);
        var m=pose.last();int light=event.getPackedLight();
        float x1=cols,y1=rows,z1=cols;
        // Each face tiled into unit squares: origin, u axis, v axis (unit vectors), size in blocks along u and v, normal.
        face(buffer,m,sprite,light,0,0,0, 1,0,0, 0,0,1, cols,cols, 0,-1,0);   // bottom
        face(buffer,m,sprite,light,0,y1,z1, 1,0,0, 0,0,-1, cols,cols, 0,1,0); // top
        face(buffer,m,sprite,light,x1,0,0, -1,0,0, 0,1,0, cols,rows, 0,0,-1); // north
        face(buffer,m,sprite,light,0,0,z1, 1,0,0, 0,1,0, cols,rows, 0,0,1);   // south
        face(buffer,m,sprite,light,0,0,0, 0,0,1, 0,1,0, cols,rows, -1,0,0);   // west
        face(buffer,m,sprite,light,x1,0,z1, 0,0,-1, 0,1,0, cols,rows, 1,0,0); // east
        pose.popPose();
    }
    private static void face(com.mojang.blaze3d.vertex.VertexConsumer buffer,com.mojang.blaze3d.vertex.PoseStack.Pose m,net.minecraft.client.renderer.texture.TextureAtlasSprite sprite,int light,
                             float ox,float oy,float oz,float ux,float uy,float uz,float vx,float vy,float vz,int nu,int nv,float nx,float ny,float nz){
        float u0=sprite.getU0(),u1=sprite.getU1(),v0=sprite.getV0(),v1=sprite.getV1();
        for(int i=0;i<nu;i++)for(int j=0;j<nv;j++){
            float ax=ox+ux*i+vx*j,ay=oy+uy*i+vy*j,az=oz+uz*i+vz*j;
            // u x v is the outward normal, so (0,0) (1,0) (1,1) (0,1) in (u,v) is counter-clockwise from outside; texture top at +v.
            vertex(buffer,m,ax,ay,az,u0,v1,light,nx,ny,nz);
            vertex(buffer,m,ax+ux,ay+uy,az+uz,u1,v1,light,nx,ny,nz);
            vertex(buffer,m,ax+ux+vx,ay+uy+vy,az+uz+vz,u1,v0,light,nx,ny,nz);
            vertex(buffer,m,ax+vx,ay+vy,az+vz,u0,v0,light,nx,ny,nz);
        }
    }
    private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer buffer,com.mojang.blaze3d.vertex.PoseStack.Pose m,float x,float y,float z,float u,float v,int light,float nx,float ny,float nz){
        // Leave the frozen player/bot/mob visible through the ice shell.
        buffer.vertex(m.pose(),x,y,z).color(255,255,255,128).uv(u,v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(m.normal(),nx,ny,nz).endVertex();
    }

    /**
     * The frozen player's screen: a cold blue tint, frost thickening toward the edges, crystals growing in from the
     * corners and a few cracks across the glass. Painted once per screen size into a texture (thousands of strokes),
     * then drawn as one quad each frame; painting it per frame with pixel fills stalled the game.
     */
    static void screen(net.minecraftforge.client.gui.overlay.ForgeGui gui,GuiGraphics g,float partial,int width,int height){
        if(!self())return;
        if(frost==null||frostWidth!=width||frostHeight!=height)paint(width,height);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        g.blit(FROST,0,0,0,0,width,height,width,height);
        RenderSystem.disableBlend();
    }
    private static final net.minecraft.resources.ResourceLocation FROST=new net.minecraft.resources.ResourceLocation(dev.gungang.acoustics.GungangAcoustics.ID,"dynamic/cryo_frost");
    private static net.minecraft.client.renderer.texture.DynamicTexture frost;
    private static int frostWidth,frostHeight;
    private static void paint(int width,int height){
        var image=new com.mojang.blaze3d.platform.NativeImage(Math.max(1,width),Math.max(1,height),true);
        fill(image,0,0,width,height,0x3A9AD8FF);
        // Frost vignette: bands of fading white-blue from each edge.
        int depth=Math.max(24,Math.min(width,height)/5);
        for(int i=0;i<depth;i+=2){
            int alpha=(int)(150*Math.pow(1-i/(double)depth,2.2));if(alpha<=0)continue;int color=alpha<<24|0xDDF3FF;
            fill(image,i,i,width-i,i+2,color);fill(image,i,height-i-2,width-i,height-i,color);
            fill(image,i,i+2,i+2,height-i-2,color);fill(image,width-i-2,i+2,width-i,height-i-2,color);
        }
        // Ice crystals: branching strokes from the corners and edges, fixed for the screen size.
        long seed=width*92821L+height;
        for(int k=0;k<26;k++){
            seed=seed*6364136223846793005L+1442695040888963407L;
            int side=(int)((seed>>>60)&3);double t=((seed>>>20)&0xFFFF)/65535.0;
            double x=side==0?0:side==1?width:t*width,y=side==2?0:side==3?height:t*height;
            double angle=side==0?0:side==1?Math.PI:side==2?Math.PI/2:-Math.PI/2;angle+=(((seed>>>8)&0xFF)/255.0-.5)*1.2;
            crystal(image,x,y,angle,depth*(.6+((seed>>>40)&0xFF)/255.0*.9),3,seed);
        }
        // Cracks across the glass.
        for(int k=0;k<4;k++){
            seed=seed*6364136223846793005L+1442695040888963407L;
            double x=width*(.15+.7*(((seed>>>16)&0xFFFF)/65535.0)),y=height*(.15+.7*(((seed>>>32)&0xFFFF)/65535.0));
            for(int b=0;b<5;b++){
                double angle=b*Math.PI*2/5+((seed>>>(b*7))&0x3F)/64.0;double cx=x,cy=y;
                for(int s=0;s<14;s++){
                    double nx=cx+Math.cos(angle)*9,ny=cy+Math.sin(angle)*9;line(image,cx,cy,nx,ny,0x70FFFFFF);
                    cx=nx;cy=ny;angle+=(((seed>>>((s+b)%50))&3)-1.5)*.18;
                }
            }
        }
        var texture=new net.minecraft.client.renderer.texture.DynamicTexture(image);
        Minecraft.getInstance().getTextureManager().register(FROST,texture); // releases the previous size's texture
        frost=texture;frostWidth=width;frostHeight=height;
    }
    private static void crystal(com.mojang.blaze3d.platform.NativeImage image,double x,double y,double angle,double length,int depth,long seed){
        double ex=x+Math.cos(angle)*length,ey=y+Math.sin(angle)*length;
        line(image,x,y,ex,ey,0x90F2FBFF);
        if(depth<=0||length<8)return;
        for(int i=1;i<=3;i++){
            double f=i/4.0,bx=x+(ex-x)*f,by=y+(ey-y)*f,spread=.75+((seed>>>(i*5+depth))&7)/20.0;
            crystal(image,bx,by,angle+spread,length*.38,depth-1,seed*31+i);
            crystal(image,bx,by,angle-spread,length*.38,depth-1,seed*17+i);
        }
    }
    private static void line(com.mojang.blaze3d.platform.NativeImage image,double x0,double y0,double x1,double y1,int color){
        int steps=(int)Math.max(1,Math.max(Math.abs(x1-x0),Math.abs(y1-y0)));
        for(int i=0;i<=steps;i++)blend(image,(int)Math.round(x0+(x1-x0)*i/steps),(int)Math.round(y0+(y1-y0)*i/steps),color);
    }
    private static void fill(com.mojang.blaze3d.platform.NativeImage image,int x0,int y0,int x1,int y1,int color){
        for(int y=Math.max(0,y0);y<Math.min(image.getHeight(),y1);y++)for(int x=Math.max(0,x0);x<Math.min(image.getWidth(),x1);x++)blend(image,x,y,color);
    }
    /** {@code color} (ARGB) drawn over the pixel, as a translucent GUI fill would be over what is below. */
    private static void blend(com.mojang.blaze3d.platform.NativeImage image,int x,int y,int color){
        if(x<0||y<0||x>=image.getWidth()||y>=image.getHeight())return;
        int dst=image.getPixelRGBA(x,y); // ABGR
        float sa=(color>>>24)/255f,da=(dst>>>24)/255f,oa=sa+da*(1-sa);if(oa<=0)return;
        int r=Math.round(((color>>16&255)*sa+(dst&255)*da*(1-sa))/oa),gr=Math.round(((color>>8&255)*sa+(dst>>8&255)*da*(1-sa))/oa),b=Math.round(((color&255)*sa+(dst>>16&255)*da*(1-sa))/oa);
        image.setPixelRGBA(x,y,Math.round(oa*255)<<24|b<<16|gr<<8|r);
    }
    private CryoClient(){}
}
