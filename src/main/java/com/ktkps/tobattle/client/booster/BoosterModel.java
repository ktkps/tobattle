package com.ktkps.tobattle.client.booster;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;

/** One generated wrapper mesh for inventory, world, hands and floating inspection. */
public final class BoosterModel {
    // Physical regions are independent of the tear: card block, free foil collar, flat seals.
    private static final float SEAL_WIDTH=.56f,BODY_WIDTH=.54f,CARD_HALF_DEPTH=.029f;
    private static final float BODY_END=.34f,SEAL_START=.42f;
    private static final int SIDE_SEGMENTS=8;
    public static final float TEAR_Y=.35f;
    private static final float[] COLUMNS=columns();
    private static final float[] ROWS=bodyRows();
    private static final float[] STRIP_ROWS={0,(.38f-TEAR_Y)/(.46f-TEAR_Y),(SEAL_START-TEAR_Y)/(.46f-TEAR_Y),1};
    public static org.joml.Vector3f tearPoint(float u,float tear){return point(u,1,1,false,tear,0);}
    private BoosterModel(){}
    public static void clear(){BoosterAppearance.releaseTextures();BoosterPixelRenderer.clear();}
    private record Vertex(float x,float y,float z,float u,float v,float nx,float ny,float nz) {}
    private record Mesh(Vertex[][][] body,Vertex[][][] strip) {}
    private static final Mesh CLOSED=bake(0,0);
    private static Mesh moving;
    private static float lastTear=Float.NaN,lastDetached=Float.NaN;
    private static Mesh bake(float tear,float detached){
        var columns=new java.util.TreeSet<Float>();for(float column:COLUMNS)columns.add(column);
        if(tear>0&&tear<1){
            columns.add(tear);
            for(float offset:new float[]{-.035f,-.018f,-.006f,.006f})columns.add(Math.clamp(tear+offset,0,1));
        }
        float[] samples=new float[columns.size()];int index=0;for(float column:columns)samples[index++]=column;
        return new Mesh(grid(false,ROWS,samples,tear,detached),grid(true,STRIP_ROWS,samples,tear,detached));
    }
    private static Vertex[][][] grid(boolean strip,float[] rows,float[] columns,float tear,float detached){
        var grid=new Vertex[2][columns.length][rows.length];
        for(int s=0;s<2;s++)for(int x=0;x<columns.length;x++)for(int y=0;y<rows.length;y++){
            int side=s==0?-1:1;float u=columns[x],v=rows[y];
            var p=point(u,v,side,strip,tear,detached);
            // Differentiate the deformed skin just inside the cut edge. Crimp
            // teeth change the silhouette, not the laminate's lighting normal.
            float sampleU=Math.clamp(u,.0002f,.9998f),sampleV=Math.clamp(v,.0002f,.9998f);
            var tangent=point(sampleU+.0001f,sampleV,side,strip,tear,detached).sub(point(sampleU-.0001f,sampleV,side,strip,tear,detached));
            var up=point(sampleU,sampleV+.0001f,side,strip,tear,detached).sub(point(sampleU,sampleV-.0001f,side,strip,tear,detached));
            var normal=tangent.cross(up).normalize().mul(side);
            float localY=strip?TEAR_Y+v*(.46f-TEAR_Y):-.46f+v*(TEAR_Y+.46f);
            grid[s][x][y]=new Vertex(p.x,p.y,p.z,s==0?1-u:u,1-(localY+.46f)/.92f,normal.x,normal.y,normal.z);
        }
        return grid;
    }
    public static void render(PoseStack pose,MultiBufferSource buffers,int light,int overlay,float tear,float detached,String definition){
        Mesh mesh=CLOSED;
        if(tear!=0||detached!=0){
            if(moving==null||tear!=lastTear||detached!=lastDetached){moving=bake(tear,detached);lastTear=tear;lastDetached=detached;}
            mesh=moving;
        }
        var print=BoosterAppearance.texture(definition);
        var out=buffers.getBuffer(BoosterFoilRenderer.layer(print));
        draw(out,pose,mesh.body,light,overlay,false);
        if(detached<1)draw(out,pose,mesh.strip,light,overlay,false);
        var back=out;
        draw(back,pose,mesh.body,light,overlay,true);
        if(detached<1)draw(back,pose,mesh.strip,light,overlay,true);
        drawBackFin(back,pose,mesh.body,light,overlay);
        if(detached<1)drawBackFin(back,pose,mesh.strip,light,overlay);
        if(tear>0){
            var inside=buffers.getBuffer(BoosterFoilRenderer.layer(print));
            drawInterior(inside,pose,mesh.body,light,overlay);
            if(detached<1)drawInterior(inside,pose,mesh.strip,light,overlay);
        }
    }
    /** Screen shell: inner rear wall, cards, then outer front wall. Body and torn strip move independently. */
    public static void renderOpening(PoseStack pose,MultiBufferSource buffers,int light,int overlay,float tear,float flight,float bodyOffset,String definition,boolean rear){
        if(moving==null||lastTear!=tear||lastDetached!=flight){moving=bake(tear,flight);lastTear=tear;lastDetached=flight;}
        var mesh=moving;
        var print=BoosterAppearance.texture(definition);
        var out=buffers.getBuffer(BoosterFoilRenderer.layer(print));
        drawOpening(out,pose,mesh,light,overlay,flight,bodyOffset,rear);
    }
    private static void drawOpening(VertexConsumer out,PoseStack pose,Mesh mesh,int light,int overlay,float flight,float bodyOffset,boolean rear){
        float peel=Math.clamp(bodyOffset/1.4f,0,1);
        pose.pushPose();pose.translate(-peel*.20f,-bodyOffset,0);
        pose.mulPose(new org.joml.Quaternionf().rotateZ(-peel*.26f).rotateY(peel*.18f));
        if(rear)drawInnerSurface(out,pose,mesh.body,0,light,overlay);
        else {drawInnerSurface(out,pose,mesh.body,1,light,overlay);drawSurface(out,pose,mesh.body,1,light,overlay,false);}
        drawSides(out,pose,mesh.body,light,overlay,rear);
        pose.popPose();
        if(flight<1){
            if(rear)drawInnerSurface(out,pose,mesh.strip,0,light,overlay);
            else {drawInnerSurface(out,pose,mesh.strip,1,light,overlay);drawSurface(out,pose,mesh.strip,1,light,overlay,false);}
            drawSides(out,pose,mesh.strip,light,overlay,rear);
        }
    }
    private static void drawInterior(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int light,int overlay){
        drawInnerSurface(out,pose,grid,0,light,overlay);
        drawInnerSurface(out,pose,grid,1,light,overlay);
    }
    private static void drawInnerSurface(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int side,int light,int overlay){
        // Offset into the packet so depth testing selects the inner face only from inside.
        pose.pushPose();pose.translate(0,0,side==0?.0012f:-.0012f);
        drawSurface(out,pose,grid,side,light,overlay,true);
        pose.popPose();
    }
    private static void drawSurface(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int s,int light,int overlay,boolean interior){
        for(int x=0;x<grid[s].length-1;x++)for(int y=0;y<grid[s][x].length-1;y++){
            var a=grid[s][x][y];var b=grid[s][x+1][y];var c=grid[s][x+1][y+1];var d=grid[s][x][y+1];
            if(!interior){boolean lowHalf=(a.u+b.u)*.5f<.5f;a=printed(a,s==0,lowHalf);b=printed(b,s==0,lowHalf);c=printed(c,s==0,lowHalf);d=printed(d,s==0,lowHalf);}
            face(out,pose,a,b,c,d,1,light,overlay,interior);
        }
    }
    private static void draw(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int light,int overlay,boolean back){
        int columns=grid[0].length,rows=grid[0][0].length;
        int s=back?0:1;
        for(int x=0;x<columns-1;x++)for(int y=0;y<rows-1;y++){
            var a=grid[s][x][y];var b=grid[s][x+1][y];var c=grid[s][x+1][y+1];var d=grid[s][x][y+1];
            boolean lowHalf=(a.u+b.u)*.5f<.5f;
            a=printed(a,back,lowHalf);b=printed(b,back,lowHalf);c=printed(c,back,lowHalf);d=printed(d,back,lowHalf);
            int material=back?224:255;
            if(Math.abs((a.y+b.y+c.y+d.y)*.25f)>.355f){
                // Creased panels are triangles, avoiding a single misleading normal on
                // a twisted quad that previously looked like rectangular patches.
                face(out,pose,a,b,c,c,s==0?-1:1,light,overlay,material);
                face(out,pose,a,c,d,d,s==0?-1:1,light,overlay,material);
            }else face(out,pose,a,b,c,d,s==0?-1:1,light,overlay,material);
        }
        drawSides(out,pose,grid,light,overlay,back);
    }
    private static void drawSides(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int light,int overlay,boolean back){
        int columns=grid[0].length,rows=grid[0][0].length;
        for(int x:new int[]{0,columns-1})for(int y=0;y<rows-1;y++){
            for(int segment=back?SIDE_SEGMENTS/2:0;segment<(back?SIDE_SEGMENTS:SIDE_SEGMENTS/2);segment++){
                float a=segment/(float)SIDE_SEGMENTS,b=(segment+1)/(float)SIDE_SEGMENTS;
                face(out,pose,sideVertex(grid,x,y,a,back),sideVertex(grid,x,y+1,a,back),
                        sideVertex(grid,x,y+1,b,back),sideVertex(grid,x,y,b,back),x==0?-1:1,light,overlay,176);
            }
        }
    }
    private static Vertex sideVertex(Vertex[][][] grid,int x,int y,float around,boolean back){
        Vertex front=grid[1][x][y],rear=grid[0][x][y];
        float edge=x==0?-1:1;
        float angle=around*(float)Math.PI,sin=(float)Math.sin(angle),cos=(float)Math.cos(angle);
        float depth=(front.z-rear.z)*.5f;
        float radius=.004f*Math.clamp(depth/.022f,0,1);
        float px=(front.x+rear.x)*.5f+edge*radius*sin;
        float pz=(front.z+rear.z)*.5f+depth*cos;
        float u=BoosterWrapLayout.side(x==0,around);
        float nx=edge*sin/Math.max(radius,.0001f),nz=cos/Math.max(depth,.0001f);
        float length=(float)Math.sqrt(nx*nx+nz*nz);
        return new Vertex(px,front.y,pz,u,front.v,nx/length,0,nz/length);
    }
    /** Folded fin seal follows the rear skin and moves with the torn strip. */
    private static void drawBackFin(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int light,int overlay){
        Vertex[][] rear=grid[0];
        for(int x=0;x<rear.length-1;x++){
            float u0=1-rear[x][0].u,u1=1-rear[x+1][0].u;
            if(u0<.47f-0.000001f||u1>.53f+0.000001f)continue;
            for(int y=0;y<rear[x].length-1;y++){
                Vertex a=finVertex(rear[x][y]),b=finVertex(rear[x+1][y]);
                Vertex c=finVertex(rear[x+1][y+1]),d=finVertex(rear[x][y+1]);
                face(out,pose,a,b,c,d,-1,light,overlay,192);
                if(Math.abs(u1-BoosterWrapLayout.SEAM_END)<.000001f){
                    Vertex baseB=seamUV(rear[x+1][y]),baseC=seamUV(rear[x+1][y+1]);
                    face(out,pose,baseB,baseC,c,b,1,light,overlay,192);
                }
            }
        }
    }
    private static Vertex finVertex(Vertex v){
        float u=1-v.u;
        float lift=.00255f*smooth(BoosterWrapLayout.SEAM_START,BoosterWrapLayout.SEAM_END,u);
        return seamUV(new Vertex(v.x,v.y,v.z-lift,v.u,v.v,v.nx,v.ny,v.nz));
    }
    private static Vertex seamUV(Vertex v){return new Vertex(v.x,v.y,v.z,Math.max(0,BoosterWrapLayout.back(v.u,false)),v.v,v.nx,v.ny,v.nz);}
    private static Vertex printed(Vertex v,boolean back,boolean lowHalf){return new Vertex(v.x,v.y,v.z,back?BoosterWrapLayout.back(v.u,lowHalf):BoosterWrapLayout.front(v.u),v.v,v.nx,v.ny,v.nz);}
    private static void face(VertexConsumer out,PoseStack pose,Vertex a,Vertex b,Vertex c,Vertex d,int side,int light,int overlay){
        face(out,pose,a,b,c,d,side,light,overlay,false);
    }
    private static void face(VertexConsumer out,PoseStack pose,Vertex a,Vertex b,Vertex c,Vertex d,int side,int light,int overlay,boolean interior){
        face(out,pose,a,b,c,d,side,light,overlay,interior?128:255);
    }
    private static void face(VertexConsumer out,PoseStack pose,Vertex a,Vertex b,Vertex c,Vertex d,int side,int light,int overlay,int material){
        float ux=b.x-a.x,uy=b.y-a.y,uz=b.z-a.z,vx=d.x-a.x,vy=d.y-a.y,vz=d.z-a.z;
        float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
        float length=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
        if(length<1e-9f)return;
        nx=nx/length*side;ny=ny/length*side;nz=nz/length*side;
        emit(out,pose,a,nx,ny,nz,light,overlay,material);emit(out,pose,b,nx,ny,nz,light,overlay,material);
        emit(out,pose,c,nx,ny,nz,light,overlay,material);emit(out,pose,d,nx,ny,nz,light,overlay,material);
    }
    private static void emit(VertexConsumer out,PoseStack pose,Vertex v,float nx,float ny,float nz,int light,int overlay,int material){
        if(material!=192){float direction=material==128?-1:1;nx=v.nx*direction;ny=v.ny*direction;nz=v.nz*direction;}
        out.addVertex(pose.last().pose(),v.x,v.y,v.z).setColor(255,255,255,material).setUv(v.u,v.v)
                .setOverlay(overlay).setLight(light).setNormal(pose.last(),nx,ny,nz);
    }
    private static float[] bodyRows(){
        float[] heights={-.46f,-SEAL_START,-.38f,-BODY_END,-.24f,0,.24f,BODY_END,TEAR_Y};
        for(int i=0;i<heights.length;i++)heights[i]=(heights[i]+.46f)/(TEAR_Y+.46f);
        return heights;
    }
    private static org.joml.Vector3f point(float u,float v,int side,boolean strip,float tear,float detached){
        // A flat print sits over a shallow, angular card block. The two narrow seals
        // extend beyond it; alternating edge vertices form a pixel-sized crimp.
        float y=strip?TEAR_Y+v*(.46f-TEAR_Y):-.46f+v*(TEAR_Y+.46f);
        float stretch=bodyStretch(y);
        float width=SEAL_WIDTH-(SEAL_WIDTH-BODY_WIDTH)*stretch;
        float x=(u-.5f)*width;
        float z=side*thickness(u,y);
        if((strip && v==1)||(!strip && v==0)){
            int tooth=Math.min(15,(int)Math.floor(Math.min(u,1-u)*32));
            if((tooth&1)==1)y+=strip?-.004f:.004f;
        }
        if(strip){
            if(u<tear){
                // Curvature starts at zero at the crack. Integrating its tangent preserves
                // length, with no kink in either the surface or its lighting normals.
                float distance=(tear-u)*BODY_WIDTH;
                float maxAngle=(float)Math.toRadians(22);
                float length=Math.max(.12f,tear)*BODY_WIDTH;
                float q=distance/length,q2=q*q,q3=q2*q,q5=q3*q2,q7=q5*q2,q9=q7*q2;
                float a2=maxAngle*maxAngle;
                float arcX=length*(q-a2*q5/10+a2*a2*q9/216);
                float arcY=length*(maxAngle*q3/3-maxAngle*a2*q7/42+maxAngle*a2*a2*q9*q2/1320);
                float angle=maxAngle*q2;
                float sin=(float)Math.sin(angle),cos=(float)Math.cos(angle);
                float height=y-TEAR_Y;
                // Displace the original skin instead of replacing its x coordinate with
                // one anchor: the seal and body have different widths along their height.
                x+=distance-arcX+height*sin;
                y+=arcY+height*(cos-1);
            }
            // The torn collar peels away sideways, exposing its foil underside,
            // rather than translating straight upward as a rigid horizontal bar.
            float roll=detached*-.65f,cos=(float)Math.cos(roll),sin=(float)Math.sin(roll);
            float localY=y-.40f,localX=x;
            x=localX*cos-localY*sin;y=.40f+localX*sin+localY*cos;
            float pitch=detached*.45f,dy=y-.40f,oldZ=z;
            y=.40f+dy*(float)Math.cos(pitch)-oldZ*(float)Math.sin(pitch);
            z=dy*(float)Math.sin(pitch)+oldZ*(float)Math.cos(pitch);
            float flight=detached*detached;
            x+=flight*.75f;y+=flight*.70f;z+=(float)Math.sin(detached*Math.PI)*.08f;
        }else if(tear>0){
            // Only the opened portion has a torn lip; the rest of the pack is untouched.
            float released=smooth(0,.012f,tear-u);
            float tension=(float)Math.sin(tear*Math.PI)*.004f*Math.clamp((y-.20f)/.15f,0,1)*released;
            x+=tension;z+=side*tension*.5f;
            float mouth=Math.clamp((v-.97f)/.03f,0,1);
            z+=side*released*.003f*mouth;
            if(v==1)y-=released*.0015f*(1+(float)Math.sin(u*149));
        }
        return new org.joml.Vector3f(x,y,z);
    }
    private static float thickness(float u,float y){
        // Broad central face and two linear, low-poly shoulders keep the print readable.
        float shoulder=Math.clamp(Math.min(u,1-u)/.12f,0,1);
        return .0018f+bodyStretch(y)*(.019f+(CARD_HALF_DEPTH-.019f)*shoulder);
    }
    private static float bodyStretch(float y){
        return Math.clamp((SEAL_START-Math.abs(y))/(SEAL_START-BODY_END),0,1);
    }
    private static float[] columns(){
        var values=new java.util.TreeSet<Float>();
        // Paired vertices make square teeth instead of a sawtooth edge.
        for(int i=0;i<=32;i++){
            float u=i/32f;values.add(u);
            if(i>0 && i<32){values.add(u-.00001f);values.add(u+.00001f);}
        }
        for(float u:new float[]{.12f,.30f,.47f,.50f,.53f,.70f,.88f})values.add(u);
        float[] result=new float[values.size()];int i=0;
        for(float u:values)result[i++]=u;
        return result;
    }
    private static float smooth(float from,float to,float value){float t=Math.clamp((value-from)/(to-from),0,1);return t*t*(3-2*t);}
    private static float[] divisions(int count){
        float[] result=new float[count+1];for(int i=0;i<=count;i++)result[i]=i/(float)count;return result;
    }
}
