package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.gungang.acoustics.server.VampireKnivesItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedItemGeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * GeckoLib renderer of the 38 vampire knives. The geo model ({@code geo/item/vampire_knives.geo.json}) is a skeleton
 * only (root → hand → fan, no cubes): the animations move the bones, and at the fan bone this draws the knife fan mesh
 * imported from the GLB ({@link #MESH}, {@code scripts/import_vampire_knives.py}), so the mesh follows every motion.
 * In first person ({@link VampireKnivesClient#hand}) the holder's forearm is drawn at the hand bone too, reaching from
 * a fixed elbow below the view to the animated fist.
 */
public final class VampireKnivesRenderer extends GeoItemRenderer<VampireKnivesItem> {
    /** The fan of knives, a Forge OBJ model: grip at the origin, pointing +Y (registered as an additional model). */
    public static final ResourceLocation MESH=new ResourceLocation("gungang","item/vampire_knives_mesh");
    /** The crimson blades and red inlays: drawn full-bright in the holder's colours, with an additive halo. */
    public static final ResourceLocation GLOW_MESH=new ResourceLocation("gungang","item/vampire_knives_glow_mesh");
    /** Soft radial light at the heart of the fan, where the blades meet the hilts. */
    private static final ResourceLocation CORE=new ResourceLocation("gungang","textures/effect/vampire_glow.png");
    /** Fan centre (mesh units) the halo swells around, and the core light's centre and half size. */
    private static final float HALO_Y=.25f,CORE_Y=.24f,CORE_SIZE=.5f;
    /** First person: camera-space root of the hand pose, set only while {@link VampireKnivesClient#hand} draws. */
    private static Matrix4f armRoot;
    private static AbstractClientPlayer armPlayer;
    private static boolean armRight;
    private static float armScale=1;
    private MultiBufferSource buffers;

    public VampireKnivesRenderer(){super(new DefaultedItemGeoModel<>(new ResourceLocation("gungang","vampire_knives")));}

    /** Draws the forearm at the hand bone in the next render: {@code scale} is the pose scale applied to the knives. */
    static void withArm(Matrix4f root,AbstractClientPlayer player,boolean right,float scale){armRoot=root;armPlayer=player;armRight=right;armScale=scale;}
    static void withoutArm(){armRoot=null;armPlayer=null;}

    @Override public void preRender(PoseStack pose,VampireKnivesItem animatable,BakedGeoModel model,MultiBufferSource buffers,VertexConsumer buffer,boolean isReRender,
                                    float partialTick,int light,int overlay,float red,float green,float blue,float alpha){
        // The GUI path renders into its own buffer source: keep whichever this render uses for the mesh and the arm.
        this.buffers=buffers;
        super.preRender(pose,animatable,model,buffers,buffer,isReRender,partialTick,light,overlay,red,green,blue,alpha);
    }
    @Override public void renderCubesOfBone(PoseStack pose,GeoBone bone,VertexConsumer buffer,int light,int overlay,float red,float green,float blue,float alpha){
        super.renderCubesOfBone(pose,bone,buffer,light,overlay,red,green,blue,alpha);
        if(buffers==null||bone.isHidden())return;
        var mc=Minecraft.getInstance();
        switch(bone.getName()){
            case "fan"->{
                var stack=currentItemStack;
                // A fixed sheet buffer: drawing it does not end the batch GeckoLib holds open for the (empty) geo.
                mc.getItemRenderer().renderModelLists(mc.getModelManager().getModel(MESH),stack,light,OverlayTexture.NO_OVERLAY,pose,buffers.getBuffer(Sheets.cutoutBlockSheet()));
                glow(mc,pose,stack==null?dev.gungang.acoustics.server.EffectColors.client(null,dev.gungang.acoustics.server.VampireKnives.KNIFE_COLORS):VampireKnivesItem.glow(stack));
            }
            case "hand"->{
                if(armRoot==null||armPlayer==null||renderPerspective==null||!renderPerspective.firstPerson())return;
                if(!(mc.getEntityRenderDispatcher().getRenderer(armPlayer) instanceof PlayerRenderer renderer))return;
                pose.pushPose();
                // The arm is drawn at real size whatever the knives are scaled by.
                float undo=1/armScale;pose.scale(undo,undo,undo);
                HandAxeAnimation.renderForearm(pose,buffers,light,renderer.getModel(),armPlayer.getSkinTextureLocation(),armRight,"slim".equals(armPlayer.getModelName()),armRoot);
                pose.popPose();
            }
            default->{}
        }
    }
    /**
     * The glowing parts: the blades and inlays full-bright in the glow colour, the same mesh again additively (and a
     * little swollen) as a halo that breathes between the two colours, and a hot core of light where the blades meet.
     */
    private void glow(Minecraft mc,PoseStack pose,int[] colors){
        double seconds=net.minecraft.Util.getMillis()/1000.0;
        float breath=.5f+.5f*(float)Math.sin(seconds*Math.PI*1.1);
        int main=colors[0],pulse=dev.gungang.acoustics.server.EffectColors.pulse(colors,seconds);
        var quads=mc.getModelManager().getModel(GLOW_MESH).getQuads(null,null,net.minecraft.util.RandomSource.create(42));
        var solid=buffers.getBuffer(Sheets.cutoutBlockSheet());
        for(var quad:quads)solid.putBulkData(pose.last(),quad,red(main),green(main),blue(main),net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
        var additive=buffers.getBuffer(net.minecraft.client.renderer.RenderType.eyes(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
        // Inner halo warm (crimson washed toward orange, so it still brightens red blades), outer halo in the pulse.
        int warm=dev.gungang.acoustics.server.EffectColors.at(new int[]{main,0xFF9040},.45f);
        for(int layer=0;layer<2;layer++){
            int tint=layer==0?warm:pulse;
            float swell=layer==0?1.03f:1.12f+.04f*breath,strength=layer==0?.45f+.15f*breath:.55f+.2f*breath;
            pose.pushPose();
            pose.translate(0,HALO_Y,0);pose.scale(swell,swell,swell*2f);pose.translate(0,-HALO_Y,0);
            for(var quad:quads)additive.putBulkData(pose.last(),quad,red(tint)*strength,green(tint)*strength,blue(tint)*strength,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        // The hot centre: the glow colour washed toward a warm white, on both faces of the fan.
        int hot=dev.gungang.acoustics.server.EffectColors.at(new int[]{main,0xFFD070},.55f);
        float size=CORE_SIZE*(.9f+.15f*breath),strength=.75f+.25f*breath;
        var core=buffers.getBuffer(net.minecraft.client.renderer.RenderType.eyes(CORE));
        var matrix=pose.last().pose();var normal=pose.last().normal();
        float r=red(hot)*strength,g=green(hot)*strength,b=blue(hot)*strength;
        for(float z:new float[]{.07f,-.07f}){
            float[][] corners=z>0?new float[][]{{-size,-size,0,1},{size,-size,1,1},{size,size,1,0},{-size,size,0,0}}:new float[][]{{-size,size,0,0},{size,size,1,0},{size,-size,1,1},{-size,-size,0,1}};
            for(var c:corners)core.vertex(matrix,c[0],CORE_Y+c[1],z).color(r,g,b,1).uv(c[2],c[3]).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(net.minecraft.client.renderer.LightTexture.FULL_BRIGHT).normal(normal,0,0,z>0?1:-1).endVertex();
        }
    }
    private static float red(int rgb){return ((rgb>>16)&255)/255f;}
    private static float green(int rgb){return ((rgb>>8)&255)/255f;}
    private static float blue(int rgb){return (rgb&255)/255f;}
    @Override public void doPostRenderCleanup(){super.doPostRenderCleanup();buffers=null;}
}
