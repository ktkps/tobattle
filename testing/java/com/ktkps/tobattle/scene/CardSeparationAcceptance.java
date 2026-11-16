package com.ktkps.tobattle.scene;

import com.ktkps.tobattle.core.BoardGeometry;
import java.util.*;

/** Boundary, precision and saturation contracts for both stages of the same solver. */
public final class CardSeparationAcceptance {
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    public static void run(){
        var origin=new BoardGeometry.Pose(0,0,0);
        var free=CardSeparation.resolve(origin,List.of());
        check(free.status()==CardSeparation.Status.CLEAR&&free.inspected()==0,"Clear card used search budget");
        var duplicates=CardSeparation.resolve(origin,Collections.nCopies(40,origin));
        check(duplicates.status()==CardSeparation.Status.FOUND&&!duplicates.tableSearch()&&duplicates.inspected()<20,"Duplicate contacts exhausted the fast search");
        for(int angle:new int[]{0,17,37,90,137,180,270})for(int sx:new int[]{-1,1})for(int sy:new int[]{-1,1}){
            var upper=BoardGeometry.bound(new BoardGeometry.Pose(sx*400,sy*400,angle));
            var lower=List.of(upper,BoardGeometry.bound(new BoardGeometry.Pose(upper.x()-sx*8,upper.y()-sy*8,angle+23)));
            var result=CardSeparation.resolve(upper,lower);
            check(result.status()==CardSeparation.Status.FOUND&&CardSeparation.clear(result.destination(),lower),"Rotated corner has no valid separation");
            check(result.destination().angle()==upper.angle(),"Separation rotated a card");
        }
        var cluster=List.of(origin,new BoardGeometry.Pose(18,0,25),new BoardGeometry.Pose(-18,0,335),new BoardGeometry.Pose(0,25,90));
        var grid=CardSeparation.resolve(new BoardGeometry.Pose(0,0,37),cluster,0);
        check(grid.tableSearch()&&grid.status()==CardSeparation.Status.FOUND&&CardSeparation.clear(grid.destination(),cluster),"Table stage failed on a rotated group");
        check(grid.equals(CardSeparation.resolve(new BoardGeometry.Pose(0,0,37),cluster,0)),"Search is not deterministic");
        var packed=new ArrayList<BoardGeometry.Pose>();
        for(double x:new double[]{-76,-56,-36,-16,4,24,44,56})for(double y:new double[]{-34.8,-4.8,25.2,34.8})packed.add(new BoardGeometry.Pose(x,y,0));
        var boundary=CardSeparation.resolve(origin,packed,0);
        check(boundary.status()==CardSeparation.Status.FOUND&&Math.abs(boundary.destination().x()-76)<1e-7,"Table search missed the only free boundary");
        for(double y:new double[]{-34.8,-4.8,25.2,34.8})packed.add(new BoardGeometry.Pose(76,y,0));
        var exhausted=CardSeparation.resolve(origin,packed);
        check(exhausted.status()==CardSeparation.Status.EXHAUSTED&&exhausted.destination()==null&&exhausted.tableSearch(),"Crowded table was reported as success");
        // Verify the cached SAT used by exhaustive samples against the shared geometry.
        var random=new Random(83);
        for(int i=0;i<400;i++){
            var a=BoardGeometry.bound(new BoardGeometry.Pose(random.nextDouble()*140-70,random.nextDouble()*60-30,random.nextDouble()*360));
            var b=BoardGeometry.bound(new BoardGeometry.Pose(random.nextDouble()*140-70,random.nextDouble()*60-30,random.nextDouble()*360));
            check(CardSeparation.clear(a,List.of(b))==BoardGeometry.separations(a,b).isEmpty(),"Search and shared collision geometry disagree");
        }
        System.out.println("PASS separation solver: rotated corners, unique budget, whole-table search, boundary-only space, saturation and SAT parity");
    }
}
