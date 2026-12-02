package dev.gungang.acoustics.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.gungang.acoustics.server.DarkMoon;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Supplied Blockbench free meshes, including their original face order and texture UVs. */
final class DarkMoonWaveModel {
    private static final String[] NAMES={"white","void","nebula","crimson"};
    private static final List<float[]>[] MESH=load();
    private static final RenderType[] TYPES=java.util.Arrays.stream(NAMES).map(n->RenderType.entityTranslucent(new ResourceLocation("gungang","textures/effect/moon_slash/"+n+".png"))).toArray(RenderType[]::new);
    @SuppressWarnings("unchecked") private static List<float[]>[] load(){
        List<float[]>[] all=new List[4];
        for(int i=0;i<4;i++){
            try(var input=DarkMoonWaveModel.class.getResourceAsStream("/assets/gungang/models/moon_slash/"+NAMES[i]+".json")){
                if(input==null)throw new IllegalStateException("Missing moon slash mesh: "+NAMES[i]);
                var faces=new ArrayList<float[]>();
                for(var face:JsonParser.parseReader(new InputStreamReader(input,StandardCharsets.UTF_8)).getAsJsonArray()){
                    float[] values=new float[20];int k=0;
                    for(var v:face.getAsJsonArray())for(var value:v.getAsJsonArray())values[k++]=value.getAsFloat();
                    for(int vertex=0;vertex<4;vertex++){
                        int offset=vertex*5;
                        values[offset]*=DarkMoon.WAVE_WIDTH/40;values[offset+1]*=DarkMoon.WAVE_HEIGHT/8;values[offset+2]*=DarkMoon.WAVE_DEPTH/24;
                        values[offset+3]/=16;values[offset+4]/=16;
                    }
                    faces.add(values);
                }
                all[i]=List.copyOf(faces);
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
        }
        return all;
    }
    static boolean obscuresCamera(Vec3 centre,Vec3 dir){
        var right=new Vec3(dir.z,0,-dir.x).normalize();if(right.lengthSqr()<.01)right=new Vec3(1,0,0);
        var up=dir.cross(right).normalize();
        double x=Math.max(0,Math.abs(centre.dot(right))-DarkMoon.WAVE_WIDTH/2);
        double y=Math.max(0,Math.abs(centre.dot(up))-DarkMoon.WAVE_HEIGHT/2);
        double z=Math.max(0,Math.abs(centre.dot(dir))-DarkMoon.WAVE_DEPTH/2);
        return x*x+y*y+z*z<.5*.5;
    }
    static void render(MultiBufferSource.BufferSource buffers,PoseStack pose,Vec3 centre,Vec3 dir,int color){
        int mode=0;for(int i=0;i<4;i++)if(DarkMoon.COLORS[i]==color)mode=i;
        var right=new Vec3(dir.z,0,-dir.x).normalize();if(right.lengthSqr()<.01)right=new Vec3(1,0,0);
        var up=dir.cross(right).normalize();var out=buffers.getBuffer(TYPES[mode]);
        var matrix=pose.last().pose();var normal=pose.last().normal();
        for(var face:MESH[mode])for(int i=0;i<4;i++){
            int k=i*5;
            double x=centre.x+right.x*face[k]+up.x*face[k+1]+dir.x*face[k+2];
            double y=centre.y+right.y*face[k]+up.y*face[k+1]+dir.y*face[k+2];
            double z=centre.z+right.z*face[k]+up.z*face[k+1]+dir.z*face[k+2];
            out.vertex(matrix,(float)x,(float)y,(float)z).color(255,255,255,255)
                .uv(face[k+3],face[k+4]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880)
                .normal(normal,(float)up.x,(float)up.y,(float)up.z).endVertex();
        }
    }
    static void flush(MultiBufferSource.BufferSource buffers){for(var type:TYPES)buffers.endBatch(type);}
    private DarkMoonWaveModel(){}
}
