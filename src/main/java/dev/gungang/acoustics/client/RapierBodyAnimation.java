package dev.gungang.acoustics.client;

import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.api.layered.modifier.MirrorModifier;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;

/**
 * Third-person full-body rapier motion through Player Animator, for every player in view. The keyframes live in
 * assets/gungang_acoustics/player_animation/rapier_*.json (editable in Blockbench with the Emotecraft plugin); their
 * 0-100 ticks are attack progress, sampled from the same thrust swing / sweep timestamp the hit and the first-person
 * view use, so no extra network sync is needed. Leg keyframes come from the resource; upper-body poses use
 * RapierMotion so the arm, wrist and first-person grip share exactly the same interpolation. Leg pitch and torso pitch are
 * added on top of walking and crouching; the arms are replaced. First person stays on {@link RapierAnimation}.
 */
public final class RapierBodyAnimation implements IAnimation {
    private static final ResourceLocation THRUST=new ResourceLocation(dev.gungang.acoustics.GungangAcoustics.ID,"rapier_thrust");
    private static final ResourceLocation SWEEP=new ResourceLocation(dev.gungang.acoustics.GungangAcoustics.ID,"rapier_sweep");
    private static final int LENGTH=100;
    private static final float SHOULDER=5;

    /** Client setup: give every player a rapier layer (inactive unless a rapier is in the main hand). */
    public static void register(){
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(new ResourceLocation(dev.gungang.acoustics.GungangAcoustics.ID,"rapier"),1000,player->{
            var mirror=new MirrorModifier(false);
            return new ModifierLayer<>(new RapierBodyAnimation(player,mirror),mirror);
        });
    }
    /** Whether this player's rapier pose comes from here (so the vanilla-model fallback in RapierAnimation stays out). */
    public static boolean drives(net.minecraft.world.entity.LivingEntity entity){
        return entity instanceof AbstractClientPlayer&&holding(entity)
                &&PlayerAnimationRegistry.getAnimationOptional(THRUST).isPresent()&&PlayerAnimationRegistry.getAnimationOptional(SWEEP).isPresent();
    }
    private static boolean holding(net.minecraft.world.entity.LivingEntity entity){return entity.getMainHandItem().getItem() instanceof dev.gungang.acoustics.server.RapierItem;}

    private final AbstractClientPlayer player;
    private final MirrorModifier mirror;
    private KeyframeAnimation sampled;
    private int sampledTick=-1;
    private KeyframeAnimationPlayer frame;
    private float pitchFollow;
    private RapierMotion.Pose upper=RapierMotion.sample(false,0);
    private RapierBodyAnimation(AbstractClientPlayer player,MirrorModifier mirror){this.player=player;this.mirror=mirror;}

    @Override public boolean isActive(){return drives(player);}
    @Override public void tick(){}
    @Override public void setupAnim(float partial){
        mirror.setEnabled(player.getMainArm()==HumanoidArm.LEFT);
        float sweep=RapierAnimation.sweepProgress(player.getMainHandItem(),player,partial);
        boolean swept=sweep>=0;
        float progress=Math.max(0,Math.min(.9999f,swept?sweep:player.getAttackAnim(partial)));
        upper=RapierMotion.sample(swept,progress);
        var animation=PlayerAnimationRegistry.getAnimation(swept?SWEEP:THRUST);
        float at=progress*LENGTH;int tick=(int)at;
        if(frame==null||animation!=sampled||tick!=sampledTick){frame=new KeyframeAnimationPlayer(animation,tick);sampled=animation;sampledTick=tick;}
        frame.setupAnim(at-tick);
        // The sword arm follows the look pitch a little, as in the original pose.
        pitchFollow=player.getViewXRot(partial)*net.minecraft.util.Mth.DEG_TO_RAD*.35f;
    }
    @Override public Vec3f get3DTransform(String part,TransformType type,float partial,Vec3f value){
        if(frame==null||type==TransformType.BEND)return value;
        boolean arm="rightArm".equals(part)||"leftArm".equals(part);
        if(type==TransformType.POSITION){
            if(!arm)return value;
            // Arms are not children of the torso: carry the shoulders around the torso twist by hand.
            float yaw=upper.bodyYaw();
            int side="rightArm".equals(part)?1:-1;
            return new Vec3f(-side*SHOULDER*(float)Math.cos(yaw),value.getY(),side*SHOULDER*(float)Math.sin(yaw));
        }
        if(type!=TransformType.ROTATION)return value;
        return switch(part){
            case "rightArm"->new Vec3f(upper.armPitch()+pitchFollow,upper.armYaw(),upper.armRoll());
            case "leftArm"->{
                float extension=Math.max(0,-upper.armPitch()-.82f);
                yield new Vec3f(.20f-.18f*extension,-.32f,-(.22f+.24f*extension));
            }
            case "rightLeg","leftLeg"->{
                Vec3f offset=frame.get3DTransform(part,type,partial,Vec3f.ZERO);
                yield new Vec3f(value.getX()+offset.getX(),value.getY()+offset.getY(),value.getZ()+offset.getZ());
            }
            case "torso"->{
                yield new Vec3f(value.getX()+upper.lean(),upper.bodyYaw(),value.getZ());
            }
            default->value;
        };
    }
}
