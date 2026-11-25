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
    public static final Supplier<AttachmentType<List<UUID>>> PENDING=TYPES.register("booster_pending",()->AttachmentType.<List<UUID>>builder(()->List.of()).serialize(net.minecraft.core.UUIDUtil.CODEC.listOf()).copyOnDeath().build());
    private record Session(UUID token,UUID item,InteractionHand hand,String definition,MinecraftBoosters.Catalog catalog,CollectionContent content,long expires){}
    private static final Map<MinecraftServer,Map<UUID,Session>> SESSIONS=new IdentityHashMap<>();
    private static final Map<MinecraftServer,Map<UUID,Integer>> REQUESTS=new IdentityHashMap<>();
    private BoosterOpenings(){}
    public static void register(net.neoforged.bus.api.IEventBus bus){TYPES.register(bus);}
    public static void begin(ServerPlayer player,InteractionHand hand){var prepared=prepare(player,hand);if(prepared!=null)PacketDistributor.sendToPlayer(player,new BoosterOpeningNetwork.Start(prepared));}
    public static BoosterOpeningNetwork.Begin prepare(ServerPlayer player,InteractionHand hand){
        if(!player.isAlive()||BattleSessions.contains(player))return null;
        deliverPending(player);
        if(!player.getData(PENDING.get()).isEmpty())return null;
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
            return new BoosterOpeningNetwork.Begin(session.token,id,hand);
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
        var ledger=player.getData(RECEIPTS.get());var pending=player.getData(PENDING.get());
        BoosterOpening.Receipt completed=null;boolean saved=false;
        try{
            var definition=session.catalog.definitions().get(session.definition);
            var random=new Random();
            var contents=MinecraftBoosters.contents(session.catalog,session.content.battle(),session.definition,random);
            var copies=contents.cards().stream().map(id->new CardCollection.Copy(UUID.randomUUID(),id,definition.rollFinish(random).id())).toList();
            var delivered=new ArrayList<CardCollection.Pile>();
            if(definition.deck()!=null||copies.size()>10)delivered.add(new CardCollection.Pile(UUID.randomUUID(),copies,definition.title(player.clientInformation().language()),new BoardGeometry.Pose(0,0,0)));
            else for(int i=0;i<copies.size();i++)delivered.add(new CardCollection.Pile(UUID.randomUUID(),List.of(copies.get(i)),"",new BoardGeometry.Pose((i%5-2)*24,(i/5)*34,0)));
            var visible=copies.stream().map(copy->{var card=session.content.battle().card(copy.definition());return new BoosterOpening.Card(copy,Battle.face(card,card.cost()).withFinish(copy.finish(),copy.foilSeed()),Battle.Stats.printed(card));}).toList();
            var receipt=new BoosterOpening.Receipt(token,session.definition,definition.deck()!=null,definition.name(),visible,delivered);
            // Validate the complete public response before changing player state.
            if(JSON.toJson(new BoosterOpeningNetwork.Reply(token,receipt,"")).length()>240_000)throw new IllegalArgumentException("Opening result too large");
            var history=new ArrayList<>(ledger.add(receipt).receipts());while(history.size()>1&&JSON.toJson(new BoosterOpening.Ledger(history)).length()>500_000)history.removeFirst();
            player.setData(RECEIPTS.get(),new BoosterOpening.Ledger(history));player.setData(PENDING.get(),List.of(token));player.setItemInHand(session.hand,ItemStack.EMPTY);
            completed=receipt;player.server.getPlayerList().save(player);saved=true;sessions.remove(player.getUUID());player.containerMenu.broadcastChanges();
            return new BoosterOpeningNetwork.Reply(token,receipt,"");
        }catch(RuntimeException error){
            if(saved){com.mojang.logging.LogUtils.getLogger().warn("Opening saved; inventory notification failed",error);return new BoosterOpeningNetwork.Reply(token,completed,"");}
            player.setData(PENDING.get(),pending);player.setData(RECEIPTS.get(),ledger);player.setItemInHand(session.hand,stack);
            com.mojang.logging.LogUtils.getLogger().error("Booster opening failed",error);return refusal(token,"content");
        }
    }
    private static BoosterOpeningNetwork.Reply refusal(UUID token,String reason){return new BoosterOpeningNetwork.Reply(token,null,reason);}
    /** Receipt membership and pending ownership make retries harmless. Old receipts are never re-issued. */
    public static void finish(ServerPlayer player,UUID token){
        var pending=player.getData(PENDING.get());if(!pending.contains(token))return;
        var receipt=player.getData(RECEIPTS.get()).find(token);if(receipt==null)throw new IllegalStateException("Missing pending booster receipt");
        var inventory=player.getInventory();var backup=new net.minecraft.nbt.ListTag();inventory.save(backup);
        var dropped=new ArrayList<net.minecraft.world.entity.item.ItemEntity>();boolean saved=false;
        try{
            for(var pile:receipt.delivered()){
                var stack=receipt.deck()?CardItems.deck(pile,ServerContent.current(player.server).collection().rules()):CollectionItems.stack(pile,ServerContent.current(player.server).collection().rules());
                if(!inventory.add(stack)&&!stack.isEmpty()){
                    var entity=player.drop(stack,false);if(entity==null)throw new IllegalStateException("Cannot drop booster reward");
                    entity.setTarget(player.getUUID());dropped.add(entity);
                }
            }
            player.setData(PENDING.get(),pending.stream().filter(id->!id.equals(token)).toList());
            player.server.getPlayerList().save(player);saved=true;player.containerMenu.broadcastChanges();
        }catch(RuntimeException error){
            if(!saved){dropped.forEach(net.minecraft.world.entity.Entity::discard);inventory.load(backup);player.setData(PENDING.get(),pending);}
            com.mojang.logging.LogUtils.getLogger().error("Cannot complete booster delivery",error);
        }
    }
    private static void deliverPending(ServerPlayer player){for(var token:List.copyOf(player.getData(PENDING.get())))finish(player,token);}
    public static void login(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event){if(event.getEntity() instanceof ServerPlayer player)deliverPending(player);}
    public static void death(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event){if(event.getEntity() instanceof ServerPlayer player)deliverPending(player);}
    public static void commit(ServerPlayer player,UUID token){
        var requests=REQUESTS.computeIfAbsent(player.server,s->new HashMap<>());int tick=player.server.getTickCount();var previous=requests.get(player.getUUID());
        if(previous!=null&&tick>=previous&&tick-previous<4)return;requests.put(player.getUUID(),tick);
        PacketDistributor.sendToPlayer(player,new BoosterOpeningNetwork.Result(open(player,token)));
    }
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event){
        int now=event.getServer().getTickCount();if(now%20!=0)return;
        var sessions=SESSIONS.get(event.getServer());if(sessions!=null)sessions.values().removeIf(session->session.expires<now);
    }
    public static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){if(event.getEntity() instanceof ServerPlayer p){deliverPending(p);var sessions=SESSIONS.get(p.server);if(sessions!=null)sessions.remove(p.getUUID());var requests=REQUESTS.get(p.server);if(requests!=null)requests.remove(p.getUUID());}}
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event){SESSIONS.remove(event.getServer());REQUESTS.remove(event.getServer());}
}
