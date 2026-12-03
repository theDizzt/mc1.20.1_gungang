package dev.gungang.acoustics.server;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.level.Level;
import net.minecraft.network.syncher.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.*;
import static dev.gungang.acoustics.server.BaseDefenseRoster.Kind;

/** Mode-owned monsters, independent from participant bots and vanilla natural spawning. */
public final class BaseDefenseSoldier extends PathfinderMob {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"gungang");
    public static final RegistryObject<EntityType<BaseDefenseSoldier>> TYPE=TYPES.register("base_defense_soldier",()->EntityType.Builder.<BaseDefenseSoldier>of(BaseDefenseSoldier::new,MobCategory.MISC)
            .sized(.6f,1.8f).clientTrackingRange(10).updateInterval(2).noSave().build("gungang:base_defense_soldier"));
    public static final RegistryObject<EntityType<BaseDefenseArrow>> ARROW=TYPES.register("base_defense_arrow",()->EntityType.Builder.<BaseDefenseArrow>of(BaseDefenseArrow::new,MobCategory.MISC)
            .sized(.5f,.5f).clientTrackingRange(8).updateInterval(1).noSave().build("gungang:base_defense_arrow"));
    private static final EntityDataAccessor<Integer> KIND=SynchedEntityData.defineId(BaseDefenseSoldier.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STAGE=SynchedEntityData.defineId(BaseDefenseSoldier.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> MAX_HP=SynchedEntityData.defineId(BaseDefenseSoldier.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> GOLDEN=SynchedEntityData.defineId(BaseDefenseSoldier.class,EntityDataSerializers.BOOLEAN);
    private long nextAttack;
    private double damage=16,scale=1;
    private int fuse=-1;
    private long aimUntil;
    private static final int AIM_HOLD=20;
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(KIND,0);entityData.define(STAGE,0);entityData.define(MAX_HP,70f);entityData.define(GOLDEN,false);}
    public boolean golden(){return entityData.get(GOLDEN);}
    public void setupGolden(double roundFactor,int players){
        setup(Kind.SLIME,2,roundFactor,players,1);entityData.set(GOLDEN,true);
        var t=BaseDefenseMatch.tuning();
        double base=Math.ceil(t.missions.goldenHealth*(t.scaling.goldenPlayerBase+(long)t.scaling.goldenPlayerPer*Math.max(1,players))/100.0);
        entityData.set(MAX_HP,(float)Math.ceil(base*roundFactor));damage=0;
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(Kind.SLIME.speed*t.missions.goldenSpeedMultiplier);
        setHealth(getMaxHealth());setGlowingTag(true);
    }
    public Kind kind(){return Kind.values()[entityData.get(KIND)];}
    /** Game time until which an M95-scanned invisible zombie stays visible (0: hidden). */
    private long revealedUntil;
    /** 스포트라이트 Lv.3: movement and attack rate cut by {@link #dazzle} (0..1) until this game time. */
    private long dazzledUntil;private double dazzle;
    private static final java.util.UUID DAZZLE=java.util.UUID.fromString("5f0c2b8e-6a43-4c2e-9d1b-7f3a52c1e0a4");
    /** How long one M95 scan pulse keeps an invisible zombie in view. */
    static final int REVEAL_TICKS=100;
    /**
     * An invisible zombie not currently revealed: turrets, tower lasers and homing weapons cannot find it (players can
     * still shoot it if they know where it is). Revealed by the M95's scope scan.
     */
    public boolean stealthed(){return kind()==Kind.INVISIBLE&&!level().isClientSide&&level().getGameTime()>=revealedUntil||kind()==Kind.INVISIBLE&&level().isClientSide&&isInvisible();}
    /** Static form for code holding a plain entity: true only for a hidden invisible zombie. */
    public static boolean hidden(net.minecraft.world.entity.Entity entity){return entity instanceof BaseDefenseSoldier s&&s.stealthed();}
    /** M95 scan: visible to everyone (no invisibility) for {@link #REVEAL_TICKS}, refreshed by each further pulse. */
    void reveal(){
        if(kind()!=Kind.INVISIBLE||level().isClientSide)return;
        revealedUntil=level().getGameTime()+REVEAL_TICKS;
        if(isInvisible()){setInvisible(false);removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);}
    }
    /** 스포트라이트 Lv.3: slowed by {@code percent} % (movement and attacks) for {@code ticks}, refreshed while lit. */
    void dazzle(double percent,int ticks){
        if(level().isClientSide)return;
        dazzle=Math.max(0,Math.min(.95,percent/100));dazzledUntil=level().getGameTime()+ticks;
    }
    private boolean dazzled(){return dazzle>0&&level().getGameTime()<dazzledUntil;}
    /** Ticks between attacks after the spotlight's dazzle (attack rate x (1 - dazzle)). */
    private int cooldown(int ticks){return dazzled()?(int)Math.ceil(ticks/(1-dazzle)):ticks;}
    private void updateDazzle(){
        var speed=getAttribute(Attributes.MOVEMENT_SPEED);if(speed==null)return;
        var current=speed.getModifier(DAZZLE);boolean on=dazzled();
        if(current!=null&&(!on||current.getAmount()!=-dazzle)){speed.removeModifier(DAZZLE);current=null;}
        if(on&&current==null)speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(DAZZLE,"gungang spotlight",-dazzle,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL));
        if(on&&tickCount%10==0)((net.minecraft.server.level.ServerLevel)level()).sendParticles(net.minecraft.core.particles.ParticleTypes.WAX_OFF,getX(),getY()+getBbHeight()+.2,getZ(),2,.25,.1,.25,0);
    }
    private void restoreStealth(){
        if(kind()!=Kind.INVISIBLE||level().isClientSide||revealedUntil==0||level().getGameTime()<revealedUntil)return;
        revealedUntil=0;setInvisible(true);
        addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY,Integer.MAX_VALUE,0,false,false));
    }
    /** Movement on top of each kind's base speed, and ticks between attacks (fights are checked every 4 ticks). */
    static double SPEED_BUFF=1.15;
    static int MELEE_COOLDOWN=16,RANGED_COOLDOWN=32;
    public int stage(){return entityData.get(STAGE);}
    public double damage(){return damage;}
    public double statScale(){return scale;}
    /** Kill money; a slime pays only as one of the smallest pieces (the large and medium ones split instead). */
    public int reward(){return golden()?0:kind()==Kind.SLIME?(stage()==2?kind().reward:0):kind().reward;}
    /**
     * Boss (mega, magma mega) health: ceil(ceil(base x head-count weight) x round weight), where the head-count weight
     * is scaling.bossPlayerBase% + bossPlayerPer% x players (default 25 + 75: 1 -> 1x, 2 -> 1.75x) and the round weight
     * bossRoundBase% + bossRoundPer% x round (default 45 + 55: 1 -> 1x, 2 -> 1.55x).
     */
    static double bossHealth(double base,int players,int wave){
        var s=BaseDefenseMatch.tuning().scaling;
        double scaled=Math.ceil(base*(s.bossPlayerBase+(long)s.bossPlayerPer*Math.max(1,players))/100.0);
        return Math.ceil(scaled*(s.bossRoundBase+(long)s.bossRoundPer*Math.max(1,wave))/100.0);
    }
    public void setup(Kind kind,int stage,double factor,int players,int wave){
        entityData.set(KIND,kind.ordinal());entityData.set(STAGE,stage);scale=factor;
        double divisor=kind==Kind.SLIME?1<<stage:1;
        entityData.set(MAX_HP,(float)(kind.boss()?bossHealth(kind.health,players,wave):kind.health/divisor*factor));
        damage=kind.damage/divisor*factor;
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(kind.speed*SPEED_BUFF);
        getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(kind.boss()?BaseDefenseMatch.tuning().combat.bossKnockbackResistance:0);
        setHealth(getMaxHealth());setInvisible(kind==Kind.INVISIBLE);
        if(kind==Kind.INVISIBLE)addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY,Integer.MAX_VALUE,0,false,false));
        if(kind==Kind.PHANTOM){
            navigation=new net.minecraft.world.entity.ai.navigation.FlyingPathNavigation(this,level());
            moveControl=new net.minecraft.world.entity.ai.control.FlyingMoveControl(this,20,true);
            setNoGravity(true);
        }
        refreshDimensions();
    }
    // Per-entity maximum avoids the vanilla attribute's 1024 cap on multiplayer boss HP.
    @Override public double getAttributeValue(Attribute attribute){return attribute==Attributes.MAX_HEALTH?entityData.get(MAX_HP):super.getAttributeValue(attribute);}
    @Override public EntityDimensions getDimensions(Pose pose){
        return switch(kind()){
            case MEGA,MAGMA->EntityDimensions.scalable(1.5f,4.875f);
            case SLIME->{float size=2.04f/(1<<stage());yield EntityDimensions.scalable(size,size);}
            case PHANTOM->EntityDimensions.scalable(.9f,.5f);
            case RIDER->EntityDimensions.scalable(.98f,2.5f);
            case SKELETON,PLAIN_SKELETON->EntityDimensions.scalable(.6f,1.99f);
            case CREEPER,PLAIN_CREEPER->EntityDimensions.scalable(.6f,1.7f);
            default->EntityDimensions.scalable(.6f,1.95f);
        };
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(KIND.equals(key)||STAGE.equals(key))refreshDimensions();}
    /** Sight range for players (skeletons see further), for facilities, and how close a seen target must be to be chased. */
    static double PLAYER_SIGHT=44,SKELETON_SIGHT=52,FACILITY_SIGHT=28,CHASE_RANGE=28;
    /** Values from base-defense.json "enemies", applied when a match is set up. */
    static void configure(BaseDefenseConfig.Enemies e){
        SPEED_BUFF=e.speedMultiplier;MELEE_COOLDOWN=e.meleeCooldownTicks;RANGED_COOLDOWN=e.rangedCooldownTicks;
        PLAYER_SIGHT=e.playerSight;SKELETON_SIGHT=e.skeletonSight;FACILITY_SIGHT=e.facilitySight;CHASE_RANGE=e.chaseRange;
    }
    double detectionRange(){return kind().archer()?SKELETON_SIGHT:PLAYER_SIGHT;}
    @Override public MobType getMobType(){return kind()==Kind.SLIME||kind().creeper()?MobType.UNDEFINED:MobType.UNDEAD;}
    boolean inMeleeRange(LivingEntity target){double reach=(getBbWidth()+target.getBbWidth())*.5+1.1;return distanceToSqr(target)<=reach*reach;}
    public static void register(net.minecraftforge.eventbus.api.IEventBus bus){
        TYPES.register(bus);
        bus.addListener((net.minecraftforge.event.entity.EntityAttributeCreationEvent e)->e.put(TYPE.get(),Mob.createMobAttributes()
                .add(Attributes.ATTACK_DAMAGE,16).add(Attributes.MAX_HEALTH,70).add(Attributes.MOVEMENT_SPEED,.23).add(Attributes.FLYING_SPEED,.6).add(Attributes.FOLLOW_RANGE,48).build()));
    }
    public BaseDefenseSoldier(EntityType<? extends PathfinderMob> type,Level level){super(type,level);setPersistenceRequired();setMaxUpStep(1);}
    @Override protected void registerGoals(){}
    @Override protected void dropAllDeathLoot(net.minecraft.world.damagesource.DamageSource source){}
    @Override protected void checkFallDamage(double y,boolean ground,net.minecraft.world.level.block.state.BlockState state,net.minecraft.core.BlockPos pos){if(kind()!=Kind.PHANTOM&&kind()!=Kind.SLIME)super.checkFallDamage(y,ground,state,pos);}
    @Override public void tick(){
        restoreStealth();
        super.tick();
        if(level().isClientSide)return;
        updateDazzle();
        if(kind()==Kind.PHANTOM)setNoGravity(true);
        if(isAggressive()&&level().getGameTime()>aimUntil)setAggressive(false);
        if(kind()==Kind.MAGMA&&tickCount%10==0)((net.minecraft.server.level.ServerLevel)level()).sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,getX(),getY()+2,getZ(),8,.7,1.5,.7,0);
        if(kind()==Kind.SLIME&&onGround()&&tickCount%20==0)setDeltaMovement(getDeltaMovement().add(0,.42,0));
        if(golden()&&tickCount%10==0)((net.minecraft.server.level.ServerLevel)level()).sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,getX(),getY()+.4,getZ(),3,.3,.3,.3,.01);
        if(fuse>0&&--fuse==0){var match=MatchManager.baseDefense();if(match!=null)match.explode(this);discard();}
    }
    void ignite(){if(fuse<0){fuse=BaseDefenseMatch.tuning().combat.creeperFuseTicks;level().playSound(null,blockPosition(),net.minecraft.sounds.SoundEvents.CREEPER_PRIMED,net.minecraft.sounds.SoundSource.HOSTILE,1,1);}}
    void fight(LivingEntity target){
        if(golden())return;
        if(target==null||!target.isAlive()||!hasLineOfSight(target))return;
        if(kind().creeper()){if(distanceToSqr(target)<=9)ignite();return;}
        if(kind().archer()&&distanceToSqr(target)<=32*32){
            // Vanilla skeleton model raises the bow while the mob is aggressive.
            setAggressive(true);aimUntil=level().getGameTime()+AIM_HOLD;getLookControl().setLookAt(target,30,30);
        }
        if(level().getGameTime()<nextAttack)return;
        if(kind().archer()){
            if(distanceToSqr(target)>32*32)return;
            nextAttack=level().getGameTime()+cooldown(RANGED_COOLDOWN);
            var arrow=ARROW.get().create(level());if(arrow==null)return;
            Vec3 from=getEyePosition(),to=target.getEyePosition().add(0,-.15,0);
            arrow.launch(this,from,to.subtract(from),damage,kind()==Kind.SKELETON);
            level().addFreshEntity(arrow);
            level().playSound(null,blockPosition(),net.minecraft.sounds.SoundEvents.SKELETON_SHOOT,net.minecraft.sounds.SoundSource.HOSTILE,1,1);
            return;
        }
        if(!inMeleeRange(target))return;
        nextAttack=level().getGameTime()+cooldown(MELEE_COOLDOWN);
        getLookControl().setLookAt(target,30,30);swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if(target.hurt(damageSources().mobAttack(this),(float)damage)&&kind()==Kind.MAGMA){
            var match=MatchManager.baseDefense();if(match!=null)match.burn(target,this,match.config.combat.magmaBurnDamage*scale,match.config.combat.magmaBurnSeconds);
        }
    }
    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound(){return switch(kind()){case SKELETON,PLAIN_SKELETON->net.minecraft.sounds.SoundEvents.SKELETON_AMBIENT;case PHANTOM->net.minecraft.sounds.SoundEvents.PHANTOM_AMBIENT;case SLIME,CREEPER,PLAIN_CREEPER->null;default->net.minecraft.sounds.SoundEvents.ZOMBIE_AMBIENT;};}
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source){return switch(kind()){case SKELETON,PLAIN_SKELETON->net.minecraft.sounds.SoundEvents.SKELETON_HURT;case SLIME->net.minecraft.sounds.SoundEvents.SLIME_HURT;case CREEPER,PLAIN_CREEPER->net.minecraft.sounds.SoundEvents.CREEPER_HURT;case PHANTOM->net.minecraft.sounds.SoundEvents.PHANTOM_HURT;default->net.minecraft.sounds.SoundEvents.ZOMBIE_HURT;};}
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound(){return switch(kind()){case SKELETON,PLAIN_SKELETON->net.minecraft.sounds.SoundEvents.SKELETON_DEATH;case SLIME->net.minecraft.sounds.SoundEvents.SLIME_DEATH;case CREEPER,PLAIN_CREEPER->net.minecraft.sounds.SoundEvents.CREEPER_DEATH;case PHANTOM->net.minecraft.sounds.SoundEvents.PHANTOM_DEATH;default->net.minecraft.sounds.SoundEvents.ZOMBIE_DEATH;};}
}
