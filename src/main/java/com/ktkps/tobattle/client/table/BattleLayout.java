package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;

/** One coordinate system for rendering, picking and the three hand-gesture regions. */
public final class BattleLayout {
    public enum Drop { CANCEL, PLAY, SACRIFICE }
    public record Point(float x, float y, float angle) {}
    public final float width, height, scale, boardScale, cardWidth, cardHeight;
    private final float boardCenterX,boardCenterY;
    private final BattleFrame.Rect playfield;
    public BattleLayout(int width, int height) {
        scale = Math.min(width / 640f, height / 360f);
        this.width = width / scale; this.height = height / scale;
        var button=BattleUiTheme.endTurn(this);var history=BattleUiTheme.historyStrip(this);
        float left=button.x()+button.width()+8,right=history.x()-8;
        float top=resourceLine(false)+14,bottom=resourceLine(true)-14;
        boardCenterX=(left+right)/2;boardCenterY=(top+bottom)/2;
        boardScale = Math.min((right-left)/(float)(2*BoardGeometry.HALF_WIDTH),
                (bottom-top)/(float)(2*BoardGeometry.HALF_HEIGHT));
        float boardWidth=(float)(2*BoardGeometry.HALF_WIDTH)*boardScale;
        float boardHeight=(float)(2*BoardGeometry.HALF_HEIGHT)*boardScale;
        playfield=new BattleFrame.Rect(boardCenterX-boardWidth/2,boardCenterY-boardHeight/2,boardWidth,boardHeight);
        cardWidth = (float)BoardGeometry.WIDTH * boardScale;
        cardHeight = (float)BoardGeometry.HEIGHT * boardScale;
    }
    public Point board(BoardGeometry.Pose pose, boolean reversed) {
        float sign = reversed ? -1 : 1;
        return new Point(boardCenterX + (float)pose.x() * boardScale,
                boardCenterY + (float)pose.y() * sign * boardScale, reversed ? 180 - (float)pose.angle() : (float)pose.angle());
    }
    public BattleFrame.Rect playfield(){return playfield;}
    public float resourceLine(boolean own){return own?height-18:15;}
    public com.ktkps.tobattle.scene.SceneMotion.Bounds tokenBounds(){
        return new com.ktkps.tobattle.scene.SceneMotion.Bounds(
                Math.min(500,Math.min(boardCenterX,width-boardCenterX)/boardScale),
                Math.min(500,Math.min(boardCenterY,height-boardCenterY)/boardScale));
    }
    public BoardGeometry.Pose pose(float x, float y, float angle, boolean reversed) {
        return com.ktkps.tobattle.scene.SceneMotion.bound(unproject(x,y,angle,reversed));
    }
    public BoardGeometry.Pose unproject(float x,float y,float angle,boolean reversed) {
        return new BoardGeometry.Pose(Math.clamp((x-boardCenterX)/boardScale,-500,500),
                Math.clamp((y-boardCenterY)/boardScale*(reversed?-1:1),-500,500),reversed?180-angle:angle);
    }
    public Point hand(int index, int count, boolean own, int hover) {
        float step = Math.min(cardWidth * (own ? .56f : .48f), width * (own ? .44f : .36f) / Math.max(1, count - 1));
        float offset = index - (count - 1) / 2f;
        float x = width / 2 + offset * step;
        if (own && hover >= 0 && index != hover) x += (index < hover ? -1 : 1) * cardWidth * .23f;
        float angle = offset * Math.min(2.4f, 12f / Math.max(1, count - 1));
        float drop = 2 * offset * offset / Math.max(1, (count - 1) * (count - 1) / 4f);
        return new Point(x, own ? (hover == index ? height - cardHeight / 2 - 10 : height + drop) : -cardHeight*.16f-drop,
                own ? (hover == index ? 0 : angle) : 180 - angle);
    }
    public float openingCardWidth(){return Math.min(86,(width-50)/6-8);}
    public Point openingHand(int index,int count){
        float step=Math.min(openingCardWidth()+9,(width-60)/Math.max(1,count));
        return new Point(width/2+(index-(count-1)/2f)*step,height*.43f,0);
    }
    public Point pile(Battle.Zone zone, boolean own) {
        if(zone==Battle.Zone.DRAW){
            // One table anchor keeps the starting hero directly beside its draw pile in both seats.
            var hero=board(BoardGeometry.startingHero(!own),false);
            return new Point(hero.x()-cardWidth-6,hero.y(),own?0:180);
        }
        return new Point(zone == Battle.Zone.DISCARD?width+cardWidth+16:width - 78,
                height / 2 + (own ? 72 : -72), own ? 0 : 180);
    }
    public boolean ownHand(float y) { return y > height - 105; }
    public Drop drop(float x, float y) {
        if (x < 0 || y < 0 || x > width || y > height) return Drop.SACRIFICE;
        return playfield.hit(x,y)?Drop.PLAY:Drop.CANCEL;
    }
    public static boolean hit(float x, float y, float cx, float cy, float angle, float width, float height) {
        double rad = Math.toRadians(-angle), dx = x - cx, dy = y - cy;
        return Math.abs(dx * Math.cos(rad) - dy * Math.sin(rad)) <= width / 2
                && Math.abs(dx * Math.sin(rad) + dy * Math.cos(rad)) <= height / 2;
    }
}
