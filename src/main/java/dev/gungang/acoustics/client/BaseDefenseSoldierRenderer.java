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
    public BaseDefenseSoldierRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=.5f;}
    private LivingEntity model(BaseDefenseSoldier entity){
        EntityType<? extends LivingEntity> type=switch(entity.kind()){
            case SKELETON->EntityType.SKELETON;case SLIME->EntityType.SLIME;case CREEPER->EntityType.CREEPER;
            case PHANTOM->EntityType.PHANTOM;case MAGMA->EntityType.HUSK;default->EntityType.ZOMBIE;
        };
        var body=models.get(entity);
        if(body==null||body.getType()!=type){body=type.create(entity.level());models.put(entity,body);}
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
        body.walkAnimation.update(source.walkAnimation.speed(),1);
        body.setInvisible(source.isInvisible());body.setGlowingTag(source.hasGlowingTag());
        if(body instanceof net.minecraft.world.entity.monster.Slime slime)slime.setSize(4>>source.stage(),false);
        if(body instanceof net.minecraft.world.entity.monster.Skeleton)body.setItemSlot(EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
        EntityRenderer renderer=entityRenderDispatcher.getRenderer(body);renderer.render(body,yaw,partial,pose,buffer,light);
    }
    @Override public void render(BaseDefenseSoldier entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffer,int light){
        pose.pushPose();
        if(entity.kind().boss())pose.scale(2.5f,2.5f,2.5f);
        if(entity.kind()==BaseDefenseRoster.Kind.RIDER){
            var mount=mounts.computeIfAbsent(entity,e->EntityType.SPIDER.create(e.level()));
            pose.pushPose();pose.scale(.7f,.7f,.7f);draw(entity,mount,yaw,partial,pose,buffer,light);pose.popPose();
            pose.translate(0,.55,0);
        }
        draw(entity,model(entity),yaw,partial,pose,buffer,entity.kind()==BaseDefenseRoster.Kind.MAGMA?15728880:light);
        pose.popPose();super.render(entity,yaw,partial,pose,buffer,light);
    }
    @Override public ResourceLocation getTextureLocation(BaseDefenseSoldier entity){return new ResourceLocation("minecraft","textures/entity/zombie/zombie.png");}
}
