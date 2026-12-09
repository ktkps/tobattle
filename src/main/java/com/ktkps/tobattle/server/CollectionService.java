package com.ktkps.tobattle.server;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.ktkps.tobattle.server.CollectionEditors.Session;
import java.util.*;

/** Server use cases own permissions, editing sessions and inventory transactions; packets only route commands. */
public final class CollectionService {
    private static final CollectionEditors EDITORS = new CollectionEditors();
    private static final Map<UUID, RequestRate> REQUEST_RATES = new HashMap<>();
    static final class RequestRate {
        long window;
        int count;
        boolean allow(long tick) {
            if (tick < window || tick - window >= 20) { window = tick; count = 0; }
            return ++count <= 40;
        }
    }
    private CollectionService() {}
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tobattle").then(Commands.literal("admincollection").requires(source -> source.hasPermission(2))
        .executes(context -> {openRememberedAdmin(context.getSource().getPlayerOrException());return 1;})
        .then(Commands.argument("mob",ResourceLocationArgument.id()).suggests((context,builder)->net.minecraft.commands.SharedSuggestionProvider.suggestResource(BuiltInRegistries.ENTITY_TYPE.keySet(),builder))
                .executes(context -> {open(context.getSource().getPlayerOrException(),ResourceLocationArgument.getId(context,"mob").toString());return 1;})))
        .then(Commands.literal("grantcard").requires(source -> source.hasPermission(2))
        .then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("card", ResourceLocationArgument.id())
                .executes(context -> grant(EntityArgument.getPlayer(context, "player"), ResourceLocationArgument.getId(context, "card").toString(), 1,CardFinish.STANDARD.id()))
                .then(Commands.argument("count", IntegerArgumentType.integer(1, 100))
                        .executes(context -> grant(EntityArgument.getPlayer(context, "player"), ResourceLocationArgument.getId(context, "card").toString(), IntegerArgumentType.getInteger(context, "count"),CardFinish.STANDARD.id()))
                        .then(Commands.argument("finish",StringArgumentType.word())
                                .suggests((context,builder)->net.minecraft.commands.SharedSuggestionProvider.suggest(
                                        Arrays.stream(CardFinish.values()).map(CardFinish::id),builder))
                                .executes(context -> grant(EntityArgument.getPlayer(context,"player"),ResourceLocationArgument.getId(context,"card").toString(),IntegerArgumentType.getInteger(context,"count"),StringArgumentType.getString(context,"finish")))))))));
    }
    private static int grant(ServerPlayer player, String definition, int count,String finish) {
        if (BattleSessions.contains(player)) return 0;
        try {
            var content = ServerContent.current(player.server).collection(); content.requireCollectible(definition);
            for(int i=0;i<count;i++){
                var item=CardItems.card(new CardCollection.Copy(UUID.randomUUID(),definition,finish),content.rules());
                if(!player.getInventory().add(item)&&!item.isEmpty())player.drop(item,false);
            }
            player.containerMenu.broadcastChanges();
            return count;
        } catch (IllegalArgumentException error) { player.sendSystemMessage(Component.literal(error.getMessage())); return 0; }
    }
    /** Apply collection eligibility only after the complete datapack reload succeeds. */
    public static void contentSynced(net.neoforged.neoforge.event.OnDatapackSyncEvent event) {
        if(event.getPlayer()!=null)return;
        var server=event.getPlayerList().getServer();
        var content=ServerContent.current(server).collection();
        var data = CollectionPersistence.MobCollectionsData.get(server);
        data.workspaces().forEach((entity,workspace)->data.commit(entity,workspace.revalidate(content.rules(),content.battle())));
        MobDeckInitialization.initialize(server,content,data);
        for (var player : server.getPlayerList().getPlayers()) {
            Session old = EDITORS.get(player.getUUID());
            if (old != null) {
                EDITORS.refresh(player.getUUID(),content); var fresh=EDITORS.get(player.getUUID());
                if (!old.administrator() || player.hasPermissions(2)) publish(player, fresh, null, true, "admin.tobattle.error.updated");
                else release(player,fresh);
            }
        }
    }
    public static void openRememberedAdmin(ServerPlayer player){
        String selected=player.getData(CollectionPersistence.ADMIN_MOB);
        var id=net.minecraft.resources.ResourceLocation.tryParse(selected);
        if(id==null||!BuiltInRegistries.ENTITY_TYPE.containsKey(id)||!MobTypeCatalog.contains(player.server,BuiltInRegistries.ENTITY_TYPE.get(id))){selected="";player.setData(CollectionPersistence.ADMIN_MOB,"");}
        open(player,true,selected);
    }
    public static void openAdmin(ServerPlayer player, EntityType<?> type) {
        if (player.hasPermissions(2)) open(player, BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
    }
    private static String open(ServerPlayer player,String entity){return open(player,!entity.isEmpty(),entity);}
    private static String open(ServerPlayer player,boolean administrator,String entity) {
        if (!player.isAlive()||BattleSessions.contains(player)) {String error="admin.tobattle.error.unavailable"; player.sendSystemMessage(Component.translatable(error)); return error; }
        try {
            if(!administrator)throw new IllegalArgumentException("admin.tobattle.error.inventory");
            var content = ServerContent.current(player.server).collection();
            if(administrator&&!player.hasPermissions(2))throw new IllegalArgumentException("admin.tobattle.error.permissions");
            if(!entity.isEmpty()) {
        if(!player.hasPermissions(2))throw new IllegalArgumentException("admin.tobattle.error.permissions");
        var id=net.minecraft.resources.ResourceLocation.parse(entity);
        if(!BuiltInRegistries.ENTITY_TYPE.containsKey(id)||!MobTypeCatalog.contains(player.server,BuiltInRegistries.ENTITY_TYPE.get(id)))throw new IllegalArgumentException("admin.tobattle.error.mob");
        var owner=EDITORS.owner(entity);
        if(owner!=null&&!owner.editor().equals(player.getUUID())){
            var other=player.server.getPlayerList().getPlayer(owner.editor());
            throw new IllegalArgumentException("admin.tobattle.error.busy");
        }
            }
            var session=EDITORS.open(player.getUUID(),administrator,entity,content).orElseThrow();
            if(!entity.isEmpty())player.setData(CollectionPersistence.ADMIN_MOB,entity);
            publish(player, session, null, true, "");return "";
        } catch (IllegalArgumentException error) {String message=error.getMessage()!=null&&error.getMessage().startsWith("admin.tobattle.")?error.getMessage():"admin.tobattle.error.invalid";player.sendSystemMessage(Component.translatable(message));return message;}
    }
    private static CardCollection table(ServerPlayer player, Session session) {
        var source = session.entity().isEmpty()?MobCollection.EMPTY.table():CollectionPersistence.MobCollectionsData.get(player.server).workspace(session.entity()).table();
        return CardCollection.restore(session.content().rules(), source);
    }
    public static void submit(ServerPlayer player, CollectionProtocol.Command command) {
        if (!REQUEST_RATES.computeIfAbsent(player.getUUID(), ignored -> new RequestRate()).allow(player.server.getTickCount())) {
            player.connection.disconnect(Component.translatable("admin.tobattle.error.rate"));
            return;
        }
        Session session = EDITORS.get(player.getUUID());
        if (session == null || !session.id().equals(command.session())) return;
        if (command.action() == CollectionProtocol.Action.CLOSE) { EDITORS.close(player.getUUID(),command.session()); return; }
        if (!player.isAlive() || BattleSessions.contains(player) || session.administrator() && !player.hasPermissions(2)) {
            release(player,session); return;
        }
        boolean accepted = false; String message = "";
        try {
            if(command.action()==CollectionProtocol.Action.SELECT_MOB){
        if(!session.administrator())throw new IllegalArgumentException("admin.tobattle.error.personal");
        String error=open(player,true,command.text());
        if(!error.isEmpty())publish(player,session,command.request(),false,error);
        return;
            }
            if(session.administrator()&&session.entity().isEmpty())throw new IllegalArgumentException("admin.tobattle.error.select");
            CardCollection collection = table(player, session);
            long revision = collection.snapshot().revision();
            if (revision != command.revision()) throw new IllegalArgumentException("admin.tobattle.error.stale");
            if((command.action()==CollectionProtocol.Action.CREATE||command.action()==CollectionProtocol.Action.CREATE_DECK)&&command.target()!=null
                    &&collection.snapshot().piles().stream().noneMatch(p->p.id().equals(command.target())))throw new IllegalArgumentException("admin.tobattle.error.pile");
            switch (command.action()) {
        case ARRANGE -> collection.arrange();
        case DROP -> collection.place(command.picks(), command.target(), command.slot(), command.pose());
        case RENAME -> collection.rename(command.source(), command.text());
        case ACTIVATE -> {
            if(!collection.activate(command.source()))throw new IllegalArgumentException("admin.tobattle.error.deck_invalid");
        }
        case EXPORT -> {
            int slot = player.getInventory().getFreeSlot();
            if (slot < 0) throw new IllegalArgumentException("admin.tobattle.error.full");
            var pile = collection.remove(command.source(),command.copy());
            ItemStack stack = CollectionItems.stack(pile,session.content().rules());
            player.getInventory().setItem(slot, stack);
        }
        case CREATE -> {
            session.content().requireCollectible(command.text());
            if (session.entity().isEmpty() || !session.content().battle().cards().containsKey(command.text())) throw new IllegalArgumentException("admin.tobattle.error.catalog");
            UUID created=UUID.randomUUID();
            collection.insert(new CardCollection.Pile(created,List.of(new CardCollection.Copy(UUID.randomUUID(),command.text())),"",Objects.requireNonNull(command.pose())));
            if(command.target()!=null)collection.place(List.of(new CardCollection.Pick(created,null)),command.target(),command.slot(),command.pose());
        }
        case CREATE_DECK -> {
            if(!session.administrator())throw new IllegalArgumentException("admin.tobattle.error.permissions");
            var deck=session.content().decks().get(command.text());
            if(deck==null)throw new IllegalArgumentException("admin.tobattle.error.deck_missing");
            UUID id=UUID.randomUUID();
            var cards=deck.cards().stream().map(card->new CardCollection.Copy(UUID.randomUUID(),card)).toList();
            collection.insert(new CardCollection.Pile(id,cards,command.text(),Objects.requireNonNull(command.pose())));
            if(command.target()!=null)collection.place(List.of(new CardCollection.Pick(id,null)),command.target(),command.slot(),command.pose());
        }
        case SET_FINISH -> {
            if(!session.administrator())throw new IllegalArgumentException("admin.tobattle.error.permissions");
            var pile=collection.snapshot().piles().stream().filter(p->p.id().equals(command.source())).findFirst().orElseThrow(()->new IllegalArgumentException("admin.tobattle.error.pile"));
            var copy=pile.cards().stream().filter(c->c.id().equals(command.copy())).findFirst().orElseThrow(()->new IllegalArgumentException("admin.tobattle.error.card"));
            String finish=CardFinish.fromId(copy.finish()).holographic()?CardFinish.STANDARD.id():CardFinish.HOLOGRAPHIC.get(player.getRandom().nextInt(CardFinish.HOLOGRAPHIC.size())).id();
            collection.finish(pile.id(),copy.id(),finish);
        }
        case DUPLICATE -> {
            if (session.entity().isEmpty()) throw new IllegalArgumentException("admin.tobattle.error.catalog");
            var original = collection.snapshot().piles().stream().filter(pile -> pile.id().equals(command.source())).findFirst().orElseThrow(() -> new IllegalArgumentException("admin.tobattle.error.pile"));
            var selected=command.copy()==null?original.cards():original.cards().stream().filter(copy->copy.id().equals(command.copy())).toList();
            if(selected.isEmpty())throw new IllegalArgumentException("admin.tobattle.error.card");
            for(var copy:selected)session.content().requireCollectible(copy.definition());
            var copies = selected.stream().map(copy -> new CardCollection.Copy(UUID.randomUUID(), copy.definition(),copy.finish(),copy.foilSeed())).toList();
            UUID id=UUID.randomUUID();
            collection.insert(new CardCollection.Pile(id, copies, original.name(), com.ktkps.tobattle.scene.SceneMotion.bound(new BoardGeometry.Pose(Math.min(500, original.pose().x() + 25), original.pose().y(), original.pose().angle()), com.ktkps.tobattle.scene.SceneMotion.Shape.CARD, CardCollection.DEFAULT_TABLE_BOUNDS)));

        }
        case DELETE -> {
            if (session.entity().isEmpty()) throw new IllegalArgumentException("admin.tobattle.error.catalog");
            collection.remove(command.source(),command.copy());
        }
        default -> throw new IllegalArgumentException("admin.tobattle.error.invalid");
            }
            commit(player, session, collection); player.containerMenu.broadcastChanges(); accepted = true;
        } catch (IllegalArgumentException | NullPointerException error) { message = error.getMessage()!=null&&error.getMessage().startsWith("admin.tobattle.")?error.getMessage():"admin.tobattle.error.invalid"; }
        publish(player, session, command.request(), accepted, message);

    }
    private static void commit(ServerPlayer player,Session session,CardCollection collection){
        if(!session.administrator()||session.entity().isEmpty())throw new IllegalArgumentException("No mob selected");
        CollectionPersistence.MobCollectionsData.get(player.server).commit(session.entity(),new MobCollection(collection.snapshot()));
    }
    private static void publish(ServerPlayer player, Session session, UUID request, boolean accepted, String message) {
        var collection = table(player, session); var snapshot = collection.snapshot();
        if(!session.entity().isEmpty()) {
            var data=CollectionPersistence.MobCollectionsData.get(player.server);var previous=data.workspace(session.entity());
            var workspace=previous.revalidate(session.content().rules(),session.content().battle());
            if(!workspace.equals(previous))data.commit(session.entity(),workspace);
            snapshot=workspace.table();collection=CardCollection.restore(session.content().rules(),snapshot);
        }
        Map<UUID, DeckRules.Result> eligibility = new LinkedHashMap<>();
        for(var pile:snapshot.piles())eligibility.put(pile.id(),collection.eligibility(pile.id()));
        Map<String, CollectionProtocol.Display> definitions = new TreeMap<>();
        Set<String> visible = new HashSet<>(); snapshot.piles().forEach(pile -> pile.cards().forEach(c -> visible.add(c.definition())));
        for (var definition : session.content().battle().cards().values()) if (session.administrator() || visible.contains(definition.id())) {
            var stats = Battle.Stats.printed(definition);
            definitions.put(definition.id(), new CollectionProtocol.Display(Battle.face(definition, definition.cost()), stats,definition.collectible()));
        }
        CollectionNetwork.send(player, new CollectionProtocol.Update(session.id(), request, accepted, message, session.entity(), snapshot, eligibility, definitions,!session.administrator()?List.of():MobTypeCatalog.types(player.server).stream().map(type->mobType(player,session,type)).sorted(Comparator.comparing(CollectionProtocol.MobType::id)).toList(),session.administrator(),false,session.administrator()?session.content().decks().entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey,e->e.getValue().cards().size())):Map.of()));
    }
    private static CollectionProtocol.MobType mobType(ServerPlayer player,Session session,EntityType<?> type){
        String id=BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();var data=CollectionPersistence.MobCollectionsData.get(player.server);
        var table=data.workspace(id).table();int invalid=0;for(var pile:table.piles())if(!session.content().rules().validate(pile.cards().stream().map(CardCollection.Copy::definition).toList()).valid())invalid++;
        return new CollectionProtocol.MobType(id,type.getDescriptionId(),table.piles().size(),invalid,data.initialized(id));
    }
    private static void release(ServerPlayer player,Session session){
        if(!EDITORS.close(player.getUUID(),session.id()))return;
        CollectionNetwork.send(player,new CollectionProtocol.Update(session.id(),null,false,"admin.tobattle.error.closed",session.entity(),MobCollection.EMPTY.table(),Map.of(),Map.of(),List.of(),session.administrator(),true,Map.of()));
    }
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event){
        for(var session:EDITORS.all()){
            var player=event.getServer().getPlayerList().getPlayer(session.editor());
            if(player==null)EDITORS.release(session.editor());
            else if(!player.isAlive()||BattleSessions.contains(player)||session.administrator()&&!player.hasPermissions(2))release(player,session);
        }
    }
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) { EDITORS.release(event.getEntity().getUUID()); REQUEST_RATES.remove(event.getEntity().getUUID()); }
    public static void stopped(ServerStoppedEvent event) { EDITORS.clear(); REQUEST_RATES.clear(); MobTypeCatalog.clear(event.getServer()); }
}
