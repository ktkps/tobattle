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
                f.events.stream().filter(e->e.viewers().contains(viewer)).map(e->new BattleProtocol.Fact(e.name(),e.values(),e.card())).toList());
    }
    private static BattleProtocol.Message wire(BattleProtocol.Message message) {
        var parts=BattlePayloads.encode(message);var bytes=new java.io.ByteArrayOutputStream();
        for(var part:parts)bytes.writeBytes(part.bytes());return BattlePayloads.decode(bytes.toByteArray());
    }
    private static void settle(ClientBattleState state) {long now=System.nanoTime();for(int i=0;i<40;i++)state.animator().advance(now+i*1_000_000_000L);}
    public static void run(Checks c, BattleContent content) {
        c.run("two client models: wire round trip preserves IDs through hand to board to hand",()->{
            try(var f=new BattleFixture(content,"tobattle_catalog:club","tobattle_catalog:return")) {
                var first=new ClientBattleState();var second=new ClientBattleState();
                first.apply(wire(message(f,A,1)));second.apply(wire(message(f,B,1)));
                long id=f.find(A,"tobattle_catalog:club",Battle.Zone.HAND);
                var own=first.cards().get(id);var opponent=second.cards().get(id);
                equal(null,opponent.confirmed().face());f.play(A,"tobattle_catalog:club");
                first.apply(wire(message(f,A,2)));second.apply(wire(message(f,B,2)));settle(first);settle(second);f.events.clear();
                check(own==first.cards().get(id),"Own card identity replaced on play");check(opponent==second.cards().get(id),"Opponent card identity replaced on play");
                equal(Battle.Zone.PLAY_AREA,own.confirmed().zone());equal("Наглый клубок",opponent.confirmed().face().name());
                f.play(A,"tobattle_catalog:return",id);first.apply(wire(message(f,A,3)));second.apply(wire(message(f,B,3)));settle(first);settle(second);
                check(own==first.cards().get(id),"Own identity replaced on return");check(opponent==second.cards().get(id),"Opponent identity replaced on return");
                equal(Battle.Zone.HAND,opponent.confirmed().zone());equal(null,opponent.confirmed().face());equal(null,opponent.shown().face());
            }
        });
        c.run("two client models: concealed board and reveal use one object without prior face leak",()->{
            try(var f=new BattleFixture(content,"tobattle_lab:conversion","tobattle_catalog:heal")) {
                var first=new ClientBattleState();var second=new ClientBattleState();first.apply(wire(message(f,A,1)));second.apply(wire(message(f,B,1)));
                long id=f.find(A,"tobattle_lab:conversion",Battle.Zone.HAND);var original=second.cards().get(id);f.play(A,"tobattle_lab:conversion");
                var hidden=message(f,B,2);var raw=new String(BattlePayloads.encode(hidden).getFirst().bytes(),java.nio.charset.StandardCharsets.UTF_8);
                check(!raw.contains("tobattle_lab:conversion")&&!raw.contains("Тёмная помощь"),"Concealed definition leaked into packet");
                first.apply(wire(message(f,A,2)));second.apply(wire(hidden));settle(first);settle(second);equal(null,original.shown().face());
                f.events.clear();f.play(A,"tobattle_catalog:heal",f.view(A).hero());first.apply(wire(message(f,A,3)));second.apply(wire(message(f,B,3)));settle(first);settle(second);
                check(original==second.cards().get(id),"Reveal replaced object");check(original.shown().face()!=null,"Reveal not presented");equal(34,f.heroHealth(A));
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
        c.run("client WAITING: gesture clears and choice selection expires with token",()->{
            var pack=withScript(content,"test:client_wait","return function(c) return api.perform('choose',{options={c.hero}},function(r) return api.finish() end) end");
            try(var f=new BattleFixture(pack,"test:client_wait")) {
                var client=new ClientBattleState();client.apply(wire(message(f,A,1)));client.gesture.phase=TableGesture.Phase.HAND;
                f.applied(f.battle.play(A,f.find(A,"test:client_wait",Battle.Zone.HAND),0));client.apply(wire(message(f,A,2)));
                equal(TableGesture.Phase.NONE,client.gesture.phase);client.choiceSelection.add(0);f.resolveChoices();client.apply(wire(message(f,A,3)));equal(List.of(),client.choiceSelection);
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
