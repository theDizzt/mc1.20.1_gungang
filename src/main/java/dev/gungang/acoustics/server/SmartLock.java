package dev.gungang.acoustics.server;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * GunsmithLib fire control (03 smart rifle) locks onto whatever living entity sits closest to the crosshair line,
 * friend or foe. In base defense that is usually a tower, turret or teammate standing in front of the mobs, so the
 * rounds curve away from them. Only foes may be locked: base defense mobs always, never friendly structures or allies.
 */
public final class SmartLock {
    public static boolean lockable(LivingEntity shooter,Entity target){
        if(target instanceof BaseDefenseSoldier soldier)return !soldier.stealthed(); // a hidden invisible zombie cannot be locked
        if(target==shooter||target instanceof BaseDefenseFacility)return false;
        String team=shooter.getTeam()==null?"":shooter.getTeam().getName();
        if(target instanceof TurretEntity turret)return !owned(shooter,turret.owner(),team,turret.teamName());
        if(target instanceof DeployableEntity deployable)return !owned(shooter,deployable.owner(),team,deployable.teamName());
        if(target instanceof CommandFlagEntity flag)return !shooter.getUUID().equals(flag.owner());
        if(target instanceof Player||target instanceof BotEntity){
            if(!shooter.level().isClientSide){
                String a=BotManager.side(shooter),b=BotManager.side((LivingEntity)target);
                if(BotManager.combatant(a)&&BotManager.combatant(b))return !a.equals(b);
            }
            return !shooter.isAlliedTo(target);
        }
        return !shooter.isAlliedTo(target);
    }
    private static boolean owned(LivingEntity shooter,java.util.UUID owner,String team,String ownerTeam){
        return shooter.getUUID().equals(owner)||!team.isEmpty()&&team.equals(ownerTeam);
    }
    private SmartLock(){}
}
