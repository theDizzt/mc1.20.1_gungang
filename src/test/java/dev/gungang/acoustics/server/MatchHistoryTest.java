package dev.gungang.acoustics.server;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class MatchHistoryTest {
    @Test void parsesTeamMatch() {
        var m=MatchHistory.parse(List.of(
                "GunGang match result",
                "Date / started: 2026-11-13T23:35:02.165812100+09:00[Asia/Seoul]",
                "Map: 영국 - 왕의 길 (08)",
                "Match mode: ESCORT",
                "Play time: 07:05",
                "Winner: BRAVO",
                "Score ALPHA / BRAVO: 1 / 2",
                "",
                "Player | UUID | Team | K / D / A | Damage | Play time",
                "준나니 | 5f552aea-04fa-4473-9811-dc98c531cef4 | ALPHA | 15 / 8 / 2 | 1657.9 | 07:05",
                "돌석이네 막국수 | 9e0905e7-8131-4de6-b981-d2bac903753e | BRAVO | 17 / 8 / 8 | 2279.5 | 07:05"));
        assertEquals("2026-11-13 23:35",m.started());
        assertEquals("영국 - 왕의 길",m.map());
        assertEquals("ESCORT",m.mode());
        assertEquals("BRAVO",m.winner());
        assertEquals(1,m.alpha());assertEquals(2,m.bravo());
        assertEquals(425,m.seconds());
        assertEquals(2,m.players().size());
        var p=m.players().get(1);
        assertEquals("돌석이네 막국수",p.name());
        assertEquals(17,p.kills());assertEquals(8,p.deaths());assertEquals(8,p.assists());
        assertEquals(2279.5,p.damage(),1e-9);
    }
    @Test void uuidOnlyResults() {
        var m=MatchHistory.parse(List.of(
                "Match mode: FREE_FOR_ALL",
                "UUID | Team | K / D / A | Damage | Play time",
                "f5fec233-f2f8-43aa-949e-23f1a7f3cad7 | f5fec233-f2f8-43aa-949e-23f1a7f3cad7 | 12 / 6 / 3 | 1438.9 | 09:59",
                "",
                "개인전 순위 | UUID | 점수",
                "1 | f5fec233-f2f8-43aa-949e-23f1a7f3cad7 | 12"));
        var p=m.players().get(0);
        assertEquals("",p.name());assertEquals("f5fec233-f2f8-43aa-949e-23f1a7f3cad7",p.id());
        assertEquals(12,p.kills());assertEquals(3,p.assists());assertEquals(599,p.seconds());assertEquals(12,p.score());
    }
    @Test void oldResultsWithoutModeAndFreeForAllScores() {
        var m=MatchHistory.parse(List.of(
                "Date / started: 2026-10-25T00:11:40.1+09:00[Asia/Seoul]",
                "Map: 사찰 (busan)",
                "Winner: a",
                "Player | UUID | Team | K / D / A | Damage | Play time",
                "NIJJU__ | a | a | 12 / 6 / 3 | 1438.9 | 09:59",
                "",
                "개인전 순위 | 플레이어 | 점수",
                "1 | NIJJU__ | 12"));
        assertEquals("CUSTOM",m.mode());
        assertEquals(12,m.players().get(0).score());
    }
    @Test void weaponStatsCountEachPlayersMainPrimaryPerMap() {
        var a=MatchHistory.parse(List.of(
                "Map: 부산 (busan)","Match mode: CONTROL","Winner: ALPHA","",
                "UUID | Team | K / D / A | Damage | Play time",
                "AAAA | ALPHA | 1 / 0 / 0 | 10.0 | 05:00",
                "bbbb | BRAVO | 0 / 1 / 0 | 5.0 | 05:00",
                "",MatchReport.WEAPONS_HEADER,
                "aaaa | ak=100, m16=200",
                "bbbb | ak=300"));
        assertEquals("m16",a.weapons().get("aaaa"));
        assertEquals("ak",a.weapons().get("bbbb"));
        var b=MatchHistory.parse(List.of(
                "Map: 부산 (busan)","Match mode: CONTROL","Winner: BRAVO","",
                "UUID | Team | K / D / A | Damage | Play time",
                "cccc | BRAVO | 1 / 0 / 0 | 10.0 | 05:00",
                "",MatchReport.WEAPONS_HEADER,
                "cccc | ak=60"));
        var old=MatchHistory.parse(List.of("Map: 일리오스 (ilios)","Winner: ALPHA","","UUID | Team | K / D / A | Damage | Play time","dddd | ALPHA | 0 / 0 / 0 | 0.0 | 01:00"));
        var matches=List.of(match(1,a),match(2,b),match(3,old));
        var stats=MatchHistory.weaponStats(matches,java.util.Map.of("ak","AK-47"));
        assertEquals(2,stats.size(),"every map, then only maps with weapon data");
        var busan=stats.get(1);
        assertEquals("부산",busan.map());
        assertEquals(2,busan.matches());assertEquals(3,busan.entries());
        var ak=busan.weapons().get(0);
        assertEquals("AK-47",ak.name());assertEquals(2,ak.picks());assertEquals(1,ak.wins());
        var m16=busan.weapons().get(1);
        assertEquals("m16",m16.name());assertEquals(1,m16.picks());assertEquals(1,m16.wins());
        assertEquals(3,stats.get(0).entries());
    }
    private static MatchHistory.Match match(int number,MatchHistory.Parsed p){
        return new MatchHistory.Match(number,p.started(),p.map(),p.mode(),p.winner(),p.alpha(),p.bravo(),p.seconds(),p.players(),p.weapons(),p.secondaries());
    }
    @Test void playerDetailSplitsModesAndCountsWeaponPicks() {
        var normal=MatchHistory.parse(List.of(
                "Map: 부산 (busan)","Match mode: CONTROL","Winner: ALPHA","",
                "UUID | Team | K / D / A | Damage | Play time",
                "aaaa | ALPHA | 5 / 2 / 3 | 300.0 | 05:00",
                "",MatchReport.WEAPONS_HEADER,"aaaa | ak=300",
                "",MatchReport.SECONDARY_HEADER,"aaaa | pistol=200, flag=100",
                "",MatchReport.HEAL_HEADER,"aaaa | 42.5"));
        var defense=MatchHistory.parse(List.of(
                "Map: 기지 (base)","Match mode: BASE_DEFENSE","Winner: BRAVO","Score ALPHA / BRAVO: 7 / 0","",
                "UUID | Team | K / D / A | Damage | Play time",
                "AAAA | ALPHA | 30 / 1 / 4 | 900.0 | 10:00",
                "",MatchReport.WEAPONS_HEADER,"aaaa | m16=600"));
        var propHunt=MatchHistory.parse(List.of(
                "Map: 집 (house)","Match mode: PROP_HUNT","Winner: BRAVO","",
                "UUID | Team | K / D / A | Damage | Play time",
                "aaaa | BRAVO | 2 / 0 / 0 | 0.0 | 03:00"));
        var d=MatchHistory.detail(List.of(match(1,normal),match(2,defense),match(3,propHunt)),"AAAA",java.util.Map.of("ak","AK-47"));
        assertEquals(3,d.all().matches());assertEquals(2,d.all().wins());assertEquals(7,d.all().assists());
        assertEquals(1,d.normal().wins());assertEquals(42.5,d.normal().heal(),1e-9);
        assertEquals(30,d.defense().kills());assertEquals(0,d.defense().wins());assertEquals(7,d.defense().bestRound());
        assertEquals(1,d.propHunt().matches());assertEquals(1,d.propHunt().wins());
        assertEquals(2,d.primary().matches());assertEquals("AK-47",d.primary().top().get(0).name());
        assertEquals(2,d.primary().maps().size());
        assertEquals("pistol",d.secondary().top().get(0).id());assertEquals(1,d.secondary().matches());
    }
}
