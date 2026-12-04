package dev.gungang.acoustics.server;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.*;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** Persistent escalating infection, independent of vanilla removable potion effects and ordinary healing. */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID)
public final class Neurotoxin {
    private static final String KEY="GunGangNeurotoxin";
    public static boolean infected(LivingEntity body){return body!=null&&body.isAlive()&&body.getPersistentData().contains(KEY);}
    public static void infect(LivingEntity body,LivingEntity source){
        if(body.level().isClientSide||!body.isAlive()||body.isSpectator()||LobbyManager.respawning(body.getUUID())||infected(body))return;
        var c=ExtraGadgetConfig.trident;var tag=new net.minecraft.nbt.CompoundTag();
        tag.putDouble("damage",c.toxinInitialDamage());tag.putInt("ticks",ExtraGadgetConfig.ticks(c.toxinIntervalSeconds()));
        if(source!=null)tag.putUUID("source",source.getUUID());body.getPersistentData().put(KEY,tag);
    }
    public static boolean cure(LivingEntity body){boolean had=body.getPersistentData().contains(KEY);body.getPersistentData().remove(KEY);return had;}
    /** Only the next tick is forecast: this ailment has no finite total duration. */
    static double pending(LivingEntity body){return infected(body)?body.getPersistentData().getCompound(KEY).getDouble("damage"):0;}
    @SubscribeEvent public static void tick(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event){
        var body=event.getEntity();if(!(body.level() instanceof ServerLevel level)||!infected(body)||body.isSpectator())return;
        var tag=body.getPersistentData().getCompound(KEY);
        if(tag.hasUUID("source")&&sourceDown(level,tag.getUUID("source"))){cure(body);return;}
        int left=tag.getInt("ticks")-1;tag.putInt("ticks",left);if(left>0)return;
        var c=ExtraGadgetConfig.trident;double amount=tag.getDouble("damage");
        tag.putInt("ticks",ExtraGadgetConfig.ticks(c.toxinIntervalSeconds()));tag.putDouble("damage",Math.min(Float.MAX_VALUE,amount+c.toxinDamageStep()));
        var source=tag.hasUUID("source")?level.getEntity(tag.getUUID("source")):null;
        var type=level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.MAGIC);
        int cooldown=body.invulnerableTime;body.invulnerableTime=0;
        try{CombatRules.quietly(()->body.hurt(new DamageSource(type,null,source),(float)amount));}finally{body.invulnerableTime=cooldown;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void death(net.minecraftforge.event.entity.living.LivingDeathEvent e){
        if(e.isCanceled()||!(e.getEntity().level() instanceof ServerLevel level))return;
        cure(e.getEntity());sourceDied(level.getServer(),e.getEntity().getUUID());
    }
    /**
     * The 36 user died (a real death, a match death turned into a respawn wait, or a bot's match death): every
     * neurotoxin it applied is cured at once, wherever the infected are, rather than when each one next ticks.
     */
    public static void sourceDied(net.minecraft.server.MinecraftServer server,java.util.UUID source){
        if(server==null||source==null)return;
        for(var level:server.getAllLevels())for(var entity:level.getAllEntities())
            if(entity instanceof LivingEntity body&&body.getPersistentData().contains(KEY)){
                var tag=body.getPersistentData().getCompound(KEY);
                if(tag.hasUUID("source")&&source.equals(tag.getUUID("source")))cure(body);
            }
    }
    /**
     * The toxin dies with the 36 user who applied it. Match deaths are usually cancelled into a respawn wait (and life
     * support cancels them too), so the source's state is checked here rather than on its death event.
     */
    private static boolean sourceDown(ServerLevel level,java.util.UUID id){
        var player=level.getServer().getPlayerList().getPlayer(id);
        if(player!=null)return !player.isAlive()||player.isSpectator()||LobbyManager.respawning(id);
        return BotManager.identity(id)&&BotManager.body(id)==null;
    }
    public static void reset(net.minecraft.server.MinecraftServer server){for(var level:server.getAllLevels())for(var entity:level.getAllEntities())if(entity instanceof LivingEntity body)cure(body);}
    private Neurotoxin(){}
}
