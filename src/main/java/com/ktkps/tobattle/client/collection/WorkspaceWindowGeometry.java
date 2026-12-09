package com.ktkps.tobattle.client.collection;

/** Window edge grips and recoverable off-screen bounds, independent of rendering and pointer capture. */
public final class WorkspaceWindowGeometry {
    public static final int LEFT=1,RIGHT=2,TOP=4,BOTTOM=8;
    public record Rect(int x,int y,int width,int height){public int right(){return x+width;}public int bottom(){return y+height;}}
    public static Rect recover(Rect value,int screenWidth,int screenHeight,int minimumWidth,int minimumHeight){
        int width=Math.clamp(value.width,Math.min(minimumWidth,Math.max(1,screenWidth-8)),4096);
        int height=Math.clamp(value.height,Math.min(minimumHeight,Math.max(1,screenHeight-WorkspaceSkin.BAR-8)),4096);
        // Keep a reachable piece of the title bar, while allowing the body beyond every screen side.
        int x=Math.clamp(value.x,96-width,Math.max(0,screenWidth-96));
        int y=Math.clamp(value.y,0,Math.max(0,screenHeight-18));
        return new Rect(x,y,width,height);
    }
    public static Rect maximized(int width,int height){return new Rect(0,0,Math.max(1,width),Math.max(1,height));}
    public static int edges(Rect rect,double x,double y){
        if(x<rect.x-5||x>rect.right()+5||y<rect.y-5||y>rect.bottom()+5)return 0;
        boolean left=Math.abs(x-rect.x)<=5,right=Math.abs(x-rect.right())<=5,top=Math.abs(y-rect.y)<=5,bottom=Math.abs(y-rect.bottom())<=5;
        if(x<rect.x+10&&y<rect.y+10){left=true;top=true;}
        if(x>rect.right()-10&&y<rect.y+10){right=true;top=true;}
        if(x<rect.x+10&&y>rect.bottom()-10){left=true;bottom=true;}
        if(x>rect.right()-10&&y>rect.bottom()-10){right=true;bottom=true;}
        return (left?LEFT:0)|(right?RIGHT:0)|(top?TOP:0)|(bottom?BOTTOM:0);
    }
    public static Rect resize(Rect start,int edges,int dx,int dy,int minimumWidth,int minimumHeight){
        int x=start.x,y=start.y,right=start.right(),bottom=start.bottom();
        if((edges&LEFT)!=0)x=Math.clamp(x+dx,right-4096,right-minimumWidth);
        if((edges&RIGHT)!=0)right=Math.clamp(right+dx,x+minimumWidth,x+4096);
        if((edges&TOP)!=0)y=Math.clamp(y+dy,bottom-4096,bottom-minimumHeight);
        if((edges&BOTTOM)!=0)bottom=Math.clamp(bottom+dy,y+minimumHeight,y+4096);
        return new Rect(x,y,right-x,bottom-y);
    }
    private WorkspaceWindowGeometry(){}
}
