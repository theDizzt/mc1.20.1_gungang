package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Round-owned delivery, password clues and slot machine. All temporary objects are removed at round end. */
public final class BaseDefenseMissionWorld {
    private static final UUID SLOW=UUID.fromString("fa3792d7-2310-4ab4-b285-77ad8d04220e");
    private final BaseDefenseMatch match;
    private final BaseDefenseMissions missions;
    private final ServerLevel level;
    private final BaseDefensePlan plan;
    private final List<Entity> displays=new ArrayList<>();
    private final Map<BlockPos,BlockState> originals=new LinkedHashMap<>();
    private BaseDefenseFacility cargo;
    private ServerPlayer carrier;
    private Vec3 lastCargo;
    private BlockPos safe,slots;
    private String password;
    private boolean revealed;
    private long lastSpin=-1,nextCode;
    private final Map<UUID,UUID> safeSessions=new HashMap<>();
    BaseDefenseMissionWorld(BaseDefenseMatch match,BaseDefenseMissions missions,ServerLevel level,BaseDefensePlan plan){this.match=match;this.missions=missions;this.level=level;this.plan=plan;}
    public UUID carrier(){return carrier==null?null:carrier.getUUID();}
    public boolean carrying(LivingEntity player){return player!=null&&carrier==player;}
    public static boolean blocked(LivingEntity player){
        if(player==null)return false;
        if(player.level().isClientSide)return !player.level().getEntitiesOfClass(BaseDefenseFacility.class,player.getBoundingBox().inflate(4),e->e.cargo()&&player.getUUID().equals(e.owner())).isEmpty();
        var m=MatchManager.baseDefense();return m!=null&&m.missions().world().carrying(player);
    }
    public boolean inLevel(net.minecraft.world.level.LevelAccessor other){return level==other;}
    public boolean owns(BaseDefenseFacility entity){return entity==cargo;}
    public List<BaseDefenseFacility> entities(){return cargo==null?List.of():List.of(cargo);}
    public List<BlockPos> positions(){var result=new ArrayList<>(originals.keySet());for(var e:displays)result.add(e.blockPosition());return result;}
    private boolean eligible(ServerPlayer p){return p!=null&&match.participant(p)&&p.isAlive()&&!p.isSpectator()&&!p.hasDisconnected()&&p.level()==level;}
    private Vec3 spawn(ArenaMap.Spawn spawn){return new Vec3(spawn.x(),spawn.y(),spawn.z());}
    public void start(){
        if(missions.pending("delivery")){
            cargo=BaseDefenseFacility.TYPE.get().create(level);
            if(cargo!=null){cargo.setup(BaseDefenseFacility.Kind.SUPPLY,UUID.randomUUID(),1,1);cargo.cargo(true);cargo.setInvulnerable(true);cargo.setGlowingTag(true);cargo.setCustomName(Component.literal("수하물 · 폭탄 해체 키로 들기"));cargo.setCustomNameVisible(true);lastCargo=spawn(match.missionMap().alphaSpawn());cargo.setPos(lastCargo);if(!level.addFreshEntity(cargo)){cargo=null;missions.fail("delivery","수하물 생성 실패");}}
            else missions.fail("delivery","수하물 생성 실패");
        }
        if(missions.pending("safe")){safe=installNearTower(Blocks.BARREL);if(safe==null)missions.fail("safe","송신탑 주변 금고 설치 공간 부족");else label(Vec3.atBottomCenterOf(safe).add(0,1.3,0),"와정규의 금고 · 폭탄 해체 키",false);}
        if(missions.pending("slots")){slots=installNearTower(PartyBlocks.SLOT_MACHINE.get());if(slots==null)missions.fail("slots","송신탑 주변 슬롯머신 설치 공간 부족");else label(Vec3.atBottomCenterOf(slots).add(0,2.2,0),"강원랜드 · 같은 그림 3개",false);}
    }
    private BlockPos installNearTower(Block block){
        var sites=new ArrayList<>(plan.sites());Collections.shuffle(sites,new Random(level.random.nextLong()));
        for(var site:sites){
            var center=BlockPos.containing(site.vector());
            for(int radius=2;radius<=6;radius++)for(int n=0;n<16;n++){
                double angle=(n+level.random.nextDouble())*Math.PI/8;
                int x=center.getX()+(int)Math.round(Math.cos(angle)*radius),z=center.getZ()+(int)Math.round(Math.sin(angle)*radius);
                var at=floor(x,z,center.getY()-3,center.getY()+3);
                if(at==null||originals.containsKey(at))continue;
                originals.put(at,level.getBlockState(at));level.setBlock(at,block.defaultBlockState(),3);return at;
            }
        }
        return null;
    }
    /** Only empty, dry, supported spaces are borrowed; existing blocks/containers are never replaced. */
    private BlockPos floor(int x,int z,int minY,int maxY){
        for(int y=Math.min(level.getMaxBuildHeight()-2,maxY);y>=Math.max(level.getMinBuildHeight()+1,minY);y--){
            var at=new BlockPos(x,y,z);var below=at.below();
            if(!level.getWorldBorder().isWithinBounds(at)||!level.isEmptyBlock(at)||!level.isEmptyBlock(at.above()))continue;
            if(!level.getFluidState(below).isEmpty()||!level.getBlockState(below).isFaceSturdy(level,below,Direction.UP)||level.getBlockState(below).is(net.minecraft.tags.BlockTags.LEAVES))continue;
            return at;
        }
        return null;
    }
    private void label(Vec3 at,String text,boolean flat){
        var display=EntityType.TEXT_DISPLAY.create(level);if(display==null)return;
        var tag=new net.minecraft.nbt.CompoundTag();tag.putString("text",Component.Serializer.toJson(Component.literal(text)));
        tag.putString("billboard",flat?"fixed":"center");tag.putInt("background",flat?0:0x88000000);tag.putBoolean("shadow",true);
        var brightness=new net.minecraft.nbt.CompoundTag();brightness.putInt("block",15);brightness.putInt("sky",15);tag.put("brightness",brightness);
        display.load(tag);display.setPos(at);if(flat)display.setXRot(-90);
        if(level.addFreshEntity(display))displays.add(display);
    }
    private void reveal(){
        revealed=true;
        // One real code and three decoys, each written twice.
        int first=level.random.nextInt(10000);password=String.format(Locale.ROOT,"%04d",first);
        var used=new HashSet<Integer>(List.of(first));var codes=new ArrayList<String>();codes.add(password);codes.add(password);
        while(used.size()<4){int fake=level.random.nextInt(10000);if(used.add(fake)){String text=String.format(Locale.ROOT,"%04d",fake);codes.add(text);codes.add(text);}}
        Collections.shuffle(codes,new Random(level.random.nextLong()));
        var area=match.missionMap().previewArea();
        var anchors=new ArrayList<Vec3>();anchors.add(spawn(match.missionMap().alphaSpawn()));anchors.add(spawn(match.missionMap().bravoSpawn()));for(var e:plan.entrances())anchors.add(e.spawn().vector());for(var p:plan.sites())anchors.add(p.vector());
        int minX=area!=null?area.minX():(int)anchors.stream().mapToDouble(p->p.x).min().orElse(0)-8,maxX=area!=null?area.maxX():(int)anchors.stream().mapToDouble(p->p.x).max().orElse(0)+8;
        int minZ=area!=null?area.minZ():(int)anchors.stream().mapToDouble(p->p.z).min().orElse(0)-8,maxZ=area!=null?area.maxZ():(int)anchors.stream().mapToDouble(p->p.z).max().orElse(0)+8;
        int minY=area!=null?area.minY():(int)anchors.stream().mapToDouble(p->p.y).min().orElse(0)-8,maxY=area!=null?area.maxY():(int)anchors.stream().mapToDouble(p->p.y).max().orElse(0)+6;
        // Only floors players can walk to from their spawns or the tower: the box alone reaches past walls and onto roofs.
        var starts=new ArrayList<Vec3>();starts.add(spawn(match.missionMap().alphaSpawn()));starts.add(spawn(match.missionMap().bravoSpawn()));for(var p:plan.sites())starts.add(p.vector());
        var bounds=new net.minecraft.world.level.levelgen.structure.BoundingBox(minX,minY,minZ,maxX,maxY,maxZ);
        var candidates=new ArrayList<BlockPos>();
        for(var at:reachable(starts,bounds)){
            if(!clueFloor(at))continue;var pos=Vec3.atBottomCenterOf(at);
            if(plan.sites().stream().anyMatch(p->{var v=p.vector().subtract(pos);return v.x*v.x+v.z*v.z<=144;}))continue;
            candidates.add(at);
        }
        Collections.shuffle(candidates,new Random(level.random.nextLong()));
        var points=new ArrayList<BlockPos>();
        for(int spacing:new int[]{64,25,9}){
            for(var at:candidates){if(points.size()>=8)break;if(points.stream().noneMatch(p->p.distSqr(at)<spacing))points.add(at);}
            if(points.size()>=8)break;
        }
        if(points.size()<8){missions.fail("safe","송신탑 밖 암호를 새길 바닥 8곳이 부족합니다.");return;}
        for(int i=0;i<8;i++)label(Vec3.atBottomCenterOf(points.get(i)).add(0,.025,0),codes.get(i),true);
        match.announceMission("금고 암호가 바닥 8곳에 새겨졌습니다. 진짜 1개 · 가짜 3개, 각각 2곳씩!");
    }
    /** Walk the floor from {@code starts}: steps of one block up, drops of up to four, doors and gates passable. */
    private List<BlockPos> reachable(List<Vec3> starts,net.minecraft.world.level.levelgen.structure.BoundingBox bounds){
        var seen=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();var found=new ArrayList<BlockPos>();
        for(var start:starts){
            var at=BlockPos.containing(start);
            for(int dy=2;dy>=-3;dy--){var p=at.above(dy);if(walkable(p,bounds)){if(seen.add(p))queue.add(p);break;}}
        }
        while(!queue.isEmpty()&&seen.size()<120000){
            var p=queue.remove();found.add(p);
            for(var direction:Direction.Plane.HORIZONTAL){
                var n=p.relative(direction);BlockPos next=null;
                if(walkable(n,bounds))next=n;
                else if(walkable(n.above(),bounds)&&open(p.above(2)))next=n.above();
                else if(open(n)&&open(n.above()))for(int k=1;k<=4;k++){var m=n.below(k);if(walkable(m,bounds)){next=m;break;}if(!open(m))break;}
                if(next!=null&&seen.add(next))queue.add(next);
            }
        }
        return found;
    }
    /** Nothing to bump into: air, plants, or a door / gate / trapdoor a player can open. */
    private boolean open(BlockPos p){
        var state=level.getBlockState(p);
        return state.getCollisionShape(level,p).isEmpty()||state.getBlock() instanceof DoorBlock||state.getBlock() instanceof FenceGateBlock||state.getBlock() instanceof TrapDoorBlock;
    }
    /** Feet can stand at {@code p}: room for a player, on a low slab / carpet here or on a block below no taller than one (no fence or wall tops). */
    private boolean walkable(BlockPos p,net.minecraft.world.level.levelgen.structure.BoundingBox bounds){
        if(!bounds.isInside(p)||!level.getWorldBorder().isWithinBounds(p)||!open(p.above())||level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA))return false;
        var here=level.getBlockState(p).getCollisionShape(level,p);
        if(!here.isEmpty()&&!open(p))return here.max(Direction.Axis.Y)<=.5;
        var below=p.below();var support=level.getBlockState(below);var shape=support.getCollisionShape(level,below);
        return !shape.isEmpty()&&shape.max(Direction.Axis.Y)<=1&&!support.is(Blocks.BARRIER);
    }
    /** A clue reads cleanly here: open air on a solid, dry, non-leaf top face. */
    private boolean clueFloor(BlockPos at){
        var below=at.below();
        return level.isEmptyBlock(at)&&level.isEmptyBlock(at.above())&&level.getFluidState(below).isEmpty()
                &&level.getBlockState(below).isFaceSturdy(level,below,Direction.UP)&&!level.getBlockState(below).is(net.minecraft.tags.BlockTags.LEAVES);
    }
    public String description(String id){int seconds=match.config.missions.sideLimitSeconds;return switch(id){
        case "delivery"->"알파 기지 수하물 → 브라보 기지 · 폭탄 해체 키로 들기/내려놓기 · 운반 중 무기 불가, 이동 -10% · "+seconds+"초 제한";
        case "safe"->"시작 "+match.config.missions.safeRevealSeconds+"초 후 송신탑 반경 12블록 밖 바닥 암호 8개 (진짜 1종 · 가짜 3종, 각 2곳) · 송신탑 금고 조준 후 폭탄 해체 키 · 키패드 입력 · "+seconds+"초 제한";
        default->"송신탑 영역의 슬롯머신 우클릭 · 같은 그림 3개 (777 외에도 성공) · "+seconds+"초 제한";
    };}
    public void tick(int ticks){
        for(String id:List.of("delivery","safe","slots"))if(missions.pending(id)&&ticks>match.config.missions.sideLimitSeconds*20)missions.fail(id,"제한 시간 초과");
        if(missions.pending("safe")&&!revealed&&ticks>=match.config.missions.safeRevealSeconds*20)reveal();
        if(carrier!=null){
            if(!missions.pending("delivery")||!eligible(carrier)){drop();}
            else{
                lastCargo=carrier.position();cargo.setPos(lastCargo.add(0,1.5,0));carrier.stopUsingItem();
                var area=match.missionMap().bravoArea();boolean delivered=area!=null?area.contains(carrier.getX(),carrier.getY(),carrier.getZ()):carrier.distanceToSqr(spawn(match.missionMap().bravoSpawn()))<=9;
                if(delivered){missions.success("delivery");drop();cargo.discard();cargo=null;}
            }
        }
        if(missions.pending("slots")&&slots!=null&&level.getBlockEntity(slots) instanceof PartyBlocks.PartyEntity be&&be.spinAt>=0&&be.spinAt!=lastSpin&&level.getGameTime()>=be.spinAt+PartyBlocks.SPIN_TICKS){
            lastSpin=be.spinAt;if(be.reels[0]==be.reels[1]&&be.reels[1]==be.reels[2])missions.success("slots");
        }
    }
    public boolean key(ServerPlayer player){
        if(!eligible(player))return false;
        var hit=player.pick(4.5,1,false);
        if(safe!=null&&hit instanceof net.minecraft.world.phys.BlockHitResult block&&hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&safe.equals(block.getBlockPos())){
            if(missions.pending("safe")){
                if(!revealed||password==null)player.sendSystemMessage(Component.literal("아직 암호가 나타나지 않았습니다."));
                else{UUID session=UUID.randomUUID();safeSessions.put(player.getUUID(),session);GungangNetwork.send(player,new GungangNetwork.DefenseSafe(safe,session));}
            }
            return true;
        }
        if(slots!=null&&hit instanceof net.minecraft.world.phys.BlockHitResult block&&hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&slots.equals(block.getBlockPos())){interact(player,slots);return true;}
        if(!missions.pending("delivery")||cargo==null)return false;
        if(carrier==player){lastCargo=player.position();drop();return true;}
        if(carrier!=null||player.distanceToSqr(cargo)>16||!player.hasLineOfSight(cargo))return false;
        carrier=player;cargo.cargoCarrier(player.getUUID());lastCargo=player.position();player.stopUsingItem();
        var speed=player.getAttribute(Attributes.MOVEMENT_SPEED);if(speed!=null){speed.removeModifier(SLOW);speed.addTransientModifier(new AttributeModifier(SLOW,"Defense cargo",-.1,AttributeModifier.Operation.MULTIPLY_TOTAL));}
        cargo.setCustomName(Component.literal("운반 중 · 수하물"));return true;
    }
    public void drop(){
        if(carrier!=null){var speed=carrier.getAttribute(Attributes.MOVEMENT_SPEED);if(speed!=null)speed.removeModifier(SLOW);carrier=null;}
        if(cargo!=null){cargo.cargoCarrier(null);if(lastCargo!=null)cargo.setPos(lastCargo);cargo.setCustomName(Component.literal("수하물 · 폭탄 해체 키로 들기"));}
    }
    public void leaving(ServerPlayer p){if(carrier==p){if(p.level()==level)lastCargo=p.position();drop();}}
    public boolean ownsBlock(BlockPos pos){return originals.containsKey(pos);}
    public BaseDefensePlan.Point safeLocation(){return safe==null?null:new BaseDefensePlan.Point((double)safe.getX(),(double)safe.getY(),(double)safe.getZ());}
    /** Intercept only mission blocks. The ordinary slot machine remains unchanged. */
    public boolean interact(ServerPlayer p,BlockPos pos){
        if(!ownsBlock(pos))return false;
        if(!eligible(p)||p.distanceToSqr(Vec3.atCenterOf(pos))>36)return true;
        if(pos.equals(safe)&&missions.pending("safe")){
            p.sendSystemMessage(Component.literal("금고를 조준하고 폭탄 해체 키를 눌러 키패드를 여세요."));
        }else if(pos.equals(slots)&&missions.pending("slots")&&level.getBlockEntity(pos) instanceof PartyBlocks.PartyEntity be){
            if(level.getGameTime()<be.spinAt+PartyBlocks.SPIN_TICKS)return true;
            if(be.spinAt>=0&&be.reels[0]==be.reels[1]&&be.reels[1]==be.reels[2]){missions.success("slots");return true;}
            be.spin(level.random,level.getGameTime());level.playSound(null,pos,net.minecraft.sounds.SoundEvents.UI_LOOM_SELECT_PATTERN,net.minecraft.sounds.SoundSource.BLOCKS,1,.7f);
        }
        return true;
    }
    public void code(ServerPlayer p,String code,String session){
        if(!eligible(p)||!missions.pending("safe")||safe==null||password==null||p.distanceToSqr(Vec3.atCenterOf(safe))>36||!code.matches("[0-9]{4}")||!session.equals(String.valueOf(safeSessions.get(p.getUUID()))))return;
        if(level.getGameTime()<nextCode)return;nextCode=level.getGameTime()+20;
        if(password.equals(code)){missions.success("safe");safeSessions.clear();p.sendSystemMessage(Component.literal("금고 잠금 해제!"));}
        else p.sendSystemMessage(Component.literal("암호가 일치하지 않습니다."));
    }
    public void close(){
        drop();if(cargo!=null)cargo.discard();cargo=null;
        for(var e:displays)e.discard();displays.clear();
        for(var entry:originals.entrySet())level.setBlock(entry.getKey(),entry.getValue(),3);originals.clear();
        safe=null;slots=null;password=null;revealed=false;lastSpin=-1;nextCode=0;safeSessions.clear();
    }
}
