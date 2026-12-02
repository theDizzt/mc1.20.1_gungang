package dev.gungang.acoustics.server;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Server blade sweep from the same baked weapon track that the third-person renderer uses. */
public final class DarkMoonSweep {
    public record Segment(Vec3 base,Vec3 tip){}
    private record Key(float time,float[] pose){}
    private static final List<List<Key>> TRACKS=load();
    private static List<List<Key>> load(){
        var result=new ArrayList<List<Key>>();
        try(var stream=DarkMoonSweep.class.getResourceAsStream("/assets/gungang/motions/dark_moon_third.json")){
            if(stream==null)throw new IllegalStateException("Missing Dark Moon blade track");
            var clips=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("clips");
            for(int i=1;i<=3;i++){
                var keys=new ArrayList<Key>();
                for(var raw:clips.get(i).getAsJsonObject().getAsJsonArray("frames")){
                    var f=raw.getAsJsonObject();var bone=f.getAsJsonArray("bones").get(7).getAsJsonArray();float[] p=new float[7];
                    for(int j=0;j<7;j++)p[j]=bone.get(j).getAsFloat();keys.add(new Key(f.get("time").getAsFloat(),p));
                }result.add(List.copyOf(keys));
            }
        }catch(Exception e){throw new IllegalStateException("Cannot read Dark Moon blade track",e);}
        return List.copyOf(result);
    }
    static Segment local(int swing,float time){
        var keys=TRACKS.get(swing);int lo=0,hi=keys.size()-1;
        while(lo+1<hi){int m=(lo+hi)/2;if(keys.get(m).time<=time)lo=m;else hi=m;}
        var a=keys.get(lo);var b=keys.get(hi);float t=Math.max(0,Math.min(1,(time-a.time)/(b.time-a.time)));
        var p=new Vector3f(a.pose[0],a.pose[1],a.pose[2]).lerp(new Vector3f(b.pose[0],b.pose[1],b.pose[2]),t);
        var q=new Quaternionf(a.pose[3],a.pose[4],a.pose[5],a.pose[6]).slerp(new Quaternionf(b.pose[3],b.pose[4],b.pose[5],b.pose[6]),t);
        var base=q.transform(new Vector3f(0,5,0)).add(p);var tip=q.transform(new Vector3f(0,34,0)).add(p);
        return new Segment(new Vec3(base.x/16,base.y/16,base.z/16),new Vec3(tip.x/16,tip.y/16,tip.z/16));
    }
    public static List<Segment> segments(int swing,float from,float to,Vec3 feet,float yaw,boolean left){
        return segments(swing,from,to,feet,yaw,left,swing<2?1.2:0);
    }
    public static List<Segment> segments(int swing,float from,float to,Vec3 feet,float yaw,boolean left,double extension){
        var segments=new ArrayList<Segment>();int count=Math.max(1,(int)Math.ceil((to-from)/.01));
        for(int i=0;i<=count;i++){
            var local=local(swing,from+(to-from)*i/count);
            local=new Segment(local.base,local.tip.add(local.tip.subtract(local.base).normalize().scale(Math.max(-1.7,extension))));
            segments.add(new Segment(world(local.base,feet,yaw,left),world(local.tip,feet,yaw,left)));
        }return segments;
    }
    private static Vec3 world(Vec3 local,Vec3 feet,float yaw,boolean left){
        return new Vec3(left?-local.x:local.x,local.y,-local.z).yRot((float)Math.toRadians(-yaw)).add(feet);
    }
    public static Optional<Vec3> contact(Segment segment,AABB target){
        var box=target.inflate(.18);
        return box.contains(segment.base)?Optional.of(segment.base):box.clip(segment.base,segment.tip);
    }
    /** Vertical forgiveness only: ordinary jumping must not evade the thin visual blade. */
    static AABB jumpBounds(AABB target){return target.inflate(0,1.1,0);}
    static Optional<Vec3> combatContact(Segment segment,AABB target){
        var box=jumpBounds(target).inflate(.18,0,.18);
        var hit=box.contains(segment.base)?Optional.of(segment.base):box.clip(segment.base,segment.tip);
        // Visibility and reach use a point on the real target, never the expanded air above it.
        return hit.map(p->new Vec3(net.minecraft.util.Mth.clamp(p.x,target.minX,target.maxX),
            net.minecraft.util.Mth.clamp(p.y,target.minY,target.maxY),net.minecraft.util.Mth.clamp(p.z,target.minZ,target.maxZ)));
    }
    private DarkMoonSweep(){}
}
