package com.ktkps.tobattle.server;

import com.ktkps.tobattle.booster.*;
import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BoosterOpeningNetwork;
import com.google.gson.Gson;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import java.util.function.Supplier;

/** Server-thread opening transaction. Inventory, collection and receipt share player persistence. */
public final class BoosterOpenings{
    private static final Gson JSON=new Gson();
    public static final com.mojang.serialization.Codec<BoosterOpening.Ledger> LEDGER_CODEC=net.minecraft.nbt.CompoundTag.CODEC.xmap(tag->{
        if(tag.getInt("schema")!=1)throw new IllegalArgumentException("Unsupported booster receipt schema");
        var parts=tag.getList("parts",net.minecraft.nbt.Tag.TAG_STRING);if(parts.size()>64)throw new IllegalArgumentException("Booster receipt data too large");
        var text=new StringBuilder();for(int i=0;i<parts.size();i++){String part=parts.getString(i);if(part.length()>12000)throw new IllegalArgumentException("Invalid receipt fragment");text.append(part);}
        return JSON.fromJson(text.toString(),BoosterOpening.Ledger.class);
    },ledger->{
        var tag=new net.minecraft.nbt.CompoundTag();tag.putInt("schema",1);var parts=new net.minecraft.nbt.ListTag();String text=JSON.toJson(ledger);
        for(int start=0;start<text.length();){int end=Math.min(text.length(),start+12000);if(end<text.length()&&Character.isHighSurrogate(text.charAt(end-1)))end--;parts.add(net.minecraft.nbt.StringTag.valueOf(text.substring(start,end)));start=end;}
        tag.put("parts",parts);return tag;
    });
    private static final DeferredRegister<AttachmentType<?>> TYPES=DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES,"tobattle");
    public static final Supplier<AttachmentType<BoosterOpening.Ledger>> RECEIPTS=TYPES.register("booster_receipts",()->AttachmentType.builder(()->BoosterOpening.Ledger.EMPTY).serialize(LEDGER_CODEC).copyOnDeath().build());
    private record Session(UUID token,UUID item,InteractionHand hand,String definition,MinecraftBoosters.Catalog catalog,CollectionContent content,long expires){}
    private static final Map<MinecraftServer,Map<UUID,Session>> SESSIONS=new IdentityHashMap<>();
    private static final Map<MinecraftServer,Map<UUID,Integer>> REQUESTS=new IdentityHashMap<>();
    private BoosterOpenings(){}
    public static void register(net.neoforged.bus.api.IEventBus bus){TYPES.register(bus);}
    public static void begin(ServerPlayer player,InteractionHand hand){var prepared=prepare(player,hand);if(prepared!=null)PacketDistributor.sendToPlayer(player,new BoosterOpeningNetwork.Start(prepared));}
    public static BoosterOpeningNetwork.Begin prepare(ServerPlayer player,InteractionHand hand){
        if(!player.isAlive()||BattleSessions.contains(player))return null;
        var stack=player.getItemInHand(hand);if(!stack.is(BoosterItems.BOOSTER.get())||stack.getCount()!=1)return null;
        try{
            var catalog=BoosterService.catalog(player.server);String id=BoosterItems.definition(stack);
            if(!catalog.definitions().containsKey(id)){player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("booster.tobattle.error.unknown"));return null;}
            var content=ServerContent.current(player.server).collection();
            UUID item=stack.get(BoosterItems.INSTANCE.get());if(item==null){item=UUID.randomUUID();stack.set(BoosterItems.INSTANCE.get(),item);}
            var sessions=SESSIONS.computeIfAbsent(player.server,s->new HashMap<>());var session=sessions.get(player.getUUID());
            if(session==null||!session.item.equals(item)||session.hand!=hand||!session.definition.equals(id)||session.expires<player.server.getTickCount()||session.content!=content){
                session=new Session(UUID.randomUUID(),item,hand,id,catalog,content,player.server.getTickCount()+6000L);sessions.put(player.getUUID(),session);
            }
            return new BoosterOpeningNetwork.Begin(session.token,id);
        }catch(IllegalArgumentException error){player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("booster.tobattle.error.content"));com.mojang.logging.LogUtils.getLogger().warn("Cannot prepare booster",error);return null;}
    }
    public static BoosterOpeningNetwork.Reply open(ServerPlayer player,UUID token){
        var prior=player.getData(RECEIPTS.get()).find(token);if(prior!=null)return new BoosterOpeningNetwork.Reply(token,prior,"");
        var sessions=SESSIONS.get(player.server);var session=sessions==null?null:sessions.get(player.getUUID());
        if(session==null||!session.token.equals(token)||session.expires<player.server.getTickCount()||!player.isAlive()||BattleSessions.contains(player))return refusal(token,"session");
        if (session.content != ServerContent.current(player.server).collection()) {
            sessions.remove(player.getUUID());
            return refusal(token,"content");
        }
        var stack=player.getItemInHand(session.hand);
        if(!stack.is(BoosterItems.BOOSTER.get())||stack.getCount()!=1||!session.item.equals(stack.get(BoosterItems.INSTANCE.get()))||!session.definition.equals(BoosterItems.definition(stack)))return refusal(token,"item");
        var before=player.getData(CollectionPersistence.PLAYER);var ledger=player.getData(RECEIPTS.get());
        BoosterOpening.Receipt completed=null;boolean saved=false;
        try{
            var definition=session.catalog.definitions().get(session.definition);
            var random=new Random();
            var contents=MinecraftBoosters.contents(session.catalog,session.content.battle(),session.definition,random);
            var collection=CardCollection.restore(session.content.rules(),before);
            var copies=contents.cards().stream().map(id->new CardCollection.Copy(UUID.randomUUID(),id,definition.rollFinish(random).id())).toList();
            var delivered=new ArrayList<CardCollection.Pile>();
            if(definition.deck()!=null||copies.size()>10)delivered.add(new CardCollection.Pile(UUID.randomUUID(),copies,definition.title(player.clientInformation().language()),new BoardGeometry.Pose(0,0,0)));
            else for(int i=0;i<copies.size();i++)delivered.add(new CardCollection.Pile(UUID.randomUUID(),List.of(copies.get(i)),"",new BoardGeometry.Pose((i%5-2)*24,(i/5)*34,0)));
            delivered.forEach(collection::insert);
            var visible=copies.stream().map(copy->{var card=session.content.battle().card(copy.definition());return new BoosterOpening.Card(copy,Battle.face(card,card.cost()).withFinish(copy.finish(),copy.foilSeed()),Battle.Stats.printed(card));}).toList();
            var receipt=new BoosterOpening.Receipt(token,session.definition,definition.deck()!=null,definition.name(),visible,delivered);
            // Validate the complete public response before changing player state.
            if(JSON.toJson(new BoosterOpeningNetwork.Reply(token,receipt,"")).length()>240_000)throw new IllegalArgumentException("Opening result too large");
            var history=new ArrayList<>(ledger.add(receipt).receipts());while(history.size()>1&&JSON.toJson(new BoosterOpening.Ledger(history)).length()>500_000)history.removeFirst();
            player.setData(CollectionPersistence.PLAYER,collection.snapshot());player.setData(RECEIPTS.get(),new BoosterOpening.Ledger(history));player.setItemInHand(session.hand,ItemStack.EMPTY);
            completed=receipt;player.server.getPlayerList().save(player);saved=true;sessions.remove(player.getUUID());player.containerMenu.broadcastChanges();
            return new BoosterOpeningNetwork.Reply(token,receipt,"");
        }catch(RuntimeException error){
            if(saved){com.mojang.logging.LogUtils.getLogger().warn("Opening saved; inventory notification failed",error);return new BoosterOpeningNetwork.Reply(token,completed,"");}
            player.setData(CollectionPersistence.PLAYER,before);player.setData(RECEIPTS.get(),ledger);player.setItemInHand(session.hand,stack);
            com.mojang.logging.LogUtils.getLogger().error("Booster opening failed",error);return refusal(token,"content");
        }
    }
    private static BoosterOpeningNetwork.Reply refusal(UUID token,String reason){return new BoosterOpeningNetwork.Reply(token,null,reason);}
    public static void commit(ServerPlayer player,UUID token){
        var requests=REQUESTS.computeIfAbsent(player.server,s->new HashMap<>());int tick=player.server.getTickCount();var previous=requests.get(player.getUUID());
        if(previous!=null&&tick>=previous&&tick-previous<4)return;requests.put(player.getUUID(),tick);
        PacketDistributor.sendToPlayer(player,new BoosterOpeningNetwork.Result(open(player,token)));
    }
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event){
        int now=event.getServer().getTickCount();if(now%20!=0)return;
        var sessions=SESSIONS.get(event.getServer());if(sessions!=null)sessions.values().removeIf(session->session.expires<now);
    }
    public static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){if(event.getEntity() instanceof ServerPlayer p){var sessions=SESSIONS.get(p.server);if(sessions!=null)sessions.remove(p.getUUID());var requests=REQUESTS.get(p.server);if(requests!=null)requests.remove(p.getUUID());}}
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event){SESSIONS.remove(event.getServer());REQUESTS.remove(event.getServer());}
}
