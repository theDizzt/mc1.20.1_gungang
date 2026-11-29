package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;

/** Per-wave mission instances own their progress and paid flag; no inventory item can duplicate a delivery. */
public final class BaseDefenseMissions {
    private static final class State {
        final BaseDefensePlan.Mission rules;final Vec3 pickup;
        double progress;boolean paid;UUID carrier;BaseDefenseFacility cargo;
        State(BaseDefensePlan.Mission rules,Vec3 pickup){this.rules=rules;this.pickup=pickup;}
    }
    private final BaseDefenseMatch match;
    private final ServerLevel level;
    private final BaseDefensePlan plan;
    private final List<State> states=new ArrayList<>();
    private boolean active;
    BaseDefenseMissions(BaseDefenseMatch match,ServerLevel level,BaseDefensePlan plan){this.match=match;this.level=level;this.plan=plan;}
    public boolean owns(BaseDefenseFacility cargo){return states.stream().anyMatch(s->s.cargo==cargo);}
    public List<BaseDefenseFacility> entities(){return states.stream().map(s->s.cargo).filter(Objects::nonNull).toList();}
    public void start(int wave){
        endWave();active=true;
        for(var mission:plan.wave(wave).missions()){
            Vec3 pickup=mission.location()==null?plan.entrances().get(0).spawn().vector():mission.location().vector();
            states.add(new State(mission,pickup));
        }
    }
    private List<ServerPlayer> living(){return level.getServer().getPlayerList().getPlayers().stream().filter(p->match.participant(p)&&p.isAlive()&&!p.isSpectator()&&p.serverLevel()==level).toList();}
    public void tick(){
        if(!active)return;var players=living();
        for(var state:states){
            if(state.paid||!state.rules.type().equals("delivery"))continue;
            var carrier=state.carrier==null?null:players.stream().filter(p->p.getUUID().equals(state.carrier)).findFirst().orElse(null);
            if(state.carrier!=null&&carrier==null){state.carrier=null;match.announceMission("운반자가 이탈하여 보급품이 원래 위치로 돌아갑니다.");}
            if(carrier!=null){
                if(carrier.distanceToSqr(match.basePosition())<=9){state.carrier=null;state.progress++;match.count(carrier.getUUID(),"deliveries",1);complete(state);}
                continue;
            }
            if(state.cargo==null||state.cargo.isRemoved()){
                var pos=net.minecraft.core.BlockPos.containing(state.pickup);level.getChunkAt(pos);
                var cargo=BaseDefenseFacility.TYPE.get().create(level);if(cargo==null)continue;
                cargo.setup(BaseDefenseFacility.Kind.SUPPLY,match.session(),100,100);cargo.cargo(true);cargo.setInvulnerable(true);
                cargo.moveTo(state.pickup.x,state.pickup.y,state.pickup.z,0,0);cargo.setCustomName(Component.literal("임무 보급품 · 접근하여 운반"));cargo.setCustomNameVisible(true);
                state.cargo=cargo;if(!level.addFreshEntity(cargo)){state.cargo=null;cargo.discard();continue;}
            }
            if(level.getGameTime()%20==0)level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,state.pickup.x,state.pickup.y+1.5,state.pickup.z,5,.3,.5,.3,0);
            var picker=players.stream().filter(p->p.distanceToSqr(state.pickup)<=6.25&&p.hasLineOfSight(state.cargo)&&states.stream().noneMatch(other->p.getUUID().equals(other.carrier))).findFirst().orElse(null);
            if(picker!=null){state.carrier=picker.getUUID();state.cargo.discard();state.cargo=null;picker.sendSystemMessage(Component.literal("보급품 운반 시작 · 기지 중심 3블록 안으로 돌아오세요."));}
        }
    }
    public void repaired(double actual){
        if(!active||actual<=0)return;
        for(var s:states)if(!s.paid&&s.rules.type().equals("repair")){s.progress=Math.min(s.rules.target(),s.progress+actual);complete(s);}
    }
    private void complete(State state){
        if(state.paid||state.progress<state.rules.target())return;
        state.paid=true;match.count(null,"mission:"+state.rules.id(),1);match.rewardMission(state.rules.reward());match.announceMission("추가 임무 완료: "+state.rules.id()+" · 각자 $"+state.rules.reward());
    }
    public String summary(){
        if(states.isEmpty())return "추가 임무 없음";
        return String.join(" / ",states.stream().map(s->(s.rules.type().equals("delivery")?"운반":"복구")+" "+(int)s.progress+"/"+s.rules.target()+(s.paid?" 완료":s.carrier!=null?" 운반 중":"")).toList());
    }
    public String details(){return summary()+" · "+String.join(" · ",states.stream().filter(s->s.rules.type().equals("delivery")&&!s.paid).map(s->s.rules.id()+" 시작점 "+s.pickup).toList())+" · 복구: 시설을 보고 /gungang defense repairfacility";}
    public void endWave(){active=false;for(var s:states)if(s.cargo!=null)s.cargo.discard();states.clear();}
}
