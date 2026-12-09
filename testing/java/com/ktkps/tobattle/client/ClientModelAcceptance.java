package com.ktkps.tobattle.client;

import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

/** Two real client models fed only their independently serialized server projections. No GUI stubs. */
public final class ClientModelAcceptance {
    private static BattleProtocol.Message message(BattleFixture f, UUID viewer, long sequence) {
        return new BattleProtocol.Message(sequence, viewer, f.view(viewer).id(), BattleProtocol.Kind.STATE, null, f.view(viewer),
                f.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList());
    }
    private static BattleProtocol.Message wire(BattleProtocol.Message message) {
        var parts=BattlePayloads.encode(message);var bytes=new java.io.ByteArrayOutputStream();
        for(var part:parts)bytes.writeBytes(part.bytes());return BattlePayloads.decode(bytes.toByteArray());
    }
    public static void run(Checks c, BattleContent content) {
        com.ktkps.tobattle.client.animation.EffectPresentationAcceptance.run(c,content,ClientModelAcceptance::wire,ClientBattleState::apply);
        com.ktkps.tobattle.client.audio.BattleAudioAcceptance.run(c);
        com.ktkps.tobattle.client.animation.CreatureAudioAcceptance.run(c,content,ClientBattleState::apply);
        com.ktkps.tobattle.client.animation.EquipmentAnimationAcceptance.run(c,content,ClientBattleState::apply);
        com.ktkps.tobattle.client.animation.CardClashAcceptance.run(c,content,ClientBattleState::apply);
        c.run("surrender input: allowed during opening and animations, disabled after terminal outcome",()->{
            var deck=Collections.nCopies(20,"tobattle:basic_energy");var battle=new Battle(content,new com.ktkps.tobattle.scripting.LuaEffectRuntime(),new Battle.Participant(A,"tobattle_lab:hero",deck),new Battle.Participant(B,"tobattle_lab:hero",deck),12345);
            try{
                var connection=new ClientBattleConnection();var model=connection.state();model.apply(wire(new BattleProtocol.Message(1,A,battle.view(A).id(),BattleProtocol.Kind.STATE,null,battle.view(A),List.of(),null,true)));
                var movement=new com.ktkps.tobattle.client.table.TableMovement(battle.view(A).id(),A,model,ignored->{});var input=new com.ktkps.tobattle.client.table.BattleInteraction(connection,movement,A);
                check(input.canSurrender(),"Opening blocks surrender");input.animating(true);check(input.canSurrender(),"Animation blocks surrender");
                var result=battle.surrender(A,battle.revision());model.apply(wire(new BattleProtocol.Message(2,A,battle.view(A).id(),BattleProtocol.Kind.STATE,null,battle.view(A),result.events().stream().filter(e->e.viewers().contains(A)).map(e->e.projections().get(A)).toList())));
                check(!input.canSurrender(),"Terminal battle offers surrender again");
            }finally{battle.close();}
        });
        c.run("weapon widget: existing identity follows hero, picks and inspects equipment separately from hero in both views",()->{
            var definition=new CardDefinition("test:widget_weapon",CardDefinition.Type.ITEM,0,5,0,5,CardDefinition.Departure.DEFAULT,Set.of(),"Widget weapon","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);
            var definitions=new LinkedHashMap<>(content.cards());definitions.put(definition.id(),definition);
            var pack=new BattleContent(definitions,content.programs());
            try(var f=new BattleFixture(pack,definition.id(),definition.id())){
                long weapon=f.find(A,definition.id(),Battle.Zone.HAND);f.play(A,weapon);f.equip(A,weapon);
                long hero=f.view(A).hero();
                f.applied(f.battle.reposition(A,hero,f.battle.revision(),new BoardGeometry.Pose(0,0,37)));
                for(var viewer:List.of(A,B)){
                    var connection=new ClientBattleConnection();var model=connection.state();
                    var baseline=wire(new BattleProtocol.Message(1,viewer,f.view(viewer).id(),BattleProtocol.Kind.STATE,null,f.view(viewer),List.of(),null,true));model.apply(baseline);
                    var identity=model.cards().get(weapon);
                    var layout=new com.ktkps.tobattle.client.table.BattleLayout(1280,720);
                    var movement=new com.ktkps.tobattle.client.table.TableMovement(baseline.battle(),viewer,model,command->{});
                    var animator=new com.ktkps.tobattle.client.animation.BattleAnimator(model,viewer,movement,new com.ktkps.tobattle.client.animation.CardArrangement(model,viewer),cue->{});
                    var input=new com.ktkps.tobattle.client.table.BattleInteraction(connection,movement,viewer);input.resize(layout);
                    animator.accept(baseline);animator.arrange(layout,-1,1);
                    var builder=new com.ktkps.tobattle.client.table.BattleFrameBuilder();
                    var frame=builder.capture(model,animator,input,layout,0,0,true);
                    var widget=frame.card(weapon);var parent=frame.card(hero);
                    equal(hero,frame.equippedHero(weapon).id());
                    check(widget.width()<parent.width()/3&&Math.abs(widget.width()-widget.height())<.001,"Weapon is still a full table card");
                    equal(frame.drawOrder().indexOf(hero)+1,frame.drawOrder().indexOf(weapon));
                    equal(weapon,frame.pickObject(widget.x(),widget.y()));
                    var expected=com.ktkps.tobattle.client.table.WeaponAttachment.geometry(parent.geometry(),!viewer.equals(A));
                    check(Math.hypot(expected.x()-widget.x(),expected.y()-widget.y())<.01,"Widget does not follow rotated hero");
                    frame=builder.capture(model,animator,input,layout,widget.x(),widget.y(),true);input.frame(frame);
                    var inspection=new com.ktkps.tobattle.client.table.CardInspection();inspection.open(frame,weapon);
                    equal(weapon,inspection.card(frame).id());equal(weapon,frame.hoveredWeapon().id());
                    inspection.dismiss();
                    var heroFrame=builder.capture(model,animator,input,layout,parent.x(),parent.y(),true);
                    inspection.open(heroFrame,hero);equal(hero,inspection.card(heroFrame).id());
                    if(viewer.equals(A)){check(input.press(weapon,widget.x(),widget.y())&&input.held()==weapon,"Own equipment cannot be extracted");input.cancelGesture(false);}
                    else check(!input.press(weapon,widget.x(),widget.y()),"Enemy equipment can be extracted");
                    check(model.cards().get(weapon)==identity,"Widget replaced the weapon identity");
                    animator.clear();
                }
                var oldWeapon=f.card(A,weapon);
                long replacement=f.find(A,definition.id(),Battle.Zone.HAND);f.play(A,replacement);
                equal(hero,com.ktkps.tobattle.client.table.WeaponAttachment.hero(oldWeapon,f.view(A).cards()).id());
                equal(null,com.ktkps.tobattle.client.table.WeaponAttachment.hero(f.card(A,replacement),f.view(A).cards()));
            }
        });
        c.run("two client models: wire round trip preserves IDs through hand to board to hand",()->{
            try(var f=new BattleFixture(content,"tobattle_catalog:club","tobattle_catalog:return")) {
                var first=new ClientBattleState();var second=new ClientBattleState();
                first.apply(wire(message(f,A,1)));second.apply(wire(message(f,B,1)));
                long id=f.find(A,"tobattle_catalog:club",Battle.Zone.HAND);
                var own=first.cards().get(id);var opponent=second.cards().get(id);
                equal(null,opponent.confirmed().face());f.play(A,"tobattle_catalog:club");
                first.apply(wire(message(f,A,2)));second.apply(wire(message(f,B,2)));f.events.clear();
                check(own==first.cards().get(id),"Own card identity replaced on play");check(opponent==second.cards().get(id),"Opponent card identity replaced on play");
                equal(Battle.Zone.PLAY_AREA,own.confirmed().zone());equal("Наглый клубок",opponent.confirmed().face().name());
                f.play(A,"tobattle_catalog:return",id);first.apply(wire(message(f,A,3)));second.apply(wire(message(f,B,3)));
                check(own==first.cards().get(id),"Own identity replaced on return");check(opponent==second.cards().get(id),"Opponent identity replaced on return");
                equal(Battle.Zone.HAND,opponent.confirmed().zone());equal(null,opponent.confirmed().face());
            }
        });
        c.run("two client models: concealed board and reveal use one object without prior face leak",()->{
            try(var f=new BattleFixture(content,"tobattle_lab:conversion","tobattle_catalog:heal")) {
                var first=new ClientBattleState();var second=new ClientBattleState();first.apply(wire(message(f,A,1)));second.apply(wire(message(f,B,1)));
                long id=f.find(A,"tobattle_lab:conversion",Battle.Zone.HAND);var original=second.cards().get(id);f.play(A,"tobattle_lab:conversion");
                var hidden=message(f,B,2);var raw=new String(BattlePayloads.encode(hidden).getFirst().bytes(),java.nio.charset.StandardCharsets.UTF_8);
                check(!raw.contains("tobattle_lab:conversion")&&!raw.contains("Тёмная помощь"),"Concealed definition leaked into packet");
                first.apply(wire(message(f,A,2)));second.apply(wire(hidden));equal(null,original.confirmed().face());
                f.events.clear();f.play(A,"tobattle_catalog:heal",f.view(A).hero());first.apply(wire(message(f,A,3)));second.apply(wire(message(f,B,3)));
                check(original==second.cards().get(id),"Reveal replaced object");check(original.confirmed().face()!=null,"Reveal not delivered");equal(36,f.heroHealth(A));
            }
        });
        c.run("client reconciliation: duplicate publication ignored and revision regression rejected",()->{
            try(var f=new BattleFixture(content,"tobattle_catalog:energy")) {
                var client=new ClientBattleState();var initial=message(f,A,1);check(client.apply(wire(initial)),"Initial snapshot rejected");
                f.play(A,"tobattle_catalog:energy");var update=message(f,A,2);client.apply(wire(update));var object=client.cards().get(f.view(A).hero());
                equal(false,client.apply(wire(update)));check(object==client.cards().get(f.view(A).hero()),"Duplicate substituted object");
                rejects(()->client.apply(new BattleProtocol.Message(3,A,initial.battle(),BattleProtocol.Kind.STATE,null,initial.snapshot(),List.of())),"regressed");
            }
        });
        c.run("client WAITING: confirmed choice disappears after resolution",()->{
            var pack=withScript(content,"test:client_wait","return function(c) return api.perform('choose',{options={c.hero}},function(r) return api.finish() end) end");
            try(var f=new BattleFixture(pack,"test:client_wait")) {
                var client=new ClientBattleState();client.apply(wire(message(f,A,1)));
                f.applied(f.battle.play(A,f.find(A,"test:client_wait",Battle.Zone.HAND),f.battle.revision()));client.apply(wire(message(f,A,2)));
                check(client.view().choice()!=null,"Choice was not delivered");f.resolveChoices();client.apply(wire(message(f,A,3)));equal(null,client.view().choice());
            }
        });
        c.run("client damage: one magical hit updates four sides with one number and one sound after wire round trip",()->{
            var pack=withScript(content,"test:all_side_hit","return function(c) for _,card in ipairs(c.objects) do if card.zone=='play_area' and card.type=='creature' then return api.perform('damage',{targets={{target=card.ref,amount=2}}},function(r) return api.finish() end) end end return api.finish() end");
            var cards=new LinkedHashMap<>(pack.cards());cards.put("test:sturdy",new CardDefinition("test:sturdy",CardDefinition.Type.CREATURE,0,3,8,0,CardDefinition.Departure.DEFAULT,Set.of(),"Sturdy","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true));
            pack=new BattleContent(cards,pack.programs());
            try(var f=new BattleFixture(pack,"test:sturdy","test:all_side_hit")){
                f.play(A,"test:sturdy");long id=f.find(A,"test:sturdy",Battle.Zone.PLAY_AREA);
                var clients=new ArrayList<ClientBattleState>();var animators=new ArrayList<com.ktkps.tobattle.client.animation.BattleAnimator>();
                var sounds=new ArrayList<List<com.ktkps.tobattle.client.audio.BattleAudio.Cue>>();
                for(var viewer:List.of(A,B)){
                    var client=new ClientBattleState();var baseline=wire(new BattleProtocol.Message(1,viewer,f.view(viewer).id(),BattleProtocol.Kind.STATE,null,f.view(viewer),List.of(),null,true));client.apply(baseline);
                    var cues=new ArrayList<com.ktkps.tobattle.client.audio.BattleAudio.Cue>();
                    var movement=new com.ktkps.tobattle.client.table.TableMovement(baseline.battle(),viewer,client,command->{});
                    var animator=new com.ktkps.tobattle.client.animation.BattleAnimator(client,viewer,movement,new com.ktkps.tobattle.client.animation.CardArrangement(client,viewer),sound->cues.add(sound.cue()));
                    animator.accept(baseline);clients.add(client);animators.add(animator);sounds.add(cues);
                }
                f.events.clear();f.play(A,"test:all_side_hit");
                for(int index=0;index<2;index++){
                    var viewer=index==0?A:B;
                    var hits=f.events.stream().filter(e->e.kind()==BattleChange.Kind.DAMAGE_APPLIED&&e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList();equal(1,hits.size());
                    var update=wire(new BattleProtocol.Message(2,viewer,f.view(viewer).id(),BattleProtocol.Kind.STATE,null,f.view(viewer),hits));
                    var client=clients.get(index);var animator=animators.get(index);client.apply(update);animator.accept(update);animator.advance(new com.ktkps.tobattle.client.table.BattleLayout(2560,1440));
                    equal(1,animator.impacts().size());equal(2,animator.impacts().getFirst().amount());
                    equal(1L,sounds.get(index).stream().filter(cue->cue==com.ktkps.tobattle.client.audio.BattleAudio.Cue.DAMAGE).count());
                    equal(6,client.cards().get(id).displayed().visibleStats().health());
                    var transition=animator.card(id).transition;
                    equal(com.ktkps.tobattle.client.animation.CardStateTransition.Kind.DAMAGE,transition.kind());
                    animator.clear();
                }
            }
        });
        c.run("wire: command codec round trip includes typed choice and ordered indices",()->{
            var request=new BattleProtocol.Request(UUID.randomUUID(),UUID.randomUUID(),17,BattleProtocol.Action.CHOOSE,0,null,UUID.randomUUID(),List.of(2,0),false);
            var buffer=new FriendlyByteBuf(Unpooled.buffer());try {
                BattlePayloads.Command.CODEC.encode(buffer,new BattlePayloads.Command(request));equal(request,BattlePayloads.Command.CODEC.decode(buffer).value());equal(0,buffer.readableBytes());
            }finally{buffer.release();}
        });
        c.run("wire: malformed choice shape and oversized part rejected",()->{
            rejects(()->new BattleProtocol.Request(UUID.randomUUID(),UUID.randomUUID(),0,BattleProtocol.Action.PLAY,1,null,UUID.randomUUID(),List.of(0),false),"Invalid choice response");
            rejects(()->new BattlePayloads.Part(UUID.randomUUID(),0,1,new byte[BattlePayloads.PART_BYTES+1]),"Invalid snapshot part");
        });
    }
}
