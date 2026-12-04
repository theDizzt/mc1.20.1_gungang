package dev.gungang.acoustics.server;

import dev.gungang.acoustics.GungangAcoustics;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 38 vampire knives ({@link VampireKnivesItem}), server-authoritative. Settings: {@link ExtraGadgetConfig.VampireKnives}
 * ({@code /gungang modify ui}).
 * <ul>
 * <li>Left ({@code vampireThrow}, repeated while held): one round of the magazine throws knivesPerThrow
 * {@link VampireKnifeEntity knives} in a fan. Each knife that hurts a body heals the thrower (흡혈).</li>
 * <li>Right ({@code vampireOrb}): pays orbHealthCost health for a {@link VampireOrbEntity dark orb} that drifts
 * straight ahead and drains the enemies around it; orbCooldownSeconds.</li>
 * <li>TaCZ's reload key ({@code vampireReload}) or an empty magazine reloads; switching away cancels it.</li>
 * </ul>
 * Every drain ({@link #lifesteal}) plays a hit sound and draws a crimson beam from the victim to the thrower
 * ({@link GungangNetwork.VampireDrain}) in the thrower's colours (무기 선택 > 프리셋 > 이펙트 색상).
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class VampireKnives {
    /** Effect colour keys ({@link EffectColors}): the knives with their lifesteal beam, and the dark orb. */
    public static final String KNIFE_COLORS="vampire_knives",ORB_COLORS="vampire_orb";
    private static final String LAST_THROW="VampireLastThrow";
    /** Network jitter the server forgives between two throws. */
    private static final int THROW_JITTER_TICKS=2;
    /** Length of the throw animation (ticks): an empty magazine reloads once it is done. */
    private static final int THROW_ANIMATION_TICKS=6;
    /** Auto reloads after the last round of a magazine: player → game time due. */
    private static final Map<UUID,Long> AUTO_RELOAD=new HashMap<>();
    /** Drain beams within this distance of the victim or the thrower are sent to a viewer. */
    private static final double BEAM_RANGE=128;

    private static ExtraGadgetConfig.VampireKnives config(){return ExtraGadgetConfig.vampireKnives;}
    private static boolean usable(Player p){
        return VampireKnivesItem.is(p.getMainHandItem())&&!p.isSpectator()&&p.isAlive()&&!LobbyManager.respawning(p.getUUID())
                &&!FreeForAllMatch.blocked(p)&&!SafeZones.contains(p)&&!Cryo.frozen(p)&&!CombatGadgets.holdingShield(p)
                &&!SurvivalGadgets.jetting(p)&&!GadgetManager.placing(p);
    }

    /** One left-click throw (the client repeats it while the key is held, at the synced interval). */
    public static void attack(ServerPlayer p){
        var stack=p.getMainHandItem();
        if(!VampireKnivesItem.is(stack)||!usable(p))return;
        var c=config();var tag=stack.getOrCreateTag();
        if(tag.getLong(VampireKnivesItem.RELOAD_END)>0)return;
        long now=p.level().getGameTime();var data=p.getPersistentData();
        if(data.contains(LAST_THROW)&&now-data.getLong(LAST_THROW)>=0&&now-data.getLong(LAST_THROW)<Math.max(1,VampireKnivesItem.interval(c)-THROW_JITTER_TICKS))return;
        int ammo=VampireKnivesItem.ammo(stack);
        if(ammo<1){if(!AUTO_RELOAD.containsKey(p.getUUID()))reload(p);return;}
        data.putLong(LAST_THROW,now);
        // Every knife is a round: a throw spends one per knife, and the last rounds of a magazine throw fewer.
        int count=Math.min(ammo,c.knivesPerThrow());
        tag.putInt(VampireKnivesItem.AMMO,ammo-count);
        tag.putInt(VampireKnivesItem.THROWS,tag.getInt(VampireKnivesItem.THROWS)+1);
        for(int i=0;i<count;i++){
            // Fanned evenly across the aim, the middle knife (or pair) straight ahead.
            float yaw=(float)((i-(count-1)/2.0)*VampireKnivesItem.fanAngle(c,VampireKnivesItem.fanLevel(stack)));
            launch(p,Vec3.directionFromRotation(p.getXRot(),p.getYRot()+yaw));
        }
        p.level().playSound(null,p.blockPosition(),SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.PLAYERS,.55f,1.7f);
        p.level().playSound(null,p.blockPosition(),SoundEvents.TRIDENT_THROW,SoundSource.PLAYERS,.6f,1.8f);
        // Third-person arm swing for everyone else; the holder's own view plays the GeckoLib throw.
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND,false);
        if(ammo-count<1)AUTO_RELOAD.put(p.getUUID(),now+THROW_ANIMATION_TICKS);
        p.inventoryMenu.broadcastChanges();
    }
    private static void launch(ServerPlayer p,Vec3 direction){
        var c=config();var knife=GadgetItems.VAMPIRE_KNIFE.get().create(p.level());if(knife==null)return;
        knife.setOwner(p);knife.setItem(new ItemStack(GadgetItems.VAMPIRE_DAGGER.get()));
        var eye=p.getEyePosition();knife.setPos(eye.x,eye.y-.1,eye.z);
        knife.configure(c.knifeDamage(),c.knifeLifesteal(),ExtraGadgetConfig.ticks(c.flightSeconds()));
        knife.shoot(direction.x,direction.y,direction.z,(float)c.projectileSpeed(),(float)c.spreadDegrees());
        p.level().addFreshEntity(knife);
    }
    /**
     * Picks the fan width: {@code step} levels narrower (negative) or wider, held at the ends (mouse wheel), or with
     * {@code wrap} one level wider and back to the narrowest after the widest (fire select key).
     */
    public static void fan(Player p,int step,boolean wrap){
        var stack=p.getMainHandItem();
        if(p.level().isClientSide||!VampireKnivesItem.is(stack)||p.isSpectator())return;
        int level=VampireKnivesItem.fanLevel(stack),next=wrap?Math.floorMod(level+step,VampireKnivesItem.FAN_LEVELS):Math.max(0,Math.min(VampireKnivesItem.FAN_LEVELS-1,level+step));
        if(next==level)return;
        stack.getOrCreateTag().putInt(VampireKnivesItem.FAN,next);
        p.level().playSound(null,p.blockPosition(),SoundEvents.UI_BUTTON_CLICK.value(),SoundSource.PLAYERS,.4f,1.3f+.15f*next);
        p.inventoryMenu.broadcastChanges();
    }
    /** Starts a reload when the magazine is not full (TaCZ reload key, or an empty magazine). */
    public static void reload(Player p){
        var stack=p.getMainHandItem();
        if(p.level().isClientSide||!VampireKnivesItem.is(stack)||!usable(p))return;
        var c=config();var tag=stack.getOrCreateTag();
        if(tag.getLong(VampireKnivesItem.RELOAD_END)>0||VampireKnivesItem.ammo(stack)>=c.magazine()||!DefenseReserve.canReload(stack))return;
        AUTO_RELOAD.remove(p.getUUID());
        int ticks=Math.max(1,ExtraGadgetConfig.ticks(c.reloadSeconds()));
        tag.putLong(VampireKnivesItem.RELOAD_END,p.level().getGameTime()+ticks);tag.putInt(VampireKnivesItem.RELOAD_TICKS,ticks);
        p.level().playSound(null,p.blockPosition(),SoundEvents.ARMOR_EQUIP_CHAIN,SoundSource.PLAYERS,.8f,.9f);
        p.inventoryMenu.broadcastChanges();
    }
    /** Right click: a dark orb for orbHealthCost health, when off cooldown. */
    public static void orb(ServerPlayer p){
        var stack=p.getMainHandItem();
        if(!VampireKnivesItem.is(stack)||!usable(p))return;
        var c=config();long now=p.level().getGameTime();
        if(now<VampireKnivesItem.orbReady(stack))return;
        float cost=(float)c.orbHealthCost();
        if(p.getHealth()<=cost){
            p.displayClientMessage(Component.literal("체력이 부족합니다 (암흑 구체: 체력 "+Math.round(cost)+" 소모)").withStyle(net.minecraft.ChatFormatting.RED),true);
            return;
        }
        var orb=GadgetItems.VAMPIRE_ORB.get().create(p.level());if(orb==null)return;
        if(cost>0)p.setHealth(p.getHealth()-cost);
        var look=p.getLookAngle();var start=p.getEyePosition().add(look.scale(.9)).add(0,-.15,0);
        orb.setPos(start.x,start.y,start.z);
        orb.configure(p,look,c.orbSpeed(),c.orbRange(),c.orbRadius());
        p.level().addFreshEntity(orb);
        int total=Math.max(1,ExtraGadgetConfig.ticks(c.orbCooldownSeconds()));
        var tag=stack.getOrCreateTag();
        tag.putLong(VampireKnivesItem.ORB_READY,now+total);tag.putInt(VampireKnivesItem.ORB_TOTAL,total);
        tag.putInt(VampireKnivesItem.ORBS,tag.getInt(VampireKnivesItem.ORBS)+1);
        var level=(ServerLevel)p.level();
        level.playSound(null,p.blockPosition(),SoundEvents.EVOKER_CAST_SPELL,SoundSource.PLAYERS,.9f,.6f);
        level.playSound(null,p.blockPosition(),SoundEvents.WITHER_SHOOT,SoundSource.PLAYERS,.35f,.5f);
        level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(EffectColors.vector(EffectColors.server(p.getUUID(),ORB_COLORS)[0]),1.2f),
                p.getX(),p.getY()+p.getBbHeight()*.55,p.getZ(),14,.3,.45,.3,0);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND,false);
        p.inventoryMenu.broadcastChanges();
    }
    /** One pulse of an orb: drains every enemy within its radius (in its sight when the setting says so). */
    static void drain(VampireOrbEntity orb,LivingEntity caster){
        var c=config();double radius=c.orbRadius();
        float amount=(float)(c.orbDrainPerSecond()*Math.max(1,Math.round(c.orbDrainIntervalSeconds()*20))/20.0);
        if(amount<=0)return;
        var centre=orb.position();
        for(var target:orb.level().getEntitiesOfClass(LivingEntity.class,orb.getBoundingBox().inflate(radius),e->enemy(caster,e)
                &&e.getBoundingBox().getCenter().distanceToSqr(centre)<=radius*radius)){
            if(c.orbLineOfSight()&&!sees(orb,target))continue;
            float before=target.getHealth()+target.getAbsorptionAmount();
            target.invulnerableTime=0;
            boolean[] hurt={false};
            CombatRules.quietly(()->hurt[0]=target.hurt(caster.damageSources().indirectMagic(orb,caster),amount));
            if(!hurt[0])continue;
            float taken=Math.max(0,before-(target.getHealth()+target.getAbsorptionAmount()));
            lifesteal(caster,target,taken*c.orbLifestealPercent()/100,false);
        }
    }
    private static boolean sees(VampireOrbEntity orb,LivingEntity target){
        var from=orb.position();var to=target.getEyePosition();
        return orb.level().clip(new net.minecraft.world.level.ClipContext(from,to,net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,orb)).getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }
    /** Enemies of the caster: valid hidden-weapon targets outside the caster's team (any body without one). */
    static boolean enemy(LivingEntity caster,LivingEntity target){
        if(target==caster||!HiddenWeaponTargets.valid(target))return false;
        if(caster instanceof Player thrower&&target instanceof Player victim&&!thrower.canHarmPlayer(victim))return false;
        return caster.getTeam()==null||target.getTeam()==null||!caster.getTeam().getName().equals(target.getTeam().getName());
    }
    /**
     * {@code caster} drained {@code victim}: heals the caster {@code heal}, plays the drain on the victim, confirms the
     * hit to the caster ({@code knife}: the knife's hit sound) and draws the crimson beam between them.
     */
    static void lifesteal(LivingEntity caster,LivingEntity victim,double heal,boolean knife){
        if(!(caster.level() instanceof ServerLevel level))return;
        if(heal>0&&caster.isAlive()&&caster.getHealth()<caster.getMaxHealth()){
            float before=caster.getHealth();caster.heal((float)heal);
            float healed=caster.getHealth()-before;
            if(healed>0){HealCue.mark(caster,HealCue.GHOST_TICKS);MatchManager.heal(caster.getUUID(),caster,healed,false);BaseDefenseMatch.lifestealCredit(caster,healed);}
        }
        level.playSound(null,victim.getX(),victim.getY()+victim.getBbHeight()/2,victim.getZ(),SoundEvents.SOUL_ESCAPE,SoundSource.PLAYERS,1.4f,knife?1.3f:.8f);
        if(caster instanceof ServerPlayer player){
            if(knife)player.playNotifySound(TurretSounds.SHURIKEN_HIT.get(),SoundSource.PLAYERS,.9f,.85f);
            else player.playNotifySound(SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH,SoundSource.PLAYERS,.35f,1.6f);
        }
        var packet=new GungangNetwork.VampireDrain(caster.getId(),victim.getId(),knife);
        for(var viewer:level.players()){
            if(viewer.distanceToSqr(victim)>BEAM_RANGE*BEAM_RANGE&&viewer.distanceToSqr(caster)>BEAM_RANGE*BEAM_RANGE)continue;
            if(GungangNetwork.installed(viewer))GungangNetwork.send(viewer,packet);
        }
        if(!(caster instanceof ServerPlayer player&&GungangNetwork.installed(player))){
            // Vanilla clients see the drain as particles on the victim.
            level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(EffectColors.vector(EffectColors.server(caster.getUUID(),KNIFE_COLORS)[0]),1),
                    victim.getX(),victim.getY()+victim.getBbHeight()*.6,victim.getZ(),6,.25,.3,.25,0);
        }
    }

    @SubscribeEvent public static void serverTick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||AUTO_RELOAD.isEmpty())return;
        for(var it=AUTO_RELOAD.entrySet().iterator();it.hasNext();){
            var entry=it.next();var p=event.getServer().getPlayerList().getPlayer(entry.getKey());
            if(p==null){it.remove();continue;}
            if(p.level().getGameTime()<entry.getValue())continue;
            it.remove();reload(p);
        }
    }
    /** Vanilla melee with the knives does nothing; the client sends its keys instead. */
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void swing(net.minecraftforge.event.entity.player.AttackEntityEvent event){
        if(VampireKnivesItem.is(event.getEntity().getMainHandItem()))event.setCanceled(true);
    }
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){AUTO_RELOAD.remove(event.getEntity().getUUID());}
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){AUTO_RELOAD.clear();}
    private VampireKnives(){}
}
