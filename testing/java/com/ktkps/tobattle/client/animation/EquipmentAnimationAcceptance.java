package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.client.*;
import com.ktkps.tobattle.client.table.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

/** Drive the real event animation clock, including replacement, in both recipient views. */
public final class EquipmentAnimationAcceptance {
    public static void run(Checks checks,BattleContent content,java.util.function.BiConsumer<ClientBattleState,BattleProtocol.Message> receive){
        checks.run("history: opening readiness creates no fake hero actions and publications cannot outrun presentation",()->{
            var deck=Collections.nCopies(20,"tobattle:basic_energy");
            var battle=new Battle(content,new com.ktkps.tobattle.scripting.LuaEffectRuntime(),new Battle.Participant(A,"tobattle_lab:hero",deck),new Battle.Participant(B,"tobattle_lab:hero",deck),12345);try{
                var model=new ClientBattleState();var baseline=new BattleProtocol.Message(1,A,battle.view(A).id(),BattleProtocol.Kind.STATE,null,battle.view(A),List.of(),null,true);receive.accept(model,baseline);
                var layout=new com.ktkps.tobattle.client.table.BattleLayout(1280,720);var movement=new com.ktkps.tobattle.client.table.TableMovement(baseline.battle(),A,model,ignored->{});
                var animator=new com.ktkps.tobattle.client.animation.BattleAnimator(model,A,movement,new com.ktkps.tobattle.client.animation.CardArrangement(model,A),sound->{});animator.accept(baseline);
                var events=new ArrayList<Battle.Event>();events.addAll(battle.mulligan(A,false,battle.revision()).events());events.addAll(battle.mulligan(B,false,battle.revision()).events());
                var opening=new BattleProtocol.Message(2,A,baseline.battle(),BattleProtocol.Kind.STATE,null,battle.view(A),events.stream().filter(e->e.viewers().contains(A)).map(e->e.projections().get(A)).toList());receive.accept(model,opening);animator.accept(opening);
                check(model.history().entries().isEmpty(),"Opening history is visible ahead of the animation");
                long start=System.nanoTime();for(int tick=0;tick<240&&animator.busy();tick++){animator.advance(layout,start+tick*50_000_000L);animator.arrange(layout,-1,.05);}
                check(model.history().entries().isEmpty(),"Readiness refresh produced fake hero actions");
                long card=battle.availableActions(A).plays().getFirst();var played=battle.play(A,card,battle.revision());
                var play=new BattleProtocol.Message(3,A,baseline.battle(),BattleProtocol.Kind.STATE,null,battle.view(A),played.events().stream().filter(e->e.viewers().contains(A)).map(e->e.projections().get(A)).toList());receive.accept(model,play);
                check(model.history().entries().isEmpty(),"Play appeared in history before presentation");animator.accept(play);
                start=System.nanoTime();for(int tick=0;tick<240&&animator.busy();tick++){animator.advance(layout,start+tick*50_000_000L);animator.arrange(layout,-1,.05);}
                check(model.history().entries().stream().anyMatch(e->e.action().equals("PLAY")&&e.source().id()==card),"Presented play missing from history");animator.clear();
            }finally{battle.close();}
        });
        checks.run("equipment: breaking a weapon clears the hero at the wear animation, for both viewers",()->{
            var definition=new CardDefinition("test:fragile_weapon",CardDefinition.Type.ITEM,0,2,0,1,CardDefinition.Departure.DEFAULT,Set.of(),"Fragile weapon","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);
            var definitions=new LinkedHashMap<>(content.cards());definitions.put(definition.id(),definition);var pack=new BattleContent(definitions,content.programs());
            for(var viewer:List.of(A,B))try(var fixture=new BattleFixture(pack,definition.id())){
                long weapon=fixture.find(A,definition.id(),Battle.Zone.HAND),hero=fixture.view(A).hero();fixture.play(A,weapon);fixture.equip(A,weapon);fixture.events.clear();
                var model=new ClientBattleState();var baseline=new BattleProtocol.Message(1,viewer,fixture.view(viewer).id(),BattleProtocol.Kind.STATE,null,fixture.view(viewer),List.of(),null,true);receive.accept(model,baseline);
                var layout=new BattleLayout(1280,720);var movement=new TableMovement(baseline.battle(),viewer,model,ignored->{});
                var animator=new BattleAnimator(model,viewer,movement,new CardArrangement(model,viewer),sound->{});animator.accept(baseline);animator.arrange(layout,-1,0);
                fixture.end();check(fixture.view(viewer).cards().stream().noneMatch(c->c.id()==weapon),"Broken weapon remained on the table");
                var facts=fixture.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList();
                check(facts.stream().anyMatch(c->c.cause().equals("EQUIPMENT_UPDATED")&&c.card().id()==hero&&c.card().after().visibleStats().weapon()==0),"Hero unequip projection missing");
                var update=new BattleProtocol.Message(2,viewer,baseline.battle(),BattleProtocol.Kind.STATE,null,fixture.view(viewer),facts);receive.accept(model,update);animator.accept(update);
                boolean sawBroken=false;long start=System.nanoTime();
                for(int tick=0;tick<240&&animator.busy();tick++){
                    animator.advance(layout,start+tick*25_000_000L);animator.arrange(layout,-1,.025);
                    var shown=animator.card(weapon).shown();
                    if(animator.card(weapon).retired||shown==null||shown.visibleStats()!=null&&shown.visibleStats().durability()==0){
                        var stats=animator.card(hero).shown().visibleStats();equal(0L,stats.weapon());equal(0,stats.attack());equal(0,stats.durability());sawBroken=true;
                    }
                }
                check(sawBroken&&!animator.busy(),"Weapon break presentation did not finish");animator.clear();
            }
        });
        checks.run("equipment: explicit drop into socket and manual swap preserve both item identities",()->{
            var definition=new CardDefinition("test:absorb_weapon",CardDefinition.Type.ITEM,0,5,0,5,CardDefinition.Departure.DEFAULT,Set.of(),"Absorbed weapon","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);
            var definitions=new LinkedHashMap<>(content.cards());definitions.put(definition.id(),definition);
            var building=new CardDefinition("test:absorb_building",CardDefinition.Type.STRUCTURE,0,0,10,0,CardDefinition.Departure.DEFAULT,Set.of(),"Absorbed building","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);
            definitions.put(building.id(),building);
            var pack=new BattleContent(definitions,content.programs());
            for(var viewer:List.of(A,B))try(var fixture=new BattleFixture(pack,definition.id(),definition.id(),building.id(),building.id())){
                var connection=new ClientBattleConnection();var model=connection.state();
                var baseline=new BattleProtocol.Message(1,viewer,fixture.view(viewer).id(),BattleProtocol.Kind.STATE,null,fixture.view(viewer),List.of(),null,true);
                receive.accept(model,baseline);
                var layout=new BattleLayout(1280,720);
                var movement=new TableMovement(baseline.battle(),viewer,model,ignored->{});
                var sounds=new ArrayList<com.ktkps.tobattle.client.audio.BattleAudio.Cue>();
                var animator=new BattleAnimator(model,viewer,movement,new CardArrangement(model,viewer),sound->sounds.add(sound.cue()));
                var input=new BattleInteraction(connection,movement,viewer);input.resize(layout);
                animator.accept(baseline);animator.arrange(layout,-1,0);
                long hero=fixture.view(A).hero();long previous=0;
                for(int equip=0;equip<2;equip++){
                    fixture.events.clear();
                    long weapon=fixture.find(A,definition.id(),Battle.Zone.HAND);var identity=model.cards().get(weapon);
                    fixture.play(A,weapon);
                    if(previous!=0)fixture.applied(fixture.battle.reposition(A,previous,fixture.battle.revision(),new BoardGeometry.Pose(0,20,0)));
                    fixture.equip(A,weapon);
                    var facts=fixture.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList();
                    var update=new BattleProtocol.Message(equip+2,viewer,baseline.battle(),BattleProtocol.Kind.STATE,null,fixture.view(viewer),facts);
                    receive.accept(model,update);animator.accept(update);
                    long start=System.nanoTime();boolean shrank=false,pulsed=false;
                    for(int tick=0;tick<160&&animator.busy();tick++){
                        animator.advance(layout,start+tick*50_000_000L);animator.arrange(layout,-1,.05);
                        var source=animator.card(weapon);var target=animator.card(hero);
                        shrank|=source.inFlight&&source.scale<.8f;
                        pulsed|=target.equipmentPulse>.1f;
                        check(Math.abs(target.scale-1)<.0001,"Equipment scaled the whole hero");
                    }
                    check(shrank&&pulsed&&!animator.busy(),"Equipment did not finish its absorption and socket pulse");
                    check(model.cards().get(weapon)==identity&&!animator.card(weapon).retired,"Absorption retired or replaced the weapon");
                    check(animator.card(hero).equipmentPulse==0,"Socket pulse leaked past completion");
                    check(model.history().entries().stream().noneMatch(entry->entry.action().equals("CHANGE")),"Equip or unequip spammed the news feed");
                    var frame=new BattleFrameBuilder().capture(model,animator,input,layout,0,0,true);
                    equal(hero,frame.equippedHero(weapon).id());
                    if(previous!=0)equal(null,frame.equippedHero(previous));
                    equal((long)equip+1,sounds.stream().filter(cue->cue==com.ktkps.tobattle.client.audio.BattleAudio.Cue.EQUIP).count());
                    check(sounds.stream().noneMatch(cue->cue==com.ktkps.tobattle.client.audio.BattleAudio.Cue.BOOST),"Equipment emitted duplicate stat boosts");
                    previous=weapon;
                }
                fixture.events.clear();fixture.play(A,building.id());
                long buildingId=fixture.find(A,building.id(),Battle.Zone.PLAY_AREA);
                var buildingBaseline=new BattleProtocol.Message(4,viewer,baseline.battle(),BattleProtocol.Kind.STATE,null,fixture.view(viewer),List.of(),null,true);
                receive.accept(model,buildingBaseline);animator.accept(buildingBaseline);animator.arrange(layout,-1,0);
                long copy=fixture.find(A,building.id(),Battle.Zone.HAND);fixture.events.clear();fixture.play(A,copy);
                var upgrade=new BattleProtocol.Message(5,viewer,baseline.battle(),BattleProtocol.Kind.STATE,null,fixture.view(viewer),
                        fixture.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList());
                receive.accept(model,upgrade);animator.accept(upgrade);
                boolean buildingPulse=false;long start=System.nanoTime();
                for(int tick=0;tick<200&&animator.busy();tick++){
                    animator.advance(layout,start+tick*50_000_000L);animator.arrange(layout,-1,.05);
                    buildingPulse|=animator.card(buildingId).scale>1.01f;
                }
                check(buildingPulse&&!animator.busy()&&animator.card(copy).retired,"Shared absorption changed building upgrade behavior");
                fixture.applied(fixture.battle.reposition(A,previous,fixture.battle.revision(),new BoardGeometry.Pose(0,20,0)));fixture.events.clear();
                fixture.applied(fixture.battle.endTurn(A,fixture.battle.revision(),Map.of(previous,fixture.card(A,hero).pose())));
                var history=new BattleHistory();fixture.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).forEach(history::accept);
                check(history.entries().stream().anyMatch(entry->entry.action().equals("ATTACK")),"Equip during turn freeze hid the following attack");
                check(history.entries().stream().noneMatch(entry->entry.action().equals("CHANGE")),"Frozen equipment polluted the feed");
                animator.clear();
            }
        });
    }
}
