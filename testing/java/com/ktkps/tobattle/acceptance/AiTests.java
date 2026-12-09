package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.ai.MobBattleAi;
import com.ktkps.tobattle.ai.BoardTactics;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BattleProtocol.*;
import com.ktkps.tobattle.network.SceneProtocol;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

final class AiTests {
    static void run(Checks checks,BattleContent content){
        checks.run("AI: legal commands play through kernel and end turn",()->{
            try(var fixture=new BattleFixture(content,List.of("tobattle_catalog:llama"),List.of("tobattle:garrison"),20)){
                var host=new Host(fixture.battle,A);var ai=new MobBattleAi(A,fixture.view(A).id(),host);
                for(int tick=0;tick<600&&fixture.view(A).activePlayer().equals(A);tick++)ai.tick(tick);
                equal(B,fixture.view(A).activePlayer());
                check(host.requests.stream().anyMatch(r->r.action()==Action.PLAY),"No cards played");
                check(host.requests.stream().allMatch(r->r.revision()>=0),"Invalid revision");
                check(fixture.view(A).stage()!=Battle.Stage.FAULTED,"AI faulted battle");
                equal(Battle.AvailableActions.EMPTY,fixture.battle.availableActions(A));
            }
        });
        checks.run("AI tactics: scalar forward combat projection is deterministic and bounded",()->{
            var source=tacticalUnit(3,A,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(-50,0,0),7,6,true,Set.of());
            var target=tacticalUnit(4,B,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(-50,-30,180),2,4,false,Set.of());
            var position=tacticalPosition(source,target);var first=BattleTactics.analyze(position,Map.of());equal(first,BattleTactics.analyze(position,Map.of()));
            check(!first.strikes().isEmpty(),"No forward strike");equal(4L,first.strikes().getFirst().target());
        });
        checks.run("AI tactics: an open lane already hits the opposing hero",()->{
            var source=tacticalUnit(3,A,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(0,24,0),8,10,true,Set.of());
            var position=new BattleTactics.Position(A,A,2,List.of(A,B),List.of(
                    tacticalUnit(1,A,CardDefinition.Type.HERO,new BoardGeometry.Pose(-70,24,0),0,30,false,Set.of()),
                    tacticalUnit(2,B,CardDefinition.Type.HERO,new BoardGeometry.Pose(70,-24,180),0,7,false,Set.of()),
                    source),List.of());
            var result=BattleTactics.analyze(position,Map.of());
            equal(List.of(new BattleTactics.Strike(3,2)),result.strikes());
            equal(A,result.winner());
            equal(null,movement(position,Set.of()));
        });
        checks.run("AI tactics: can move an enemy to open a lethal hero column and permits staggered overlap",()->{
            var position=new BattleTactics.Position(A,A,2,List.of(A,B),List.of(
                    tacticalUnit(1,A,CardDefinition.Type.HERO,new BoardGeometry.Pose(-70,24,0),0,30,false,Set.of()),
                    tacticalUnit(2,B,CardDefinition.Type.HERO,new BoardGeometry.Pose(70,-24,180),0,7,false,Set.of()),
                    tacticalUnit(3,A,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(0,24,0),8,10,true,Set.of()),
                    tacticalUnit(4,B,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(0,-24,180),0,30,false,Set.of())),List.of());
            var move=movement(position,Set.of(1L,2L,3L));check(move!=null&&move.card()==4,"Bot cannot reposition an enemy");
            check(Math.abs(move.pose().y()+24)<=1,"Enemy moved off its draw row");
            equal(A,BattleTactics.analyze(position,Map.of(move.card(),move.pose())).winner());
            check(BoardTactics.clear(position,3,new BoardGeometry.Pose(3,24,0)),"Clear position forbidden");
            check(!BoardTactics.clear(position,1,new BoardGeometry.Pose(0,24,0)),"Perfect stack admitted");
        });
        checks.run("AI: overlap is reserved for ready attackers sharing an enemy creature",()->{
            var own=tacticalUnit(3,A,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(0,24,0),2,20,true,Set.of());
            var ally=tacticalUnit(5,A,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(3,24,0),2,20,true,Set.of());
            var victim=tacticalUnit(4,B,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(0,-24,180),1,30,false,Set.of());
            var basePosition=tacticalPosition(own,victim);var units=new ArrayList<>(basePosition.units());units.add(ally);
            var shared=new BattleTactics.Position(A,A,2,List.of(A,B),units,List.of());
            check(BoardTactics.clear(shared,3,new BoardGeometry.Pose(0,24,0)),"Shared creature attack cannot overlap");
            units.remove(victim);var empty=new BattleTactics.Position(A,A,2,List.of(A,B),units,List.of());
            check(!BoardTactics.clear(empty,3,new BoardGeometry.Pose(0,24,0)),"Face attackers overlap without a shared creature target");
            var sleeping=tacticalUnit(3,A,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(0,24,0),2,20,false,Set.of());units.set(units.indexOf(own),sleeping);
            check(!BoardTactics.clear(new BattleTactics.Position(A,A,2,List.of(A,B),units,List.of()),3,new BoardGeometry.Pose(0,24,0)),"Sleeping creature stacks unnecessarily");
        });
        checks.run("AI: empty targeted spell stays in hand; advice is pure and absent from wire faces",()->{
            try(var f=new BattleFixture(content,"tobattle_catalog:great_blessing")){
                long spell=f.find(A,"tobattle_catalog:great_blessing",Battle.Zone.HAND);var before=f.view(A);
                check(f.battle.botAdvice(A).avoidPlays().contains(spell),"Empty spell admitted to bot plan");equal(before,f.view(A));
                var message=new Message(1,A,before.id(),Kind.STATE,null,before,List.of(),null,true);
                for(var part:com.ktkps.tobattle.network.BattlePayloads.encode(message))check(!new String(part.bytes(),java.nio.charset.StandardCharsets.UTF_8).contains("tobattle:ai_target"),"Advisory data leaked into card projection");
                var host=new Host(f.battle,A){@Override public Battle.AvailableActions availableActions(){return new Battle.AvailableActions(List.of(spell),List.of(),Map.of());}};
                var ai=new MobBattleAi(A,before.id(),host);for(int tick=0;tick<600&&f.view(A).activePlayer().equals(A);tick++)ai.tick(tick);
                check(host.requests.stream().noneMatch(r->r.action()==Action.PLAY),"Bot spent an empty spell");equal(Battle.Zone.HAND,f.card(A,spell).zone());
            }
        });
        checks.run("AI: targeted damage chooses enemy; healing spell and creature ability choose ally",()->{
            try(var f=new BattleFixture(content,List.of("tobattle_catalog:bolt","tobattle_catalog:bolt","tobattle_catalog:heal","tobattle_catalog:cutie"),List.of("tobattle_catalog:bolt"),20)){
                f.play(A,"tobattle_catalog:bolt",f.view(B).hero());f.end();f.play(B,"tobattle_catalog:bolt",f.view(A).hero());f.end();
                var host=new Host(f.battle,A){
                    @Override public Battle.AvailableActions availableActions(){var actual=super.availableActions();return new Battle.AvailableActions(actual.plays().stream().filter(id->{var name=f.card(A,id).visibleDefinition();return Set.of("tobattle_catalog:bolt","tobattle_catalog:heal","tobattle_catalog:cutie").contains(name);}).toList(),List.of(),Map.of());}
                    @Override public Ack submit(Request r){
                        if(r.action()==Action.CHOOSE&&!r.cancel()){
                            var choice=view().choice();var source=f.card(A,choice.source());boolean harmful=source.visibleDefinition().equals("tobattle_catalog:bolt");
                            for(int index:r.selected()){var target=f.card(A,choice.options().stream().filter(o->o.index()==index).findFirst().orElseThrow().card());check(target.controller().equals(harmful?B:A),"Wrong side selected for targeted ability");}
                        }
                        return super.submit(r);
                    }
                };
                var ai=new MobBattleAi(A,f.view(A).id(),host);for(int tick=0;tick<1200&&f.view(A).activePlayer().equals(A);tick++)ai.tick(tick);
                check(host.requests.stream().filter(r->r.action()==Action.CHOOSE).count()>=3,"Targeted spell/creature scenarios were not executed");
                check(f.heroHealth(A)>0&&f.view(A).stage()!=Battle.Stage.FAULTED,"Target advice faulted combat");
            }
        });
        checks.run("AI: board creature uses claim sample release and leased reposition once",()->{
            try(var fixture=new BattleFixture(content,List.of("tobattle_catalog:llama"),List.of("tobattle:garrison"),20)){
                fixture.play(A,"tobattle_catalog:llama");fixture.end();fixture.play(B,"tobattle:garrison");fixture.end();
                long unit=fixture.find(A,"tobattle_catalog:llama",Battle.Zone.PLAY_AREA);
                long target=fixture.view(B).hero();fixture.battle.arrange(Map.of(unit,new BoardGeometry.Pose(-50,0,17),target,new BoardGeometry.Pose(0,0,180),fixture.find(B,"tobattle:garrison",Battle.Zone.PLAY_AREA),new BoardGeometry.Pose(-50,-30,180)));
                var host=new Host(fixture.battle,A){@Override public Battle.AvailableActions availableActions(){return Battle.AvailableActions.EMPTY;}};
                var ai=new MobBattleAi(A,fixture.view(A).id(),host);
                for(int tick=0;tick<600&&fixture.view(A).activePlayer().equals(A);tick++)ai.tick(tick);
                var requests=host.requests.stream().filter(r->r.action()==Action.REPOSITION).toList();check(!requests.isEmpty(),"No move; motion="+host.motion+" requests="+host.requests);equal(1,requests.size());
                var request=requests.getFirst();equal(host.motion.stream().filter(c->c.object()==request.card()&&c.operation()==SceneProtocol.Operation.CLAIM).findFirst().orElseThrow().state().pose().angle(),request.pose().angle());
                check(request.lease()!=null,"Unleased movement");
                for(var op:List.of(SceneProtocol.Operation.CLAIM,SceneProtocol.Operation.SAMPLE,SceneProtocol.Operation.RELEASE))
                    check(host.motion.stream().anyMatch(c->c.object()==request.card()&&c.operation()==op&&c.gesture().equals(request.lease().gesture())),"Missing movement phase "+op);
                equal(B,fixture.view(A).activePlayer());
            }
        });
        checks.run("AI: revision change cancels movement without stale reposition",()->{
            try(var fixture=new BattleFixture(content,List.of("tobattle_catalog:llama"),List.of("tobattle:garrison"),20)){
                fixture.play(A,"tobattle_catalog:llama");fixture.end();fixture.play(B,"tobattle:garrison");fixture.end();
                long unit=fixture.find(A,"tobattle_catalog:llama",Battle.Zone.PLAY_AREA);
                fixture.battle.arrange(Map.of(unit,new BoardGeometry.Pose(-50,0,0),fixture.view(B).hero(),new BoardGeometry.Pose(0,0,180),fixture.find(B,"tobattle:garrison",Battle.Zone.PLAY_AREA),new BoardGeometry.Pose(-50,-30,180)));
                var host=new Host(fixture.battle,A){@Override public Battle.AvailableActions availableActions(){return Battle.AvailableActions.EMPTY;}};
                var ai=new MobBattleAi(A,fixture.view(A).id(),host);int tick=0;
                for(;tick<300&&host.motion.isEmpty();tick++)ai.tick(tick);
                check(!host.motion.isEmpty(),"No claim");fixture.end();ai.tick(tick);
                check(host.motion.stream().anyMatch(c->c.operation()==SceneProtocol.Operation.CANCEL),"Old plan was not cancelled");
                check(host.requests.stream().noneMatch(r->r.action()==Action.REPOSITION),"Stale move submitted");
            }
        });
        checks.run("AI: denied claim or refused reposition never loops",()->{
            for(boolean denyClaim:List.of(false,true))try(var fixture=new BattleFixture(content,List.of("tobattle_catalog:llama"),List.of("tobattle:garrison"),20)){
                fixture.play(A,"tobattle_catalog:llama");fixture.end();fixture.play(B,"tobattle:garrison");fixture.end();
                long unit=fixture.find(A,"tobattle_catalog:llama",Battle.Zone.PLAY_AREA);
                fixture.battle.arrange(Map.of(unit,new BoardGeometry.Pose(-50,0,0),fixture.view(B).hero(),new BoardGeometry.Pose(0,0,180),fixture.find(B,"tobattle:garrison",Battle.Zone.PLAY_AREA),new BoardGeometry.Pose(-50,-30,180)));
                var host=new Host(fixture.battle,A){
                    @Override public Battle.AvailableActions availableActions(){return Battle.AvailableActions.EMPTY;}
                    @Override public SceneProtocol.Lease lease(long card,UUID gesture){return denyClaim?null:super.lease(card,gesture);}
                    @Override public Ack submit(Request r){
                        if(r.action()!=Action.REPOSITION)return super.submit(r);
                        requests.add(r);return new Ack(r.request(),r.battle(),Result.REFUSED,r.revision(),"stale_gesture");
                    }
                };
                var ai=new MobBattleAi(A,fixture.view(A).id(),host);
                for(int tick=0;tick<600&&fixture.view(A).activePlayer().equals(A);tick++)ai.tick(tick);
                equal(B,fixture.view(A).activePlayer());
                equal(1L,host.motion.stream().filter(c->c.operation()==SceneProtocol.Operation.CLAIM).count());
                equal(denyClaim?0L:1L,host.requests.stream().filter(r->r.action()==Action.REPOSITION).count());
            }
        });
        checks.run("AI: buildings deploy tactically in both seats, keep slots and upgrade existing identity",()->{
            var cards=new LinkedHashMap<>(content.cards());
            for(var name:List.of("test:ai_house","test:ai_tower"))cards.put(name,new CardDefinition(name,CardDefinition.Type.STRUCTURE,0,0,10,0,CardDefinition.Departure.DEFAULT,Set.of(),name,"",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true));
            var buildings=new BattleContent(cards,content.programs());var hand=List.of("test:ai_house","test:ai_tower","test:ai_house");
            for(var actor:List.of(A,B))try(var fixture=new BattleFixture(buildings,hand,hand,20)){
                if(actor.equals(B))fixture.end();
                var hero=fixture.view(actor).hero();double angle=actor.equals(A)?0:180;
                fixture.battle.arrange(Map.of(hero,new BoardGeometry.Pose(-40,actor.equals(A)?30:-30,angle)));
                long house=fixture.find(actor,"test:ai_house",Battle.Zone.HAND);
                var host=new Host(fixture.battle,actor){@Override public Battle.AvailableActions availableActions(){var actual=super.availableActions();return new Battle.AvailableActions(actual.plays().stream().filter(id->view().cards().stream().anyMatch(c->c.id()==id&&c.visibleStats()!=null&&c.visibleStats().type()==CardDefinition.Type.STRUCTURE)).toList(),List.of(),actual.buildingSlots());}};
                var ai=new MobBattleAi(actor,fixture.view(actor).id(),host);
                for(int tick=0;tick<900&&fixture.view(actor).activePlayer().equals(actor);tick++)ai.tick(tick);
                var plays=host.requests.stream().filter(r->r.action()==Action.PLAY).toList();equal(3,plays.size());
                check(plays.getFirst().pose().x()<20,"Building still defaults to right edge");equal(angle,plays.getFirst().pose().angle());
                var board=fixture.view(actor).cards().stream().filter(c->c.controller().equals(actor)&&c.zone()==Battle.Zone.PLAY_AREA&&c.visibleStats().type()==CardDefinition.Type.STRUCTURE).toList();
                equal(2,board.size());
                check(board.stream().anyMatch(c->c.visibleStats().buildingSlot()==Battle.BuildingSlot.PERSONAL),"Personal slot missing");
                check(board.stream().anyMatch(c->c.visibleStats().buildingSlot()==Battle.BuildingSlot.SHARED),"Shared slot missing");
                var upgraded=board.stream().filter(c->c.id()==house).findFirst().orElseThrow();equal(2,upgraded.visibleStats().level());
                equal(plays.getFirst().pose(),plays.getLast().pose());
                check(BoardTactics.clear(fixture.battle.tacticalPosition(actor),upgraded.id(),upgraded.pose()),"Building deployment overlapped another card");
            }
        });
        checks.run("AI tactics: building uses the draw row in either seat without a cover formation",()->{
            for(var actor:List.of(A,B)){
                var enemy=actor.equals(A)?B:A;double side=actor.equals(A)?1:-1;double angle=actor.equals(A)?0:180;
                var position=new BattleTactics.Position(actor,actor,2,List.of(A,B),List.of(
                        tacticalUnit(1,actor,CardDefinition.Type.HERO,new BoardGeometry.Pose(0,side*34,angle),0,2,false,Set.of()),
                        tacticalUnit(2,enemy,CardDefinition.Type.HERO,new BoardGeometry.Pose(75,-side*34,(angle+180)%360),0,30,false,Set.of()),
                        tacticalUnit(3,actor,CardDefinition.Type.STRUCTURE,new BoardGeometry.Pose(0,0,angle),0,10,false,Set.of()),
                        tacticalUnit(4,enemy,CardDefinition.Type.CREATURE,new BoardGeometry.Pose(0,-side*30,(angle+180)%360),5,0,false,Set.of(CardDefinition.RANGED_ATTACK_TAG))),List.of());
                var pose=deployment(position,3);check(pose!=null,"No building landing");
                check(Math.abs(pose.y()-BoardGeometry.startingHero(actor.equals(B)).y())<=1,"Building left the draw row");
                equal(angle,pose.angle());check(BoardTactics.clear(position,3,pose),"Cover deployment overlaps");
            }
        });
        checks.run("AI: burn visibly lifts and never throws behind either hand",()->{
            for(var actor:List.of(A,B))try(var fixture=new BattleFixture(content)){
                if(actor.equals(B))fixture.end();
                var host=new Host(fixture.battle,actor){@Override public Battle.AvailableActions availableActions(){var actual=super.availableActions();return new Battle.AvailableActions(List.of(),actual.sacrifices(),Map.of());}};
                var ai=new MobBattleAi(actor,fixture.view(actor).id(),host);
                for(int tick=0;tick<=300 && host.requests.stream().noneMatch(r->r.action()==Action.SACRIFICE);tick++)ai.tick(tick);
                var release=host.motion.stream().filter(c->c.operation()==SceneProtocol.Operation.RELEASE).findFirst().orElseThrow();
                int side=actor.equals(A)?1:-1;
                check(side*release.state().vy()<=0,"Burn thrown behind own hand");
                check(host.motion.stream().anyMatch(c->c.operation()==SceneProtocol.Operation.SAMPLE&&Math.abs(c.state().pose().y())<10),"No visible lift");
                var burn=host.requests.stream().filter(r->r.action()==Action.SACRIFICE).findFirst().orElseThrow();
                equal(release.gesture(),burn.lease().gesture());equal(null,burn.pose());
            }
        });
        checks.run("AI: cautious and bold self-play progresses within the turn budget",()->{
            for(long seed:new long[]{17,91}){
                var deck=Collections.nCopies(20,"tobattle:angry_pig");
                var battle=new Battle(content,new com.ktkps.tobattle.scripting.LuaEffectRuntime(),new Battle.Participant(A,"tobattle_lab:hero",deck),new Battle.Participant(B,"tobattle_lab:hero",deck),seed);
                try{
                    equal(Battle.Status.APPLIED,battle.mulligan(A,false,battle.revision()).status());equal(Battle.Status.APPLIED,battle.mulligan(B,false,battle.revision()).status());
                    var first=new Host(battle,A);var second=new Host(battle,B);
                    var left=new MobBattleAi(A,battle.view(A).id(),first,BoardTactics.Style.CAUTIOUS);
                    var right=new MobBattleAi(B,battle.view(B).id(),second,BoardTactics.Style.BOLD);
                    long turn=battle.view(A).turn();int started=0;
                    for(int tick=0;tick<8000&&battle.view(A).turn()<8&&battle.view(A).stage()!=Battle.Stage.FINISHED;tick++){
                        check(battle.view(A).stage()!=Battle.Stage.FAULTED,"Self-play faulted");
                        if(battle.view(A).turn()!=turn){turn=battle.view(A).turn();started=tick;}
                        check(tick-started<1500,"Bot exceeded the ordinary turn duration");left.tick(tick);right.tick(tick);
                    }
                    check(battle.view(A).stage()==Battle.Stage.FINISHED||battle.view(A).turn()>=8,"Self-play did not progress");
                    for(var host:List.of(first,second))check(host.requests.stream().anyMatch(r->r.action()==Action.PLAY),"Self-play never played a card");
                }finally{battle.close();}
            }
        });
        checks.run("AI: separates committed actions with a readable pause",()->{
            try(var fixture=new BattleFixture(content,Collections.nCopies(6,"tobattle:basic_energy"),Collections.nCopies(6,"tobattle:basic_energy"),20)){
                int[] tick={0},last={-1000},count={0};
                var host=new Host(fixture.battle,A){
                    @Override public long presentationReadyTick(){return last[0]+95;}
                    @Override public Ack submit(Request request){
                        check(tick[0]>=presentationReadyTick(),"Bot acted before queued animations finished");
                        last[0]=tick[0];count[0]++;return super.submit(request);
                    }
                    @Override public void motion(SceneProtocol.Command command){
                        if(command.operation()==SceneProtocol.Operation.CLAIM)
                            check(tick[0]>=presentationReadyTick(),"Bot started dragging before queued animations finished");
                        super.motion(command);
                    }
                };
                var ai=new MobBattleAi(A,fixture.view(A).id(),host);
                for(;tick[0]<1000&&fixture.view(A).activePlayer().equals(A);tick[0]++)ai.tick(tick[0]);
                check(count[0]>=2,"Bot did not execute multiple actions");check(!fixture.view(A).activePlayer().equals(A),"Bot failed to finish its turn");
            }
        });
        checks.run("AI: confirms opening immediately and stops after surrender",()->{
            var deck=Collections.nCopies(20,"tobattle:basic_energy");
            var battle=new Battle(content,new com.ktkps.tobattle.scripting.LuaEffectRuntime(),new Battle.Participant(A,"tobattle_lab:hero",deck),new Battle.Participant(B,"tobattle_lab:hero",deck),12345);
            try{
                var host=new Host(battle,B);var ai=new MobBattleAi(B,battle.view(B).id(),host);ai.tick(0);
                check(battle.view(B).opening().ready(),"Mob did not confirm opening");equal(Battle.Stage.MULLIGAN,battle.view(A).stage());
                battle.mulligan(A,true,battle.revision());equal(Battle.Stage.ACTIVE,battle.view(A).stage());
                battle.surrender(A,battle.revision());int before=host.requests.size();check(!ai.tick(1),"AI retained finished battle");equal(before,host.requests.size());
            }finally{battle.close();}
        });
    }
    private static BoardTactics.Move movement(BattleTactics.Position position,Set<Long> attempted){
        var search=BoardTactics.movement(position,attempted);for(int i=0;i<512;i++)if(search.step())return search.move();
        throw new AssertionError("Search exceeded budget");
    }
    private static BoardGeometry.Pose deployment(BattleTactics.Position position,long card){
        var search=BoardTactics.deployment(position,card);for(int i=0;i<512;i++)if(search.step())return search.landing();
        throw new AssertionError("Search exceeded budget");
    }
    private static BattleTactics.Unit tacticalUnit(long id,UUID controller,CardDefinition.Type type,BoardGeometry.Pose pose,int attack,int health,boolean ready,Set<String> tags){
        return new BattleTactics.Unit(id,controller,type,pose,attack,health>0?health:5,health>0?health:5,type==CardDefinition.Type.ITEM?5:0,type==CardDefinition.Type.ITEM?5:0,0,tags,ready,1,true,type==CardDefinition.Type.CREATURE,true,0,0,false);
    }
    private static BattleTactics.Position tacticalPosition(BattleTactics.Unit source,BattleTactics.Unit target){
        return new BattleTactics.Position(A,A,2,List.of(A,B),List.of(
                tacticalUnit(1,A,CardDefinition.Type.HERO,new BoardGeometry.Pose(-75,34,0),0,30,false,Set.of()),
                tacticalUnit(2,B,CardDefinition.Type.HERO,new BoardGeometry.Pose(75,-34,180),0,30,false,Set.of()),source,target),List.of());
    }
    private static class Host implements MobBattleAi.Host {
        final Battle battle;final UUID actor;final List<Request> requests=new ArrayList<>();final List<SceneProtocol.Command> motion=new ArrayList<>();
        Host(Battle battle,UUID actor){this.battle=battle;this.actor=actor;}
        public Battle.View view(){return battle.view(actor);}
        public Battle.AvailableActions availableActions(){return battle.availableActions(actor);}
        public Battle.BotAdvice botAdvice(){return battle.botAdvice(actor);}
        public BattleTactics.Position tacticalPosition(){return battle.tacticalPosition(actor);}
        public BattleTactics.Deployment tacticalDeployment(long card){return battle.tacticalDeployment(actor,card);}
        public void motion(SceneProtocol.Command command){motion.add(command);}
        public SceneProtocol.Lease lease(long card,UUID gesture){return new SceneProtocol.Lease(gesture,1);}
        public Ack submit(Request r){
            requests.add(r);
            var result=switch(r.action()){
                case PLAY->battle.play(actor,r.card(),r.revision(),r.pose());
                case REPOSITION->battle.reposition(actor,r.card(),r.revision(),r.pose());
                case SACRIFICE->battle.sacrifice(actor,r.card(),r.revision());
                case END_TURN->battle.endTurn(actor,r.revision());
                case MULLIGAN_KEEP->battle.mulligan(actor,false,r.revision());
                case CHOOSE->battle.choose(actor,r.choice(),r.revision(),r.selected(),r.cancel());
                default->throw new AssertionError("Unexpected AI action "+r.action());
            };
            equal(Battle.Status.APPLIED,result.status());return new Ack(r.request(),r.battle(),Result.APPLIED,result.revision(),result.reason());
        }
    }
}
