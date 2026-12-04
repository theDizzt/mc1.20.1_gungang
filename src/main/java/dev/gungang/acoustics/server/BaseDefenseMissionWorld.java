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
        if(missions.pending("cleanup"))stains();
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
        var candidates=reachableFloors(true);
        var points=spread(candidates,8,new int[]{8,5,3});
        if(points.size()<8){missions.fail("safe","송신탑 밖 암호를 새길 바닥 8곳이 부족합니다.");return;}
        for(int i=0;i<8;i++)label(Vec3.atBottomCenterOf(points.get(i)).add(0,.025,0),codes.get(i),true);
        match.announceMission("금고 암호가 바닥 8곳에 새겨졌습니다. 진짜 1개 · 가짜 3개, 각각 2곳씩!");
    }
    /**
     * Open floors players can walk to from their spawns or the towers, shuffled: the map's preview box alone reaches
     * past walls and onto roofs. {@code awayFromTowers}: none within 12 blocks of a tower.
     */
    private List<BlockPos> reachableFloors(boolean awayFromTowers){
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
            if(awayFromTowers&&plan.sites().stream().anyMatch(p->{var v=p.vector().subtract(pos);return v.x*v.x+v.z*v.z<=144;}))continue;
            candidates.add(at);
        }
        Collections.shuffle(candidates,new Random(level.random.nextLong()));
        return candidates;
    }
    /** Up to {@code count} of {@code candidates}, as far apart as the spacings (blocks, widest first) allow. */
    private static List<BlockPos> spread(List<BlockPos> candidates,int count,int[] spacings){
        var points=new ArrayList<BlockPos>();
        for(int spacing:spacings){
            int squared=spacing*spacing;
            for(var at:candidates){if(points.size()>=count)break;if(points.stream().noneMatch(p->p.distSqr(at)<squared))points.add(at);}
            if(points.size()>=count)break;
        }
        return points;
    }

    // ---- [08] 환경미화: stains on the floor, wiped by the 35 blower's wind ----
    private final List<Display.BlockDisplay> stains=new ArrayList<>();
    private int wiped;
    private void stains(){
        int count=match.config.missions.cleanupStains;
        var points=spread(reachableFloors(false),count,new int[]{8,5,3,1});
        if(points.size()<count){missions.fail("cleanup","얼룩을 남길 바닥 "+count+"곳이 부족합니다.");return;}
        var blocks=List.of(Blocks.MUD,Blocks.BROWN_CONCRETE_POWDER,Blocks.PACKED_MUD,Blocks.SOUL_SOIL);
        for(var at:points){
            var display=EntityType.BLOCK_DISPLAY.create(level);if(display==null)continue;
            var tag=new net.minecraft.nbt.CompoundTag();
            tag.put("block_state",net.minecraft.nbt.NbtUtils.writeBlockState(blocks.get(level.random.nextInt(blocks.size())).defaultBlockState()));
            // A thin, randomly sized and turned slab of dirt-coloured block, centred on the floor block.
            float size=.75f+level.random.nextFloat()*.5f,yaw=level.random.nextFloat()*(float)Math.PI;
            float cos=(float)Math.cos(yaw),sin=(float)Math.sin(yaw);
            var transformation=new net.minecraft.nbt.CompoundTag();
            transformation.put("left_rotation",floats(0,(float)Math.sin(yaw/2),0,(float)Math.cos(yaw/2)));
            transformation.put("right_rotation",floats(0,0,0,1));
            // The block's corner, turned with it, so the turned slab stays centred.
            float half=size/2;
            transformation.put("translation",floats(-(half*cos+half*sin),0,-(-half*sin+half*cos)));
            transformation.put("scale",floats(size,.02f,size));
            tag.put("transformation",transformation);
            display.load(tag);
            display.setPos(at.getX()+.5,at.getY()+.01,at.getZ()+.5);
            if(level.addFreshEntity(display))stains.add(display);
        }
        match.announceMission("맵 곳곳 바닥에 얼룩 "+stains.size()+"개가 생겼습니다. 송풍기 바람으로 모두 지우세요!");
    }
    private static net.minecraft.nbt.ListTag floats(float... values){var list=new net.minecraft.nbt.ListTag();for(float v:values)list.add(net.minecraft.nbt.FloatTag.valueOf(v));return list;}
    /** A blower's wind cone this tick ({@link WindBlower}): stains it reaches in the open are wiped. */
    public static void blown(ServerLevel at,LivingEntity owner,Vec3 eye,Vec3 look,double range,double slope){
        var m=MatchManager.baseDefense();if(m==null)return;var world=m.missions().world();
        if(world.level!=at||world.stains.isEmpty()||!world.missions.pending("cleanup"))return;
        boolean any=false;
        for(var it=world.stains.iterator();it.hasNext();){
            var stain=it.next();var spot=stain.position().add(0,.05,0);
            var offset=spot.subtract(eye);double along=offset.dot(look);
            if(along<0||along>range||offset.subtract(look.scale(along)).length()>along*slope+.6)continue;
            if(at.clip(new net.minecraft.world.level.ClipContext(eye,spot.add(0,.15,0),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,owner)).getType()!=net.minecraft.world.phys.HitResult.Type.MISS)continue;
            at.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,spot.x,spot.y+.1,spot.z,6,.3,.05,.3,.02);
            at.playSound(null,spot.x,spot.y,spot.z,net.minecraft.sounds.SoundEvents.BRUSH_GENERIC,net.minecraft.sounds.SoundSource.PLAYERS,.8f,1.2f);
            stain.discard();it.remove();world.wiped++;any=true;
        }
        if(any)world.missions.progress("cleanup",world.wiped);
    }

    // ---- [10] 점등: mission coils that must each be joined into a 43 Voltaic current ----
    private final List<VoltaicCoilEntity> coils=new ArrayList<>();
    private boolean coilsPlaced;
    private void coils(){
        coilsPlaced=true;var c=match.config.missions;int count=c.lightingCoils;
        var candidates=new ArrayList<BlockPos>();
        for(var at:reachableFloors(false)){
            var box=new net.minecraft.world.phys.AABB(at.getX(),at.getY(),at.getZ(),at.getX()+1,at.getY()+VoltaicCoilEntity.HEIGHT,at.getZ()+1);
            if(SafeZones.contains(level,at.getX()+.5,at.getY()+.1,at.getZ()+.5)||LobbyManager.inEitherSpawn(level,box)||!level.noCollision(box))continue;
            candidates.add(at);
        }
        var points=spread(candidates,count,new int[]{Math.max(1,c.lightingSpacing)});
        if(points.size()<count){missions.fail("lighting","코일 "+count+"개를 "+c.lightingSpacing+"블록 간격으로 설치할 바닥이 부족합니다.");return;}
        for(var at:points){
            var coil=GadgetItems.VOLTAIC_COIL.get().create(level);if(coil==null)continue;
            coil.mission(Vec3.atBottomCenterOf(at));
            if(level.addFreshEntity(coil))coils.add(coil);
        }
        match.announceMission("미션 코일 "+coils.size()+"개가 설치되었습니다. 스터비 볼테익으로 충전해 모두 전류로 연결하세요!");
    }
    private void lighting(){
        int lit=0;
        for(var coil:coils)if(coil.lit())lit++;
        missions.progress("lighting",lit);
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
        case "cleanup"->"맵 바닥 곳곳의 얼룩 "+match.config.missions.cleanupStains+"개를 송풍기 [35] 바람으로 모두 지우기 · 라운드 시간 안에";
        case "lighting"->"시작 "+match.config.missions.lightingDelaySeconds+"초 후 미션 코일 "+match.config.missions.lightingCoils+"개 설치 · 스터비 볼테익 [43]으로 충전해 코일마다 한 번씩 전류로 연결 (설치 코일·터렛 중계 가능) · 라운드 시간 안에";
        default->"송신탑 영역의 슬롯머신 우클릭 · 같은 그림 3개 (777 외에도 성공) · "+seconds+"초 제한";
    };}
    public void tick(int ticks){
        for(String id:List.of("delivery","safe","slots"))if(missions.pending(id)&&ticks>match.config.missions.sideLimitSeconds*20)missions.fail(id,"제한 시간 초과");
        if(missions.pending("safe")&&!revealed&&ticks>=match.config.missions.safeRevealSeconds*20)reveal();
        if(missions.pending("lighting")){if(!coilsPlaced&&ticks>=match.config.missions.lightingDelaySeconds*20)coils();else if(coilsPlaced&&ticks%10==0)lighting();}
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
        for(var e:stains)e.discard();stains.clear();wiped=0;
        for(var e:coils)e.discard();coils.clear();coilsPlaced=false;
        safe=null;slots=null;password=null;revealed=false;lastSpin=-1;nextCode=0;safeSessions.clear();
    }
}
