package dev.gungang.acoustics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

public final class StationEntity extends BlockEntity {
    private long readyAt;
    private final Map<UUID,Long> touches=new HashMap<>();
    private final Map<UUID,Long> actions=new HashMap<>();
    public StationEntity(BlockPos pos,BlockState state){super(StationBlocks.ENTITY.get(),pos,state);}
    public long remaining(){return level==null?0:Math.max(0,readyAt-level.getGameTime());}
    public void interact(ServerPlayer player,boolean stepping){
        if(level==null||!player.isAlive()||player.isSpectator()||LobbyManager.respawning(player.getUUID()))return;
        var block=(StationBlock)getBlockState().getBlock();long now=level.getGameTime();
        if(block.locked(player))return;
        if(block.healthPack()) {
            var defense=MatchManager.baseDefense();if(defense!=null&&!defense.packAvailable(level,worldPosition)){if(now-actions.getOrDefault(player.getUUID(),-100L)>=40){actions.put(player.getUUID(),now);player.displayClientMessage(net.minecraft.network.chat.Component.literal("고장난 생명력 팩 · 폭탄 설치 키로 수리 · $"+(block.kind==StationBlock.Kind.SMALL?350:500)),true);}return;}
            if(stepping)heal(player);return;
        }
        if(stepping){Long previous=touches.put(player.getUUID(),now);if(previous!=null&&now-previous<10)return;}
        if(now-actions.getOrDefault(player.getUUID(),-100L)<10)return;
        actions.put(player.getUUID(),now);LobbyManager.station(player,block.kind,worldPosition);
    }
    boolean availableHealthPack(){
        var defense=MatchManager.baseDefense();if(defense!=null&&!defense.packAvailable(level,worldPosition))return false;
        if(!(getBlockState().getBlock() instanceof StationBlock block)||!block.healthPack()||remaining()>0)return false;
        return (block.kind==StationBlock.Kind.SMALL?GadgetConfig.smallHealthPack:GadgetConfig.largeHealthPack).heal()>0;
    }
    public void interact(BotEntity bot){
        if(BotManager.owns(bot)&&MatchManager.botRunning()&&bot.isAlive())heal(bot);
    }
    private void heal(net.minecraft.world.entity.LivingEntity entity){
        // Taken when hurt or ailing; it also cures harmful status effects, burning and bleeding.
        if(level==null||!availableHealthPack())return;
        var block=(StationBlock)getBlockState().getBlock();
        // The 38 magic book also takes a pack for its mana (small 30, large 50).
        int mana=MagicBook.packMana(entity,block.kind==StationBlock.Kind.SMALL);
        if(entity.getHealth()>=entity.getMaxHealth()&&!StatusCure.ailing(entity)&&!Cryo.warmable(entity)&&mana<=0)return;
        var config=block.kind==StationBlock.Kind.SMALL?GadgetConfig.smallHealthPack:GadgetConfig.largeHealthPack;
        float before=entity.getHealth();
        if(entity.getHealth()<entity.getMaxHealth())HealCue.mark(entity,HealCue.GHOST_TICKS);
        entity.heal((float)config.heal());
        boolean cured=StatusCure.cure(entity);cured=Neurotoxin.cure(entity)||cured;cured=Cryo.warm(entity)||cured; // 냉기, unless already frozen
        if(mana>0&&entity instanceof net.minecraft.world.entity.player.Player player)MagicBook.addMana(player,mana);
        if(entity.getHealth()<=before&&!cured&&mana<=0)return;
        if(entity instanceof ServerPlayer)HealCue.received(entity);
        else entity.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP,.8f,1.2f);
        readyAt=level.getGameTime()+(long)Math.ceil(config.cooldownSeconds()*20);
        level.setBlock(worldPosition,getBlockState().setValue(StationBlock.COOLING,remaining()>0),3);sync();
    }
    public static void tick(Level level,BlockPos pos,BlockState state,StationEntity entity){
        var defense=MatchManager.baseDefense();
        boolean broken=state.getBlock() instanceof StationBlock pack&&pack.healthPack()&&defense!=null&&!defense.packAvailable(level,pos);
        boolean cooling=broken||entity.remaining()>0;
        if(state.getValue(StationBlock.COOLING)!=cooling){level.setBlock(pos,state.setValue(StationBlock.COOLING,cooling),3);entity.sync();}
        // Also detect stationary players: movement callbacks alone do not cover waiting on a pack.
        var shape=state.getCollisionShape(level,pos);
        double top=shape.isEmpty()?1:shape.max(net.minecraft.core.Direction.Axis.Y);
        var block=(StationBlock)state.getBlock();
        var target=block.interactionEntity(level,pos,state);
        if(target instanceof StationEntity station)
            for(var player:level.getEntitiesOfClass(ServerPlayer.class,new net.minecraft.world.phys.AABB(pos.getX(),pos.getY()+top,pos.getZ(),pos.getX()+1,pos.getY()+top+.15,pos.getZ()+1)))
                if(player.getY()>=pos.getY()+top-.01&&player.getY()<=pos.getY()+top+.15)station.interact(player,true);
        if(block.healthPack()&&target instanceof StationEntity station)
            for(var bot:level.getEntitiesOfClass(BotEntity.class,new net.minecraft.world.phys.AABB(pos.getX(),pos.getY()+top,pos.getZ(),pos.getX()+1,pos.getY()+top+.15,pos.getZ()+1)))
                if(bot.getY()>=pos.getY()+top-.01&&bot.getY()<=pos.getY()+top+.15)station.interact(bot);
        if(level.getGameTime()%200==0){entity.touches.values().removeIf(t->level.getGameTime()-t>200);entity.actions.values().removeIf(t->level.getGameTime()-t>200);}
    }
    private void sync(){setChanged();level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);}
    @Override protected void saveAdditional(CompoundTag tag){super.saveAdditional(tag);tag.putLong("ReadyAt",readyAt);}
    @Override public void load(CompoundTag tag){super.load(tag);readyAt=Math.max(0,tag.getLong("ReadyAt"));}
    @Override public CompoundTag getUpdateTag(){return saveWithoutMetadata();}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
