package dev.gungang.acoustics.server;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MatchLedgerHealTest {
    private static final UUID HEALER=new UUID(0,1),KILLER=new UUID(0,2),VICTIM=new UUID(0,3),SHOOTER=new UUID(0,4);
    private static MatchLedger ledger(){
        var l=new MatchLedger();
        l.add(HEALER,"healer","ALPHA");l.add(KILLER,"killer","ALPHA");l.add(SHOOTER,"shooter","ALPHA");l.add(VICTIM,"victim","BRAVO");
        return l;
    }
    private static MatchSnapshot.Row row(MatchLedger l,UUID id){return l.rows().stream().filter(r->r.id().equals(id.toString())).findFirst().orElseThrow();}

    @Test void healCountsForSelfAndTeammatesOnly() {
        var l=ledger();
        l.heal(HEALER,KILLER,12.5,0,true);
        l.heal(HEALER,HEALER,5,0,false);
        l.heal(HEALER,VICTIM,40,0,true); // an enemy: not counted
        assertEquals(17.5,row(l,HEALER).heal(),1e-9);
    }
    @Test void supportHealGivesTheHealerAnAssistOnTheHealedKill() {
        var l=ledger();
        l.heal(HEALER,KILLER,10,100,true);
        l.damage(KILLER,VICTIM,20,150);
        l.death(VICTIM,KILLER,200);
        assertEquals(1,row(l,KILLER).kills());
        assertEquals(1,row(l,HEALER).assists());
    }
    @Test void oldOrSelfHealsGiveNoAssist() {
        var l=ledger();
        l.heal(HEALER,KILLER,10,0,true);           // too long before the kill
        l.heal(KILLER,KILLER,10,250,false);        // own recovery potion
        l.heal(SHOOTER,KILLER,10,250,false);       // not a support heal
        l.death(VICTIM,KILLER,300);
        assertEquals(0,row(l,HEALER).assists());assertEquals(0,row(l,KILLER).assists());assertEquals(0,row(l,SHOOTER).assists());
    }
    @Test void aHealerWhoAlsoHitTheVictimGetsOneAssist() {
        var l=ledger();
        l.damage(HEALER,VICTIM,5,90);
        l.heal(HEALER,KILLER,10,100,true);
        l.death(VICTIM,KILLER,120);
        assertEquals(1,row(l,HEALER).assists());
    }
}
