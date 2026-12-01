package dev.gungang.acoustics.server;

import com.google.gson.JsonParser;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DarkMoonMotionTimingTest {
    @Test void cooldownCannotCutOffEitherExportedView()throws Exception{
        for(String view:new String[]{"first","third"}){
            var path=Path.of("src/main/resources/assets/gungang/motions/dark_moon_"+view+".json");
            var clips=JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonArray("clips");
            for(int swing=0;swing<3;swing++){
                double seconds=clips.get(swing+1).getAsJsonObject().get("length").getAsDouble();
                assertEquals(seconds,DarkMoonMotionTiming.duration(swing),1e-6);
                for(float speed:new float[]{1,1.3f}){
                    int cooldown=DarkMoonMotionTiming.nextAttackTicks(swing,speed);
                    assertTrue(cooldown/20.0*speed>=seconds-1e-6);
                    assertTrue((cooldown-1)/20.0*speed<seconds);
                    assertTrue(DarkMoonMotionTiming.hitTicks(swing,speed)<cooldown);
                }
            }
        }
    }
    @Test void attackSpeedRoundingDoesNotStartFromIdle(){
        for(int swing=0;swing<3;swing++){
            float age=DarkMoonMotionTiming.nextAttackTicks(swing,1.3f)/20f*1.3f;
            float fade=DarkMoonMotionTiming.recovery(age,DarkMoonMotionTiming.duration(swing));
            assertTrue(fade>=0&&fade<1,"Next combo must use the held/recovering pose, not idle");
        }
        assertEquals(0,DarkMoonMotionTiming.recovery(.7f,.75f));
        assertEquals(.5f,DarkMoonMotionTiming.recovery(.825f,.75f),1e-5);
        assertEquals(1,DarkMoonMotionTiming.recovery(1,.75f));
    }
}
