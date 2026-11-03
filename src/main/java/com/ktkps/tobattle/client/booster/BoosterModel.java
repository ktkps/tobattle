package com.ktkps.tobattle.client.booster;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;

/** One generated wrapper mesh for inventory, world, hands and the opening screen. */
public final class BoosterModel {
    // Physical regions are independent of the tear: card block, free foil collar, flat seals.
    private static final float SEAL_WIDTH=.56f,BODY_WIDTH=.54f,CARD_HALF_DEPTH=.029f;
    public static final float TEAR_Y=.35f;
    private static final float[] COLUMNS={0,.045f,.12f,.30f,.50f,.70f,.88f,.955f,1};
    private static final float[] ROWS=bodyRows();
    private static final float[] STRIP_ROWS={0,.25f,.43f,.59f,.72f,1};
    public static org.joml.Vector3f tearPoint(float u){return point(u,1,1,false,0,0);}
    private BoosterModel(){}
    public static void clear(){BoosterAppearance.releaseTextures();}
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
            float localY=strip?TEAR_Y+v*(.46f-TEAR_Y):-.46f+v*(TEAR_Y+.46f);
            grid[s][x][y]=new Vertex(p.x,p.y,p.z,u,1-(localY+.46f)/.92f,0,0,side);
        }
        return grid;
    }
    public static void render(PoseStack pose,MultiBufferSource buffers,int light,int overlay,float tear,float detached,String definition){
        Mesh mesh=CLOSED;
        if(tear!=0||detached!=0){
            if(moving==null||tear!=lastTear||detached!=lastDetached){moving=bake(tear,detached);lastTear=tear;lastDetached=detached;}
            mesh=moving;
        }
        var out=buffers.getBuffer(BoosterFoilRenderer.layer(BoosterAppearance.texture(definition)));
        draw(out,pose,mesh.body,light,overlay);
        if(detached<1)draw(out,pose,mesh.strip,light,overlay);
    }
    /** Screen shell: inner rear wall, cards, then outer front wall. Body and torn strip move independently. */
    public static void renderOpening(PoseStack pose,MultiBufferSource buffers,int light,int overlay,float tear,float flight,float bodyOffset,String definition,boolean rear){
        if(moving==null||lastTear!=tear||lastDetached!=flight){moving=bake(tear,flight);lastTear=tear;lastDetached=flight;}
        var mesh=moving;
        var out=buffers.getBuffer(BoosterFoilRenderer.layer(BoosterAppearance.texture(definition)));
        pose.pushPose();pose.translate(0,-bodyOffset,0);
        drawSurface(out,pose,mesh.body,rear?0:1,light,overlay,rear);
        if(!rear)drawSides(out,pose,mesh.body,light,overlay);
        pose.popPose();
        if(flight<1){drawSurface(out,pose,mesh.strip,rear?0:1,light,overlay,rear);if(!rear)drawSides(out,pose,mesh.strip,light,overlay);}
    }
    private static void drawSurface(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int s,int light,int overlay,boolean interior){
        for(int x=0;x<grid[s].length-1;x++)for(int y=0;y<grid[s][x].length-1;y++){
            var a=grid[s][x][y];var b=grid[s][x+1][y];var c=grid[s][x+1][y+1];var d=grid[s][x][y+1];
            face(out,pose,a,b,c,d,1,light,overlay,interior);
        }
    }
    private static void draw(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int light,int overlay){
        int columns=grid[0].length,rows=grid[0][0].length;
        for(int s=0;s<2;s++)for(int x=0;x<columns-1;x++)for(int y=0;y<rows-1;y++){
            var a=grid[s][x][y];var b=grid[s][x+1][y];var c=grid[s][x+1][y+1];var d=grid[s][x][y+1];
            if(Math.abs((a.y+b.y+c.y+d.y)*.25f)>.355f){
                // Creased panels are triangles, avoiding a single misleading normal on
                // a twisted quad that previously looked like rectangular patches.
                face(out,pose,a,b,c,c,s==0?-1:1,light,overlay);
                face(out,pose,a,c,d,d,s==0?-1:1,light,overlay);
            }else face(out,pose,a,b,c,d,s==0?-1:1,light,overlay);
        }
        drawSides(out,pose,grid,light,overlay);
    }
    private static void drawSides(VertexConsumer out,PoseStack pose,Vertex[][][] grid,int light,int overlay){
        int columns=grid[0].length,rows=grid[0][0].length;
        for(int x:new int[]{0,columns-1})for(int y=0;y<rows-1;y++){
            face(out,pose,grid[0][x][y],grid[0][x][y+1],grid[1][x][y+1],grid[1][x][y],x==0?-1:1,light,overlay);
        }
    }
    private static void face(VertexConsumer out,PoseStack pose,Vertex a,Vertex b,Vertex c,Vertex d,int side,int light,int overlay){
        face(out,pose,a,b,c,d,side,light,overlay,false);
    }
    private static void face(VertexConsumer out,PoseStack pose,Vertex a,Vertex b,Vertex c,Vertex d,int side,int light,int overlay,boolean interior){
        float ux=b.x-a.x,uy=b.y-a.y,uz=b.z-a.z,vx=d.x-a.x,vy=d.y-a.y,vz=d.z-a.z;
        float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
        float length=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
        if(length<1e-9f)return;
        nx=nx/length*side;ny=ny/length*side;nz=nz/length*side;
        emit(out,pose,a,nx,ny,nz,light,overlay,interior);emit(out,pose,b,nx,ny,nz,light,overlay,interior);
        emit(out,pose,c,nx,ny,nz,light,overlay,interior);emit(out,pose,d,nx,ny,nz,light,overlay,interior);
    }
    private static void emit(VertexConsumer out,PoseStack pose,Vertex v,float nx,float ny,float nz,int light,int overlay,boolean interior){
        out.addVertex(pose.last().pose(),v.x,v.y,v.z).setColor(255,255,255,interior?128:255).setUv(v.u,v.v)
                .setOverlay(overlay).setLight(light).setNormal(pose.last(),nx,ny,nz);
    }
    private static float[] bodyRows(){
        float[] heights={-.46f,-.415f,-.395f,-.375f,-.34f,0,.30f,.325f,TEAR_Y};
        for(int i=0;i<heights.length;i++)heights[i]=(heights[i]+.46f)/(TEAR_Y+.46f);
        return heights;
    }
    private static org.joml.Vector3f point(float u,float v,int side,boolean strip,float tear,float detached){
        // Material pulled around the card block has less width left in the front plane.
        // At either flat seal it spreads back to its full width, changing the silhouette.
        float y=strip?TEAR_Y+v*(.46f-TEAR_Y):-.46f+v*(TEAR_Y+.46f);
        // Stagger crease vertices without bending either the card block or the seal edge.
        float topBand=smooth(.35f,.365f,y)*(1-smooth(.403f,.415f,y));
        float bottomBand=smooth(-.415f,-.402f,y)*(1-smooth(-.375f,-.355f,y));
        y+=topBand*(.007f*gaussian(u,.30f,.17f)-.005f*gaussian(u,.74f,.12f));
        y+=bottomBand*(.005f*gaussian(u,.18f,.12f)-.006f*gaussian(u,.65f,.18f));
        float stretch=bodyStretch(y);
        float width=SEAL_WIDTH-(SEAL_WIDTH-BODY_WIDTH)*stretch;
        float x=(u-.5f)*width;
        float z=side*thickness(u,y);
        // The straight top of the card stack is below the free collar. Creases never
        // push into the card face; only the unsupported foil between cards and seal folds.
        boolean top=y>0;
        if(top){
            float collar=smooth(.335f,.355f,y)*(1-smooth(.405f,.417f,y));
            float line=.385f+.004f*gaussian(u,.29f,.20f)-.003f*gaussian(u,.76f,.14f);
            float turnedLip=.0035f*gaussian(y,line,.009f)-.002f*gaussian(y,line-.014f,.011f);
            float left=.004f*gaussian(u,.09f,.065f)*gaussian(y,.374f-(u-.09f)*.25f,.008f);
            float right=.0028f*gaussian(u,.91f,.055f)*gaussian(y,.389f+(u-.91f)*.21f,.007f);
            float loose=.0018f*gaussian(u,.59f,.16f)*gaussian(y,.399f,.011f);
            z+=side*collar*(turnedLip+left+right+loose);
        }else{
            float foldLine=-.393f+.021f*gaussian(u,.43f,.19f)+.012f*gaussian(u,.88f,.08f);
            float pockets=.25f+.65f*gaussian(u,.25f,.16f)+.45f*gaussian(u,.79f,.10f);
            float broad=.0035f*pockets*gaussian(y,foldLine,.009f);
            float hollow=.002f*pockets*gaussian(y,foldLine+.012f,.010f);
            float diagonal=gaussian(u,.86f,.085f)*gaussian(y,-.39f+(u-.86f)*.31f,.009f);
            z+=side*(broad-hollow+.005f*diagonal);
        }
        if(Math.abs(y)>.414f)y+=(top?.0012f:.0008f)*(float)Math.sin(u*(top?79:57)+(top?.3:2.1));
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
            float flight=detached*detached;
            x+=flight*.025f;y+=flight*2.5f;z+=flight*.025f;
        }else if(tear>0){
            // Only the opened portion has a torn lip; the rest of the pack is untouched.
            float released=smooth(0,.012f,tear-u);
            float mouth=Math.clamp((v-.97f)/.03f,0,1);
            z+=side*released*.003f*mouth;
            if(v==1)y-=released*.0015f*(1+(float)Math.sin(u*149));
        }
        return new org.joml.Vector3f(x,y,z);
    }
    private static float gaussian(float value,float center,float radius){return (float)Math.exp(-Math.pow((value-center)/radius,2));}
    private static float thickness(float u,float y){
        // The face is flat. The narrow rolled side is a quarter ellipse, not a long ridge.
        float across=Math.clamp(Math.min(u,1-u)/.045f,0,1);
        float bevel=(float)Math.sqrt(Math.max(0,1-(1-across)*(1-across)));
        float face=.018f+(CARD_HALF_DEPTH-.018f)*bevel;
        return .0018f+bodyStretch(y)*face;
    }
    private static float bodyStretch(float y){
        float bottom=Math.clamp((y+.415f)/.025f,0,1);
        float top=1-smooth(.335f,.415f,y);
        return Math.min(bottom,top);
    }
    private static float smooth(float from,float to,float value){float t=Math.clamp((value-from)/(to-from),0,1);return t*t*(3-2*t);}
    private static float[] divisions(int count){
        float[] result=new float[count+1];for(int i=0;i<=count;i++)result[i]=i/(float)count;return result;
    }
}
