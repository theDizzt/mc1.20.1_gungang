package dev.gungang.acoustics.client;

import com.mojang.math.Axis;
import dev.gungang.acoustics.GungangAcoustics;
import dev.gungang.acoustics.server.EffectColors;
import dev.gungang.acoustics.server.GungangNetwork;
import dev.gungang.acoustics.server.VampireKnives;
import dev.gungang.acoustics.server.VampireKnivesItem;
import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import software.bernie.geckolib.animatable.GeoItem;

/**
 * 38 vampire knives on the client.
 * <ul>
 * <li>Keys: the attack key held throws at the synced interval ({@code vampireThrow}), the use key casts the dark orb
 * ({@code vampireOrb}) and TaCZ's reload key reloads ({@code vampireReload}); vanilla attacking and using are
 * suppressed while the knives are held.</li>
 * <li>Motion: GeckoLib animations on the knives ({@link VampireKnivesItem}). The holder's own throw and orb start at
 * once on the key press when the server will accept them; for everyone else (and every reload) they start when the
 * held stack's counters change, so all viewers see the same motion. The reload plays over the configured time.</li>
 * <li>First person ({@link #hand}): the knives are drawn by their GeckoLib renderer held up in the bare hand, the
 * forearm following the animated fist; the off-hand item is hidden.</li>
 * <li>Drain ({@link #drain}): a crimson beam from the drained body to the thrower, with blood motes drifting along it.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID,value=Dist.CLIENT)
public final class VampireKnivesClient {
    /** Hand pose in camera space for the right hand (x, y, z), mirrored for the left. */
    private static final float HAND_X=.4f,HAND_Y=-.5f,HAND_Z=-.74f,TILT=-26,LEAN=10,TURN=-12,SCALE=.62f;
    private static KeyMapping reloadKey,fireSelectKey;
    private static boolean keyMissing,reloadDown,useDown,selectDown;
    private static long lastThrow=Long.MIN_VALUE/2;
    /** Throws and orbs the holder already animated on the key press: the counter change they cause is not replayed. */
    private static int predictedThrows,predictedOrbs;
    /** Last counters seen per player entity id: throws, orbs, reloading (1/0). */
    private static final Map<Integer,int[]> SEEN=new HashMap<>();

    private record Beam(int owner,int victim,long born,int life,boolean knife){}
    private static final List<Beam> BEAMS=new ArrayList<>();
    private static final float[][] LAYERS={{.11f,.22f,0},{.05f,.5f,0},{.018f,.9f,1}};

    // --- Keys ------------------------------------------------------------------------------------------------------
    @SubscribeEvent(priority=EventPriority.HIGH,receiveCanceled=true) public static void keys(InputEvent.InteractionKeyMappingTriggered event){
        var mc=Minecraft.getInstance();
        if(mc.player==null||!VampireKnivesItem.is(mc.player.getMainHandItem())||!(event.isAttack()||event.isUseItem()))return;
        event.setCanceled(true);event.setSwingHand(false);
    }
    private static void send(String action){GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action(action,"",""));}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();var player=mc.player;
        if(player==null||mc.level==null||mc.getConnection()==null){SEEN.clear();BEAMS.clear();predictedThrows=predictedOrbs=0;reloadDown=useDown=selectDown=false;return;}
        var stack=player.getMainHandItem();boolean holding=VampireKnivesItem.is(stack);
        boolean free=holding&&mc.screen==null&&!player.isSpectator()&&player.isAlive();
        long now=mc.level.getGameTime();
        if(!holding)predictedThrows=predictedOrbs=0;
        if(free&&mc.options.keyAttack.isDown()&&!(now-lastThrow>=0&&now-lastThrow<VampireKnivesItem.throwTicks(stack))&&VampireKnivesItem.reloadEnd(stack)<=0){
            lastThrow=now;send("vampireThrow");
            if(VampireKnivesItem.ammo(stack)>0){predictedThrows++;play(stack,"throw",1);}
        }
        boolean use=free&&mc.options.keyUse.isDown();
        if(use&&!useDown){
            send("vampireOrb");
            if(now>=VampireKnivesItem.orbReady(stack)&&player.getHealth()>VampireKnivesItem.orbCost(stack)){predictedOrbs++;play(stack,"orb",1);}
        }
        useDown=use;
        if(!keyMissing&&reloadKey==null){
            try{
                reloadKey=(KeyMapping)Class.forName("com.tacz.guns.client.input.ReloadKey").getField("RELOAD_KEY").get(null);
                fireSelectKey=(KeyMapping)Class.forName("com.tacz.guns.client.input.FireSelectKey").getField("FIRE_SELECT_KEY").get(null);
            }
            catch(ReflectiveOperationException|LinkageError|ClassCastException missing){keyMissing=true;}
        }
        boolean reload=free&&reloadKey!=null&&reloadKey.isDown();
        if(reload&&!reloadDown)send("vampireReload");
        reloadDown=reload;
        // TaCZ fire select key: the next fan width, round from the widest back to the narrowest.
        boolean select=free&&fireSelectKey!=null&&fireSelectKey.isDown();
        if(select&&!selectDown)GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action("vampireFan","",""));
        selectDown=select;
        animate(mc);
    }
    /** Starts the motions the held stacks' counters call for, for every player in view. */
    private static void animate(Minecraft mc){
        var present=new HashSet<Integer>();
        for(var other:mc.level.players()){
            var stack=other.getMainHandItem();
            if(!VampireKnivesItem.is(stack))continue;
            present.add(other.getId());
            int throwsDone=VampireKnivesItem.throwsDone(stack),orbs=VampireKnivesItem.orbsDone(stack),reloading=VampireKnivesItem.reloadEnd(stack)>0?1:0;
            int[] seen=SEEN.get(other.getId());
            if(seen==null){SEEN.put(other.getId(),new int[]{throwsDone,orbs,reloading});continue;}
            boolean self=other==mc.player;
            if(throwsDone>seen[0]){
                if(self&&predictedThrows>0)predictedThrows=Math.max(0,predictedThrows-(throwsDone-seen[0]));
                else play(stack,"throw",1);
            }
            if(orbs>seen[1]){
                if(self&&predictedOrbs>0)predictedOrbs=Math.max(0,predictedOrbs-(orbs-seen[1]));
                else play(stack,"orb",1);
            }
            if(reloading==1&&seen[2]==0)
                play(stack,"reload",VampireKnivesItem.RELOAD_ANIMATION_SECONDS*20/VampireKnivesItem.reloadTicks(stack));
            seen[0]=throwsDone;seen[1]=orbs;seen[2]=reloading;
        }
        SEEN.keySet().retainAll(present);
    }
    /** Plays one of the knives' GeckoLib animations on this stack's instance, at {@code speed}. */
    private static void play(ItemStack stack,String animation,double speed){
        if(!(stack.getItem() instanceof VampireKnivesItem item))return;
        var manager=item.getAnimatableInstanceCache().getManagerForId(GeoItem.getId(stack));
        var controller=manager.getAnimationControllers().get(VampireKnivesItem.CONTROLLER);
        if(controller==null)return;
        controller.setAnimationSpeed(Math.max(.05,speed));
        // Restart even when the same motion is still playing (held throws).
        controller.forceAnimationReset();
        manager.tryTriggerAnimation(VampireKnivesItem.CONTROLLER,animation);
    }

    // --- First person ----------------------------------------------------------------------------------------------
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void offhand(RenderHandEvent event){
        var player=Minecraft.getInstance().player;
        if(event.getHand()==InteractionHand.OFF_HAND&&player!=null&&VampireKnivesItem.is(player.getMainHandItem()))event.setCanceled(true);
    }
    @SubscribeEvent public static void hand(RenderHandEvent event){
        if(event.getHand()!=InteractionHand.MAIN_HAND||!VampireKnivesItem.is(event.getItemStack()))return;
        var mc=Minecraft.getInstance();var player=mc.player;if(player==null)return;
        boolean right=player.getMainArm()==HumanoidArm.RIGHT;int side=right?1:-1;
        var stack=event.getItemStack();var pose=event.getPoseStack();
        pose.pushPose();
        var root=new Matrix4f(pose.last().pose());
        // Held up in front of the shoulder, the fan tilted away and leaning in toward the crosshair; lowered while
        // switching to it like any item.
        pose.translate(side*HAND_X,HAND_Y-.6f*event.getEquipProgress(),HAND_Z);
        pose.mulPose(Axis.YP.rotationDegrees(side*TURN));
        pose.mulPose(Axis.XP.rotationDegrees(TILT));
        pose.mulPose(Axis.ZP.rotationDegrees(side*LEAN));
        pose.scale(SCALE,SCALE,SCALE);
        // GeckoLib's item renderer centres the model on the block (0.5, 0.51, 0.5): put the grip back on the fist.
        pose.translate(-.5f,-.51f,-.5f);
        VampireKnivesRenderer.withArm(root,player,right,SCALE);
        try{
            IClientItemExtensions.of(stack).getCustomRenderer().renderByItem(stack,right?ItemDisplayContext.FIRST_PERSON_RIGHT_HAND:ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                    pose,event.getMultiBufferSource(),event.getPackedLight(),OverlayTexture.NO_OVERLAY);
        }finally{VampireKnivesRenderer.withoutArm();}
        pose.popPose();
        event.setCanceled(true);
    }

    // --- Drain beams -----------------------------------------------------------------------------------------------
    public static void drain(GungangNetwork.VampireDrain drain){
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        BEAMS.add(new Beam(drain.owner(),drain.victim(),mc.level.getGameTime(),drain.knife()?6:9,drain.knife()));
        if(BEAMS.size()>128)BEAMS.remove(0);
        // Blood motes drift from the victim toward the thrower.
        var owner=mc.level.getEntity(drain.owner());var victim=mc.level.getEntity(drain.victim());
        if(owner==null||victim==null)return;
        var from=victim.getBoundingBox().getCenter();var to=from(owner,mc);var path=to.subtract(from);
        int[] colors=EffectColors.client(owner.getUUID(),VampireKnives.KNIFE_COLORS);
        var random=mc.level.random;
        for(int i=0;i<(drain.knife()?3:5);i++){
            double t=random.nextDouble()*.3;var at=from.add(path.scale(t));var velocity=path.normalize().scale(.25+random.nextDouble()*.2);
            mc.level.addParticle(new net.minecraft.core.particles.DustParticleOptions(EffectColors.vector(EffectColors.at(colors,random.nextFloat())),.9f),
                    at.x+(random.nextDouble()-.5)*.3,at.y+(random.nextDouble()-.5)*.3,at.z+(random.nextDouble()-.5)*.3,velocity.x,velocity.y,velocity.z);
        }
    }
    /** Where the beam reaches the thrower: their knives (the hand) rather than the eye. */
    private static Vec3 from(net.minecraft.world.entity.Entity owner,Minecraft mc){
        if(!(owner instanceof LivingEntity living))return owner.position();
        var look=living.getLookAngle();
        if(owner==mc.player&&mc.getCameraEntity()==mc.player&&mc.options.getCameraType().isFirstPerson()){
            var right=new Vec3(-look.z,0,look.x);right=right.lengthSqr()<1e-6?Vec3.ZERO:right.normalize();
            int side=mc.player.getMainArm()==HumanoidArm.RIGHT?1:-1;
            return living.getEyePosition().add(right.scale(.3*side)).add(look.scale(.6)).add(0,-.25,0);
        }
        float yaw=(float)Math.toRadians(living.yBodyRot);var right=new Vec3(-Math.cos(yaw),0,-Math.sin(yaw));
        return living.position().add(right.scale(.38)).add(0,living.getBbHeight()*.62,0).add(look.multiply(1,0,1).scale(.35));
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||BEAMS.isEmpty())return;
        var mc=Minecraft.getInstance();if(mc.level==null){BEAMS.clear();return;}
        long now=mc.level.getGameTime();float partial=event.getPartialTick();
        BEAMS.removeIf(b->now-b.born()>=b.life()||now<b.born());
        if(BEAMS.isEmpty())return;
        var camera=event.getCamera().getPosition();var pose=event.getPoseStack();
        var buffers=mc.renderBuffers().bufferSource();var buffer=buffers.getBuffer(RenderType.lightning());var matrix=pose.last().pose();
        var eye=new org.joml.Vector3f();
        for(var beam:BEAMS){
            var owner=mc.level.getEntity(beam.owner());var victim=mc.level.getEntity(beam.victim());
            if(owner==null||victim==null)continue;
            var start=victim.getPosition(partial).add(0,victim.getBbHeight()*.55,0);
            // Follow the thrower smoothly between ticks.
            var end=from(owner,mc).add(owner.getPosition(partial).subtract(owner.position()));
            float age=(now-beam.born()+partial)/beam.life();float fade=Math.max(0,1-age);
            var a=new org.joml.Vector3f((float)(start.x-camera.x),(float)(start.y-camera.y),(float)(start.z-camera.z));
            var b=new org.joml.Vector3f((float)(end.x-camera.x),(float)(end.y-camera.y),(float)(end.z-camera.z));
            var dir=new org.joml.Vector3f(b).sub(a);if(dir.lengthSquared()<1e-4f)continue;dir.normalize();
            int[] colors=EffectColors.client(owner.getUUID(),VampireKnives.KNIFE_COLORS);
            int glow=EffectColors.pulse(colors,(now+partial)/20.0);
            int core=EffectColors.at(new int[]{glow,0xFFFFFF},.4f);
            for(float[] layer:LAYERS){
                int color=layer[2]>0?core:glow;
                float width=layer[0]*(beam.knife()?1:1.4f);
                PropObjectRenderer.strip(buffer,matrix,a,b,dir,eye,width,EffectColors.red(color),EffectColors.green(color),EffectColors.blue(color),layer[1]*fade);
            }
        }
        buffers.endBatch(RenderType.lightning());
    }
    private VampireKnivesClient(){}
}
