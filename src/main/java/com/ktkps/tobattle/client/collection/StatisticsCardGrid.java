package com.ktkps.tobattle.client.collection;

/** Layout and pointer geometry for a single scrollable card ranking. */
final class StatisticsCardGrid {
    static final int GAP=10, TILE_HEIGHT=178, STRIDE=TILE_HEIGHT+GAP;
    private int width,height,count,columns=1,scroll;
    private boolean dragging;
    private double grip;
    void layout(int width,int height,int count){this.width=Math.max(1,width);this.height=Math.max(1,height);this.count=count;columns=Math.max(1,(width+GAP)/158);scroll=Math.clamp(scroll,0,maximum());}
    int columns(){return columns;}
    int tileWidth(){return Math.max(1,(width-(columns-1)*GAP)/columns);}
    int top(int index){return index/columns*STRIDE-scroll;}
    int left(int index){return index%columns*(tileWidth()+GAP);}
    int maximum(){return Math.max(0,((count+columns-1)/columns)*STRIDE-GAP-height);}
    void reset(){scroll=0;dragging=false;}
    void wheel(double amount){scroll=(int)Math.clamp(scroll-amount*42,0,maximum());}
    int hit(double x,double y){if(x<0||y<0||x>=width||y>=height)return -1;int col=(int)x/(tileWidth()+GAP),row=((int)y+scroll)/STRIDE;if(col>=columns||x-col*(tileWidth()+GAP)>=tileWidth()||((int)y+scroll)%STRIDE>=TILE_HEIGHT)return -1;int index=row*columns+col;return index<count?index:-1;}
    int thumbHeight(){return maximum()==0?height:Math.max(18,(int)(height*(double)height/(height+maximum())));}
    int thumbTop(){return maximum()==0?0:(int)Math.round(scroll*(double)(height-thumbHeight())/maximum());}
    boolean pressBar(double y){if(maximum()==0||y<0||y>=height)return false;grip=y>=thumbTop()&&y<thumbTop()+thumbHeight()?y-thumbTop():thumbHeight()/2d;dragging=true;dragBar(y);return true;}
    void dragBar(double y){if(dragging)scroll=(int)Math.clamp(Math.round((y-grip)*maximum()/Math.max(1,height-thumbHeight())),0,maximum());}
    void release(){dragging=false;}
}
