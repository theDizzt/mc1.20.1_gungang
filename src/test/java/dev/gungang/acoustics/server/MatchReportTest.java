package dev.gungang.acoustics.server;

import java.nio.file.*;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class MatchReportTest {
    @TempDir Path directory;
    @Test void savesDateMapStatisticsAndDoesNotOverwriteSameSecond() throws Exception {
        var start=ZonedDateTime.parse("2026-10-10T14:30:00+09:00[Asia/Seoul]");
        var row=new MatchSnapshot.Row("test-id","플레이어","ALPHA",3,2,1,129.5,1164);
        var result=new MatchSnapshot(false,true,"Example Arena","RUNNING",1164,true,"ALPHA",100,20,List.of(row));
        var a=MatchReport.save(directory,ArenaMap.example(),result,start,start.plusSeconds(1164));
        var b=MatchReport.save(directory,ArenaMap.example(),result,start,start.plusSeconds(1164));
        assertNotEquals(a,b);assertTrue(Files.exists(a));assertTrue(Files.exists(b));
        var text=Files.readString(a);
        assertTrue(text.contains("2026-10-10T14:30+09:00[Asia/Seoul]"));
        assertTrue(text.contains("Map: Example Arena (example)"));assertTrue(text.contains("Play time: 19:24"));
        assertTrue(text.contains("\ntest-id | ALPHA | 3 / 2 / 1 | 129.5 | 19:24"));
        assertFalse(text.contains("플레이어"),"players are recorded by UUID only");
        assertEquals("00:00",MatchReport.time(0));
    }
    @Test void savesPrimaryWeaponSecondsAndReadsTheMainOneBack() throws Exception {
        var start=ZonedDateTime.parse("2026-10-10T14:30:00+09:00[Asia/Seoul]");
        var row=new MatchSnapshot.Row("Test-ID","플레이어","ALPHA",3,2,1,129.5,600);
        var result=new MatchSnapshot(false,true,"Example Arena","RUNNING",600,true,"ALPHA",100,20,List.of(row));
        var usage=new java.util.LinkedHashMap<String,Integer>();usage.put("ak",120);usage.put("m16",480);
        var file=MatchReport.save(directory,ArenaMap.example(),result,start,start.plusSeconds(600),java.util.Map.of("test-id",usage));
        var text=Files.readString(file);
        assertTrue(text.contains(MatchReport.WEAPONS_HEADER+"\nTest-ID | ak=120, m16=480"));
        var parsed=MatchHistory.parse(Files.readAllLines(file));
        assertEquals(1,parsed.players().size());
        assertEquals("m16",parsed.weapons().get("test-id"));
    }
}
