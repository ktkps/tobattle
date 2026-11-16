package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.client.table.BattleLayout;
import com.ktkps.tobattle.core.*;
import static com.ktkps.tobattle.acceptance.Checks.check;

/** Side labels and shader endpoints must describe the same physical edge in both views. */
public final class AttackTargetLayoutAcceptance {
    private AttackTargetLayoutAcceptance(){}
    public static void run(Checks checks){
        checks.run("markers: dense effects retain positive symbol scale",()->{
            for(int count:new int[]{1,2,24,25,32,64}){
                var markers=java.util.stream.IntStream.range(0,count).mapToObj(i->new Battle.Keyword("k"+i,"","X","tobattle:sleeping","",0xFFFFFF,false)).toList();
                for(var badge:CardMarkers.layout(markers)){
                    float scale=CardMarkers.symbolScale(badge.bounds(),6,9);
                    check(Float.isFinite(scale)&&scale>0,"Effect symbol has invalid scale");
                    check(scale*6<=badge.bounds().width()&&scale*9<=badge.bounds().height(),"Effect symbol leaves its cell");
                }
            }
        });
        checks.run("card composition: resources stay on art and all descriptions use the full rules area",()->{
            var model=CardComposition.modelArea(0,0,144,200,CardComposition.Layout.STANDARD);
            check(model.y()<CardComposition.Layout.STANDARD.titleTop&&model.y()+model.height()>CardComposition.Layout.STANDARD.descriptionBottom,"Model is still confined to a small upper portrait");
            check(model.x()>=0&&model.x()+model.width()<=144&&model.y()+model.height()<=200,"Subject leaves the rounded card bounds");
            for(var type:CardDefinition.Type.values()){
                var stats=new Battle.Stats(type,3,30,30,5,5,false,false,0,false,1,Battle.BuildingSlot.NONE,false,java.util.Set.of(),0,type==CardDefinition.Type.HERO||type==CardDefinition.Type.CREATURE?4:0);
                for(var print:CardComposition.Layout.values()){
                    check(print.titleTop+print.titleHeight<=print.descriptionTop,"Title overlaps description");
                    check(print.descriptionTop==152&&print.descriptionBottom==184,"Rules lost available space");
                    check(print.typeTop>print.descriptionBottom||print.typeTop+10<=print.descriptionTop,"Type overlaps description");
                }
                if(type==CardDefinition.Type.CREATURE)check(CardComposition.armorX(stats)==CardComposition.healthX(stats),"Armor is not above health");
                if(type==CardDefinition.Type.HERO){
                    var ordinary=new Battle.Face("Hero","",3,new Battle.Art("","","common",0));
                    var base=new Battle.Face("Base hero","",0,new Battle.Art("","","common",0,"standard",0,new java.util.UUID(0,1)));
                    check(CardComposition.showCost(ordinary,stats),"Replacement hero lost its cost");
                    check(!CardComposition.showCost(base,stats),"Base hero still has a cost badge");
                    check(CardComposition.healthX(stats)==72&&CardComposition.armorX(stats)==72,"Hero health and armor are not centred");
                }
                if(type==CardDefinition.Type.STRUCTURE)check(CardComposition.healthX(stats)==72,"Durability is not centred on artwork");
            }
        });
        checks.run("target layout: side labels follow actual rays under camera reflection and readable faces",()->{
            var layout=new BattleLayout(1280,720);
            for(boolean reversed:new boolean[]{false,true})for(boolean enemy:new boolean[]{false,true})
                for(int angle:new int[]{0,37,90,180})for(var side:CardSide.values()){
                    var pose=new BoardGeometry.Pose(0,0,angle);
                    var edge=BoardGeometry.edge(pose,side);var point=layout.board(new BoardGeometry.Pose(edge.x(),edge.y(),angle),reversed);
                    var centre=layout.board(pose,reversed);
                    double nx=point.x()-centre.x(),ny=point.y()-centre.y(),length=Math.hypot(nx,ny);nx/=length;ny/=length;
                    var printed=CardComposition.displaySide(side,(enemy?2:0)|(reversed?4:0));
                    double face=Math.toRadians(centre.angle()+(enemy?180:0));
                    double x=printed.x*Math.cos(face)-printed.y*Math.sin(face),y=printed.x*Math.sin(face)+printed.y*Math.cos(face);
                    check(Math.abs(nx-x)<1e-5&&Math.abs(ny-y)<1e-5,"Printed side differs from attack ray");
                }
        });
    }
}
