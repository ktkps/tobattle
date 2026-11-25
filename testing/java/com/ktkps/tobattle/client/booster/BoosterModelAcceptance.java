package com.ktkps.tobattle.client.booster;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.*;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Checks the actual closed and torn mesh, including the UVs emitted to the renderer. */
public final class BoosterModelAcceptance {
    public static void run() throws Exception {
        var point=BoosterModel.class.getDeclaredMethod("point",float.class,float.class,int.class,boolean.class,float.class,float.class);
        point.setAccessible(true);
        for(int row=0;row<=92;row++)for(int column=0;column<=64;column++){
            float y=-.46f+row*.01f,u=column/64f;
            org.joml.Vector3f p=point(point,u,y),horizontal=point(point,1-u,y),vertical=point(point,u,-y);
            near(p.x,-horizontal.x,"Horizontal silhouette");near(p.y,horizontal.y,"Horizontal crimp");near(p.z,horizontal.z,"Horizontal depth");
            near(p.x,vertical.x,"Vertical width");near(p.y,-vertical.y,"Vertical silhouette");near(p.z,vertical.z,"Vertical taper");
        }
        var all=new ArrayList<float[]>();all.addAll(vertices(0,0,false));all.addAll(vertices(0,0,true));
        int sideVertices=0;float minU=1,maxU=0;
        for(float[] v:all){
            for(float value:v)check(Float.isFinite(value),"Non-finite wrapper vertex");
            check(v[3]>=0&&v[3]<=1&&v[4]>=0&&v[4]<=1,"UV outside wrapper");
            if(Math.abs(v[11]-176/255f)<.001f){sideVertices++;minU=Math.min(minU,v[3]);maxU=Math.max(maxU,v[3]);}
        }
        check(sideVertices>100,"Rounded sides were not emitted");
        check(maxU-minU>.5f,"Sides do not occupy both atlas strips");
        near(BoosterWrapLayout.front(0),BoosterWrapLayout.side(true,0),"Front/left UV join");
        near(BoosterWrapLayout.front(1),BoosterWrapLayout.side(false,0),"Front/right UV join");
        near(BoosterWrapLayout.back(1,false),BoosterWrapLayout.side(true,1),"Rear/left UV join");
        near(BoosterWrapLayout.back(0,true),BoosterWrapLayout.side(false,1),"Rear/right UV join");
        for(int i=0;i<all.size();i+=4){
            float low=1,high=0;for(int j=0;j<4;j++){low=Math.min(low,all.get(i+j)[3]);high=Math.max(high,all.get(i+j)[3]);}
            check(high-low<.05f,"A quad interpolates across the rear atlas cut");
        }
        var ornament=new com.ktkps.tobattle.booster.BoosterDefinition.Ornament(Map.of("en_us","CUSTOM PACK PRINT"),-24);
        var mask=BoosterAppearance.wrapperMask(ornament);
        for(int[] region:new int[][]{{0,144},{144,176},{176,464},{464,496},{496,640}}){
            int pixels=0;for(int y=20;y<380;y++)for(int x=region[0];x<region[1];x++)if((mask.getRGB(x,y)&0x00ff00)!=0)pixels++;
            check(pixels>10,"Datapack ornament missing from a wrapper region");
        }
        check(!java.util.Arrays.equals(mask.getRGB(0,0,640,400,null,0,640),BoosterAppearance.wrapperMask(new com.ktkps.tobattle.booster.BoosterDefinition.Ornament(Map.of("en_us","OTHER PRINT"),-24)).getRGB(0,0,640,400,null,0,640)),"Ornament ignores datapack text");
        var layers=new java.awt.image.BufferedImage(3,1,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var foreground=new java.awt.image.BufferedImage(3,1,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int x=0;x<3;x++)layers.setRGB(x,0,0xffffff00);
        foreground.setRGB(0,0,0xffeeeeee);foreground.setRGB(1,0,0x80eeeeee);
        BoosterAppearance.suppressOrnament(layers,foreground);
        check((layers.getRGB(0,0)&0xff00)==0,"Background ornament overlays opaque artwork/text");
        check(((layers.getRGB(1,0)>>8)&255)==127,"Transparent foreground does not attenuate the ornament");
        check((layers.getRGB(2,0)&0xff00)==0xff00,"Foreground hides unrelated background ornament");
        for(int x=0;x<3;x++)check((layers.getRGB(x,0)&0xff0000)==0xff0000,"Background clipping removes independent art foil");
        // The two independently animated meshes must meet before the tear.
        for(int i=0;i<=32;i++){
            float u=i/32f;
            var body=(org.joml.Vector3f)point.invoke(null,u,1f,1,false,0f,0f);
            var strip=(org.joml.Vector3f)point.invoke(null,u,0f,1,true,0f,0f);
            check(body.distance(strip)<.000001f,"Closed tear seam has a gap");
        }
        for(float tear:new float[]{.1f,.5f,1f})for(boolean rear:new boolean[]{false,true}){
            var moving=vertices(tear,.25f,rear);check(!moving.isEmpty(),"Torn wrapper disappeared");
            for(float[] v:moving)for(float value:v)check(Float.isFinite(value),"Tear produced invalid geometry");
        }
    }
    public static java.awt.image.BufferedImage sheet(){return BoosterAppearance.wrapperBackground(new com.ktkps.tobattle.booster.BoosterDefinition.Style("#152643","#D9E6F0","tobattle:standard"));}
    public static java.awt.image.BufferedImage mask(com.ktkps.tobattle.booster.BoosterDefinition.Ornament ornament){return BoosterAppearance.wrapperMask(ornament);}
    public static void protect(java.awt.image.BufferedImage mask,java.awt.image.BufferedImage foreground){BoosterAppearance.suppressOrnament(mask,foreground);}
    public static void mark(java.awt.image.BufferedImage sheet,java.awt.image.BufferedImage shears){BoosterAppearance.tearMark(sheet.getSubimage(BoosterWrapLayout.FRONT_X,0,288,400),shears);}
    private static org.joml.Vector3f point(Method method,float u,float y)throws Exception{
        boolean strip=y>BoosterModel.TEAR_Y;
        float v=strip?(y-BoosterModel.TEAR_Y)/(.46f-BoosterModel.TEAR_Y):(y+.46f)/(BoosterModel.TEAR_Y+.46f);
        if(Math.abs(y-.46f)<.000001f)v=1;
        if(Math.abs(y+.46f)<.000001f)v=0;
        return (org.joml.Vector3f)method.invoke(null,u,v,1,strip,0f,0f);
    }
    private static void near(float a,float b,String label){check(Math.abs(a-b)<.00002f,label+": "+a+" != "+b);}

    /** Position, UV, normal and RGBA for each vertex, in the production quad order. */
    public static java.util.List<float[]> vertices(float tear,float detached,boolean rear)throws Exception{
        return capture(tear,detached,rear,false,0);
    }
    public static java.util.List<float[]> openingVertices(float flight,float bodyOffset,boolean rear)throws Exception{
        return capture(1,flight,rear,true,bodyOffset);
    }
    private static java.util.List<float[]> capture(float tear,float detached,boolean rear,boolean opening,float bodyOffset)throws Exception{
        var bake=BoosterModel.class.getDeclaredMethod("bake",float.class,float.class);bake.setAccessible(true);
        Object mesh=bake.invoke(null,tear,detached);
        var list=new ArrayList<float[]>();float[][] current={null};
        VertexConsumer consumer=(VertexConsumer)Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),new Class<?>[]{VertexConsumer.class},(proxy,method,args)->{
            switch(method.getName()){
                case "addVertex" -> {
                    int first=args.length==4?1:0;current[0]=new float[12];
                    var p=new org.joml.Vector3f(((Number)args[first]).floatValue(),((Number)args[first+1]).floatValue(),((Number)args[first+2]).floatValue());
                    if(first==1)p.mulPosition((org.joml.Matrix4f)args[0]);
                    current[0][0]=p.x;current[0][1]=p.y;current[0][2]=p.z;
                }
                case "setUv" -> {current[0][3]=((Number)args[0]).floatValue();current[0][4]=((Number)args[1]).floatValue();}
                case "setColor" -> {for(int i=0;i<4;i++)current[0][8+i]=((Number)args[i]).floatValue()/255f;}
                case "setNormal" -> {
                    int first=args.length==4?1:0;
                    var n=new org.joml.Vector3f(((Number)args[first]).floatValue(),((Number)args[first+1]).floatValue(),((Number)args[first+2]).floatValue());
                    if(first==1)((PoseStack.Pose)args[0]).normal().transform(n).normalize();
                    current[0][5]=n.x;current[0][6]=n.y;current[0][7]=n.z;list.add(current[0]);
                }
            }
            return method.getReturnType()==VertexConsumer.class?proxy:null;
        });
        if(opening){
            var drawOpening=Arrays.stream(BoosterModel.class.getDeclaredMethods()).filter(m->m.getName().equals("drawOpening")).findFirst().orElseThrow();drawOpening.setAccessible(true);
            drawOpening.invoke(null,consumer,new PoseStack(),mesh,0,0,detached,bodyOffset,rear);return list;
        }
        var draw=Arrays.stream(BoosterModel.class.getDeclaredMethods()).filter(m->m.getName().equals("draw")).findFirst().orElseThrow();draw.setAccessible(true);
        var fin=Arrays.stream(BoosterModel.class.getDeclaredMethods()).filter(m->m.getName().equals("drawBackFin")).findFirst().orElseThrow();fin.setAccessible(true);
        for(String part:new String[]{"body","strip"}){
            var accessor=mesh.getClass().getDeclaredMethod(part);accessor.setAccessible(true);Object grid=accessor.invoke(mesh);
            draw.invoke(null,consumer,new PoseStack(),grid,0,0,rear);
            if(rear)fin.invoke(null,consumer,new PoseStack(),grid,0,0);
        }
        return list;
    }
}
