package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/**
 * 37 glue gun in first person: held at the hip like a TaCZ pistol, slid to the middle of the view while zoomed (the
 * body's top just under the crosshair), with a kick back and up on every shot. A reload tips the gun up and inward,
 * drops it a little, knocks the used glue stick out the back, shoves a fresh one in (a jolt forward) and brings the gun
 * back. Replaces the vanilla arm transform; the item model's own first-person display transform still applies after
 * it. Third person: both arms take the loading pose while reloading.
 */
public final class GlueGunHand implements IClientItemExtensions {
    /** Where vanilla holds an item (right hand) and where the zoomed gun sits: centred, raised and nearer the eye. */
    private static final float HIP_X=.56f,HIP_Y=-.52f,HIP_Z=-.72f,AIM_X=0,AIM_Y=-.37f,AIM_Z=-.5f;
    /** The model's first-person display turns it 4 degrees toward the crosshair; zoomed it points straight ahead. */
    private static final float DISPLAY_YAW=4;

    @Override public boolean applyForgeHandTransform(PoseStack pose,LocalPlayer player,HumanoidArm arm,ItemStack stack,float partial,float equip,float swing){
        float side=arm==HumanoidArm.RIGHT?1:-1;
        float aim=GlueGunInput.aim(partial),kick=GlueGunInput.recoil();
        float reload=reload(player,stack,partial);if(reload>=0)aim=0;
        float x=Mth.lerp(aim,HIP_X*side,AIM_X),y=Mth.lerp(aim,HIP_Y,AIM_Y)+equip*-.6f,z=Mth.lerp(aim,HIP_Z,AIM_Z);
        // Recoil: back toward the eye and muzzle up; smaller while aiming so the sight picture stays usable.
        float strength=1-.5f*aim;
        pose.translate(x,y+.02f*kick*strength,z+.09f*kick*strength);
        pose.mulPose(Axis.XP.rotationDegrees(9*kick*strength));
        pose.mulPose(Axis.YP.rotationDegrees(-DISPLAY_YAW*side*aim));
        if(reload>=0)reloadMotion(pose,reload,side);
        return true;
    }
    /** Reload progress 0..1, or -1 when the held gun is not reloading. */
    static float reload(net.minecraft.world.entity.LivingEntity holder,ItemStack stack,float partial){
        long end=dev.gungang.acoustics.server.GlueGunItem.reloadEnd(stack);if(end<=0||holder.level()==null)return -1;
        float left=end-(holder.level().getGameTime()+partial);
        return Mth.clamp(1-left/dev.gungang.acoustics.server.GlueGunItem.reloadTicks(stack),0,1);
    }
    /**
     * 0-20 %: tip up and inward, lower. 20-45 %: the spent stick knocked out (a shake back). 45-70 %: the new stick
     * pushed in (a jolt forward). 70-100 %: back to the ready pose.
     */
    private static void reloadMotion(PoseStack pose,float r,float side){
        float tilt=r<.2f?ease(r/.2f):r>.7f?1-ease((r-.7f)/.3f):1;
        pose.translate(-.10f*side*tilt,-.12f*tilt,.05f*tilt);
        pose.mulPose(Axis.XP.rotationDegrees(28*tilt));
        pose.mulPose(Axis.YP.rotationDegrees(18*side*tilt));
        pose.mulPose(Axis.ZP.rotationDegrees(24*side*tilt));
        if(r>=.2f&&r<.45f){float t=(r-.2f)/.25f;float shake=Mth.sin(t*(float)Math.PI);pose.translate(0,.02f*shake,.06f*shake);pose.mulPose(Axis.XP.rotationDegrees(-6*shake));}
        if(r>=.45f&&r<.7f){float t=(r-.45f)/.25f;float push=t<.6f?t/.6f:1-(t-.6f)/.4f;pose.translate(0,0,-.07f*push);pose.mulPose(Axis.XP.rotationDegrees(5*push));}
    }
    private static float ease(float t){t=Mth.clamp(t,0,1);return t*t*(3-2*t);}
    /** Third person: both hands on the gun, as when loading a crossbow, while the glue stick is swapped. */
    @Override public net.minecraft.client.model.HumanoidModel.ArmPose getArmPose(net.minecraft.world.entity.LivingEntity holder,net.minecraft.world.InteractionHand hand,ItemStack stack){
        return reload(holder,stack,0)>=0?net.minecraft.client.model.HumanoidModel.ArmPose.CROSSBOW_CHARGE:null;
    }
}
