package dev.gungang.acoustics.server;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DarkMoonLoadoutTextTest {
    @Test void oldDescriptionsUpgradeWithoutRepeatedShadowPrefix(){
        String old="근접 2.5블록 / 검기 10블록. 10틱 후 50% 검기. 공격 10틱 뒤 공격 10틱 뒤 같은 방향으로 30% 검기 발사";
        String updated=DarkMoonLoadout.latestText(old);
        assertEquals(updated,DarkMoonLoadout.latestText(updated));
        assertTrue(updated.contains("3.7블록"));
        assertTrue(updated.contains("검기 15블록"));
        assertTrue(updated.contains("5틱 후 50%"));
        assertTrue(updated.contains("공격 5틱 뒤 같은 방향"));
        assertFalse(updated.contains("10틱"));
    }
}
