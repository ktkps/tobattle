package com.ktkps.tobattle.scene;

import com.ktkps.tobattle.core.BoardGeometry;
import java.util.*;

/** One bounded solver for a released upper card; lower poses are read-only obstacles. */
public final class CardSeparation {
    public static final double TABLE_STEP=.5;
    private static final int CONTACT_BUDGET=384;
    public enum Status { CLEAR, FOUND, EXHAUSTED }
    public record Result(Status status,BoardGeometry.Pose destination,int inspected,boolean tableSearch){
        public Result{
            Objects.requireNonNull(status);
            if((status==Status.EXHAUSTED)!=(destination==null)||inspected<0)throw new IllegalArgumentException("Invalid separation result");
        }
    }
    private record Key(long x,long y){
        static Key of(BoardGeometry.Pose p){return new Key(Math.round(p.x()*100000),Math.round(p.y()*100000));}
    }
    /** Precomputed SAT axes avoid allocating lists at every sample of the table search. */
    private static final class Obstacle {
        final BoardGeometry.Pose pose;
        final double[] nx=new double[4],ny=new double[4],radius=new double[4];
        Obstacle(double sourceAngle,BoardGeometry.Pose pose){
            this.pose=pose;double sa=Math.toRadians(sourceAngle),ta=Math.toRadians(pose.angle());
            double[] axes={sa,sa+Math.PI/2,ta,ta+Math.PI/2};
            for(int i=0;i<4;i++){
                double a=axes[i];nx[i]=Math.cos(a);ny[i]=Math.sin(a);
                radius[i]=BoardGeometry.WIDTH/2*(Math.abs(Math.cos(a-sa))+Math.abs(Math.cos(a-ta)))
                        +BoardGeometry.HEIGHT/2*(Math.abs(Math.sin(a-sa))+Math.abs(Math.sin(a-ta)));
            }
        }
        boolean overlaps(double x,double y){
            double dx=x-pose.x(),dy=y-pose.y();
            for(int i=0;i<4;i++)if(Math.abs(dx*nx[i]+dy*ny[i])>=radius[i]-1e-9)return false;
            return true;
        }
    }
    private CardSeparation(){}
    public static boolean clear(BoardGeometry.Pose pose,List<BoardGeometry.Pose> lower){
        return BoardGeometry.inside(pose)&&lower.stream().noneMatch(p->new Obstacle(pose.angle(),p).overlaps(pose.x(),pose.y()));
    }
    public static Result resolve(BoardGeometry.Pose upper,List<BoardGeometry.Pose> lower){return resolve(upper,lower,CONTACT_BUDGET);}
    static Result resolve(BoardGeometry.Pose upper,List<BoardGeometry.Pose> lower,int contactBudget){
        var obstacles=lower.stream().map(p->new Obstacle(upper.angle(),p)).toList();
        if(BoardGeometry.inside(upper)&&first(obstacles,upper.x(),upper.y())==null)return new Result(Status.CLEAR,upper,0,false);
        var queue=new PriorityQueue<BoardGeometry.Pose>(Comparator
                .comparingDouble((BoardGeometry.Pose p)->BoardGeometry.distanceSquared(upper,p))
                .thenComparingDouble(p->-p.x()).thenComparingDouble(p->-p.y()));
        var visited=new HashSet<Key>();var start=BoardGeometry.bound(upper);
        visited.add(Key.of(start));queue.add(start);int inspected=0;
        while(!queue.isEmpty()&&inspected<contactBudget){
            var candidate=queue.remove();inspected++;
            var obstacle=first(obstacles,candidate.x(),candidate.y());
            if(obstacle==null)return new Result(Status.FOUND,candidate,inspected,false);
            for(var offset:BoardGeometry.separations(candidate,obstacle.pose)){
                double x=candidate.x()+offset.x(),y=candidate.y()+offset.y();
                if(Math.abs(x)>500||Math.abs(y)>500)continue;
                var next=BoardGeometry.bound(new BoardGeometry.Pose(x,y,candidate.angle()));
                if(visited.add(Key.of(next)))queue.add(next);
            }
        }
        // Exhaustively sample the permitted centre rectangle, including all four boundaries.
        // EXHAUSTED means no sample was free, not proof that a sub-grid pocket cannot exist.
        var min=BoardGeometry.bound(new BoardGeometry.Pose(-500,-500,upper.angle()));
        var max=BoardGeometry.bound(new BoardGeometry.Pose(500,500,upper.angle()));
        int columns=(int)Math.ceil((max.x()-min.x())/TABLE_STEP),rows=(int)Math.ceil((max.y()-min.y())/TABLE_STEP);
        BoardGeometry.Pose best=null;double bestDistance=Double.POSITIVE_INFINITY;
        for(int iy=0;iy<=rows;iy++)for(int ix=0;ix<=columns;ix++){
            double x=min.x()+(max.x()-min.x())*ix/Math.max(1,columns);
            double y=min.y()+(max.y()-min.y())*iy/Math.max(1,rows);
            inspected++;
            if(first(obstacles,x,y)!=null)continue;
            var candidate=BoardGeometry.bound(new BoardGeometry.Pose(x,y,upper.angle()));
            double distance=BoardGeometry.distanceSquared(upper,candidate);
            if(distance<bestDistance||distance==bestDistance&&(best==null||x>best.x()||x==best.x()&&y>best.y())){
                best=candidate;bestDistance=distance;
            }
        }
        return new Result(best==null?Status.EXHAUSTED:Status.FOUND,best,inspected,true);
    }
    private static Obstacle first(List<Obstacle> obstacles,double x,double y){
        for(var obstacle:obstacles)if(obstacle.overlaps(x,y))return obstacle;return null;
    }
    public static BoardGeometry.Pose step(BoardGeometry.Pose upper,BoardGeometry.Pose destination,double seconds){
        double distance=Math.sqrt(BoardGeometry.distanceSquared(upper,destination));
        if(distance<.035)return destination;
        double amount=Math.min(1,Math.min(1-Math.exp(-9*seconds),80*seconds/distance));
        return BoardGeometry.bound(new BoardGeometry.Pose(upper.x()+(destination.x()-upper.x())*amount,
                upper.y()+(destination.y()-upper.y())*amount,upper.angle()));
    }
}
