package dev.gungang.acoustics.client;
import dev.gungang.acoustics.server.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import java.util.*;

/** Vanilla monster models backed by a single mode-owned combat entity, with no extra target or loot entities. */
public final class BaseDefenseSoldierRenderer extends EntityRenderer<BaseDefenseSoldier> {
    private final Map<BaseDefenseSoldier,LivingEntity> models=new WeakHashMap<>();
    private final Map<BaseDefenseSoldier,LivingEntity> mounts=new WeakHashMap<>();
    private final Map<LivingEntity,Integer> walkTicks=new WeakHashMap<>();
    private final SlimeRenderer goldenRenderer;
    private static final ResourceLocation GOLDEN_TEXTURE=new ResourceLocation("gungang_acoustics","dynamic/golden_slime");
    public BaseDefenseSoldierRenderer(EntityRendererProvider.Context context){
        super(context);shadowRadius=.5f;
        var mc=net.minecraft.client.Minecraft.getInstance();
        ResourceLocation texture=new ResourceLocation("minecraft","textures/entity/slime/slime.png");
        try(var stream=mc.getResourceManager().open(texture)){
            var pixels=com.mojang.blaze3d.platform.NativeImage.read(stream);
            for(int y=0;y<pixels.getHeight();y++)for(int x=0;x<pixels.getWidth();x++){
                int pixel=pixels.getPixelRGBA(x,y),alpha=pixel>>>24;
                int brightness=Math.max(pixel&255,Math.max((pixel>>>8)&255,(pixel>>>16)&255));
                // Preserve the vanilla slime's face, shading and translucency in a gold palette.
                pixels.setPixelRGBA(x,y,(alpha<<24)|((brightness/8)<<16)|((brightness*4/5)<<8)|brightness);
            }
            mc.getTextureManager().register(GOLDEN_TEXTURE,new net.minecraft.client.renderer.texture.DynamicTexture(pixels));
            texture=GOLDEN_TEXTURE;
        }catch(java.io.IOException failure){com.mojang.logging.LogUtils.getLogger().warn("Could not create golden slime texture",failure);}
        final ResourceLocation gold=texture;
        goldenRenderer=new SlimeRenderer(context){
            @Override public ResourceLocation getTextureLocation(net.minecraft.world.entity.monster.Slime slime){return gold;}
        };
    }
    private LivingEntity model(BaseDefenseSoldier entity){
        EntityType<? extends LivingEntity> type=switch(entity.kind()){
            case SKELETON,PLAIN_SKELETON->EntityType.SKELETON;case SLIME->EntityType.SLIME;case CREEPER,PLAIN_CREEPER->EntityType.CREEPER;
            case PHANTOM->EntityType.PHANTOM;case MAGMA->EntityType.HUSK;default->EntityType.ZOMBIE;
        };
        var body=models.get(entity);
        if(body==null||body.getType()!=type){
            body=type.create(entity.level());
            // Only the lightning creeper wears the charged aura.
            if(body instanceof net.minecraft.world.entity.monster.Creeper creeper&&entity.kind()==BaseDefenseRoster.Kind.CREEPER){
                var tag=new net.minecraft.nbt.CompoundTag();tag.putBoolean("powered",true);creeper.readAdditionalSaveData(tag);
            }
            models.put(entity,body);
        }
        return body;
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private void draw(BaseDefenseSoldier source,LivingEntity body,float yaw,float partial,PoseStack pose,MultiBufferSource buffer,int light){
        if(body==null)return;
        body.setUUID(source.getUUID());body.setId(source.getId());body.setPos(source.position());
        body.tickCount=source.tickCount;body.yBodyRot=source.yBodyRot;body.yBodyRotO=source.yBodyRotO;
        body.yHeadRot=source.yHeadRot;body.yHeadRotO=source.yHeadRotO;
        body.setXRot(source.getXRot());body.xRotO=source.xRotO;body.setYRot(source.getYRot());body.yRotO=source.yRotO;
        body.attackAnim=source.attackAnim;body.oAttackAnim=source.oAttackAnim;body.hurtTime=source.hurtTime;body.deathTime=source.deathTime;
        // Advance the stand-in's stride once per entity tick (not per frame), so leg speed matches movement at any FPS.
        Integer seen=walkTicks.put(body,source.tickCount);
        if(seen==null||seen!=source.tickCount)body.walkAnimation.update(source.walkAnimation.speed(),1);
        if(body instanceof Mob mob)mob.setAggressive(source.isAggressive());
        body.setInvisible(source.isInvisible());body.setGlowingTag(source.hasGlowingTag());
        if(body instanceof net.minecraft.world.entity.monster.Slime slime)slime.setSize(4>>source.stage(),false);
        if(body instanceof net.minecraft.world.entity.monster.Skeleton)body.setItemSlot(EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
        EntityRenderer renderer=source.golden()?goldenRenderer:entityRenderDispatcher.getRenderer(body);renderer.render(body,yaw,partial,pose,buffer,light);
    }
    @Override public void render(BaseDefenseSoldier entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffer,int light){
        pose.pushPose();
        if(entity.kind().boss())pose.scale(2.5f,2.5f,2.5f);
        if(entity.kind()==BaseDefenseRoster.Kind.RIDER){
            var mount=mounts.computeIfAbsent(entity,e->EntityType.SPIDER.create(e.level()));
            pose.pushPose();pose.scale(.7f,.7f,.7f);draw(entity,mount,yaw,partial,pose,buffer,light);pose.popPose();
            pose.translate(0,.55,0);
        }
        draw(entity,model(entity),yaw,partial,pose,buffer,entity.golden()||entity.kind()==BaseDefenseRoster.Kind.MAGMA?15728880:light);
        pose.popPose();super.render(entity,yaw,partial,pose,buffer,light);
        if(entity.kind().boss()&&entity.isAlive())bossMark(entity,pose,buffer,light);
    }
    /** "BOSS" over the head in the colour of its HUD boss bar, readable through walls. */
    private void bossMark(BaseDefenseSoldier entity,PoseStack pose,MultiBufferSource buffer,int light){
        pose.pushPose();pose.translate(0,entity.getBbHeight()+.9,0);pose.mulPose(entityRenderDispatcher.cameraOrientation());pose.scale(-.05f,-.05f,.05f);
        var font=getFont();var text=net.minecraft.network.chat.Component.literal("BOSS");float x=-font.width(text)/2f;int color=BaseDefenseHud.bossColor(entity.getId());
        var matrix=pose.last().pose();
        font.drawInBatch(text,x,0,(color&0x00FFFFFF)|0x60000000,false,matrix,buffer,net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH,0x40000000,15728880);
        font.drawInBatch(text,x,0,color|0xFF000000,false,matrix,buffer,net.minecraft.client.gui.Font.DisplayMode.NORMAL,0,15728880);
        pose.popPose();
    }
    @Override public ResourceLocation getTextureLocation(BaseDefenseSoldier entity){return new ResourceLocation("minecraft","textures/entity/zombie/zombie.png");}
}
