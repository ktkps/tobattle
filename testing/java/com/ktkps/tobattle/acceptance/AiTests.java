package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.ai.MobBattleAi;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BattleProtocol.*;
import com.ktkps.tobattle.network.SceneProtocol;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

final class AiTests {
    static void run(Checks checks,BattleContent content){
        checks.run("AI: legal commands play through kernel and end turn",()->{
            try(var fixture=new BattleFixture(content,"tobattle:angry_pig")){
                var host=new Host(fixture.battle,A);var ai=new MobBattleAi(A,fixture.view(A).id(),host);
                for(int tick=0;tick<600&&fixture.view(A).activePlayer().equals(A);tick++)ai.tick(tick);
                equal(B,fixture.view(A).activePlayer());
                check(host.requests.stream().anyMatch(r->r.action()==Action.PLAY),"No cards played");
                check(host.requests.stream().allMatch(r->r.revision()>=0),"Invalid revision");
                check(fixture.view(A).stage()!=Battle.Stage.FAULTED,"AI faulted battle");
                equal(Battle.AvailableActions.EMPTY,fixture.battle.availableActions(A));
            }
        });
        checks.run("AI: buildings use hero row and central shared row for both seats",()->{
            try(var fixture=new BattleFixture(content)){
                for(var actor:List.of(A,B)){
                    var view=fixture.view(actor);var hero=view.cards().stream().filter(c->c.id()==view.hero()).findFirst().orElseThrow();
                    var stats=new Battle.Stats(CardDefinition.Type.BUILDING,0,1,1,0,false,false,0,false,false);
                    var card=new Battle.CardView(999,actor,Battle.Zone.HAND,"test:building",stats,hero.pose(),new Battle.Face("","",0),null,0,null);
                    var personal=MobBattleAi.placement(view,card,new Battle.AvailableActions(List.of(999L),List.of(),Map.of(999L,Battle.BuildingSlot.PERSONAL)));
                    var shared=MobBattleAi.placement(view,card,new Battle.AvailableActions(List.of(999L),List.of(),Map.of(999L,Battle.BuildingSlot.SHARED)));
                    equal(hero.pose().y(),personal.y());equal(0.0,shared.y());check(shared.x()<personal.x(),"Shared building must be further left");
                }
            }
        });
        checks.run("AI: burn visibly lifts and never throws behind either hand",()->{
            for(var actor:List.of(A,B))try(var fixture=new BattleFixture(content)){
                if(actor.equals(B))fixture.end();
                var host=new Host(fixture.battle,actor){@Override public Battle.AvailableActions availableActions(){var actual=super.availableActions();return new Battle.AvailableActions(List.of(),actual.sacrifices(),Map.of());}};
                var ai=new MobBattleAi(actor,fixture.view(actor).id(),host);
                for(int tick=0;tick<=100 && host.requests.stream().noneMatch(r->r.action()==Action.SACRIFICE);tick++)ai.tick(tick);
                var release=host.motion.stream().filter(c->c.operation()==SceneProtocol.Operation.RELEASE).findFirst().orElseThrow();
                int side=actor.equals(A)?1:-1;
                check(side*release.state().vy()<=0,"Burn thrown behind own hand");
                check(host.motion.stream().anyMatch(c->c.operation()==SceneProtocol.Operation.SAMPLE&&Math.abs(c.state().pose().y())<10),"No visible lift");
                var burn=host.requests.stream().filter(r->r.action()==Action.SACRIFICE).findFirst().orElseThrow();
                equal(release.gesture(),burn.lease().gesture());equal(null,burn.pose());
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
    private static class Host implements MobBattleAi.Host {
        final Battle battle;final UUID actor;final List<Request> requests=new ArrayList<>();final List<SceneProtocol.Command> motion=new ArrayList<>();
        Host(Battle battle,UUID actor){this.battle=battle;this.actor=actor;}
        public Battle.View view(){return battle.view(actor);}
        public Battle.AvailableActions availableActions(){return battle.availableActions(actor);}
        public void motion(SceneProtocol.Command command){motion.add(command);}
        public SceneProtocol.Lease lease(long card,UUID gesture){return new SceneProtocol.Lease(gesture,1);}
        public Ack submit(Request r){
            requests.add(r);
            var result=switch(r.action()){
                case PLAY->battle.play(actor,r.card(),r.revision(),r.pose());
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
