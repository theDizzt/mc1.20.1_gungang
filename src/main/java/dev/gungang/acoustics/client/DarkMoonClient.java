package dev.gungang.acoustics.client;

import java.util.*;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import dev.gungang.acoustics.server.*;
import net.minecraft.client.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Vanilla sword swings, state-colored trails, and moon-state rendering. */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID,value=Dist.CLIENT)
public final class DarkMoonClient implements IClientItemExtensions {
    private static final String[] NAMES={"무","암월","만월","적월"};
    private static final Map<Integer,DarkMoon.View> STATES=new HashMap<>();
    private static final Map<Integer,DarkMoon.View> PREVIOUS=new HashMap<>();
    public static DarkMoon.View view(int entity){return STATES.get(entity);}
    public static DarkMoon.View previousView(int entity){return PREVIOUS.get(entity);}
    private static List<DarkMoon.Mark> prey=List.of();
    private record Wave(DarkMoon.WaveFx fx,double born){}
    private static final List<Wave> WAVES=new ArrayList<>();
    private record Trail(Vec3 at,Vec3 dir,int color,double born){}
    private record Slash(DarkMoon.MeleeFx hit,double born){}
    private static final List<Trail> TRAILS=new ArrayList<>();
    private static final List<Slash> SLASHES=new ArrayList<>();
    private static boolean tDown,useDown;private static long nextSend;
    private static float sky,oldSky;
    public static boolean renderingSky;
    private static net.minecraft.client.multiplayer.ClientLevel world;
    public static void receive(String json){
        var mc=Minecraft.getInstance();if(mc.level==null)return;if(world!=mc.level)reset();world=mc.level;
        var frame=ServerFiles.GSON.fromJson(json,DarkMoon.Frame.class);
        var next=new HashMap<Integer,DarkMoon.View>();
        for(var v:frame.players()){
            var old=STATES.get(v.entity());if(old!=null&&old.animationStart()!=v.animationStart())PREVIOUS.put(v.entity(),old);
            next.put(v.entity(),v);
            DarkMoonMotion.observe(v);
        }
        STATES.clear();STATES.putAll(next);PREVIOUS.keySet().retainAll(next.keySet());DarkMoonMotion.retainClocks(next.keySet());prey=frame.prey();
    }
    public static void melee(DarkMoon.MeleeFx hit){
        var mc=Minecraft.getInstance();if(mc.level==null)return;if(world!=mc.level)reset();world=mc.level;
        SLASHES.add(new Slash(hit,mc.level.getGameTime()+mc.getFrameTime()));
    }
    public static void wave(DarkMoon.WaveFx fx){var mc=Minecraft.getInstance();if(mc.level!=null){if(world!=mc.level)reset();world=mc.level;if(fx.ended())WAVES.removeIf(w->w.fx.id()==fx.id());else WAVES.add(new Wave(fx,DarkMoonMotion.renderTime()));}}
    private static void reset(){DarkMoonMusic.stop();DarkMoonMotion.resetClock();STATES.clear();PREVIOUS.clear();prey=List.of();WAVES.clear();TRAILS.clear();SLASHES.clear();sky=oldSky=0;tDown=useDown=false;nextSend=0;world=null;}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){reset();}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void input(InputEvent.InteractionKeyMappingTriggered e){
        var p=Minecraft.getInstance().player;if(p!=null&&DarkMoonItem.is(p.getMainHandItem())&&(e.isAttack()||e.isUseItem())){e.setCanceled(true);e.setSwingHand(false);
            var mc=Minecraft.getInstance();
            if(e.isAttack()&&mc.screen==null&&mc.level!=null&&mc.level.getGameTime()>=nextSend){
                send("moonAttack");nextSend=mc.level.getGameTime()+1;
            }}
    }
    private static void send(String action){GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action(action,"",""));}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null){reset();return;}if(world!=null&&world!=mc.level)reset();
        boolean free=mc.screen==null&&mc.isWindowActive()&&!mc.isPaused()&&mc.player.isAlive()&&!mc.player.isSpectator()&&DarkMoonItem.is(mc.player.getMainHandItem());
        boolean t=com.mojang.blaze3d.platform.InputConstants.isKeyDown(mc.getWindow().getWindow(),GLFW.GLFW_KEY_T),use=mc.options.keyUse.isDown();
        if(free&&t&&!tDown)send("moonMode");if(free&&use&&!useDown)send("moonUse");
        if(free&&mc.options.keyAttack.isDown()&&mc.level.getGameTime()>=nextSend){send("moonAttack");nextSend=mc.level.getGameTime()+1;}
        tDown=t;useDown=use;
        boolean inside=false;long now=mc.level.getGameTime();
        if(!mc.isPaused()){
            TRAILS.removeIf(tail->now-tail.born>=3);while(TRAILS.size()>512)TRAILS.remove(0);
            SLASHES.removeIf(slash->now-slash.born>=3);while(SLASHES.size()>128)SLASHES.remove(0);
        }
        for(var v:STATES.values())if(v.domainEnd()>now&&mc.level.getEntity(v.entity()) instanceof LivingEntity p){
            var at=mc.player.position();if(Math.abs(at.x-p.getX())<=10&&Math.abs(at.y-p.getY())<=10&&Math.abs(at.z-p.getZ())<=10){inside=true;break;}
        }
        DarkMoonMusic.update(inside);
        oldSky=sky;sky=inside?1:Math.max(0,sky-.05f);
    }
    public static boolean renderingFrame;
    @net.minecraftforge.eventbus.api.SubscribeEvent public static void domainRender(net.minecraftforge.event.TickEvent.RenderTickEvent event){
        renderingFrame=event.phase==net.minecraftforge.event.TickEvent.Phase.START;
    }
    public static float skyBlend(float partial){return net.minecraft.util.Mth.lerp(partial,oldSky,sky);}
    public static void grip(PoseStack pose,LivingEntity entity,HumanoidArm arm){
        if(arm==entity.getMainArm()&&DarkMoonItem.is(entity.getMainHandItem()))
            pose.mulPose(Axis.YP.rotationDegrees(90*(arm==HumanoidArm.RIGHT?1:-1)));
    }
    // Use Minecraft's own first-person attack/equip transforms, without per-hit tuning.
    private static void vertex(VertexConsumer out,org.joml.Matrix4f m,Vec3 v,int color,int alpha){out.vertex(m,(float)v.x,(float)v.y,(float)v.z).color(color>>16&255,color>>8&255,color&255,alpha).endVertex();}
    private static void quad(VertexConsumer out,org.joml.Matrix4f m,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,int alpha){vertex(out,m,a,color,alpha);vertex(out,m,b,color,alpha);vertex(out,m,c,color,alpha);vertex(out,m,d,color,alpha);}
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        var camera=event.getCamera().getPosition();var buffers=mc.renderBuffers().bufferSource();var pose=event.getPoseStack();long time=mc.level.getGameTime();
        for(var s:STATES.values())if(mc.level.getEntity(s.entity()) instanceof LivingEntity p&&p.isAlive()){
            var at=p.getPosition(event.getPartialTick()).subtract(camera);
            if(p!=mc.player||!mc.options.getCameraType().isFirstPerson()){
                pose.pushPose();pose.translate(at.x,at.y+p.getBbHeight()+.65,at.z);pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                DarkMoonIcons.render(buffers.getBuffer(DarkMoonFx.SURFACE),pose.last().pose(),s.mode());pose.popPose();
            }
            if(s.domainEnd()>time){double at2=time+event.getPartialTick();DarkMoonDomain.render(buffers.getBuffer(DarkMoonFx.SURFACE),pose.last().pose(),at,s.domainEnd()-at2,at2);}
            if(s.shadowEnd()>time&&s.mode()==DarkMoon.DARK){
                var behind=Vec3.directionFromRotation(0,p.getYRot()).scale(-1.2);
                pose.pushPose();pose.translate(at.x+behind.x,at.y+1.4,at.z+behind.z);pose.mulPose(Axis.YP.rotationDegrees(-p.getYRot()));pose.mulPose(Axis.ZP.rotationDegrees(-25));
                var stack=new ItemStack(GadgetItems.DARK_MOON.get());stack.getOrCreateTag().putInt("DarkMoonMode",1);
                mc.getItemRenderer().renderStatic(stack,ItemDisplayContext.NONE,15728880,OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);pose.popPose();
            }
        }
        double now=time+event.getPartialTick(),waveTime=DarkMoonMotion.renderTime();WAVES.removeIf(w->(waveTime-w.born)*20*w.fx.speed()>w.fx.range()+DarkMoon.WAVE_DEPTH/2);
        var out=buffers.getBuffer(DarkMoonFx.SURFACE);var matrix=pose.last().pose();
        for(var w:WAVES){var f=w.fx;double age=Math.max(0,waveTime-w.born)*20*f.speed();var dir=new Vec3(f.dx(),f.dy(),f.dz());
            var centre=new Vec3(f.x(),f.y(),f.z()).add(dir.scale(age)).subtract(camera);
            // Only the first-person observer hides a wave intersecting their camera space.
            // Other observers and third-person views see it immediately after emission.
            if(mc.options.getCameraType().isFirstPerson()&&DarkMoonWaveModel.obscuresCamera(centre,dir))continue;
            DarkMoonWaveModel.render(buffers,pose,centre,dir,f.color());
        }
        for(var slash:SLASHES){
            double age=now-slash.born;if(age<0||age>=3)continue;
            var h=slash.hit;var dir=new Vec3(h.dx(),h.dy(),h.dz());
            var right=new Vec3(dir.z,0,-dir.x).normalize();if(right.lengthSqr()<.01)right=new Vec3(1,0,0);var up=right.cross(dir).normalize();
            var centre=new Vec3(h.x(),h.y(),h.z()).subtract(camera);var corners=new Vec3[8];
            for(int i=0;i<8;i++)corners[i]=centre.add(right.scale((i&1)==0?-h.width():h.width())).add(up.scale((i&2)==0?-h.height():h.height())).add(dir.scale((i&4)==0?-h.depth():h.depth()));
            int alpha=(int)(130*(1-age/3));
            int[][] faces={{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}};
            for(var face:faces)framed(out,matrix,corners[face[0]],corners[face[1]],corners[face[2]],corners[face[3]],h.color(),alpha);
        }
        DarkMoonWaveModel.flush(buffers);
        buffers.endBatch(DarkMoonFx.SURFACE);
        buffers.endBatch(RenderType.lightning());
        for(var target:prey){pose.pushPose();pose.translate(target.x()-camera.x,target.y()-camera.y,target.z()-camera.z);pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());pose.scale(-.025f,-.025f,.025f);
            mc.font.drawInBatch("◆",-mc.font.width("◆")/2f,0,0xFFFF3355,false,pose.last().pose(),buffers,net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH,0,15728880);pose.popPose();}
    }
    private static void framed(VertexConsumer out,org.joml.Matrix4f m,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,int alpha){
        quad(out,m,a,b,c,d,color,alpha/2);
        var centre=a.add(b).add(c).add(d).scale(.25);double inset=.06;
        var aa=a.lerp(centre,inset);var bb=b.lerp(centre,inset);var cc=c.lerp(centre,inset);var dd=d.lerp(centre,inset);
        int edge=DarkMoon.COLORS[DarkMoon.DARK];
        quad(out,m,a,b,bb,aa,edge,alpha);quad(out,m,b,c,cc,bb,edge,alpha);quad(out,m,c,d,dd,cc,edge,alpha);quad(out,m,d,a,aa,dd,edge,alpha);
    }
    /** The state's HUD color: 암월's own color is too dark to read, so it uses a light purple. */
    private static int color(int mode){return 0xFF000000|(mode==DarkMoon.DARK?0xBDA1F2:DarkMoon.COLORS[mode]);}
    /** Secondary bars ({@link AuxBar}) for 40 Dark Moon: state time, then the state's skill, then the 공격 무효화 guard. Returns the next y. */
    static int gauges(net.minecraft.client.gui.GuiGraphics g,int center,int y,int width,int height,float partial){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.level==null)return y;var s=STATES.get(mc.player.getId());if(s==null)return y;
        long now=mc.level.getGameTime();float at=now+partial;int mode=s.mode(),color=color(mode);
        if(mode==DarkMoon.NONE&&!DarkMoonItem.is(mc.player.getMainHandItem())&&s.modeReady()<=now&&s.guardEnd()<=now)return y;
        if(mode==DarkMoon.NONE){
            float left=Math.max(0,s.modeReady()-at);
            if(left>0||DarkMoonItem.is(mc.player.getMainHandItem())){
                AuxBar.draw(g,center,y,width,height,AuxBar.Kind.COOLDOWN,color,DarkMoon.MODE_COOLDOWN-left,DarkMoon.MODE_COOLDOWN,
                        left>0?AuxBar.seconds(left):"",left>0?Lang.tr("[무] 암월까지"):Lang.tr("[무] 암월 진입 가능"),partial);y-=height+4;
            }
        }else{
            String caption="["+Lang.tr(NAMES[mode])+"]";
            if(mode==DarkMoon.FULL)caption+=" "+Lang.format("적월까지 %d초",Math.max(0,(s.modeMax()-s.remaining()+19)/20));
            AuxBar.draw(g,center,y,width,height,AuxBar.Kind.OTHER,color,s.remaining(),s.modeMax(),AuxBar.seconds(s.remaining()),caption,partial);y-=height+4;
        }
        if(mode==DarkMoon.DARK||mode==DarkMoon.FULL){
            String skill=Lang.tr(mode==DarkMoon.DARK?"그림자":"만월강림");
            long end=mode==DarkMoon.DARK?s.shadowEnd():s.domainEnd();
            if(end>now){
                float left=Math.max(0,end-at);int total=mode==DarkMoon.DARK?DarkMoon.SHADOW_TICKS:DarkMoon.DOMAIN_TICKS;
                AuxBar.draw(g,center,y,width,height,AuxBar.Kind.COOLDOWN,color,left,total,AuxBar.seconds(left),skill+" "+Lang.tr("지속"),partial);
            }else{
                float left=Math.max(0,s.skillReady()-at);int total=mode==DarkMoon.DARK?DarkMoon.SHADOW_COOLDOWN:DarkMoon.DOMAIN_COOLDOWN;
                AuxBar.draw(g,center,y,width,height,AuxBar.Kind.COOLDOWN,color,total-left,total,left>0?AuxBar.seconds(left):"",
                        left>0?skill+" "+Lang.tr("쿨타임"):skill+" "+Lang.tr("준비 완료"),partial);
            }
            y-=height+4;
        }
        if(s.guardEnd()>now){
            float left=Math.max(0,s.guardEnd()-at);
            AuxBar.draw(g,center,y,width,height,AuxBar.Kind.COOLDOWN,color,left,Math.max(1,s.guardMax()),AuxBar.seconds(left),Lang.tr("공격 무효화"),partial);y-=height+4;
        }
        return y;
    }
}
