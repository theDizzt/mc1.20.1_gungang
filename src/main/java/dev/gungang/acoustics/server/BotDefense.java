package dev.gungang.acoustics.server;

import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/**
 * 기지방어 work a defending bot does between fights, decided by the secondary players gave it in the shop: with the
 * turret kit it walks to any defenders' turret that is damaged or short of rounds and repairs or reloads it (free,
 * whatever the team balance); with construction blocks it builds a wall in front of the nearest tower.
 */
final class BotDefense {
    /** Ticks a bot keeps walking toward one job before it gives that job up for a while. */
    private static final int GIVE_UP=200,REST=200;
    private TurretEntity turret;
    private BlockPos spot;
    private int nextLook,nextPath,nextPlace,startedAt=-1,restUntil,failures;
    private Object job;

    void reset(){turret=null;spot=null;job=null;startedAt=-1;failures=0;nextLook=nextPath=nextPlace=0;}
    String describe(){return turret!=null?"터렛 정비":spot!=null?"진지 구축 "+spot.toShortString():"";}

    /** True while the bot is busy with its job this tick (the caller then skips its usual behaviour). */
    boolean tick(BotAgent agent,BaseDefenseMatch match,int now){
        var bot=agent.bot;if(bot==null||now<restUntil)return false;
        String kind=agent.gadgets.gadgetKind();
        if(kind.equals("turret"))return turrets(agent,now);
        if(kind.equals("defense_block"))return build(agent,match,now);
        return false;
    }
    private static boolean needs(TurretEntity t){return t.getHealth()<t.getMaxHealth()||t.ammo()<t.capacity();}
    private static double reach(BotEntity bot,TurretEntity t){
        var box=t.getBoundingBox();var point=bot.position();
        double x=Math.max(box.minX,Math.min(box.maxX,point.x)),y=Math.max(box.minY,Math.min(box.maxY,point.y)),z=Math.max(box.minZ,Math.min(box.maxZ,point.z));
        return point.distanceToSqr(x,y,z);
    }
    private boolean turrets(BotAgent agent,int now){
        var bot=agent.bot;
        if(turret==null||!turret.isAlive()||turret.isRemoved()||!needs(turret)||now>=nextLook){
            nextLook=now+20;
            turret=bot.level().getEntitiesOfClass(TurretEntity.class,bot.getBoundingBox().inflate(48),t->t.isAlive()&&!t.isRemoved()&&t.defense()&&needs(t))
                    .stream().min(Comparator.comparingDouble(bot::distanceToSqr)).orElse(null);
        }
        if(turret==null){job=null;return false;}
        double range=Math.max(1,turret.reloadRange()-.3);
        if(reach(bot,turret)<=range*range&&bot.hasLineOfSight(turret)){
            agent.movement.halt(bot);startedAt=-1;job=turret;
            turret.botService(bot,turret.getHealth()<turret.getMaxHealth());
            return true;
        }
        return walk(agent,turret,turret.position(),now);
    }
    private boolean build(BotAgent agent,BaseDefenseMatch match,int now){
        var bot=agent.bot;
        if(match.botStock(bot.getUUID(),"61")<=0){spot=null;job=null;return false;}
        if(spot==null||now>=nextLook){nextLook=now+40;spot=match.botBuildSpot(bot);}
        if(spot==null){job=null;return false;}
        var center=Vec3.atBottomCenterOf(spot);
        if(bot.position().distanceToSqr(center)<=4.5*4.5){
            agent.movement.halt(bot);startedAt=-1;
            if(now>=nextPlace){
                nextPlace=now+8;
                if(match.botPlaceBlock(bot,spot)){bot.swing(InteractionHand.MAIN_HAND);failures=0;}
                else if(++failures>=5){failures=0;rest(now);}
                spot=null;nextLook=now;
            }
            return true;
        }
        // Stand on the tower's side of the wall, not on the cell itself.
        var site=match.basePosition();var toward=new Vec3(site.x-center.x,0,site.z-center.z);
        var stand=toward.lengthSqr()<1e-4?center:center.add(toward.normalize().scale(2));
        return walk(agent,spot,stand,now);
    }
    /** Walks toward a job; one it cannot reach in {@link #GIVE_UP} ticks is set aside for {@link #REST} ticks. */
    private boolean walk(BotAgent agent,Object target,Vec3 to,int now){
        if(job!=target){job=target;startedAt=now;}
        if(startedAt>=0&&now-startedAt>GIVE_UP){rest(now);return false;}
        if(now>=nextPath||agent.bot.getNavigation().isDone()){nextPath=now+20;agent.movement.travel(agent.bot,BotManager.arena(),agent.team,to,now,false);}
        return true;
    }
    private void rest(int now){restUntil=now+REST;turret=null;spot=null;job=null;startedAt=-1;}
}
