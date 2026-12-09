package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.core.BoardGeometry.Pose;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

public final class CollectionTests {
    public static void main(String[] args) throws Exception {
        Checks checks = new Checks(); run(checks); checks.finish(java.nio.file.Path.of(args[0]));
    }
    private static final Pose ORIGIN = new Pose(0, 0, 0);
    private static DeckRules rules() {
        Map<String, DeckRules.Card> cards = new HashMap<>();
        for (int i = 0; i < 30; i++) cards.put("test:c" + i, new DeckRules.Card(false));
        cards.put("test:legend", new DeckRules.Card(true));
        cards.put("test:hero",new DeckRules.Card(false,true,true));
        return new DeckRules(cards);
    }
    private static List<String> legal(int size) {
        List<String> cards = new ArrayList<>();
        for (int i = 0; i < size; i++) cards.add("test:c" + i / 4);
        return cards;
    }
    private static List<String> legalDeck(int size){var result=new ArrayList<>(legal(size-1));result.add("test:hero");return result;}
    private static CardCollection.Pile pile(List<String> definitions) {
        return new CardCollection.Pile(UUID.randomUUID(), definitions.stream()
                .map(id -> new CardCollection.Copy(UUID.randomUUID(), id)).toList(), "Deck", ORIGIN);
    }
    static void run(Checks checks) {
        StatisticsAcceptance.run(checks);
        com.ktkps.tobattle.client.collection.WorkspacePresentationAcceptance.run(checks);
        checks.run("deck tooltip: side anchor, pin geometry and stable cell addresses",()->{
            for(int size:new int[]{1,12,30,101}){
                var layout=com.ktkps.tobattle.client.collection.DeckTooltipLayout.create(100,220,854,480,size,90,0,null);
                equal(116,layout.x());equal(-1,layout.slotAt(layout.x()+5,layout.y()+5));
                for(int i=0;i<layout.columns()*layout.rows();i++)equal(i<size?i:-1,layout.slotAt(layout.slotX(i)+8,layout.slotY(i)+8));
                var grown=com.ktkps.tobattle.client.collection.DeckTooltipLayout.create(100,220,854,480,size+1,96,0,layout);
                check(layout.pinAt(layout.x()+layout.width()-9,layout.y()+8),"Pin target outside header");
                var moved=layout.move(-10000,-10000,854,480);equal(4,moved.x());equal(4,moved.y());
                equal(layout.columns(),grown.columns());equal(layout.slotX(0),grown.slotX(0));equal(layout.slotY(0),grown.slotY(0));
                check(!layout.connected(80,225,100,220),"Neighboring inventory slot keeps tooltip focused");
                check(layout.connected(105,220,100,220),"Source and tooltip are disconnected");
                check(!layout.connected(800,460,100,220),"Tooltip focus captures unrelated inventory");
            }
        });
        checks.run("item displays: atomic public catalog, Unicode and replay",()->{
            var entries=new ArrayList<com.ktkps.tobattle.network.CardDisplayNetwork.Entry>();
            var stats=new com.ktkps.tobattle.core.Battle.Stats(com.ktkps.tobattle.core.CardDefinition.Type.CREATURE,2,3,3,0,0,false,false,0,false,1,com.ktkps.tobattle.core.Battle.BuildingSlot.NONE,false,java.util.Set.of(),0,0);
            for(int i=0;i<100;i++)entries.add(new com.ktkps.tobattle.network.CardDisplayNetwork.Entry("test:c"+i,new com.ktkps.tobattle.network.CollectionProtocol.Display(new com.ktkps.tobattle.core.Battle.Face("Card😀"+i,"Описание😀".repeat(50),2),stats)));
            var packets=com.ktkps.tobattle.network.CardDisplayNetwork.packets(entries);check(packets.size()>1,"Faces did not fragment");
            var assembly=new com.ktkps.tobattle.network.CardDisplayNetwork.Assembly();
            for(int i=0;i<packets.size()-1;i++)check(assembly.accept(packets.get(i),i).isEmpty(),"Published incomplete faces");
            var catalog=assembly.accept(packets.getLast(),packets.size()).orElseThrow();equal(100,catalog.size());equal(entries.getFirst(),catalog.get("test:c0"));
            for(var packet:packets){check(assembly.accept(packet,100).isEmpty(),"Catalog replayed");equal(packet.json(),new String(packet.json().getBytes(java.nio.charset.StandardCharsets.UTF_8),java.nio.charset.StandardCharsets.UTF_8));}
            var transfer=UUID.randomUUID();assembly.clear();
            assembly.accept(new com.ktkps.tobattle.network.CardDisplayNetwork.Part(transfer,0,2,"["),0);
            check(assembly.accept(new com.ktkps.tobattle.network.CardDisplayNetwork.Part(transfer,1,2,"]"),30001).isEmpty(),"Expired faces published");
            rejects(()->assembly.accept(new com.ktkps.tobattle.network.CardDisplayNetwork.Part(UUID.randomUUID(),0,1,"[{}]"),30002),"");
        });
        checks.run("collection grip: frame pointer continues after secondary-button release", () -> {
            for(int initialSize:List.of(1,20)){
                var collection=new CardCollection(rules());var source=pile(legal(initialSize));var target=pile(legal(2));collection.insert(source);collection.insert(target);
                collection.move(source.id(),new Pose(-20,0,0));collection.move(target.id(),new Pose(20,0,0));
                List<com.ktkps.tobattle.network.CollectionProtocol.Command> commands=new ArrayList<>();
                var client=new com.ktkps.tobattle.client.collection.ClientCollection(commands::add);
                client.accept(new com.ktkps.tobattle.network.CollectionProtocol.Update(UUID.randomUUID(),null,true,"","",collection.snapshot(),Map.of(),Map.of()));
                var input=new com.ktkps.tobattle.client.collection.TabletopInteraction(client);input.resize(640,360);input.tick(0);
                double sx=input.x(new Pose(-20,0,0)),tx=input.x(new Pose(20,0,0)),y=input.y(ORIGIN);
                input.press(sx,y,0,10_000_000);if(initialSize>1)input.tick(310_000_000,sx,y);
                input.tick(320_000_000,tx,y);input.press(tx,y,1,330_000_000);input.release(tx,y,1,340_000_000);
                equal(initialSize+1,input.held().size());var heldBody=client.body(input.held().getLast());
                // No mouseDragged callback follows: this is Minecraft's secondary-click regression.
                input.tick(350_000_000,tx+38,y+24);
                check(Math.abs(input.x(heldBody.pose())-(tx+38))<.001,"Held pile stopped following pointer after right click");
                check(Math.abs(input.y(heldBody.pose())-(y+24))<.001,"Held pile stopped following pointer vertically");
                equal(0,commands.size());input.release(tx+38,y+24,0,360_000_000);equal(1,commands.size());
            }
        });
        checks.run("shared click inspection: threshold, pinned identity, visibility and dismissal",()->{
            var inspection=new com.ktkps.tobattle.client.InspectionGesture<UUID>();UUID first=UUID.randomUUID(),second=UUID.randomUUID();Set<UUID> visible=new HashSet<>(List.of(first,second));
            inspection.press(first,10,10);check(inspection.release(12,11,visible::contains),"Click did not inspect");equal(first,inspection.selected());
            inspection.update(true,visible::contains);equal(first,inspection.selected());inspection.dismiss();
            inspection.press(second,10,10);check(!inspection.release(30,10,visible::contains),"Drag opened inspector");check(!inspection.active(),"Drag inspected a card");
            inspection.press(second,10,10);inspection.move(30,10);check(!inspection.release(10,10,visible::contains),"Returning drag opened inspector");
            inspection.open(first,visible::contains);visible.remove(first);inspection.update(true,visible::contains);check(!inspection.active(),"Hidden/removed identity remained inspected");
            inspection.open(second,visible::contains);inspection.dismiss();inspection.update(true,visible::contains);check(!inspection.active(),"Dismissal retargeted inspector");
        });
        checks.run("legacy gesture: right-click pickup is one atomic drop and keeps the held visual", () -> {
            var collection=new CardCollection(rules());var a=pile(legal(20));var b=pile(legal(2));collection.insert(a);collection.insert(b);
            collection.move(a.id(),new Pose(-20,0,0));collection.move(b.id(),new Pose(20,0,0));collection.activate(a.id());
            List<com.ktkps.tobattle.network.CollectionProtocol.Command> commands=new ArrayList<>();
            var client=new com.ktkps.tobattle.client.collection.ClientCollection(commands::add);UUID session=UUID.randomUUID();
            client.accept(new com.ktkps.tobattle.network.CollectionProtocol.Update(session,null,true,"","",collection.snapshot(),Map.of(),Map.of()));
            var input=new com.ktkps.tobattle.client.collection.TabletopInteraction(client);input.resize(640,360);input.tick(0);
            double ax=input.x(new Pose(-20,0,0)),bx=input.x(new Pose(20,0,0)),y=input.y(ORIGIN);
            var top=a.cards().getLast();var visual=client.body(top);
            input.pressCard(a.id(),top.id(),ax,y,0);input.move(ax+5,y,10_000_000);equal(1,input.held().size());
            input.move(bx,y,20_000_000);input.press(bx,y,1,25_000_000);equal(2,input.held().size());
            equal(b.cards().getLast(),input.held().getFirst());equal(top,input.held().getLast());
            equal(0,commands.size());equal(20,collection.snapshot().piles().getFirst().cards().size());
            input.release(ax-70,y+70,0,30_000_000);equal(1,commands.size());check(input.awaiting(),"Gesture disappeared before confirmation");
            var command=commands.getFirst();collection.place(command.picks(),command.target(),command.slot(),command.pose());
            client.accept(new com.ktkps.tobattle.network.CollectionProtocol.Update(session,command.request(),true,"","",collection.snapshot(),Map.of(),Map.of()));input.tick(40_000_000);
            check(!input.gesturing(),"Confirmed gesture is still captured");check(visual==client.body(top),"Held copy was substituted");
            equal(22,collection.snapshot().piles().stream().mapToInt(p->p.cards().size()).sum());equal(null,collection.snapshot().active());
        });
        checks.run("workspace windows: off-screen bodies, edge grips and fixed opposite resize edges",()->{
            var rect=new com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.Rect(80,50,340,230);
            var far=new com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.Rect(-270,300,600,500);
            var recovered=com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.recover(far,640,360,220,180);
            equal(far,recovered);check(recovered.right()>48&&recovered.y()<360,"Title bar cannot be recovered");
            var left=com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.resize(rect,1,-40,0,220,180);equal(rect.right(),left.right());equal(380,left.width());
            var corner=com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.resize(rect,1|4,-20,-15,220,180);equal(rect.right(),corner.right());equal(rect.bottom(),corner.bottom());
            var minimum=com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.resize(rect,1,1000,0,220,180);equal(220,minimum.width());equal(rect.right(),minimum.right());
            equal(2,com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.edges(rect,rect.right()+3,100));
            equal(2|8,com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.edges(rect,rect.right()-7,rect.bottom()-7));
            equal(new com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.Rect(0,0,640,360),com.ktkps.tobattle.client.collection.WorkspaceWindowGeometry.maximized(640,360));
        });
        checks.run("table fan drop: whole decks and single cards merge into a hidden inspected target",()->{
            for(boolean whole:List.of(true,false)){
                var collection=new CardCollection(rules());var source=pile(legal(20));var target=pile(legal(4));collection.insert(source);collection.insert(target);collection.move(source.id(),new Pose(-30,0,0));collection.move(target.id(),new Pose(30,0,0));
                var sent=new ArrayList<com.ktkps.tobattle.network.CollectionProtocol.Command>();var client=new com.ktkps.tobattle.client.collection.ClientCollection(sent::add);client.accept(new com.ktkps.tobattle.network.CollectionProtocol.Update(UUID.randomUUID(),null,true,"","",collection.snapshot(),Map.of(),Map.of()));
                var input=new com.ktkps.tobattle.client.collection.TabletopInteraction(client);input.resize(640,360);input.hidePile(target.id());
                double sx=input.x(new Pose(-30,0,0)),tx=input.x(new Pose(30,0,0)),y=input.y(ORIGIN);equal(null,input.hit(tx,y));
                if(whole)input.press(sx,y,0,0);else input.pressCard(source.id(),source.cards().getLast().id(),sx,y,0);
                input.move(sx+6,y,10_000_000);equal(whole?20:1,input.held().size());input.release(tx,y,0,20_000_000,target.id(),2);equal(1,sent.size());
                var command=sent.getFirst();equal(target.id(),command.target());equal(2,command.slot());collection.place(command.picks(),command.target(),command.slot(),command.pose());
                var placed=collection.snapshot().piles().stream().filter(p->p.id().equals(target.id())).findFirst().orElseThrow();equal(whole?source.cards().getFirst().id():source.cards().getLast().id(),placed.cards().get(2).id());
                equal(whole?24:5,collection.snapshot().piles().stream().filter(p->p.id().equals(target.id())).findFirst().orElseThrow().cards().size());equal(24,collection.snapshot().piles().stream().mapToInt(p->p.cards().size()).sum());
            }
        });
        checks.run("fan insertion: pointer chooses a gap and ignores copies carried out of the same deck",()->{
            var prints=new ArrayList<com.ktkps.tobattle.client.cards.CardFanScene.Print>();for(int i=0;i<7;i++)prints.add(new com.ktkps.tobattle.client.cards.CardFanScene.Print(UUID.randomUUID(),new com.ktkps.tobattle.core.Battle.Face("Card "+i,"",0),null));
            var fan=new com.ktkps.tobattle.client.cards.CardFanScene(prints,true,0);for(int tick=0;tick<180;tick++)fan.update(960,540,-10000,-10000,tick*20_000_000L);fan.interactive(false);
            var center=fan.cards().get(3).pose();equal(3,fan.insertionIndex(center.x()-1,center.y(),Set.of()));equal(4,fan.insertionIndex(center.x()+1,center.y(),Set.of()));
            equal(2,fan.insertionIndex(center.x()-1,center.y(),Set.of(prints.getFirst().id())));
            var first=fan.cards().getFirst().pose();var last=fan.cards().getLast().pose();equal(0,fan.insertionIndex(first.x()-10,first.y(),Set.of()));equal(7,fan.insertionIndex(last.x()+10,last.y(),Set.of()));
        });
        checks.run("table click: inspection is local and does not mutate ownership",()->{
            var collection=new CardCollection(rules());var deck=pile(legal(20));collection.insert(deck);
            var sent=new ArrayList<com.ktkps.tobattle.network.CollectionProtocol.Command>();var client=new com.ktkps.tobattle.client.collection.ClientCollection(sent::add);
            client.accept(new com.ktkps.tobattle.network.CollectionProtocol.Update(UUID.randomUUID(),null,true,"","",collection.snapshot(),Map.of(),Map.of()));
            var input=new com.ktkps.tobattle.client.collection.TabletopInteraction(client);input.resize(640,360);input.tick(0);double x=input.x(ORIGIN),y=input.y(ORIGIN);
            var before=collection.snapshot();input.press(x,y,0,0);equal(com.ktkps.tobattle.client.collection.TabletopInteraction.Press.OPEN,input.release(x,y,0,100_000_000));check(sent.isEmpty(),"Inspection sends a gameplay mutation");equal(before,collection.snapshot());
            input.press(x,y,0,200_000_000);input.tick(500_000_000);equal(20,input.held().size());input.cancel();check(!input.gesturing(),"Cancelled gesture still holds cards");
        });
        checks.run("legacy drop: indexed reorder and multi-source refusal conserve every owned copy", () -> {
            var collection=new CardCollection(rules());var deck=pile(legal(20));var other=pile(legal(4));collection.insert(deck);collection.insert(other);
            collection.place(List.of(new CardCollection.Pick(deck.id(),null)),deck.id(),-1,ORIGIN);
            var top=deck.cards().getLast();collection.place(List.of(new CardCollection.Pick(deck.id(),top.id())),deck.id(),2,ORIGIN);
            equal(top,collection.snapshot().piles().stream().filter(p->p.id().equals(deck.id())).findFirst().orElseThrow().cards().get(2));
            var before=collection.snapshot();
            rejects(()->collection.place(List.of(new CardCollection.Pick(deck.id(),top.id()),new CardCollection.Pick(other.id(),UUID.randomUUID())),deck.id(),0,ORIGIN),"Missing card");equal(before,collection.snapshot());
            rejects(()->collection.place(List.of(new CardCollection.Pick(deck.id(),top.id()),new CardCollection.Pick(deck.id(),top.id())),deck.id(),0,ORIGIN),"Duplicate gesture");equal(before,collection.snapshot());
            collection.place(List.of(new CardCollection.Pick(other.id(),null)),deck.id(),3,ORIGIN);
            equal(other.cards(),collection.snapshot().piles().getFirst().cards().subList(3,7));equal(24,collection.snapshot().piles().getFirst().cards().size());
        });
        checks.run("collection storage: schema four docking is ignored without losing cards",()->{
            var collection=new CardCollection(rules());var deck=pile(legal(20));collection.insert(deck);var stored=CollectionStorage.write(collection.snapshot());stored.putInt("schema",4);stored.putUUID("inspected",deck.id());
            equal(collection.snapshot(),CollectionStorage.read(stored,rules()).snapshot());check(!CollectionStorage.write(collection.snapshot()).hasUUID("inspected"),"New saves retain UI docking state");
        });
        checks.run("collection: deck size and rarity boundaries", () -> {
            DeckRules rules = rules();
            check(!rules.validate(legalDeck(19)).valid(), "19 must fail");
            check(rules.validate(legalDeck(20)).valid(), "20 must pass");
            check(rules.validate(legalDeck(100)).valid(), "100 must pass");
            check(!rules.validate(legalDeck(101)).valid(), "101 must fail");
            var cards = new ArrayList<>(legalDeck(20)); cards.add("test:c0");
            check(!rules.validate(cards).valid(), "Fifth ordinary copy must fail");
            cards = new ArrayList<>(legalDeck(20)); cards.add("test:legend");
            check(rules.validate(cards).valid(), "One legendary must pass"); cards.add("test:legend");
            check(!rules.validate(cards).valid(), "Second legendary must fail");
            cards = new ArrayList<>(legalDeck(20)); cards.add("test:unknown");
            check(!rules.validate(cards).valid(), "Unknown definition must fail");
        });
        checks.run("collection: transfer preserves copy identity and deactivates invalid deck", () -> {
            var collection = new CardCollection(rules()); var pile = pile(legalDeck(20)); collection.insert(pile);
            check(collection.activate(pile.id()), "Activation failed");
            var copy = pile.cards().getFirst(); UUID destination = UUID.randomUUID();
            collection.transfer(pile.id(), copy.id(), destination, ORIGIN);
            equal(null, collection.snapshot().active());
            equal(copy, collection.snapshot().piles().stream().filter(p -> p.id().equals(destination)).findFirst().orElseThrow().cards().getFirst());
            collection.merge(destination, pile.id());
            equal(20, collection.snapshot().piles().getFirst().cards().size());
            equal(null, collection.snapshot().active());
            check(collection.activate(pile.id()), "Explicit reactivation failed");
            var restored = CardCollection.restore(rules(), collection.snapshot()); equal(collection.snapshot(), restored.snapshot());
        });
        checks.run("collection: refused operations are atomic and cannot duplicate copies", () -> {
            var collection = new CardCollection(rules()); var pile = pile(legal(20)); collection.insert(pile);
            var before = collection.snapshot();
            var repeated = Collections.nCopies(20, pile.cards().getFirst().id());
            rejects(() -> collection.reorder(pile.id(), repeated), "exactly once");
            equal(before, collection.snapshot());
            rejects(() -> collection.insert(new CardCollection.Pile(UUID.randomUUID(), pile.cards(), "Copy", ORIGIN)), "Duplicate card");
            equal(before, collection.snapshot());
            rejects(() -> collection.transfer(pile.id(), UUID.randomUUID(), UUID.randomUUID(), ORIGIN), "Missing card");
            equal(before, collection.snapshot());
        });
        checks.run("collection: active target becomes invalid after merging fifth copy", () -> {
            var collection = new CardCollection(rules()); var deck = pile(legal(20)); var extra = pile(List.of("test:c0"));
            collection.insert(deck); collection.insert(extra); collection.activate(deck.id());
            collection.merge(extra.id(), deck.id()); equal(null, collection.snapshot().active());
            check(!collection.activate(deck.id()), "Invalid deck activated");
        });
        checks.run("collection: finish belongs to one copy and preserves deck eligibility", () -> {
            var collection=new CardCollection(rules());var deck=pile(legalDeck(20));collection.insert(deck);collection.activate(deck.id());
            var copy=deck.cards().getFirst();var other=deck.cards().get(1);long before=collection.snapshot().revision();
            collection.finish(deck.id(),copy.id(),com.ktkps.tobattle.core.CardFinish.HOLO.id());
            var next=collection.snapshot();equal(copy.id(),next.piles().getFirst().cards().getFirst().id());
            equal(com.ktkps.tobattle.core.CardFinish.HOLO.id(),next.piles().getFirst().cards().getFirst().finish());
            equal(other,next.piles().getFirst().cards().get(1));equal(deck.id(),next.active());check(next.revision()>before,"Finish did not advance revision");
            collection.finish(deck.id(),copy.id(),com.ktkps.tobattle.core.CardFinish.STANDARD.id());equal(copy,collection.snapshot().piles().getFirst().cards().getFirst());
            var snapshot=collection.snapshot();rejects(()->collection.finish(deck.id(),UUID.randomUUID(),"holographic"),"Missing card");equal(snapshot,collection.snapshot());
            rejects(()->collection.finish(deck.id(),copy.id(),"invalid"),"Unknown card finish");equal(snapshot,collection.snapshot());
        });
        checks.run("collection: export inspector copy preserves identity and invalidates active deck", () -> {
            var collection=new CardCollection(rules());var deck=pile(legalDeck(20));collection.insert(deck);collection.activate(deck.id());
            var copy=deck.cards().get(3);var extracted=collection.remove(deck.id(),copy.id());
            equal(List.of(copy),extracted.cards());check(!deck.id().equals(extracted.id()),"Split reused occupied pile identity");
            equal(19,collection.snapshot().piles().getFirst().cards().size());equal(null,collection.snapshot().active());
            check(collection.snapshot().piles().getFirst().cards().stream().noneMatch(c->c.id().equals(copy.id())),"Export duplicated copy");
            var before=collection.snapshot();rejects(()->collection.remove(deck.id(),copy.id()),"Missing card");equal(before,collection.snapshot());
            collection.insert(extracted);equal(20,collection.snapshot().piles().stream().mapToInt(p->p.cards().size()).sum());
            equal(extracted,collection.remove(extracted.id(),copy.id()));
        });
        checks.run("mob assignment: temperament health and damage order species strength", () -> {
            double peaceful=MobDeckSelection.strength(MobDeckSelection.Temperament.PEACEFUL,20,4);
            double neutral=MobDeckSelection.strength(MobDeckSelection.Temperament.NEUTRAL,20,4);
            double hostile=MobDeckSelection.strength(MobDeckSelection.Temperament.HOSTILE,20,4);
            check(peaceful<neutral&&neutral<hostile,"Temperament does not order equal attributes");
            check(MobDeckSelection.strength(MobDeckSelection.Temperament.HOSTILE,40,4)>hostile,"Health does not increase strength");
            check(MobDeckSelection.strength(MobDeckSelection.Temperament.HOSTILE,20,10)>hostile,"Damage does not increase strength");
            equal(100.0,MobDeckSelection.strength(MobDeckSelection.Temperament.HOSTILE,10000,1000));
            rejects(()->MobDeckSelection.strength(MobDeckSelection.Temperament.PEACEFUL,Double.NaN,0),"Invalid base");
        });
        checks.run("mob assignment: proximity biases weak and strong species without excluding extremes", () -> {
            var decks=List.of(new MobDeckSelection.Candidate("test:low",15),new MobDeckSelection.Candidate("test:high",85));
            int lowForWeak=0,lowForStrong=0;
            for(int i=0;i<1000;i++){
                double sample=(i+.5)/1000;
                if(MobDeckSelection.choose(15,decks,sample).orElseThrow().equals("test:low"))lowForWeak++;
                if(MobDeckSelection.choose(85,decks,sample).orElseThrow().equals("test:low"))lowForStrong++;
            }
            check(lowForWeak>950&&lowForStrong<50,"Assignment does not follow species strength");
            check(MobDeckSelection.weight(15,85)>0,"Distant decks became impossible");
            equal(MobDeckSelection.choose(50,decks,.2),MobDeckSelection.choose(50,List.of(decks.getLast(),decks.getFirst()),.2));
            check(MobDeckSelection.choose(50,List.of(),.5).isEmpty(),"Empty catalog produced a deck");
        });
        checks.run("mob collections: exclusive editors and atomic switches", () -> {
            var editors=new com.ktkps.tobattle.server.CollectionEditors();
            var content=new com.ktkps.tobattle.content.CollectionContent(new com.ktkps.tobattle.core.BattleContent(Map.of(),Map.of()),rules());
            UUID a=UUID.randomUUID(),b=UUID.randomUUID();
            var first=editors.open(a,true,"minecraft:zombie",content).orElseThrow();
            check(editors.open(b,true,"minecraft:zombie",content).isEmpty(),"Second editor acquired occupied type");
            var second=editors.open(b,true,"minecraft:skeleton",content).orElseThrow();
            check(editors.open(a,true,"minecraft:skeleton",content).isEmpty(),"Busy switch succeeded");
            equal(first,editors.get(a));equal(second,editors.get(b));
            var reopened=editors.open(a,true,"minecraft:zombie",content).orElseThrow();
            check(!editors.close(a,first.id()),"Stale close released current editor");equal(reopened,editors.owner("minecraft:zombie"));
            check(editors.close(a,reopened.id()),"Owner could not close");
            check(editors.open(b,true,"minecraft:zombie",content).isPresent(),"Released type remains busy");
            equal(null,editors.owner("minecraft:skeleton"));editors.clear();equal(List.of(),editors.all());
        });
        checks.run("mob collections: personal switch and reload preserve lock ownership", () -> {
            var editors=new com.ktkps.tobattle.server.CollectionEditors();
            var content=new com.ktkps.tobattle.content.CollectionContent(new com.ktkps.tobattle.core.BattleContent(Map.of(),Map.of()),rules());
            UUID a=UUID.randomUUID(),b=UUID.randomUUID();var initial=editors.open(a,true,"minecraft:zombie",content).orElseThrow();
            editors.refresh(a,content);equal(initial.id(),editors.get(a).id());equal(a,editors.owner("minecraft:zombie").editor());
            editors.open(a,false,"",content).orElseThrow();equal(null,editors.owner("minecraft:zombie"));
            editors.open(b,true,"minecraft:zombie",content).orElseThrow();
            editors.release(a);equal(b,editors.owner("minecraft:zombie").editor());editors.release(b);equal(null,editors.owner("minecraft:zombie"));
        });
        checks.run("collection client: closing old screen does not close a new session", () -> {
            List<com.ktkps.tobattle.network.CollectionProtocol.Command> commands=new ArrayList<>();
            var client=new com.ktkps.tobattle.client.collection.ClientCollection(commands::add);
            UUID old=UUID.randomUUID(),current=UUID.randomUUID();
            client.accept(new com.ktkps.tobattle.network.CollectionProtocol.Update(old,null,true,"","minecraft:zombie",MobCollection.EMPTY.table(),Map.of(),Map.of()));
            client.accept(new com.ktkps.tobattle.network.CollectionProtocol.Update(current,null,true,"","minecraft:skeleton",MobCollection.EMPTY.table(),Map.of(),Map.of()));
            client.close(old);equal(current,client.update().session());equal(0,commands.size());
            client.close(current);equal(null,client.update());equal(1,commands.size());equal(current,commands.getFirst().session());
        });
        checks.run("mob collections: missing hero clears activation without automatic reassignment", () -> {
            var collection=new CardCollection(rules());var deck=pile(legalDeck(20));collection.insert(deck);collection.activate(deck.id());
            var workspace=new MobCollection(collection.snapshot());
            var content=new com.ktkps.tobattle.core.BattleContent(Map.of(),Map.of());
            var next=workspace.revalidate(new DeckRules(Map.of()),content);equal(null,next.table().active());
            check(next.table().revision()>workspace.table().revision(),"Invalidation did not advance revision");
            equal(next,next.revalidate(new DeckRules(Map.of()),content));

        });
        checks.run("mob collections: removed definitions are pruned before publication", () -> {
            var kept=new com.ktkps.tobattle.core.CardDefinition("test:c0",com.ktkps.tobattle.core.CardDefinition.Type.CREATURE,0,1,1,0,
                    com.ktkps.tobattle.core.CardDefinition.Departure.DEFAULT,Set.of(),"Kept","",Map.of(),Map.of(),Map.of(),
                    new com.ktkps.tobattle.core.ProgramData.Schema(Map.of()),false,true,com.ktkps.tobattle.core.EffectRuntime.Access.OWN,true);
            var content=new com.ktkps.tobattle.core.BattleContent(Map.of(kept.id(),kept),Map.of());
            var mixed=pile(List.of("test:c0","test:removed"));var removed=pile(List.of("test:removed"));
            var workspace=new MobCollection(new CardCollection.Snapshot(7,List.of(mixed,removed),removed.id()));
            var next=workspace.revalidate(rules(),content);
            equal(8L,next.table().revision());equal(null,next.table().active());equal(1,next.table().piles().size());
            var surviving=next.table().piles().getFirst();equal(mixed.id(),surviving.id());equal(mixed.name(),surviving.name());equal(mixed.pose(),surviving.pose());
            equal(List.of(mixed.cards().getFirst()),surviving.cards());
            equal(next,next.revalidate(rules(),content));
            equal(next,new MobCollection(CollectionStorage.read(CollectionStorage.write(next.table()),rules()).snapshot()));
        });
        checks.run("collection persistence: identity layout and activation", () -> {
            var collection=new CardCollection(rules());var deck=pile(legal(20));collection.insert(deck);
            collection.move(deck.id(),new Pose(54,-12,37));collection.rename(deck.id(),"Моя колода");collection.activate(deck.id());
            equal(collection.snapshot(),CollectionStorage.read(CollectionStorage.write(collection.snapshot()),rules()).snapshot());
        });
        checks.run("collection: reload invalidates activation and duplicate restored copies are rejected", () -> {
            var collection = new CardCollection(rules()); var deck = pile(legal(20)); collection.insert(deck); collection.activate(deck.id());
            var changed = new DeckRules(Map.of()); collection.updateRules(changed);
            equal(null, collection.snapshot().active());
            var duplicate = new CardCollection.Pile(UUID.randomUUID(), deck.cards(), "Duplicate", ORIGIN);
            rejects(() -> CardCollection.restore(rules(), new CardCollection.Snapshot(0, List.of(deck, duplicate), null)), "Duplicate card");
        });
        checks.run("collection wire: UTF-8 faces and UUID keys round trip without executable content", () -> {
            var deck = pile(legal(20)); var collection = new CardCollection(rules()); collection.insert(deck);
            var update = new com.ktkps.tobattle.network.CollectionProtocol.Update(UUID.randomUUID(), null, true, "Сохранено", "minecraft:zombie", collection.snapshot(), Map.of(deck.id(), collection.eligibility(deck.id())), Map.of(),List.of(new com.ktkps.tobattle.network.CollectionProtocol.MobType("minecraft:zombie","entity.minecraft.zombie")),true,false,Map.of("test:starter",20));
            var json = com.ktkps.tobattle.network.CollectionNetwork.JSON.toJson(update);
            equal(update, com.ktkps.tobattle.network.CollectionNetwork.JSON.fromJson(json, com.ktkps.tobattle.network.CollectionProtocol.Update.class));
            var command = new com.ktkps.tobattle.network.CollectionProtocol.Command(update.session(), UUID.randomUUID(), 2, com.ktkps.tobattle.network.CollectionProtocol.Action.DROP,
                    deck.id(), UUID.randomUUID(), deck.cards().getFirst().id(), new Pose(12, -8, 32), "", -1, List.of(new CardCollection.Pick(deck.id(), deck.cards().getFirst().id())));
            var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            try {
                com.ktkps.tobattle.network.CollectionNetwork.Input.CODEC.encode(buffer, new com.ktkps.tobattle.network.CollectionNetwork.Input(command));
                equal(command, com.ktkps.tobattle.network.CollectionNetwork.Input.CODEC.decode(buffer).value()); equal(0, buffer.readableBytes());
            } finally { buffer.release(); }
            String text = "a".repeat(23_999) + "🐉" + "b".repeat(25_000);
            StringBuilder assembled = new StringBuilder();
            var parts = com.ktkps.tobattle.network.CollectionNetwork.fragments(text); UUID transfer = UUID.randomUUID();
            for (int index = 0; index < parts.size(); index++) {
                var bytes = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
                try {
                    com.ktkps.tobattle.network.CollectionNetwork.Part.CODEC.encode(bytes, new com.ktkps.tobattle.network.CollectionNetwork.Part(transfer, index, parts.size(), parts.get(index)));
                    assembled.append(com.ktkps.tobattle.network.CollectionNetwork.Part.CODEC.decode(bytes).text());
                } finally { bytes.release(); }
            }
            equal(text, assembled.toString());
        });
        checks.run("collection client: same visual copy survives split, merge and rejected movement", () -> {
            var collection = new CardCollection(rules()); var deck = pile(legal(20)); collection.insert(deck);
            var client = new com.ktkps.tobattle.client.collection.ClientCollection(); UUID session = UUID.randomUUID();
            java.util.function.Consumer<Boolean> publish = accepted -> client.accept(new com.ktkps.tobattle.network.CollectionProtocol.Update(session, null, accepted, "", "", collection.snapshot(), Map.of(), Map.of()));
            publish.accept(true); var copy = deck.cards().getFirst(); var visual = client.body(copy);
            UUID target = UUID.randomUUID(); collection.transfer(deck.id(), copy.id(), target, new Pose(20, 10, 0)); publish.accept(true);
            check(visual == client.body(copy), "Split replaced visual identity"); equal(new Pose(20, 10, 0), visual.pose());
            collection.merge(target, deck.id()); publish.accept(true); check(visual == client.body(copy), "Merge replaced visual identity");
            visual.place(new Pose(40, 40, 0)); visual.release(100, 0); publish.accept(false);
            equal(deck.pose(), visual.pose()); check(!visual.flying, "Refused motion is still flying");
            visual.release(80, 0); var end = com.ktkps.tobattle.scene.SceneMotion.advance(new com.ktkps.tobattle.scene.SceneMotion.State(deck.pose(), 80, 0, 0), 10, true).pose();
            collection.move(deck.id(), end); publish.accept(true); client.tick(10); equal(end, visual.pose());
        });
    }
}
