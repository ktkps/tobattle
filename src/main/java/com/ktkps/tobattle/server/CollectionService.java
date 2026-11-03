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
    private CollectionService() {}
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tobattle").then(Commands.literal("collection").executes(context -> {
            open(context.getSource().getPlayerOrException(), ""); return 1;
        })).then(Commands.literal("admincollection").requires(source -> source.hasPermission(2))
        .executes(context -> {open(context.getSource().getPlayerOrException(),true,"");return 1;})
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
            var collection = CardCollection.restore(content.rules(), player.getData(CollectionPersistence.PLAYER));
            List<CardCollection.Copy> cards = new ArrayList<>();
            for (int i = 0; i < count; i++) cards.add(new CardCollection.Copy(UUID.randomUUID(),definition,finish));
            collection.insert(new CardCollection.Pile(UUID.randomUUID(), cards, "", new BoardGeometry.Pose(0, 0, 0)));
            player.setData(CollectionPersistence.PLAYER, collection.snapshot());
            Session session = EDITORS.get(player.getUUID());
            if (session != null && !session.administrator()) publish(player, session, null, true, "Карты добавлены.");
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
            var collection = CardCollection.restore(content.rules(), player.getData(CollectionPersistence.PLAYER));
            player.setData(CollectionPersistence.PLAYER, collection.snapshot());
            Session old = EDITORS.get(player.getUUID());
            if (old != null) {
                EDITORS.refresh(player.getUUID(),content); var fresh=EDITORS.get(player.getUUID());
                if (!old.administrator() || player.hasPermissions(2)) publish(player, fresh, null, true, "Контент обновлён.");
                else release(player,fresh);
            }
        }
    }
    public static void openAdmin(ServerPlayer player, EntityType<?> type) {
        if (player.hasPermissions(2)) open(player, BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
    }
    private static String open(ServerPlayer player,String entity){return open(player,!entity.isEmpty(),entity);}
    private static String open(ServerPlayer player,boolean administrator,String entity) {
        if (!player.isAlive()||BattleSessions.contains(player)) {String error="Коллекция недоступна во время боя или смерти."; player.sendSystemMessage(Component.literal(error)); return error; }
        try {
            var content = ServerContent.current(player.server).collection();
            if(administrator&&!player.hasPermissions(2))throw new IllegalArgumentException("Недостаточно прав.");
            if(!entity.isEmpty()) {
        if(!player.hasPermissions(2))throw new IllegalArgumentException("Недостаточно прав.");
        var id=net.minecraft.resources.ResourceLocation.parse(entity);
        if(!BuiltInRegistries.ENTITY_TYPE.containsKey(id)||BuiltInRegistries.ENTITY_TYPE.get(id)==EntityType.PLAYER)throw new IllegalArgumentException("Неизвестный вид моба.");
        var owner=EDITORS.owner(entity);
        if(owner!=null&&!owner.editor().equals(player.getUUID())){
            var other=player.server.getPlayerList().getPlayer(owner.editor());
            throw new IllegalArgumentException("Коллекцию "+entity+" редактирует "+(other==null?owner.editor().toString():other.getGameProfile().getName()));
        }
            }
            var session=EDITORS.open(player.getUUID(),administrator,entity,content).orElseThrow();
            publish(player, session, null, true, "");return "";
        } catch (IllegalArgumentException error) {String message="Не удалось открыть коллекцию: "+error.getMessage();player.sendSystemMessage(Component.literal(message));return message;}
    }
    private static CardCollection table(ServerPlayer player, Session session) {
        var source = !session.administrator() ? player.getData(CollectionPersistence.PLAYER) : session.entity().isEmpty()?MobCollection.EMPTY.table():CollectionPersistence.MobCollectionsData.get(player.server).workspace(session.entity()).table();
        return CardCollection.restore(session.content().rules(), source);
    }
    public static void submit(ServerPlayer player, CollectionProtocol.Command command) {
        Session session = EDITORS.get(player.getUUID());
        if (session == null || !session.id().equals(command.session())) return;
        if (command.action() == CollectionProtocol.Action.CLOSE) { EDITORS.close(player.getUUID(),command.session()); return; }
        if (!player.isAlive() || BattleSessions.contains(player) || session.administrator() && !player.hasPermissions(2)) {
            release(player,session); return;
        }
        boolean accepted = false; String message = "";
        try {
            if(command.action()==CollectionProtocol.Action.SELECT_MOB){
        if(!session.administrator())throw new IllegalArgumentException("Это личная коллекция.");
        String error=open(player,true,command.text());
        if(!error.isEmpty())publish(player,session,command.request(),false,error);
        return;
            }
            if(session.administrator()&&session.entity().isEmpty())throw new IllegalArgumentException("Сначала выберите вид моба.");
            CardCollection collection = table(player, session);
            long revision = collection.snapshot().revision();
            if (revision != command.revision()) throw new IllegalArgumentException("Стол изменился. Повторите действие.");
            Map<UUID,String> authoredHeroes=new HashMap<>();
            switch (command.action()) {
        case DROP -> collection.place(command.picks(), command.target(), command.slot(), command.pose(), command.inspect());
        case RENAME -> collection.rename(command.source(), command.text());
        case ACTIVATE -> {
            if(!session.entity().isEmpty()&&command.source()!=null){
                var workspace=MobCollection.edited(collection.snapshot(),CollectionPersistence.MobCollectionsData.get(player.server).workspace(session.entity()),session.content().battle());
                String hero=workspace.heroes().get(command.source());
                if(hero==null)throw new IllegalArgumentException("В контенте нет базового героя.");
                session.content().requireHero(hero);
            }
            if(!collection.activate(command.source()))throw new IllegalArgumentException("Колода недопустима для боя.");
        }
        case EXPORT -> {
            int slot = player.getInventory().getFreeSlot();
            if (slot < 0) throw new IllegalArgumentException("В инвентаре нет места.");
            var pile = collection.remove(command.source(),command.copy());
            ItemStack stack = CollectionItems.stack(pile);
            player.getInventory().setItem(slot, stack);
        }
        case CREATE -> {
            session.content().requireCollectible(command.text());
            if (session.entity().isEmpty() || !session.content().battle().cards().containsKey(command.text())) throw new IllegalArgumentException("Создание карт разрешено только в каталоге.");
            collection.insert(new CardCollection.Pile(UUID.randomUUID(), List.of(new CardCollection.Copy(UUID.randomUUID(), command.text())), "", Objects.requireNonNull(command.pose())));
        }
        case CREATE_DECK -> {
            if(!session.administrator())throw new IllegalArgumentException("Создание колод разрешено только администратору.");
            var deck=session.content().decks().get(command.text());
            if(deck==null)throw new IllegalArgumentException("Колода не найдена в датапаке.");
            UUID id=UUID.randomUUID();
            var cards=deck.cards().stream().map(card->new CardCollection.Copy(UUID.randomUUID(),card)).toList();
            collection.insert(new CardCollection.Pile(id,cards,command.text(),Objects.requireNonNull(command.pose())));
            authoredHeroes.put(id,deck.hero());
        }
        case SET_FINISH -> {
            if(!session.administrator())throw new IllegalArgumentException("Оформление меняет только администратор.");
            var pile=collection.snapshot().piles().stream().filter(p->p.id().equals(command.source())).findFirst().orElseThrow(()->new IllegalArgumentException("Стопка не найдена."));
            var copy=pile.cards().stream().filter(c->c.id().equals(command.copy())).findFirst().orElseThrow(()->new IllegalArgumentException("Карта не найдена."));
            String finish=CardFinish.fromId(copy.finish()).holographic()?CardFinish.STANDARD.id():CardFinish.HOLOGRAPHIC.get(player.getRandom().nextInt(CardFinish.HOLOGRAPHIC.size())).id();
            collection.finish(pile.id(),copy.id(),finish);
        }
        case DUPLICATE -> {
            if (session.entity().isEmpty()) throw new IllegalArgumentException("Копирование разрешено только в каталоге.");
            var original = collection.snapshot().piles().stream().filter(pile -> pile.id().equals(command.source())).findFirst().orElseThrow(() -> new IllegalArgumentException("Стопка не найдена."));
            var selected=command.copy()==null?original.cards():original.cards().stream().filter(copy->copy.id().equals(command.copy())).toList();
            if(selected.isEmpty())throw new IllegalArgumentException("Карта не найдена.");
            for(var copy:selected)session.content().requireCollectible(copy.definition());
            var copies = selected.stream().map(copy -> new CardCollection.Copy(UUID.randomUUID(), copy.definition(),copy.finish(),copy.foilSeed())).toList();
            UUID id=UUID.randomUUID();
            collection.insert(new CardCollection.Pile(id, copies, original.name(), com.ktkps.tobattle.scene.SceneMotion.bound(new BoardGeometry.Pose(Math.min(500, original.pose().x() + 25), original.pose().y(), original.pose().angle()))));
            String hero=CollectionPersistence.MobCollectionsData.get(player.server).workspace(session.entity()).heroes().get(original.id());
            if(command.copy()==null&&hero!=null)authoredHeroes.put(id,hero);
        }
        case DELETE -> {
            if (session.entity().isEmpty()) throw new IllegalArgumentException("Удаление разрешено только в каталоге.");
            collection.remove(command.source(),command.copy());
        }
        default -> throw new IllegalArgumentException("Неизвестное действие.");
            }
            commit(player, session, collection,authoredHeroes); player.containerMenu.broadcastChanges(); accepted = true;
        } catch (IllegalArgumentException | NullPointerException error) { message = error.getMessage() == null ? "Недопустимое действие." : error.getMessage(); }
        publish(player, session, command.request(), accepted, message);

    }
    private static void commit(ServerPlayer player,Session session,CardCollection collection,Map<UUID,String> authoredHeroes){
        if(session.entity().isEmpty()){player.setData(CollectionPersistence.PLAYER,collection.snapshot());return;}
        var data=CollectionPersistence.MobCollectionsData.get(player.server);
        var previous=data.workspace(session.entity());var heroes=new HashMap<>(previous.heroes());heroes.putAll(authoredHeroes);
        data.commit(session.entity(),MobCollection.edited(collection.snapshot(),new MobCollection(previous.table(),heroes),session.content().battle()));
    }
    private static void publish(ServerPlayer player, Session session, UUID request, boolean accepted, String message) {
        var collection = table(player, session); var snapshot = collection.snapshot();
        if (!session.administrator()) player.setData(CollectionPersistence.PLAYER, snapshot);
        else if(!session.entity().isEmpty()) {
            var data=CollectionPersistence.MobCollectionsData.get(player.server);var previous=data.workspace(session.entity());
            var workspace=previous.revalidate(session.content().rules(),session.content().battle());
            if(!workspace.equals(previous))data.commit(session.entity(),workspace);
            snapshot=workspace.table();collection=CardCollection.restore(session.content().rules(),snapshot);
        }
        Map<UUID, DeckRules.Result> eligibility = new LinkedHashMap<>();
        for(var pile:snapshot.piles())eligibility.put(pile.id(),collection.eligibility(pile.id()));
        Map<String, CollectionProtocol.Display> definitions = new TreeMap<>();
        Set<String> visible = new HashSet<>(); snapshot.piles().forEach(pile -> pile.cards().forEach(c -> visible.add(c.definition())));
        for (var definition : session.content().battle().cards().values()) if (session.administrator() && definition.collectible() || visible.contains(definition.id())) {
            var stats = new Battle.Stats(definition.type(), definition.attack(), definition.maxHealth(), definition.maxHealth(), definition.durability(), false, false, 0, false, false);
            definitions.put(definition.id(), new CollectionProtocol.Display(Battle.face(definition, definition.cost()), stats));
        }
        CollectionNetwork.send(player, new CollectionProtocol.Update(session.id(), request, accepted, message, session.entity(), snapshot, eligibility, definitions,!session.administrator()?List.of():BuiltInRegistries.ENTITY_TYPE.stream().filter(type->type!=EntityType.PLAYER).map(type->new CollectionProtocol.MobType(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(),type.getDescriptionId())).sorted(Comparator.comparing(CollectionProtocol.MobType::id)).toList(),session.administrator(),false,session.administrator()?session.content().decks().entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey,e->e.getValue().cards().size())):Map.of()));
    }
    public static void depositHeld(ServerPlayer player, InteractionHand hand) {
        if (BattleSessions.contains(player)) return;
        ItemStack stack = player.getItemInHand(hand); var pile = stack.get(CollectionItems.CONTENTS.get());
        if (pile == null || stack.getCount() != 1) return;
        try {
            var content = ServerContent.current(player.server).collection();
            var collection = CardCollection.restore(content.rules(), player.getData(CollectionPersistence.PLAYER));
            for(var copy:pile.cards())content.requireCollectible(copy.definition());
            collection.insert(pile); player.setData(CollectionPersistence.PLAYER, collection.snapshot()); player.setItemInHand(hand, ItemStack.EMPTY);
            player.containerMenu.broadcastChanges(); open(player, "");
        } catch (IllegalArgumentException error) { player.sendSystemMessage(Component.literal("Не удалось положить карты: " + error.getMessage())); }
    }
    private static void release(ServerPlayer player,Session session){
        if(!EDITORS.close(player.getUUID(),session.id()))return;
        CollectionNetwork.send(player,new CollectionProtocol.Update(session.id(),null,false,"Редактирование завершено.",session.entity(),MobCollection.EMPTY.table(),Map.of(),Map.of(),List.of(),session.administrator(),true,Map.of()));
    }
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event){
        for(var session:EDITORS.all()){
            var player=event.getServer().getPlayerList().getPlayer(session.editor());
            if(player==null)EDITORS.release(session.editor());
            else if(!player.isAlive()||BattleSessions.contains(player)||session.administrator()&&!player.hasPermissions(2))release(player,session);
        }
    }
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) { EDITORS.release(event.getEntity().getUUID()); }
    public static void stopped(ServerStoppedEvent event) { EDITORS.clear(); }
}
