package dev.gungang.acoustics.server;

import net.minecraft.world.phys.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DarkMoonSweepTest {
    @Test void jumpingAttackerAndTargetCanBeHitWithoutWideningHorizontalReach(){
        var grounded=new AABB(-.3,0,1.7,.3,1.8,2.3);
        var highBlade=new DarkMoonSweep.Segment(new Vec3(0,2.8,0),new Vec3(0,2.8,3));
        assertTrue(DarkMoonSweep.contact(highBlade,grounded).isEmpty());
        var hit=DarkMoonSweep.combatContact(highBlade,grounded).orElseThrow();
        assertEquals(1.8,hit.y,1e-6);
        var lowBlade=new DarkMoonSweep.Segment(new Vec3(0,.5,0),new Vec3(0,.5,3));
        assertTrue(DarkMoonSweep.combatContact(lowBlade,grounded.move(0,1.25,0)).isPresent());
        assertTrue(DarkMoonSweep.combatContact(lowBlade,grounded.move(0,4,0)).isEmpty());
        assertTrue(DarkMoonSweep.combatContact(lowBlade,grounded.move(2,0,0)).isEmpty());
        assertTrue(DarkMoonSweep.combatContact(lowBlade,grounded.move(0,0,4)).isEmpty());
    }
    @Test void horizontalReachAddsExactlyOnePointTwoBlocksButThirdAttackDoesNot(){
        for(int swing=0;swing<3;swing++){
            var local=DarkMoonSweep.local(swing,.3f);
            var world=DarkMoonSweep.segments(swing,.3f,.3f,Vec3.ZERO,0,false).get(0);
            assertEquals(local.base().distanceTo(local.tip())+(swing<2?1.2:0),world.base().distanceTo(world.tip()),1e-6);
        }
    }
    @Test void bladeCanContactSeveralTargetsWithoutNearestTargetLimit(){
        var blade=new DarkMoonSweep.Segment(new Vec3(0,1,0),new Vec3(0,1,2.5));
        for(double z:new double[]{.3,1.1,2.1})assertTrue(DarkMoonSweep.contact(blade,new AABB(-.25,.5,z,.25,1.5,z+.3)).isPresent());
        assertTrue(DarkMoonSweep.contact(blade,new AABB(1,.5,1,1.5,1.5,1.5)).isEmpty());
    }
    @Test void allThreeAttacksProduceContinuousSegmentsAndSupportLateContacts(){
        for(int attack=0;attack<3;attack++){
            var early=DarkMoonSweep.segments(attack,0,.05f,Vec3.ZERO,0,false);
            var late=DarkMoonSweep.segments(attack,.40f,.45f,Vec3.ZERO,0,false);
            assertTrue(late.size()>=5);
            var point=late.get(late.size()-1).tip();var target=new AABB(point.subtract(.08,.08,.08),point.add(.08,.08,.08));
            assertTrue(late.stream().anyMatch(s->DarkMoonSweep.contact(s,target).isPresent()));
            assertFalse(early.stream().anyMatch(s->DarkMoonSweep.contact(s,target).isPresent()));
        }
    }
    @Test void leftHandMirrorsBladeWithoutChangingHeight(){
        var a=DarkMoonSweep.segments(0,.3f,.3f,Vec3.ZERO,0,false).get(0);
        var b=DarkMoonSweep.segments(0,.3f,.3f,Vec3.ZERO,0,true).get(0);
        assertEquals(-a.tip().x,b.tip().x,1e-6);assertEquals(a.tip().y,b.tip().y,1e-6);
    }
}
