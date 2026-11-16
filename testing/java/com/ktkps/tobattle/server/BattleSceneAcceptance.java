package com.ktkps.tobattle.server;

import com.ktkps.tobattle.acceptance.PackResources;
import com.ktkps.tobattle.content.MinecraftBattleContent;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.*;
import com.ktkps.tobattle.scene.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import java.nio.file.Path;
import java.util.*;

/** Actual scene leases, released-card separation, server previews and turn freeze. */
public final class BattleSceneAcceptance {
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    public static void main(String[] args)throws Exception{
        com.ktkps.tobattle.server.ai.MobBattleCharacterAcceptance.run();
        BattleTurnClockAcceptance.run();
        var collectionRate = new CollectionService.RequestRate();
        for (int i = 0; i < 40; i++) check(collectionRate.allow(100), "Ordinary collection burst refused");
        check(!collectionRate.allow(100) && !collectionRate.allow(119), "Collection spam accepted");
        check(collectionRate.allow(120), "Collection limit did not reset");
        check(new CollectionService.RequestRate().allow(100), "Collection limit leaked to another player");
        check(collectionRate.allow(0), "Collection limit did not reset after tick rollback");
        CardSeparationAcceptance.run();
        var content=MinecraftBattleContent.load(new PackResources(Path.of(args[0]).resolve("testing/design-fixtures")));
        var a=new UUID(0,1);var b=new UUID(0,2);
        itemGestures(content,a,b);
        var deck=Collections.nCopies(6,"tobattle_catalog:energy");
        var battle=new Battle(content,new LuaEffectRuntime(),new Battle.Participant(a,content.startingHeroes().getFirst(),deck),new Battle.Participant(b,content.startingHeroes().getFirst(),deck),7);
        try{
            battle.mulligan(a,false,battle.revision());battle.mulligan(b,false,battle.revision());
            long top=battle.view(a).hero(),bottom=battle.view(b).hero();
            var updates=new ArrayList<SceneProtocol.Update>();var targets=new ArrayList<SceneProtocol.Targets>();
            var scene=new BattleScene(battle,List.of(a,b),(who,update)->updates.add(update),(who,update)->targets.add(update));
            scene.tick(0);
            check(battle.movableCard(a,bottom)!=null&&battle.movableCard(b,bottom)==null,"Active player must be able to move either hero");
            long revision=battle.revision();
            check(battle.reposition(b,bottom,revision,new BoardGeometry.Pose(0,0,180)).status()==Battle.Status.REFUSED,"Off-turn reposition accepted");
            check(battle.revision()==revision,"Refused movement changed revision");
            for(var actor:List.of(b))check(!scene.receive(actor,new SceneProtocol.Command(battle.view(a).id(),bottom,UUID.randomUUID(),0,0,SceneProtocol.Operation.CLAIM,
                    SceneMotion.State.still(new BoardGeometry.Pose(0,0,180)),SceneMotion.BOARD_BOUNDS,false),0),"Enemy/off-turn lease granted");
            battle.arrange(Map.of(bottom,new BoardGeometry.Pose(0,0,0)));
            long zoneOrder=battle.view(a).cards().stream().filter(c->c.id()==top).findFirst().orElseThrow().zoneOrder();
            var gesture=UUID.randomUUID();
            scene.receive(a,new SceneProtocol.Command(battle.view(a).id(),top,gesture,0,0,SceneProtocol.Operation.CLAIM,
                    SceneMotion.State.still(new BoardGeometry.Pose(0,0,0)),SceneMotion.BOARD_BOUNDS,false),1);
            var lease=scene.lease(a,top,gesture);check(lease!=null,"Board claim refused");
            check(battle.view(a).cards().stream().filter(c->c.id()==top).findFirst().orElseThrow().zoneOrder()==zoneOrder,"Pickup changed authored zone/effect order");
            for(int tick=2;tick<8;tick++)scene.tick(tick);
            check(pose(battle,bottom).equals(new BoardGeometry.Pose(0,0,0)),"Lower card moved while holding upper");
            check(pose(battle,top).equals(BoardGeometry.startingHero(false)),"Held preview changed committed gameplay pose");
            scene.receive(a,new SceneProtocol.Command(battle.view(a).id(),top,gesture,lease.generation(),1,SceneProtocol.Operation.RELEASE,
                    SceneMotion.State.still(new BoardGeometry.Pose(0,0,0)),SceneMotion.BOARD_BOUNDS,false),8);
            var request=new BattleProtocol.Request(battle.view(a).id(),UUID.randomUUID(),battle.revision(),BattleProtocol.Action.REPOSITION,top,
                    new BoardGeometry.Pose(0,0,0),null,List.of(),false,lease);
            var placed=battle.reposition(a,top,battle.revision(),request.pose());
            check(placed.status()==Battle.Status.APPLIED,"Placement refused");
            scene.complete(request,8,true);scene.committed(placed.events(),8);
            scene.tick(9);
            var current=pose(battle,top);
            check(current.equals(new BoardGeometry.Pose(0,0,0)),"Released card was displaced");
            check(pose(battle,bottom).equals(new BoardGeometry.Pose(0,0,0)),"Released upper card pushed lower");
            check(!BoardGeometry.separations(current,pose(battle,bottom)).isEmpty(),"First step teleported to final separation");
            var positions=scene.freeze(10,UUID.randomUUID());
            check(positions.getOrDefault(top,current).equals(current),"Turn freeze changed resting position");
            var outcome=battle.endTurn(a,battle.revision(),positions);
            check(outcome.status()==Battle.Status.APPLIED,"Overlapping scene blocked end turn");
            check(pose(battle,top).equals(current),"Combat changed frozen spatial pose");
            check(updates.stream().anyMatch(u->u.status()==SceneProtocol.Status.ENDED),"Frozen gesture has no result");
            check(!targets.isEmpty(),"No preview snapshots");
            System.out.println("PASS scene: cards remain overlapped, gestures preserve identity and turn freezes current positions");
        }finally{battle.close();}
        botMovement(content,a,b);
        spellMovement(content,a,b);
    }
    private static void botMovement(BattleContent catalog,UUID a,UUID b){
        var definition=new CardDefinition("test:bot_position",CardDefinition.Type.CREATURE,0,4,20,0,CardDefinition.Departure.DEFAULT,Set.of(),"Position","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);
        var cards=new HashMap<>(catalog.cards());cards.put(definition.id(),definition);
        var content=new BattleContent(cards,catalog.programs());var deck=Collections.nCopies(6,definition.id());
        var battle=new Battle(content,new LuaEffectRuntime(),new Battle.Participant(a,content.startingHeroes().getFirst(),deck),new Battle.Participant(b,content.startingHeroes().getFirst(),deck),17);
        try{
            battle.mulligan(a,false,battle.revision());battle.mulligan(b,false,battle.revision());
            long unit=battle.view(a).cards().stream().filter(c->c.zone()==Battle.Zone.HAND&&c.controller().equals(a)).findFirst().orElseThrow().id();
            check(battle.play(a,unit,battle.revision(),new BoardGeometry.Pose(-50,0,13)).status()==Battle.Status.APPLIED,"Creature setup failed");
            battle.endTurn(a,battle.revision());
            long blocker=battle.view(b).cards().stream().filter(c->c.zone()==Battle.Zone.HAND&&c.controller().equals(b)).findFirst().orElseThrow().id();
            check(battle.play(b,blocker,battle.revision(),new BoardGeometry.Pose(-50,-30,180)).status()==Battle.Status.APPLIED,"Blocker setup failed");
            battle.endTurn(b,battle.revision());
            battle.arrange(Map.of(battle.view(b).hero(),new BoardGeometry.Pose(0,0,180)));
            var updates=new ArrayList<SceneProtocol.Update>();var scene=new BattleScene(battle,List.of(a,b),(who,u)->updates.add(u),(who,t)->{});
            long[] now={0};var requests=new ArrayList<BattleProtocol.Request>();
            var host=new com.ktkps.tobattle.ai.MobBattleAi.Host(){
                public Battle.View view(){return battle.view(a);}
                public Battle.AvailableActions availableActions(){return Battle.AvailableActions.EMPTY;}
                public Battle.BotAdvice botAdvice(){return battle.botAdvice(a);}
                public BattleTactics.Position tacticalPosition(){return battle.tacticalPosition(a);}
                public BattleTactics.Deployment tacticalDeployment(long card){return battle.tacticalDeployment(a,card);}
                public void motion(SceneProtocol.Command command){check(scene.receive(a,command,now[0]),"Actual scene rejected bot motion "+command.operation());}
                public SceneProtocol.Lease lease(long card,UUID gesture){return scene.lease(a,card,gesture);}
                public BattleProtocol.Ack submit(BattleProtocol.Request request){
                    requests.add(request);Battle.Transition result;
                    if(request.action()==BattleProtocol.Action.REPOSITION){
                        check(scene.permits(a,request),"Actual scene rejected bot lease");
                        result=battle.reposition(a,request.card(),request.revision(),request.pose());
                    }else if(request.action()==BattleProtocol.Action.END_TURN)result=battle.endTurn(a,request.revision(),scene.freeze(now[0],request.request()));
                    else throw new AssertionError("Unexpected action "+request.action());
                    check(result.status()==Battle.Status.APPLIED,"Bot command rejected: "+result.reason());
                    scene.complete(request,now[0],true);scene.committed(result.events(),now[0]);
                    return new BattleProtocol.Ack(request.request(),request.battle(),BattleProtocol.Result.APPLIED,result.revision(),"");
                }
            };
            var bot=new com.ktkps.tobattle.ai.MobBattleAi(a,battle.view(a).id(),host);
            for(;now[0]<600&&battle.view(a).activePlayer().equals(a);now[0]++){scene.tick(now[0]);bot.tick(now[0]);}
            check(requests.stream().filter(r->r.action()==BattleProtocol.Action.REPOSITION).count()==1,"Bot did not commit exactly one movement");
            long moved=requests.stream().filter(r->r.action()==BattleProtocol.Action.REPOSITION).findFirst().orElseThrow().card();
            check(updates.stream().anyMatch(u->u.object()==moved&&u.status()==SceneProtocol.Status.ENDED),"No correlated scene result");
            var reposition=requests.stream().filter(r->r.action()==BattleProtocol.Action.REPOSITION).findFirst().orElseThrow();
            var claim=updates.stream().filter(u->u.object()==moved&&u.status()==SceneProtocol.Status.GRANTED).findFirst().orElseThrow();
            check(Math.abs(Math.IEEEremainder(reposition.pose().angle()-claim.state().pose().angle(),360))<1e-6,"Bot deliberately rotated card");
            System.out.println("PASS bot scene: actual claim/sample/release lease, committed reposition, stable angle and turn completion");
        }finally{battle.close();}
    }


    private static void spellMovement(BattleContent catalog,UUID a,UUID b){
        var spell=new CardDefinition("test:movable_spell",CardDefinition.Type.SPELL,0,0,0,0,CardDefinition.Departure.DEFAULT,Set.of(),"Movable spell","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,false,EffectRuntime.Access.OWN,true);
        var cards=new HashMap<>(catalog.cards());cards.put(spell.id(),spell);var content=new BattleContent(cards,catalog.programs());
        var deck=Collections.nCopies(6,spell.id());
        var battle=new Battle(content,new LuaEffectRuntime(),new Battle.Participant(a,content.startingHeroes().getFirst(),deck),new Battle.Participant(b,content.startingHeroes().getFirst(),deck),31);
        try{
            battle.mulligan(a,false,battle.revision());battle.mulligan(b,false,battle.revision());
            long id=battle.view(a).cards().stream().filter(c->c.zone()==Battle.Zone.HAND&&c.controller().equals(a)).findFirst().orElseThrow().id();
            check(battle.movableCard(b,id)==null,"Enemy hand became movable");
            check(battle.play(a,id,battle.revision(),new BoardGeometry.Pose(0,0,0)).status()==Battle.Status.APPLIED,"Spell fixture cannot be played");
            var scene=new BattleScene(battle,List.of(a,b),(who,u)->{},(who,t)->{});
            for(int turn=0;turn<2;turn++){
                for(var actor:List.of(a,b)){
                    check(battle.movableCard(actor,id)==Battle.Zone.PLAY_AREA,"Spell lease denied by owner/turn");
                    var target=new BoardGeometry.Pose(actor.equals(a)?10:20,turn*5,0);var gesture=UUID.randomUUID();
                    check(scene.receive(actor,new SceneProtocol.Command(battle.view(a).id(),id,gesture,0,0,SceneProtocol.Operation.CLAIM,SceneMotion.State.still(target),SceneMotion.BOARD_BOUNDS,false),turn*20),"Spell claim denied");
                    var lease=scene.lease(actor,id,gesture);
                    scene.receive(actor,new SceneProtocol.Command(battle.view(a).id(),id,gesture,lease.generation(),1,SceneProtocol.Operation.RELEASE,SceneMotion.State.still(target),SceneMotion.BOARD_BOUNDS,false),turn*20+1);
                    var request=new BattleProtocol.Request(battle.view(a).id(),UUID.randomUUID(),battle.revision(),BattleProtocol.Action.REPOSITION,id,target,null,List.of(),false,lease);
                    check(scene.permits(actor,request),"Spell lease cannot finish");
                    var moved=battle.reposition(actor,id,battle.revision(),target);scene.complete(request,turn*20+1,moved.status()==Battle.Status.APPLIED);scene.committed(moved.events(),turn*20+1);
                    check(moved.status()==Battle.Status.APPLIED&&pose(battle,id).equals(target),"Spell reposition rejected");
                }
                if(turn==0)check(battle.endTurn(a,battle.revision()).status()==Battle.Status.APPLIED,"Spell turn change failed");
            }
            System.out.println("PASS spell movement: both participants on both turns, hand remains private");
        }finally{battle.close();}
    }

    private static BoardGeometry.Pose pose(Battle battle,long id){
        return battle.tableCards().stream().filter(c->c.id()==id).findFirst().orElseThrow().pose();
    }
    private static void itemGestures(BattleContent content,UUID a,UUID b){
        var cards=new HashMap<>(content.cards());var item=new CardDefinition("test:gesture_item",CardDefinition.Type.ITEM,0,3,0,5,CardDefinition.Departure.DEFAULT,Set.of(),"Gesture item","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);cards.put(item.id(),item);
        var pack=new BattleContent(cards,content.programs());var deck=Collections.nCopies(6,item.id());
        var battle=new Battle(pack,new LuaEffectRuntime(),new Battle.Participant(a,content.startingHeroes().getFirst(),deck),new Battle.Participant(b,content.startingHeroes().getFirst(),deck),71);
        try{
            battle.mulligan(a,false,battle.revision());battle.mulligan(b,false,battle.revision());
            long id=battle.view(a).cards().stream().filter(c->c.controller().equals(a)&&c.zone()==Battle.Zone.HAND).findFirst().orElseThrow().id();long hero=battle.view(a).hero();
            check(battle.play(a,id,battle.revision(),new BoardGeometry.Pose(0,24,0)).status()==Battle.Status.APPLIED,"Item play failed");
            check(battle.view(a).cards().stream().filter(c->c.id()==hero).findFirst().orElseThrow().visibleStats().weapon()==0,"Item auto-equipped");
            var scene=new BattleScene(battle,List.of(a,b),(who,u)->{},(who,t)->{});
            for(int cycle=0;cycle<3;cycle++){
                UUID gesture=UUID.randomUUID();long tick=cycle*10;var target=cycle==1?new BoardGeometry.Pose(0,24,0):pose(battle,hero);
                check(scene.receive(a,new SceneProtocol.Command(battle.view(a).id(),id,gesture,0,0,SceneProtocol.Operation.CLAIM,SceneMotion.State.still(pose(battle,id)),SceneMotion.BOARD_BOUNDS,false),tick),"Equipment claim refused");
                var lease=scene.lease(a,id,gesture);check(lease!=null,"Equipment has no lease");
                scene.receive(a,new SceneProtocol.Command(battle.view(a).id(),id,gesture,lease.generation(),1,SceneProtocol.Operation.RELEASE,SceneMotion.State.still(target),SceneMotion.BOARD_BOUNDS,false),tick+1);
                var request=new BattleProtocol.Request(battle.view(a).id(),UUID.randomUUID(),battle.revision(),BattleProtocol.Action.REPOSITION,id,target,null,List.of(),false,lease);
                check(scene.permits(a,request),"Equipment drop cannot finish");var moved=battle.reposition(a,id,battle.revision(),target);scene.complete(request,tick+1,true);scene.committed(moved.events(),tick+1);
                check(moved.status()==Battle.Status.APPLIED,"Equipment reposition failed");
                long equipped=battle.view(a).cards().stream().filter(c->c.id()==hero).findFirst().orElseThrow().visibleStats().weapon();check(equipped==(cycle==1?0:id),"Wrong equipment after drag");
            }
            battle.endTurn(a,battle.revision());UUID foreign=UUID.randomUUID();scene.receive(b,new SceneProtocol.Command(battle.view(b).id(),id,foreign,0,0,SceneProtocol.Operation.CLAIM,SceneMotion.State.still(pose(battle,id)),SceneMotion.BOARD_BOUNDS,false),40);
            check(scene.lease(b,id,foreign)==null,"Opponent can extract equipment");
            System.out.println("PASS item gestures: table play, explicit equip and extraction use one leased identity; enemy extraction denied");
        }finally{battle.close();}
    }
}
