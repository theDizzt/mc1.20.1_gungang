package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;

/** Stationary, damageable sentry. Targeting, ammunition and reload timing are server authoritative. */
public final class TurretEntity extends LivingEntity {
    private static final net.minecraft.resources.ResourceKey<DamageType> BULLET=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,new net.minecraft.resources.ResourceLocation("gungang","turret_bullet"));
    private static final EntityDataAccessor<Optional<UUID>> OWNER=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> AMMO=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CAPACITY=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> RELOAD_RANGE=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> AIM=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> COLOR=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.INT);
    /** Shot end point, then a counter: one synced data packet per tick replaces a particle packet per tracer step and a sound packet. */
    private static final EntityDataAccessor<org.joml.Vector3f> TRACER=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> SHOTS=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> TEAM=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.STRING);
    public String teamName(){return entityData.get(TEAM);}
    private String team="";
    private long reloadUntil;
    private double reloadFraction;
    private int fireDelay;
    private static final int IDLE_SCAN_TICKS=5;
    private long nextTargetScan;
    private boolean repairing,destroyed;
    private UUID servicing;
    private int paidRounds;
    private static final EntityDataAccessor<Boolean> DEFENSE=SynchedEntityData.defineId(TurretEntity.class,EntityDataSerializers.BOOLEAN);
    public boolean defense(){return entityData.get(DEFENSE);}
    private ItemStack deploymentStack=ItemStack.EMPTY;
    void deployment(ItemStack stack){deploymentStack=stack.copy();}
    public TurretEntity(EntityType<? extends LivingEntity> type,Level level){super(type,level);setNoGravity(true);}
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(OWNER,Optional.empty());entityData.define(AMMO,120);entityData.define(CAPACITY,120);entityData.define(RELOAD_RANGE,3f);entityData.define(AIM,0f);entityData.define(COLOR,0xFFFFFF);entityData.define(TRACER,new org.joml.Vector3f());entityData.define(SHOTS,0);entityData.define(TEAM,"");entityData.define(DEFENSE,false);}
    public int teamColor(){return entityData.get(COLOR);}
    @Override public int getTeamColor(){return teamColor();}
    public boolean ownerOutline(Player player){return player!=null&&player.getUUID().equals(owner());}
    public UUID owner(){return entityData.get(OWNER).orElse(null);}
    public int ammo(){return entityData.get(AMMO);}
    public int capacity(){return entityData.get(CAPACITY);}
    /** 오버클록 on a standing turret: a larger magazine, filled by the extra rounds. */
    void addCapacity(int extra){if(extra<=0)return;entityData.set(CAPACITY,capacity()+extra);entityData.set(AMMO,Math.min(capacity(),ammo()+extra));}
    private int suspendedModuleRounds;
    void shiftModuleCapacity(int delta){
        if(delta==0)return;
        int next=Math.max(1,capacity()+delta),rounds=ammo();
        if(delta<0){suspendedModuleRounds+=Math.max(0,rounds-next);rounds=Math.min(rounds,next);}
        else{rounds=Math.min(next,rounds+suspendedModuleRounds);suspendedModuleRounds=0;}
        entityData.set(CAPACITY,next);entityData.set(AMMO,rounds);
    }
    public float reloadRange(){return entityData.get(RELOAD_RANGE);}
    public float aimYaw(){return entityData.get(AIM);}
    public void setup(LivingEntity owner){
        entityData.set(DEFENSE,BaseDefenseSupplies.active(owner.getUUID()));
        entityData.set(OWNER,Optional.of(owner.getUUID()));team=owner.getTeam()==null?"":owner.getTeam().getName();entityData.set(TEAM,team);
        entityData.set(COLOR,team.equals("Red")?LobbyManager.options().color("ALPHA"):team.equals("Blue")?LobbyManager.options().color("BRAVO"):
                owner.getTeam()!=null&&owner.getTeam().getColor().getColor()!=null?owner.getTeam().getColor().getColor():0xFFFFFF);
        entityData.set(CAPACITY,Turrets.config.capacity());entityData.set(AMMO,capacity());entityData.set(RELOAD_RANGE,(float)Turrets.config.reloadRange());
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(Turrets.config.health());setHealth(getMaxHealth());entityData.set(AIM,getYRot());
        // 기지방어 오버클록: more health and ammo capacity for turrets set up after the upgrade.
        if(defense()){
            double bonus=BaseDefenseMatch.turretHealthBonus();if(bonus>0){getAttribute(Attributes.MAX_HEALTH).setBaseValue(Turrets.config.health()+bonus);setHealth(getMaxHealth());}
            int extra=BaseDefenseMatch.turretCapacityBonus();if(extra>0){entityData.set(CAPACITY,capacity()+extra);entityData.set(AMMO,capacity());}
        }
    }
    public BlockPos anchor(){return BlockPos.containing(getX()-1,Math.ceil(getY()-1e-6),getZ()-1);}
    void keepReloading(){keepReloading(null);}
    void keepReloading(ServerPlayer p){servicing=p==null?owner():p.getUUID();if(repairing){reloadFraction=0;}repairing=false;reloadUntil=level().getGameTime()+15;}
    void keepRepairing(){keepRepairing(null);}
    void keepRepairing(ServerPlayer p){servicing=p==null?owner():p.getUUID();if(!repairing){reloadFraction=0;}repairing=true;reloadUntil=level().getGameTime()+15;}
    void stopReload(){reloadUntil=0;reloadFraction=0;repairing=false;}
    /** A defending AI bot repairs or reloads this turret while it stays in reach; it never costs team money. */
    void botService(BotEntity bot,boolean repair){
        if(!servicedBy(bot,repair))return;
        if(!bot.getUUID().equals(servicing)||repairing!=repair)reloadFraction=0;
        servicing=bot.getUUID();repairing=repair;reloadUntil=level().getGameTime()+15;
    }
    private boolean servicedBy(BotEntity bot,boolean repair){
        if(!bot.isAlive()||bot.level()!=level()||!isAlive()||(repair?getHealth()>=getMaxHealth():ammo()>=capacity()))return false;
        if(!bot.getUUID().equals(owner())&&!(defense()&&BaseDefenseSupplies.active(bot.getUUID())))return false;
        var box=getBoundingBox();var point=bot.position();
        double x=Math.max(box.minX,Math.min(box.maxX,point.x)),y=Math.max(box.minY,Math.min(box.maxY,point.y)),z=Math.max(box.minZ,Math.min(box.maxZ,point.z));
        return point.distanceToSqr(x,y,z)<=reloadRange()*reloadRange()&&bot.hasLineOfSight(this);
    }
    private LivingEntity ownerEntity(){return owner()!=null&&((ServerLevel)level()).getEntity(owner()) instanceof LivingEntity e?e:null;}
    @Override public void tick(){
        super.tick();setDeltaMovement(Vec3.ZERO);
        if(level().isClientSide){
            // Synced ammo shows the empty warning to all nearby clients. Remaining
            // particles fade naturally once reloading supplies the first round.
            if(isAlive()&&!isRemoved()&&ammo()==0&&tickCount%4==0){
                for(int i=0;i<2;i++)level().addParticle(ParticleTypes.SMOKE,
                        getX()+(random.nextDouble()-.5)*.35,getY()+.8,getZ()+(random.nextDouble()-.5)*.35,
                        (random.nextDouble()-.5)*.01,.035,(random.nextDouble()-.5)*.01);
            }
            return;
        }
        if(owner()==null||!Turrets.registered(this)||!Turrets.supported(level(),anchor())||Math.abs(PlacementSurface.height(level(),anchor())-getY())>1e-5){discard();return;}
        var ownerEntity=ownerEntity();
        // Death and the spectator respawn camera must not retire the owner's slot.
        // Explicit leave/reset/loadout cleanup still removes deployed turrets.
        if(ownerEntity==null&&!defense()){stopReload();return;}
        var service=servicing==null?ownerEntity:((ServerLevel)level()).getEntity(servicing);
        if(reloadUntil>level().getGameTime()&&service instanceof ServerPlayer p&&p.containerMenu==p.inventoryMenu&&(repairing?Turrets.canRepair(p,this):Turrets.canReload(p,this))){
            if(repairing){heal(defense()?BaseDefenseMatch.turretRepair():1);return;}
            reloadFraction+=Turrets.config.reloadPerSecond()/20;
            int rounds=(int)reloadFraction;
            if(rounds>0){
                rounds=Math.min(rounds,capacity()-ammo());
                if(defense()){
                    var match=MatchManager.baseDefense();if(match==null){stopReload();return;}
                    int added=0;for(int i=0;i<rounds;i++){
                        if(paidRounds==0)try{match.spend(p,1,"터렛 탄약");paidRounds=4;}catch(IllegalArgumentException e){p.displayClientMessage(net.minecraft.network.chat.Component.literal(e.getMessage()),true);break;}
                        paidRounds--;added++;
                    }
                    entityData.set(AMMO,ammo()+added);
                }else entityData.set(AMMO,ammo()+rounds);
                reloadFraction-=rounds;
            }
            return;
        }
        // A bot's service is free: repair at the players' pace, rounds without paying.
        if(reloadUntil>level().getGameTime()&&service instanceof BotEntity bot&&servicedBy(bot,repairing)){
            if(repairing){heal(defense()?BaseDefenseMatch.turretRepair():1);return;}
            reloadFraction+=Turrets.config.reloadPerSecond()/20;
            int rounds=Math.min((int)reloadFraction,capacity()-ammo());
            if(rounds>0){entityData.set(AMMO,ammo()+rounds);reloadFraction-=rounds;}
            return;
        }
        stopReload();
        if(fireDelay>0){fireDelay--;return;}
        if(ammo()==0||SafeZones.contains(this))return;
        if(MatchManager.preparationGate()!=null||MatchManager.bomb()!=null&&!MatchManager.bomb().activePlay())return;
        long now=level().getGameTime();
        if(now<nextTargetScan)return;
        double range=Turrets.config.detectionRange();
        // Nearest first, so the two ray casts of clearShot run only until a target is found.
        var target=level().getEntitiesOfClass(LivingEntity.class,getBoundingBox().inflate(range),e->enemy(e)&&distanceToSqr(e)<=range*range)
                .stream().sorted(Comparator.comparingDouble(this::distanceToSqr)).filter(this::clearShot).findFirst().orElse(null);
        if(target==null){
            // Idle/occluded turrets retry at 4 Hz, on a stable phase spread across five server ticks.
            int phase=Math.floorMod(getUUID().hashCode(),IDLE_SCAN_TICKS);
            nextTargetScan=now+1+Math.floorMod(phase-(now+1),IDLE_SCAN_TICKS);
            return;
        }
        nextTargetScan=0; // Once acquired, retain the configured firing cadence and nearest-target selection.
        Vec3 from=muzzle(),to=target.getBoundingBox().getCenter(),direction=to.subtract(from);
        entityData.set(AIM,(float)(Math.toDegrees(Math.atan2(direction.z,direction.x))-90));
        entityData.set(AMMO,ammo()-1);fireDelay=Turrets.config.fireIntervalTicks()-1;
        var source=new DamageSource(level().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(BULLET),this,ownerEntity);
        // Server-side hitscan: no spread, travel time or random misses.
        var obstruction=level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
        if(obstruction.getType()!=HitResult.Type.MISS){
            to=obstruction.getLocation();
            GimmickEntity.hit(level(),obstruction.getBlockPos(),(float)Turrets.config.damage());
        }else Turrets.bullet(target,source,(float)Turrets.config.damage());
        entityData.set(TRACER,to.toVector3f());entityData.set(SHOTS,entityData.get(SHOTS)+1);
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){
        super.onSyncedDataUpdated(key);
        // TRACER is defined before SHOTS, so it is already applied. tickCount 0 is the spawn packet, not a shot.
        if(!level().isClientSide||!SHOTS.equals(key)||tickCount==0)return;
        Vec3 from=muzzle(),to=new Vec3(entityData.get(TRACER));
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                ()->()->dev.gungang.acoustics.client.TurretLaser.shot(from,to,owner()));
        level().playLocalSound(getX(),getY(),getZ(),TurretSounds.SHOT.get(),net.minecraft.sounds.SoundSource.BLOCKS,1.1f,.96f+random.nextFloat()*.08f,false);
    }
    /** Barrel axis of the model (948 units at 1/800 block), on the yaw pivot. */
    private Vec3 muzzle(){return position().add(0,1.185,0);}
    private boolean enemy(LivingEntity e){
        return (e instanceof Player||e instanceof BotEntity||e instanceof BaseDefenseSoldier||CombatRules.npcTarget(e))&&!BaseDefenseSoldier.hidden(e)&&e.isAlive()&&!e.isSpectator()&&!e.getUUID().equals(owner())
                &&!(e instanceof Player p&&p.isCreative())&&!LobbyManager.respawning(e.getUUID())&&!FreeForAllMatch.blocked(e)&&!SafeZones.contains(e)
                &&(team.isEmpty()||e.getTeam()==null||!team.equals(e.getTeam().getName()));
    }
    private boolean clearShot(LivingEntity target){
        Vec3 from=muzzle(),to=target.getBoundingBox().getCenter();
        var block=level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
        boolean gimmick=block.getType()!=HitResult.Type.MISS&&GimmickEntity.at(level(),block.getBlockPos())!=null
                &&!(level().getBlockState(block.getBlockPos()).getBlock() instanceof NozzleBlock);
        if(block.getType()!=HitResult.Type.MISS&&!gimmick)return false;
        if(gimmick)to=block.getLocation();
        var hit=ProjectileUtil.getEntityHitResult(level(),this,from,to,new AABB(from,to).inflate(.1),e->e!=this&&e.isPickable()&&!e.isSpectator());
        return gimmick?hit==null:hit!=null&&hit.getEntity()==target;
    }
    @Override public boolean hurt(DamageSource source,float amount){
        if(level().isClientSide||isRemoved())return false;
        invulnerableTime=0;boolean result=super.hurt(source,amount);if(getHealth()<=0){destruction();discard();}return result;
    }
    private void destruction(){
        if(destroyed||!(level() instanceof ServerLevel server))return;destroyed=true;
        if(ownerEntity() instanceof ServerPlayer player)SecondaryRuntime.turretDestroyed(player,deploymentStack);
        server.sendParticles(ParticleTypes.EXPLOSION,getX(),getY()+.7,getZ(),2,.3,.3,.3,0);
        server.sendParticles(ParticleTypes.SMOKE,getX(),getY()+.7,getZ(),24,.6,.5,.6,.06);
        server.sendParticles(ParticleTypes.CRIT,getX(),getY()+.7,getZ(),20,.5,.4,.5,.2);
        level().playSound(null,blockPosition(),net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,net.minecraft.sounds.SoundSource.BLOCKS,1,.9f);
    }
    @Override public boolean isPickable(){return !isRemoved();}
    @Override public boolean canBeCollidedWith(){return !isRemoved();}
    @Override public boolean isPushable(){return false;}
    @Override public void move(MoverType type,Vec3 movement){setDeltaMovement(Vec3.ZERO);}
    @Override public void knockback(double strength,double x,double z){}
    @Override public void push(double x,double y,double z){}
    @Override protected void pushEntities(){}
    @Override public void push(Entity entity){}
    @Override public Iterable<ItemStack> getArmorSlots(){return List.of();}
    @Override public ItemStack getItemBySlot(EquipmentSlot slot){return ItemStack.EMPTY;}
    @Override public void setItemSlot(EquipmentSlot slot,ItemStack stack){}
    @Override public HumanoidArm getMainArm(){return HumanoidArm.RIGHT;}
    @Override public void remove(RemovalReason reason){if(!level().isClientSide)Turrets.removed(this);super.remove(reason);}
    @Override public void addAdditionalSaveData(CompoundTag tag){super.addAdditionalSaveData(tag);if(owner()!=null)tag.putUUID("Owner",owner());tag.putString("Team",team);tag.putInt("Ammo",ammo());tag.putInt("Capacity",capacity());tag.putBoolean("Defense",defense());}
    @Override public void readAdditionalSaveData(CompoundTag tag){super.readAdditionalSaveData(tag);entityData.set(DEFENSE,tag.getBoolean("Defense"));entityData.set(OWNER,tag.hasUUID("Owner")?Optional.of(tag.getUUID("Owner")):Optional.empty());team=tag.getString("Team");entityData.set(TEAM,team);entityData.set(CAPACITY,Math.max(1,tag.getInt("Capacity")));entityData.set(AMMO,Math.max(0,Math.min(capacity(),tag.getInt("Ammo"))));}
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);}
}
