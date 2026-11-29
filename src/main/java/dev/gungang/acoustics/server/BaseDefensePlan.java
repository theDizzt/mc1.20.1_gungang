package dev.gungang.acoustics.server;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.world.phys.Vec3;

/** Per-map deployment data, snapshotted before the lobby changes to PREPARING. */
public record BaseDefensePlan(Point base,List<Entrance> entrances,List<Wave> waves,List<Point> sites) {
    public BaseDefensePlan(Point base,List<Entrance> entrances,List<Wave> waves){this(base,entrances,waves,null);}
    public record Point(Double x,Double y,Double z) {
        public Point {
            if(x==null||y==null||z==null||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)
                    ||Math.abs(x)>29999900||Math.abs(z)>29999900||Math.abs(y)>100000)
                throw new IllegalArgumentException("좌표에는 유한한 x/y/z가 필요합니다.");
        }
        public Vec3 vector(){return new Vec3(x,y,z);}
        static Point of(ArenaMap.Spawn spawn){return new Point(spawn.x(),spawn.y(),spawn.z());}
    }
    public record Entrance(String id,Point spawn,List<Point> route) {
        public Entrance {
            if(id==null||!id.matches("[a-z0-9_-]{1,48}")||spawn==null)throw new IllegalArgumentException("진입로 id/spawn을 확인하세요.");
            route=route==null?List.of():List.copyOf(route);
            if(route.size()>64)throw new IllegalArgumentException(id+": 경유지는 최대 64개입니다.");
        }
    }
    /** weight is a relative chance at each deployment, not a finite soldier count. */
    public record Group(String name,String weapon,int weight,double health,double movementSpeed,int baseDamage,Integer killReward,List<String> entrances,String role) {
        public Group(String name,String weapon,int weight,double health,double movementSpeed,int baseDamage,Integer killReward,List<String> entrances){this(name,weapon,weight,health,movementSpeed,baseDamage,killReward,entrances,"rifleman");}
        public Group {
            role=role==null?"rifleman":role.toLowerCase(Locale.ROOT);
            if(!Set.of("rifleman","assault","sniper","heavy").contains(role))throw new IllegalArgumentException("병과는 rifleman/assault/sniper/heavy 중 하나입니다.");
            if(name==null||name.isBlank()||name.length()>40)throw new IllegalArgumentException("병력 name은 1~40자입니다.");
            weapon=weapon==null?"":weapon;
            if(!weapon.isEmpty()&&!weapon.matches("[a-z0-9_-]{1,48}"))throw new IllegalArgumentException(name+": 무기 ID를 확인하세요.");
            if(weight<1||weight>1000||!Double.isFinite(health)||health<1||health>1024||!Double.isFinite(movementSpeed)||movementSpeed<.05||movementSpeed>1
                    ||baseDamage<0||baseDamage>10000||killReward!=null&&(killReward<0||killReward>1000000))
                throw new IllegalArgumentException(name+": weight 1~1000, health 1~1024, movementSpeed 0.05~1, baseDamage 0~10000, killReward 0~1000000을 확인하세요.");
            entrances=entrances==null?List.of():List.copyOf(entrances);
        }
    }
    public record Mission(String id,String type,Point location,int target,int reward) {
        public Mission {
            if(id==null||!id.matches("[a-z0-9_-]{1,48}")||!Set.of("delivery","repair").contains(type==null?"":type)||target<1||target>("delivery".equals(type)?8:10000)||reward<0||reward>1000000)
                throw new IllegalArgumentException("임무 id/type/target/reward를 확인하세요. delivery 목표 1~8, repair 목표 1~10000, 보상 0~1000000");
        }
    }
    public record Wave(int number,int spawnIntervalTicks,int maxEnemies,int missionKills,List<Group> groups,List<Mission> missions) {
        public Wave(int number,int spawnIntervalTicks,int maxEnemies,int missionKills,List<Group> groups){this(number,spawnIntervalTicks,maxEnemies,missionKills,groups,null);}
        public Wave {
            if(number<1||number>16||spawnIntervalTicks<20||spawnIntervalTicks>1200||maxEnemies<1||maxEnemies>32||missionKills<1||missionKills>10000)
                throw new IllegalArgumentException("웨이브 "+number+": number 1~16, spawnIntervalTicks 20~1200, maxEnemies 1~32, missionKills 1~10000을 확인하세요.");
            if(groups==null||groups.isEmpty()||groups.size()>16)throw new IllegalArgumentException("웨이브 "+number+": groups는 1~16개입니다.");
            groups=List.copyOf(groups);
            missions=missions==null?List.of(new Mission("objective",number%2==1?"delivery":"repair",null,number%2==1?1:150,500)):List.copyOf(missions);
            if(missions.size()>4)throw new IllegalArgumentException("추가 임무는 웨이브당 최대 4개입니다.");
            var ids=new HashSet<String>();for(var mission:missions)if(!ids.add(mission.id()))throw new IllegalArgumentException("중복 임무 ID: "+mission.id());
        }
    }
    public BaseDefensePlan {
        if(base==null)throw new IllegalArgumentException("base 좌표가 필요합니다.");
        sites=sites==null?List.of(base):List.copyOf(sites);
        if(sites.isEmpty()||sites.size()>4)throw new IllegalArgumentException("송신탑 sites는 A부터 순서대로 1~4개입니다.");
        var cells=new HashSet<net.minecraft.core.BlockPos>();
        for(var site:sites){
            if(!cells.add(net.minecraft.core.BlockPos.containing(site.vector())))throw new IllegalArgumentException("송신탑 위치가 중복됩니다.");
            if(site.vector().distanceToSqr(base.vector())>2048*2048)throw new IllegalArgumentException("송신탑은 base에서 2048블록 이내여야 합니다.");
        }
        if(base==null||entrances==null||entrances.isEmpty()||entrances.size()>16||waves==null||waves.size()!=16)
            throw new IllegalArgumentException("base, 진입로 1~16개, 웨이브 정확히 16개가 필요합니다.");
        entrances=List.copyOf(entrances);waves=waves.stream().sorted(Comparator.comparingInt(Wave::number)).toList();
        var ids=new HashSet<String>();
        for(var entrance:entrances){
            if(!ids.add(entrance.id()))throw new IllegalArgumentException("중복 진입로: "+entrance.id());
            if(entrance.spawn().vector().distanceToSqr(base.vector())<144)throw new IllegalArgumentException(entrance.id()+": 적 스폰은 기지에서 12블록 이상 떨어져야 합니다.");
            for(var p:points(entrance))if(p.vector().distanceToSqr(base.vector())>2048*2048)throw new IllegalArgumentException(entrance.id()+": 좌표는 기지에서 2048블록 이내여야 합니다.");
        }
        for(int i=0;i<16;i++){
            var wave=waves.get(i);if(wave.number()!=i+1)throw new IllegalArgumentException("웨이브 1~16을 중복/누락 없이 작성하세요.");
            for(var group:wave.groups())for(String entrance:group.entrances())if(!ids.contains(entrance))throw new IllegalArgumentException("웨이브 "+wave.number()+" / "+group.name()+": 없는 진입로 "+entrance);
            for(var mission:wave.missions())if(mission.location()!=null){
                double distance=mission.location().vector().distanceToSqr(base.vector());
                if(distance>2048*2048||mission.type().equals("delivery")&&distance<144)throw new IllegalArgumentException("임무 "+mission.id()+": 운반 시작점은 기지에서 12~2048블록 거리여야 합니다.");
            }
        }
    }
    static List<Point> points(Entrance entrance){var points=new ArrayList<>(entrance.route());points.add(entrance.spawn());return points;}
    public Wave wave(int number){return waves.get(number-1);}
    public static Path path(String id){
        if(id==null||!id.matches("[a-z0-9_-]{1,48}"))throw new IllegalArgumentException("잘못된 맵 ID");
        return ServerFiles.root().resolve("server/base-defense/maps").resolve(id+".json");
    }
    public static BaseDefensePlan defaults(ArenaMap map,BaseDefenseConfig config){
        var waves=new ArrayList<Wave>();
        for(int n=1;n<=16;n++){
            var groups=new ArrayList<Group>();groups.add(new Group("좀비","",4,60+n*5,.23,5+n,null,List.of(),"rifleman"));
            if(n>=3)groups.add(new Group("질주 좀비","",2,70+n*5,.30,8+n,150,List.of(),"assault"));
            if(n>=6)groups.add(new Group("마른 좀비","",1,50+n*3,.19,5+n,200,List.of(),"sniper"));
            if(n>=9)groups.add(new Group("중장갑 좀비","",1,160+n*10,.17,12+n,250,List.of(),"heavy"));
            waves.add(new Wave(n,Math.max(30,160-n*7),Math.min(config.maxEnemies,3+n),5+n*2,groups));
        }
        return new BaseDefensePlan(Point.of(map.alphaSpawn()),List.of(new Entrance("main",Point.of(map.bravoSpawn()),List.of())),waves);
    }
    public static BaseDefensePlan load(ArenaMap map,BaseDefenseConfig config){
        Path path=path(map.id());
        try{
            if(!Files.exists(path)){
                var plan=defaults(map,config);Files.createDirectories(path.getParent());
                Files.writeString(path,ServerFiles.GSON.toJson(plan),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);return plan;
            }
            if(Files.size(path)>1048576)throw new IllegalArgumentException("파일 크기는 최대 1 MiB입니다.");
            var plan=ServerFiles.GSON.fromJson(Files.readString(path,StandardCharsets.UTF_8),BaseDefensePlan.class);
            if(plan==null)throw new IllegalArgumentException("빈 파일");return plan;
        }catch(java.io.IOException|RuntimeException e){
            Throwable reason=e;while(reason.getCause()!=null&&reason.getCause()!=reason)reason=reason.getCause();
            throw new IllegalArgumentException("기지방어 맵 설정 "+path+": "+reason.getMessage(),e);
        }
    }
}
