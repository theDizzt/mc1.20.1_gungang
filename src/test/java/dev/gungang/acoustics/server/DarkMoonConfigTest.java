package dev.gungang.acoustics.server;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DarkMoonConfigTest {
    @Test void baseSpeedScalesBothNormalAndBloodAttackTiming(){
        var slow=changed("baseAttackSpeedPercent",50);
        var fast=changed("baseAttackSpeedPercent",150);
        assertEquals(.5f,DarkMoonConfig.attackRate(slow,false),1e-6);
        assertEquals(1.95f,DarkMoonConfig.attackRate(fast,true),1e-6);
        for(int swing=0;swing<3;swing++){
            assertEquals(2*DarkMoonMotionTiming.nextAttackTicks(swing,1),DarkMoonMotionTiming.nextAttackTicks(swing,DarkMoonConfig.attackRate(slow,false)));
            assertTrue(DarkMoonMotionTiming.hitTicks(swing,DarkMoonConfig.attackRate(fast,false))<DarkMoonMotionTiming.hitTicks(swing,1));
        }
        assertThrows(IllegalArgumentException.class,()->DarkMoonConfig.validate(changed("baseAttackSpeedPercent",0)));
    }
    private DarkMoonConfig.Values changed(String field,double value){
        var gson=new Gson();var json=gson.toJsonTree(DarkMoonConfig.DEFAULTS).getAsJsonObject();
        json.addProperty(field,value);return gson.fromJson(json,DarkMoonConfig.Values.class);
    }
    @Test void defaultsPreserveExistingCombatAndRoundTrip(){
        var v=DarkMoonConfig.DEFAULTS;assertDoesNotThrow(()->DarkMoonConfig.validate(v));
        assertEquals(v,new Gson().fromJson(new Gson().toJson(v),DarkMoonConfig.Values.class));
        assertEquals(22,v.firstDamage());assertEquals(22,v.secondDamage());assertEquals(33,v.thirdDamage());
        assertEquals(15,v.waveRange());assertEquals(45,v.waveSpeed());assertEquals(5,v.waveIntervalTicks());
        assertEquals(20.0/3,v.waveRange()/v.waveSpeed()*20,1e-6);
        assertEquals(2000,DarkMoonConfig.ticks(v.bloodThresholdSeconds()));
    }
    @Test void rejectsUnusableSpeedsDelaysAndReversedThresholds(){
        assertThrows(IllegalArgumentException.class,()->DarkMoonConfig.validate(changed("waveSpeed",0)));
        assertThrows(IllegalArgumentException.class,()->DarkMoonConfig.validate(changed("waveIntervalTicks",0)));
        assertThrows(IllegalArgumentException.class,()->DarkMoonConfig.validate(changed("bloodThresholdSeconds",20)));
        assertThrows(IllegalArgumentException.class,()->DarkMoonConfig.validate(changed("bloodLifestealPercent",101)));
        assertThrows(IllegalArgumentException.class,()->DarkMoonConfig.validate(changed("waveDamage",Double.NaN)));
    }
    @Test void zeroDamageLifestealShieldAndGuardAreSupported(){
        for(String field:new String[]{"waveDamage","hitDurationSeconds","bloodLifestealPercent","bloodMaxShield","emptyGuardSeconds"})
            assertDoesNotThrow(()->DarkMoonConfig.validate(changed(field,0)));
    }
}
