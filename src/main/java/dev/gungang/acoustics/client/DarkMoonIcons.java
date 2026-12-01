package dev.gungang.acoustics.client;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

/** Original pixel-art moon emblems, generated once and merged into horizontal runs. */
final class DarkMoonIcons {
    private record Run(int x,int y,int width,int color){}
    private static final List<List<Run>> ICONS=make();
    private static List<List<Run>> make(){
        var icons=new ArrayList<List<Run>>();
        for(int mode=0;mode<4;mode++){
            var runs=new ArrayList<Run>();
            for(int y=0;y<32;y++)for(int x=0;x<32;){
                int color=pixel(mode,x,y),end=x+1;
                while(end<32&&pixel(mode,end,y)==color)end++;
                if(color!=0)runs.add(new Run(x,y,end-x,color));
                x=end;
            }
            icons.add(List.copyOf(runs));
        }
        return List.copyOf(icons);
    }
    private static int pixel(int mode,int px,int py){
        double x=px-15.5,y=15.5-py,r=x*x+y*y;
        int rim=switch(mode){case 0->0xECF5FF;case 1->0xBA99EE;case 2->0xA9E8FF;default->0xFF8C96;};
        // Four small compass glints frame each silhouette.
        if((Math.abs(x)<1&&Math.abs(y)>13&&Math.abs(y)<16)||(Math.abs(y)<1&&Math.abs(x)>13&&Math.abs(x)<16))return rim;
        if(r>144)return 0;
        if(mode==0){
            if(r>=110)return r>132?0x718091:rim;
            return Math.abs(x)+Math.abs(y)<3?0xC7D5E8:0;
        }
        if(mode==1){
            boolean cut=(x-5)*(x-5)+(y-2)*(y-2)<112;
            if(cut)return r>123?0x3B2A59:0;
            if(r>122||(x-5)*(x-5)+(y-2)*(y-2)<140)return rim;
            return y>3?0x9171BE:0x51406F;
        }
        if(r>125)return rim;
        if(mode==2){
            if((x+4)*(x+4)+(y-4)*(y-4)<9||(x-4)*(x-4)+(y+3)*(y+3)<14||(x+3)*(x+3)+(y+6)*(y+6)<4)return 0x4164A4;
            return y>4?0x8DC7FA:y>-4?0x6F9FE4:0x597BEE;
        }
        // Jagged dark fissure and split branches distinguish blood moon without color alone.
        double crack=2*Math.sin(y*.62);
        if(Math.abs(x-crack)<1.1||y>1&&Math.abs(x-(y-1)*.65)<.8||y<0&&Math.abs(x+y*.65+2)<.8)return 0x321323;
        return y>4?0xF75D70:y>-4?0xCC294D:0x8D1737;
    }
    static void render(VertexConsumer out,Matrix4f matrix,int mode){
        for(var r:ICONS.get(Math.max(0,Math.min(3,mode)))){
            float left=(r.x-16)*.022f,right=(r.x+r.width-16)*.022f;
            float top=(16-r.y)*.022f,bottom=(15-r.y)*.022f;
            point(out,matrix,left,top,r.color);point(out,matrix,right,top,r.color);
            point(out,matrix,right,bottom,r.color);point(out,matrix,left,bottom,r.color);
        }
    }
    private static void point(VertexConsumer out,Matrix4f matrix,float x,float y,int color){
        out.vertex(matrix,x,y,0).color(color>>16&255,color>>8&255,color&255,255).endVertex();
    }
    private DarkMoonIcons(){}
}
