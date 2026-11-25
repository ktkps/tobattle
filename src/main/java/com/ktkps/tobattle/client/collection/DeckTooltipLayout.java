package com.ktkps.tobattle.client.collection;
/** Immutable tooltip geometry, shared by drawing, picking and mouse occlusion. */
public record DeckTooltipLayout(int x,int y,int width,int height,int columns,int rows,int size,int scroll){
    public static DeckTooltipLayout create(int sx,int sy,int sw,int sh,int size,int titleWidth,int scroll,DeckTooltipLayout previous){
        int cols=previous==null?Math.min(6,Math.max(2,(int)Math.ceil(Math.sqrt(size)))):previous.columns;int allRows=(size+cols-1)/cols;
        int rows=Math.min(allRows,Math.max(1,Math.min(6,(sh-28)/20))),w=Math.max(previous==null?0:previous.width,Math.max(cols*18+6,Math.min(164,titleWidth+6))),h=rows*20+20;
        int x=previous==null?sx+16:previous.x,y=previous==null?sy-3:previous.y;
        if(previous==null&&x+w>sw-4)x=sx-w;
        return new DeckTooltipLayout(Math.clamp(x,4,Math.max(4,sw-w-4)),Math.clamp(y,4,Math.max(4,sh-h-4)),w,h,cols,rows,size,Math.clamp(scroll,0,Math.max(0,allRows-rows)));
    }
    public DeckTooltipLayout move(int dx,int dy,int sw,int sh){return new DeckTooltipLayout(Math.clamp(x+dx,4,Math.max(4,sw-width-4)),Math.clamp(y+dy,4,Math.max(4,sh-height-4)),width,height,columns,rows,size,scroll);}
    public boolean pinAt(double mx,double my){return mx>=x+width-15&&mx<x+width-3&&my>=y+3&&my<y+15;}
    public boolean headerAt(double mx,double my){return contains(mx,my)&&my<y+16;}
    public boolean contains(double mx,double my){return mx>=x&&mx<x+width&&my>=y&&my<y+height;}
    public boolean connected(double mx,double my,int sx,int sy){
        if(contains(mx,my)||mx>=sx-1&&mx<sx+17&&my>=sy-1&&my<sy+17)return true;
        return my>=sy-1&&my<sy+17&&(x>=sx+16&&mx>=sx+16&&mx<=x||x+width<=sx&&mx>=x+width&&mx<=sx);
    }
    public int slotAt(double mx,double my){if(!contains(mx,my)||mx<x+3||my<y+17)return -1;int col=(int)(mx-x-3)/18,row=(int)(my-y-17)/20;int index=(row+scroll)*columns+col;return col<columns&&row<rows&&index<size?index:-1;}
    public int slotX(int visible){return x+3+visible%columns*18;}
    public int slotY(int visible){return y+17+visible/columns*20;}
}
