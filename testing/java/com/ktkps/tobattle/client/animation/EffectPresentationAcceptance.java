package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.client.*;
import com.ktkps.tobattle.client.render.CardMarkers;
import com.ktkps.tobattle.client.table.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;
import java.util.function.UnaryOperator;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

public final class EffectPresentationAcceptance {
    public static void run(Checks checks,BattleContent content,UnaryOperator<BattleProtocol.Message> wire,java.util.function.BiConsumer<ClientBattleState,BattleProtocol.Message> receive){
        checks.run("keyword text: shared color, phrase spans and whole-word matching",()->{
            var text=com.ktkps.tobattle.client.render.CardTextLayout.highlight("При розыгрыше: Страж. Стражник и страж.",Map.of("При розыгрыше","play","Страж","guard"));
            var marked=new ArrayList<String>();var ids=new ArrayList<String>();
            text.visit((style,part)->{if(style.getInsertion()!=null){marked.add(part);ids.add(style.getInsertion());equal(0xE6BC78,style.getColor().getValue());}return Optional.empty();},net.minecraft.network.chat.Style.EMPTY);
            equal(List.of("При розыгрыше","Страж","страж"),marked);equal(List.of("play","guard","guard"),ids);
            equal("При розыгрыше: Страж. Стражник и страж.",text.getString());
        });
        checks.run("presentation: visual metadata validates without executing rules",()->{
            equal(new EffectVisual(EffectVisual.Kind.WAVE,123),EffectVisual.from(Map.of("tobattle:visual",Map.of("kind","wave","color",123))));
            rejects(()->EffectVisual.from(Map.of("tobattle:visual",Map.of("kind","damage"))),"Unknown");
            rejects(()->EffectVisual.from(Map.of("tobattle:visual",Map.of("kind","wave","color",1.5))),"color");
            var badges=CardMarkers.layout(java.util.stream.IntStream.range(0,32).mapToObj(i->new Battle.Keyword("k"+i,"","❄","tobattle:sleeping","",0xFFFFFF,false)).toList());
            equal(32,badges.size());for(var badge:badges){var r=badge.bounds();check(r.x()>=104&&r.x()+r.width()<=140&&r.y()>=6&&r.y()+r.height()<=42,"Markers overflow artwork");}
        });
        for(String style:List.of("projectile","wave"))checks.run("presentation: "+style+" arrives before displayed damage in both recipients",()->{
            String id="test:visual_"+style;
            String lua="return {api_version=4,run=function(c) return api.perform('damage',{targets={{target=c.opponent_hero,amount=2}},data={['tobattle:visual']={kind='"+style+"',color=10279679}}},function() return api.finish() end) end}";
            // Use a public query instead of relying on a private opponent-hero context alias.
            lua=lua.replace("return api.perform('damage'","local target;for _,card in ipairs(c.objects) do if card.type=='hero' and card.controller~=c.actor then target=card.ref end end;return api.perform('damage'").replace("c.opponent_hero","target");
            if(style.equals("wave"))lua=lua.replace("targets={{target=target,amount=2}}","targets={{target=target,amount=2},{target=c.hero,amount=2}}");
            var pack=BattleFixture.withScript(content,id,lua);
            for(var viewer:List.of(A,B))try(var fixture=new BattleFixture(pack,id)){
                var model=new ClientBattleConnection().state();
                var baseline=wire.apply(new BattleProtocol.Message(1,viewer,fixture.view(viewer).id(),BattleProtocol.Kind.STATE,null,fixture.view(viewer),List.of(),null,true));receive.accept(model,baseline);
                var layout=new BattleLayout(1280,720);var movement=new TableMovement(baseline.battle(),viewer,model,ignored->{});
                var animator=new BattleAnimator(model,viewer,movement,new CardArrangement(model,viewer),sound->{});animator.accept(baseline);animator.arrange(layout,-1,0);
                long target=fixture.view(B).hero(),source=fixture.find(A,id,Battle.Zone.HAND);var identity=model.cards().get(source);
                int before=fixture.heroHealth(B);fixture.events.clear();fixture.play(A,id);long revision=fixture.battle.revision();
                equal(before-2,fixture.heroHealth(B));
                var facts=fixture.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList();
                var update=wire.apply(new BattleProtocol.Message(2,viewer,baseline.battle(),BattleProtocol.Kind.STATE,null,fixture.view(viewer),facts));
                var damage=update.facts().stream().filter(c->c.kind()==BattleChange.Kind.DAMAGE_APPLIED).findFirst().orElseThrow();
                equal(style.toUpperCase(Locale.ROOT),damage.health().visual().kind().name());
                receive.accept(model,update);animator.accept(update);boolean traveled=false,delayed=false,separateArrivals=false;long start=System.nanoTime();
                for(int tick=0;tick<160&&animator.busy();tick++){
                    animator.advance(layout,start+tick*20_000_000L);animator.arrange(layout,-1,.02);
                    separateArrivals|=animator.card(fixture.view(A).hero()).shown().visibleStats().health()!=animator.card(target).shown().visibleStats().health();
                    for(var flight:animator.effectFlights())if(!flight.arrived()&&flight.age()>0){traveled=true;delayed|=animator.card(target).shown().visibleStats().health()==before;}
                }
                if(style.equals("wave"))check(separateArrivals,"Wave hit all distances at once");
                check(traveled&&delayed&&!animator.busy(),"Travel or impact timing missing");equal(before-2,animator.card(target).shown().visibleStats().health());
                check(model.cards().get(source)==identity,"Effect replaced its source identity");equal(revision,fixture.battle.revision());
                animator.clear();check(animator.effectFlights().isEmpty(),"Flight survived reset");
            }
        });
    }
}
