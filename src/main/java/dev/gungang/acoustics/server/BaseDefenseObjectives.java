package dev.gungang.acoustics.server;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;
public final class BaseDefenseObjectives {
    public static final class Site {
        public final int index;public int maximum;public final BlockPos block;public final Vec3 position;public int health;
        Site(int index,BaseDefensePlan.Point point,int maximum){this.index=index;this.block=BlockPos.containing(point.vector());this.position=new Vec3(block.getX()+.5,block.getY(),block.getZ()+.5);this.health=this.maximum=maximum;}
        public String name(){return String.valueOf((char)('A'+index));}
    }
    private record Original(BlockPos pos,BlockState state,net.minecraft.nbt.CompoundTag data){}
    private final ServerLevel level;private final List<Site> sites=new ArrayList<>();private final List<Original> originals=new ArrayList<>();
    BaseDefenseObjectives(ServerLevel level,BaseDefensePlan plan){
        this.level=level;int hp=baseTotal()/plan.sites().size();
        for(int i=0;i<plan.sites().size();i++){
            var site=new Site(i,plan.sites().get(i),hp);var state=level.getBlockState(site.block);
            if(!state.canBeReplaced()&&!(state.getBlock() instanceof BroadcastTowerBlock))throw new IllegalArgumentException("송신탑 "+site.name()+" 위치에 빈 공간이 필요합니다: "+site.block);
            sites.add(site);
        }
    }
    public List<Site> sites(){return List.copyOf(sites);}
    public Site nearest(Vec3 position){return sites.stream().filter(s->s.health>0).min(Comparator.comparingDouble(s->s.position.distanceToSqr(position))).orElse(sites.get(0));}
    public int health(){return sites.stream().mapToInt(s->s.health).sum();}
    /** The towers' starting health total (before 견고한 타워): base-defense.json base.towerHealth. */
    public static int baseTotal(){return BaseDefenseMatch.tuning().base.towerHealth;}
    /** 견고한 타워: the total maximum grows by {@code total}, shared by the towers; standing towers gain the health too. */
    public void fortify(int total){
        int share=Math.max(1,Math.round((float)total/sites.size()));
        for(var site:sites){site.maximum+=share;if(site.health>0)site.health+=share;sync(site);}
    }
    public int maximum(){return sites.stream().mapToInt(s->s.maximum).sum();}
    /** Blackout toggles the purchased maximum-health bonus without healing or reviving towers. */
    public void moduleFortify(int bonusPerSite){
        for(var site:sites){int next=baseTotal()/sites.size()+bonusPerSite;double ratio=site.health/(double)site.maximum;site.maximum=next;site.health=site.health<=0?0:Math.max(1,Math.min(next,(int)Math.round(next*ratio)));sync(site);}
    }
    public static int chanceLimit(int towerCount){return towerCount<=2?1:2;}
    public int chances(){return Math.max(0,chanceLimit(sites.size())-(int)sites.stream().filter(s->s.health<=0).count());}
    public boolean failed(){return chances()==0;}
    public String status(){return String.join(" / ",sites.stream().map(s->s.name()+" "+(s.health<=0?"함락":s.health+"/"+s.maximum)).toList());}
    public boolean excluded(Vec3 point){return sites.stream().anyMatch(s->{double x=point.x-s.position.x,z=point.z-s.position.z;return x*x+z*z<=64;});}
    public void install(){
        if(!originals.isEmpty())return;
        try{for(var site:sites){var entity=level.getBlockEntity(site.block);originals.add(new Original(site.block,level.getBlockState(site.block),entity==null?null:entity.saveWithFullMetadata()));level.setBlock(site.block,BroadcastTowerBlock.BLOCK.get().defaultBlockState(),3);sync(site);}}
        catch(RuntimeException e){close();throw e;}
    }
    public int damage(Site site,int amount){int actual=Math.min(site.health,Math.max(0,amount));site.health-=actual;sync(site);return actual;}
    public int repair(Site site,int amount){if(site.health<=0)return 0;int actual=Math.min(amount,site.maximum-site.health);site.health+=actual;sync(site);return actual;}
    /** Debug: sets a tower's health directly (0..maximum). */
    public void set(Site site,int health){site.health=Math.max(0,Math.min(site.maximum,health));sync(site);}
    private void sync(Site site){if(level.getBlockEntity(site.block) instanceof BroadcastTowerBlock.Tower tower)tower.update(site.index,site.health,site.maximum);}
    public void close(){for(var old:originals)if(level.getBlockState(old.pos()).getBlock() instanceof BroadcastTowerBlock){level.setBlock(old.pos(),old.state(),3);var entity=level.getBlockEntity(old.pos());if(entity!=null&&old.data()!=null)entity.load(old.data());}originals.clear();}
}
