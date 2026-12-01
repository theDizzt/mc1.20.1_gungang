package dev.gungang.acoustics.server;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** LAS-16 pellets: a bounded server ray, fixed damage with no falloff, and infection only after an accepted hit. */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID)
public final class Trident {
    public static final String GUN="zeta:las13";
    public static boolean is(ItemStack stack){return stack!=null&&stack.hasTag()&&GUN.equals(stack.getTag().getString("GunId"));}
    public static boolean display(ResourceLocation id){return id!=null&&id.getNamespace().equals("zeta")&&id.getPath().equals("las13_display");}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void fired(net.minecraftforge.event.entity.EntityJoinLevelEvent event){
        if(!(event.getEntity() instanceof Projectile bullet)||!(bullet instanceof Las5Damage.BulletAccess access)||!GUN.equals(String.valueOf(access.getGunId())))return;
        // Do not leave the gun pack's unbounded, yellow projectile alive on either side.
        event.setCanceled(true);if(event.getLevel().isClientSide()||!(bullet.getOwner() instanceof LivingEntity owner))return;
        if(!owner.isAlive()||owner.isSpectator()||SafeZones.contains(owner)||FreeForAllMatch.blocked(owner)||BaseDefenseMissionWorld.blocked(owner))return;
        var motion=bullet.getDeltaMovement();if(motion.lengthSqr()<1e-8)return;
        var c=ExtraGadgetConfig.trident;var start=bullet.position();var end=start.add(motion.normalize().scale(c.range()));
        var wall=bullet.level().clip(new net.minecraft.world.level.ClipContext(start,end,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,owner));
        if(wall.getType()!=HitResult.Type.MISS)end=wall.getLocation();
        var hit=net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(bullet.level(),bullet,start,end,bullet.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),e->e!=owner&&e.isPickable()&&!e.isSpectator(),.0f);
        if(hit!=null)end=hit.getLocation();
        if(SpawnGateProtection.bulletBlocked(bullet,end))return;
        if(hit!=null){
            var target=hit.getEntity();
            var type=bullet.level().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.ARROW);
            int cooldown=target instanceof LivingEntity living?living.invulnerableTime:0;
            if(target instanceof LivingEntity living)living.invulnerableTime=0;
            try{if(target.hurt(new net.minecraft.world.damagesource.DamageSource(type,bullet,owner),(float)c.directDamage())&&target instanceof LivingEntity living)Neurotoxin.infect(living,owner);}
            finally{if(target instanceof LivingEntity living)living.invulnerableTime=cooldown;}
        }
        var packet=new GungangNetwork.TridentShot(owner.getId(),start.x,start.y,start.z,end.x,end.y,end.z,c.beamColor(),ExtraGadgetConfig.ticks(c.beamSeconds()));
        GungangNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->owner),packet);
    }
    /** Replace the retired ID 36 definition once; a configured Trident keeps its own custom values. */
    static void ensureLoadout(java.nio.file.Path directory)throws java.io.IOException{
        try(var files=java.nio.file.Files.list(directory)){
            for(var path:files.filter(p->p.toString().endsWith(".json")).toList()){
                com.google.gson.JsonObject json;try{json=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject();}catch(RuntimeException invalid){continue;}
                if(!json.has("id")||!json.get("id").getAsString().equals("36"))continue;
                if(json.has("itemNbt")&&json.get("itemNbt").getAsString().contains("hlm:dis"))try(var input=Trident.class.getResourceAsStream("/gungang/defaults/36_trident.json")){
                    if(input==null)throw new java.io.IOException("Missing Trident definition");java.nio.file.Files.writeString(path,new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
                }
                return;
            }
        }
        DefaultWeapons.ensure(directory,"36","36_trident.json");
    }
    private Trident(){}
}
