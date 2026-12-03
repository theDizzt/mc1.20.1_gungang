package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID)
public final class CommandFlags {
    private static final Set<CommandFlagEntity> FLAGS=new HashSet<>();
    private static final net.minecraft.server.level.TicketType<UUID> TICKET=net.minecraft.server.level.TicketType.create("gungang_command_flag",Comparator.<UUID>naturalOrder());
    static void track(CommandFlagEntity flag){
        if(FLAGS.add(flag)&&flag.level() instanceof net.minecraft.server.level.ServerLevel level)
            level.getChunkSource().addRegionTicket(TICKET,flag.chunkPosition(),2,flag.getUUID());
    }
    static void untrack(CommandFlagEntity flag){
        if(FLAGS.remove(flag)&&flag.level() instanceof net.minecraft.server.level.ServerLevel level)
            level.getChunkSource().removeRegionTicket(TICKET,flag.chunkPosition(),2,flag.getUUID());
    }
    public static List<CommandFlagEntity> owned(UUID owner){return FLAGS.stream().filter(f->f.isAlive()&&!f.isRemoved()&&owner.equals(f.owner())).sorted(Comparator.comparingInt(CommandFlagEntity::age).reversed()).toList();}
    public static void clear(UUID owner){for(var flag:owned(owner))flag.discard();}
    public static AABB bounds(net.minecraft.world.level.Level level,BlockPos pos){double y=PlacementSurface.height(level,pos);return new AABB(pos.getX()+.15,y,pos.getZ()+.15,pos.getX()+.85,y+2.5,pos.getZ()+.85);}
    private static boolean clientHasFlag;
    public static void receiveOwned(boolean exists){clientHasFlag=exists;}
    /** An allied command flag currently heals or protects this body. */
    static boolean buffing(net.minecraft.world.entity.LivingEntity target){return FLAGS.stream().anyMatch(flag->flag.affects(target));}
    public static boolean hasFlag(Player p){if(!p.level().isClientSide&&BaseDefenseSupplies.of(p)!=null)return BaseDefenseSupplies.placed(p,"command_flag")>=1;return p.level().isClientSide?clientHasFlag:FLAGS.stream().anyMatch(f->f.isAlive()&&!f.isRemoved()&&p.getUUID().equals(f.owner()));}
    private static java.util.List<ArenaMap.Area> clientSpawnAreas=java.util.List.of();
    public static void receiveSpawnAreas(java.util.List<ArenaMap.Area> areas){clientSpawnAreas=java.util.List.copyOf(areas);}
    public static boolean spawnBlocked(Player p,BlockPos pos){
        if(pos==null)return false;
        var box=bounds(p.level(),pos);
        if(!p.level().isClientSide)return LobbyManager.inEitherSpawn(p.level(),box);
        return clientSpawnAreas.stream().anyMatch(a->box.intersects(new AABB(a.minX(),a.minY(),a.minZ(),a.maxX(),a.maxY(),a.maxZ())));
    }
    public static boolean valid(Player p,BlockPos pos){return pos!=null&&!hasFlag(p)&&!spawnBlocked(p,pos)&&GadgetManager.valid(p,pos,false,false)&&bounds(p.level(),pos).maxY<=p.level().getMaxBuildHeight()&&p.level().noCollision(bounds(p.level(),pos))&&p.level().getEntities(p,bounds(p.level(),pos),e->!e.isSpectator()).isEmpty();}
    /** Heal all recipients from one server clock, independent of player/bot tick ordering. */
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||FLAGS.isEmpty())return;
        var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if(server==null||server.getTickCount()%20!=0)return;
        for(var player:server.getPlayerList().getPlayers())heal(player);
        for(var bot:BotManager.entities())heal(bot);
    }
    private static void heal(net.minecraft.world.entity.LivingEntity target){
        if(!target.isAlive()||target.getHealth()>=target.getMaxHealth())return;
        float amount=0;CommandFlagEntity from=null;
        for(var flag:FLAGS)if(flag.affects(target)&&flag.healing()>amount){amount=flag.healing();from=flag;}
        if(amount>0){
            float before=target.getHealth();target.heal(amount);
            if(from!=null&&from.owner()!=null){BaseDefenseMatch.healCredit(from.owner(),target,target.getHealth()-before);MatchManager.heal(from.owner(),target,target.getHealth()-before,true);}
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void damage(net.minecraftforge.event.entity.living.LivingHurtEvent event){
        var p=event.getEntity();
        if(!(p instanceof net.minecraft.server.level.ServerPlayer||p instanceof BotEntity)||event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY))return;
        float reduction=0;for(var flag:FLAGS)if(flag.affects(p))reduction=Math.max(reduction,flag.reduction());
        if(reduction>0)event.setAmount(event.getAmount()*(1-reduction/100f));
    }
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){FLAGS.clear();}
    private CommandFlags(){}
}
