package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.client.*;
import com.ktkps.tobattle.client.audio.*;
import com.ktkps.tobattle.client.table.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

public final class CreatureAudioAcceptance {
    public static void run(Checks checks,BattleContent content,java.util.function.BiConsumer<ClientBattleState,BattleProtocol.Message> receive){
        checks.run("creature audio: voice starts at landing, uses revealed art and never repeats on reposition",()->{
            var creature=new CardDefinition("test:voiced_pig",CardDefinition.Type.CREATURE,0,2,5,0,CardDefinition.Departure.DEFAULT,Set.of(),"Pig","",Map.of(),Map.of(),Map.of("tobattle:appearance",Map.of("entity","minecraft:pig")),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);
            var definitions=new LinkedHashMap<>(content.cards());definitions.put(creature.id(),creature);var pack=new BattleContent(definitions,content.programs());
            for(var viewer:List.of(A,B))try(var f=new BattleFixture(pack,creature.id(),"tobattle_catalog:bolt")){
                long id=f.find(A,creature.id(),Battle.Zone.HAND);
                var model=new ClientBattleState();var layout=new BattleLayout(1280,720);
                var baseline=new BattleProtocol.Message(1,viewer,f.view(viewer).id(),BattleProtocol.Kind.STATE,null,f.view(viewer),List.of(),null,true);receive.accept(model,baseline);
                var movement=new TableMovement(baseline.battle(),viewer,model,ignored->{});var sounds=new ArrayList<BattleSound>();
                var animator=new BattleAnimator(model,viewer,movement,new CardArrangement(model,viewer),sounds::add);animator.accept(baseline);animator.arrange(layout,-1,0);
                f.events.clear();f.play(A,id);
                var update=new BattleProtocol.Message(2,viewer,baseline.battle(),BattleProtocol.Kind.STATE,null,f.view(viewer),f.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList());
                receive.accept(model,update);animator.accept(update);long start=System.nanoTime();boolean flew=false;
                for(int tick=0;tick<120&&animator.busy();tick++){
                    animator.advance(layout,start+tick*25_000_000L);animator.arrange(layout,-1,.025);
                    if(animator.card(id).inFlight){flew=true;check(sounds.stream().noneMatch(s->s.cue()==BattleAudio.Cue.CREATURE),"Voice played before landing");}
                }
                check(flew&&!animator.busy(),"Creature landing was not animated");
                var voices=sounds.stream().filter(s->s.cue()==BattleAudio.Cue.CREATURE).toList();equal(1,voices.size());equal("minecraft:pig",voices.getFirst().card().face().art().entity());
                var moved=f.battle.reposition(A,id,f.battle.revision(),new BoardGeometry.Pose(20,0,0));
                var reposition=new BattleProtocol.Message(3,viewer,baseline.battle(),BattleProtocol.Kind.STATE,null,f.view(viewer),moved.events().stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList());
                receive.accept(model,reposition);animator.accept(reposition);
                for(int tick=120;tick<240&&animator.busy();tick++)animator.advance(layout,start+tick*25_000_000L);
                equal(1L,sounds.stream().filter(s->s.cue()==BattleAudio.Cue.CREATURE).count());
                f.events.clear();f.play(A,"tobattle_catalog:bolt",id);
                var death=new BattleProtocol.Message(4,viewer,baseline.battle(),BattleProtocol.Kind.STATE,null,f.view(viewer),f.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList());
                receive.accept(model,death);animator.accept(death);
                for(int tick=240;tick<500&&animator.busy();tick++){animator.advance(layout,start+tick*25_000_000L);animator.arrange(layout,-1,.025);}
                var deaths=sounds.stream().filter(s->s.cue()==BattleAudio.Cue.DEATH).toList();equal(1,deaths.size());equal("minecraft:pig",deaths.getFirst().card().face().art().entity());
                check(sounds.stream().noneMatch(s->s.cue()==BattleAudio.Cue.DESTROY),"Creature played an item-break sound");animator.clear();
            }
        });
    }
}
