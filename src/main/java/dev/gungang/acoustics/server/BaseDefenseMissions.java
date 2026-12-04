package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.server.level.ServerLevel;

/** One permanent kill mission and two distinct random side missions per wave. */
public final class BaseDefenseMissions {
    /** {@code failed}: a side mission still open when the round's time ran out. */
    public record View(String id,String name,int progress,int target,int reward,boolean done,boolean carrying,String description,boolean failed,BaseDefensePlan.Point location){
        public View(String id,String name,int progress,int target,int reward,boolean done,boolean carrying,String description,boolean failed){this(id,name,progress,target,reward,done,carrying,description,failed,null);}
        public View(String id,String name,int progress,int target,int reward,boolean done,boolean carrying,String description){this(id,name,progress,target,reward,done,carrying,description,false);}
        public View(String id,String name,int progress,int target,int reward,boolean done,boolean carrying){this(id,name,progress,target,reward,done,carrying,"");}
        /** " 완료", " 실패" or "". */
        public String outcome(){return done?" 완료":failed?" 실패":"";}
        public String progressText(){
            return id.equals("telepathy")?String.format(Locale.ROOT,"%.1f/%.1f초",progress/10.0,target/10.0)
                    :id.equals("blackout")?progress+"/"+target+"초":progress+"/"+target;
        }
    }
    private static final List<String> SIDE=List.of("telepathy","blackout","golden","delivery","safe","slots","cleanup","tail","lighting","red_moon");
    /** [08]~[11] join the draw from round {@code Missions.lateMissionsFromRound}. */
    private static final Set<String> LATE=Set.of("cleanup","tail","lighting","red_moon");
    private static final class State {
        final String id;int progress;boolean paid,failed;
        State(String id){this.id=id;}
    }
    private final BaseDefenseMatch match;
    private final ServerLevel level;
    private final Map<Integer,List<String>> selections=new HashMap<>();
    private final List<State> states=new ArrayList<>();
    private int wave,ticks,togetherTicks;
    private boolean active;
    private BaseDefenseSoldier golden;
    private final BaseDefenseMissionWorld world;
    public BaseDefenseMissionWorld world(){return world;}
    boolean pending(String id){var s=state(id);return active&&s!=null&&!s.paid&&!s.failed;}
    void success(String id){var s=state(id);if(pending(id)){s.progress=1;complete(s);}}
    void fail(String id,String reason){var s=state(id);if(pending(id)){s.failed=true;match.count(null,"missionFailed:"+id,1);match.announceMission("미션 실패: "+name(id)+" · "+reason);}}
    private BaseDefenseConfig.Missions settings(){return match.config.missions;}
    BaseDefenseMissions(BaseDefenseMatch match,ServerLevel level,BaseDefensePlan plan){this.match=match;this.level=level;this.world=new BaseDefenseMissionWorld(match,this,level,plan);}
    // The delivery crate is tracked by the same ownership and chunk lifecycle as facilities.
    public boolean owns(BaseDefenseFacility cargo){return world.owns(cargo);}
    public List<BaseDefenseFacility> entities(){return world.entities();}
    private List<String> selection(int wave){
        return selections.computeIfAbsent(wave,w->{
            var side=new ArrayList<>(SIDE);if(w<settings().lateMissionsFromRound)side.removeAll(LATE);
            Collections.shuffle(side,new Random(level.random.nextLong()));
            return List.of("round_kills",side.get(0),side.get(1));
        });
    }
    public boolean hasGolden(int wave){return selection(wave).contains("golden");}
    private State state(String id){return states.stream().filter(s->s.id.equals(id)).findFirst().orElse(null);}
    public void start(int wave){
        endWave();this.wave=wave;active=true;ticks=0;togetherTicks=0;
        for(String id:selection(wave))states.add(new State(id));
        match.setModulesDisabled(state("blackout")!=null);world.start();
        match.announceMission("이번 라운드 미션 · "+summary());
    }
    private static String name(String id){return switch(id){
        case "round_kills"->"[01] 킬 미션";case "telepathy"->"[02] 텔레파시";
        case "blackout"->"[03] 정전";case "delivery"->"[05] 배달의 민족";case "safe"->"[06] 와정규의 금고";case "slots"->"[07] 강원랜드";
        case "cleanup"->"[08] 환경미화";case "tail"->"[09] 꼬리물기";case "lighting"->"[10] 점등";case "red_moon"->"[11] 붉은 달";default->"[04] 쌀슝좍 샤낭꾼";
    };}
    private int target(String id,int wave){return switch(id){case "round_kills"->match.missionQuota(wave);case "telepathy"->settings().telepathyHoldSeconds*10;case "blackout"->settings().blackoutSeconds;
        case "cleanup"->settings().cleanupStains;case "tail"->settings().tailKills;case "lighting"->settings().lightingCoils;default->1;};}
    private int reward(String id,int wave){
        if(id.equals("round_kills"))return match.missionReward(match.missionQuota(wave)*settings().killRewardPerTarget);
        if(id.equals("red_moon"))return 0;
        int base=switch(id){case "telepathy"->settings().telepathyReward;case "blackout"->settings().blackoutReward;case "delivery"->settings().deliveryReward;case "safe"->settings().safeReward;case "slots"->settings().slotsReward;
            case "cleanup"->settings().cleanupReward;case "tail"->settings().tailReward;case "lighting"->settings().lightingReward;default->settings().goldenReward;};
        // Round scaling and then roster scaling both round upward, with exact integer arithmetic.
        var s=match.config.scaling;
        int roundBase=(int)(((long)base*(s.missionRoundBase+(long)s.missionRoundPer*wave)+99)/100);
        return match.missionReward(roundBase);
    }
    private String description(String id){
        var m=settings();int limit=m.telepathyLimitSeconds;
        String radius=m.telepathyRadius==Math.rint(m.telepathyRadius)?Long.toString((long)m.telepathyRadius):Double.toString(m.telepathyRadius);
        return switch(id){
            case "round_kills"->"전체 몹의 "+m.killQuotaPercent+"% 처치 (올림 · 슬라임 분열 및 황금 슬라임 포함)";
            case "telepathy"->active&&ticks>limit*20&&state("telepathy")!=null&&!state("telepathy").paid?"시간 초과 · "+limit+"초 내 집결 유지 실패":"같은 송신탑 "+radius+"블록 안에 전원 집결 · "+m.telepathyHoldSeconds+"초 연속 유지 · "+limit+"초 제한";
            case "delivery","safe","slots","cleanup","lighting"->world.description(id);
            case "tail"->"라운드 시간 안에 종료의 화신: 발가락 [39] 가시·몸빵으로 적 "+m.tailKills+"마리 처치";
            case "red_moon"->"이번 라운드 동안 적의 피해 "+fmt(m.redMoonDamageMultiplier)+"배 · 획득 자금 "+fmt(m.redMoonMoneyMultiplier)+"배";
            case "blackout"->"라운드 시작부터 "+m.blackoutSeconds+"초간 모든 송신탑 모듈 비활성화";
            default->golden!=null&&golden.isAlive()?"황금 슬라임 출현 · 라운드 시간 종료 전까지 처치 (못 잡으면 실패)":"종료 "+m.goldenSpawnSeconds+"초 전 황금 슬라임 출현 · 찾아서 처치";
        };
    }
    private static String fmt(double v){return v==Math.rint(v)?Long.toString((long)v):Double.toString(v);}
    public List<View> view(int wave){
        return selection(wave).stream().map(id->{
            State s=active&&this.wave==wave?state(id):null;
            return new View(id,name(id),s==null?0:s.progress,target(id,wave),reward(id,wave),s!=null&&s.paid,id.equals("delivery")&&world.carrier()!=null,description(id),s!=null&&s.failed,id.equals("safe")&&s!=null?world.safeLocation():null);
        }).toList();
    }
    public int sideReward(int wave){return selection(wave).stream().filter(id->!id.equals("round_kills")).mapToInt(id->reward(id,wave)).sum();}
    public int killReward(int wave){return reward("round_kills",wave);}
    /** 텔레파시 is running and not yet done: everyone should gather at one tower. */
    public boolean gathering(){State s=state("telepathy");return active&&s!=null&&!s.paid&&!s.failed&&ticks<=settings().telepathyLimitSeconds*20;}
    public boolean killDone(){State s=state("round_kills");return s!=null&&s.paid;}
    public boolean blocksClear(){return List.of("golden","delivery","safe","slots","cleanup","lighting").stream().anyMatch(this::pending);}
    /** [11] 붉은 달 is this round's: enemies hit harder and income is multiplied. */
    public boolean redMoon(){return active&&state("red_moon")!=null;}
    double damageMultiplier(){return redMoon()?settings().redMoonDamageMultiplier:1;}
    double moneyMultiplier(){return redMoon()?settings().redMoonMoneyMultiplier:1;}
    /** Progress counted by the mission world (stains wiped, coils lit); completes at the target. */
    void progress(String id,int value){
        var s=state(id);if(!pending(id))return;
        s.progress=Math.min(target(id,wave),value);if(s.progress>=target(id,wave))complete(s);
    }
    /** The round's time ran out: every side mission not yet done fails (the golden slime leaves with it). */
    public void timeUp(){
        if(!active)return;
        for(var s:states){
            if(s.id.equals("round_kills")||s.paid||s.failed)continue;
            // 붉은 달 is not a task: it simply lasted the round.
            if(s.id.equals("red_moon")){s.paid=true;s.progress=1;continue;}
            s.failed=true;match.count(null,"missionFailed:"+s.id,1);
            match.announceMission("미션 실패: "+name(s.id)+" · 라운드 시간 종료");
        }
        if(golden!=null&&!golden.isRemoved())golden.discard();
        golden=null;world.close();
    }
    public void tick(){
        if(!active)return;
        ticks++;world.tick(ticks);
        State telepathy=state("telepathy");
        if(telepathy!=null&&!telepathy.paid&&!telepathy.failed&&ticks<=settings().telepathyLimitSeconds*20){
            if(match.allGathered())togetherTicks++;else togetherTicks=0;
            telepathy.progress=Math.min(settings().telepathyHoldSeconds*10,togetherTicks/2);
            if(togetherTicks>=settings().telepathyHoldSeconds*20)complete(telepathy);
        }
        if(pending("telepathy")&&ticks>settings().telepathyLimitSeconds*20)fail("telepathy","제한 시간 초과");
        State blackout=state("blackout");
        if(blackout!=null&&!blackout.paid&&!blackout.failed){
            blackout.progress=Math.min(settings().blackoutSeconds,ticks/20);
            if(ticks>=settings().blackoutSeconds*20){match.setModulesDisabled(false);complete(blackout);}
        }
        State hunt=state("golden");
        if(hunt!=null&&!hunt.paid&&!hunt.failed&&ticks>=Math.max(0,BaseDefenseMatch.WAVE_TICKS-settings().goldenSpawnSeconds*20)){
            if(golden!=null&&golden.isDeadOrDying()){match.killed(golden,null,false);if(hunt.paid)return;}
            // Retry cancelled spawns/removals; only a credited death completes the mission.
            if(golden==null||golden.isRemoved()){
                golden=match.spawnGoldenSlime();
                if(golden!=null)match.announceMission("미니 황금 슬라임 출현! 처치해야 라운드가 종료됩니다.");
            }
        }
    }
    public void killed(BaseDefenseSoldier enemy,boolean toe){
        if(!active)return;
        State tail=state("tail");
        if(toe&&tail!=null&&pending("tail")){tail.progress=Math.min(target("tail",wave),tail.progress+1);if(tail.progress>=target("tail",wave))complete(tail);}
        State kill=state("round_kills");
        if(kill!=null&&!kill.paid){kill.progress=Math.min(target(kill.id,wave),kill.progress+1);if(kill.progress>=target(kill.id,wave))complete(kill);}
        if(enemy.golden()){
            State hunt=state("golden");
            if(hunt!=null&&!hunt.paid&&!hunt.failed){hunt.progress=1;complete(hunt);}
        }
    }
    private void complete(State s){
        if(s.paid)return;
        s.paid=true;int money=(int)Math.round(reward(s.id,wave)*moneyMultiplier());
        match.count(null,"mission:"+s.id,1);
        match.count(null,s.id.equals("round_kills")?"killMissions":"sideMissions",1);
        match.payMission(money);
        match.announceMission("미션 완료: "+name(s.id)+" · 팀 자금 +$"+money);
    }
    public String summary(){
        return String.join(" / ",view(match.wave()).stream().map(s->s.name()+" "+s.progressText()+" · +$"+s.reward()+s.outcome()).toList());
    }
    public String details(){
        return summary()+" · "+String.join(" / ",view(match.wave()).stream().map(s->s.name()+": "+s.description()).toList());
    }
    public void endWave(){
        active=false;match.setModulesDisabled(false);
        if(golden!=null&&!golden.isRemoved())golden.discard();
        golden=null;world.close();states.clear();
    }
}
