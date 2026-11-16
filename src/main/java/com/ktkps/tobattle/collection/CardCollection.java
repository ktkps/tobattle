package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.core.BoardGeometry.Pose;
import com.ktkps.tobattle.core.CardDefinition;
import com.ktkps.tobattle.core.CardFinish;
import java.util.*;

/** Authoritative collection aggregate. All exposed state is immutable; every copy belongs to one pile. */
public final class CardCollection {
    public static final int MAX_GESTURE_PICKS = 256;
    public static final com.ktkps.tobattle.scene.SceneMotion.Bounds DEFAULT_TABLE_BOUNDS =
            new com.ktkps.tobattle.scene.SceneMotion.Bounds(130,64);
    public record Copy(UUID id, String definition, String finish, int foilSeed) {
        public Copy(UUID id,String definition){this(id,definition,CardFinish.STANDARD.id());}
        public Copy(UUID id,String definition,String finish){this(id,definition,finish,Objects.requireNonNull(id).hashCode());}
        public Copy { Objects.requireNonNull(id); CardDefinition.requireId(definition); finish=CardFinish.fromId(finish).id(); }
        public com.ktkps.tobattle.core.Battle.CardPrint print(){
            return new com.ktkps.tobattle.core.Battle.CardPrint(definition,finish,foilSeed);
        }
    }
    public record Pile(UUID id, List<Copy> cards, String name, Pose pose) {
        public Pile {
            Objects.requireNonNull(id); Objects.requireNonNull(pose);
            cards = List.copyOf(cards); Objects.requireNonNull(name);
            if (cards.isEmpty() || cards.size() > 100_000) throw new IllegalArgumentException("Invalid pile size");
            if (name.length() > 128) throw new IllegalArgumentException("Pile name too long");
        }
    }
    public record Snapshot(long revision, List<Pile> piles, UUID active, UUID inspected) {
        public Snapshot(long revision, List<Pile> piles, UUID active) { this(revision, piles, active, null); }
        public Snapshot { piles = List.copyOf(piles); }
    }
    /** A null copy selects the entire source pile. Selections are ordered bottom-to-top. */
    public record Pick(UUID pile, UUID copy) { public Pick { Objects.requireNonNull(pile); } }
    private final LinkedHashMap<UUID, Pile> piles = new LinkedHashMap<>();
    private DeckRules rules;
    private UUID active;
    private UUID inspected;
    private long revision;

    public CardCollection(DeckRules rules) { this.rules = Objects.requireNonNull(rules); }
    public static CardCollection restore(DeckRules rules, Snapshot snapshot) {
        if (snapshot.revision() < 0) throw new IllegalArgumentException("Invalid revision");
        CardCollection result = new CardCollection(rules);
        Set<UUID> copies = new HashSet<>();
        for (Pile pile : snapshot.piles()) {
            if (result.piles.putIfAbsent(pile.id(), pile) != null) throw new IllegalArgumentException("Duplicate pile");
            for (Copy card : pile.cards()) if (!copies.add(card.id())) throw new IllegalArgumentException("Duplicate card copy");
        }
        result.revision = snapshot.revision(); result.active = snapshot.active(); result.inspected = snapshot.inspected();
        result.reconcileActive();
        return result;
    }
    public Snapshot snapshot() { return new Snapshot(revision, List.copyOf(piles.values()), active, inspected); }
    public DeckRules.Result eligibility(UUID pile) { return rules.validate(require(pile).cards().stream().map(Copy::definition).toList()); }
    public void updateRules(DeckRules rules) {
        this.rules = Objects.requireNonNull(rules); reconcileActive(); revision++;
    }
    /** Only trusted server issuance/import code calls this; clients cannot supply new copies. */
    public void insert(Pile pile) {
        if (piles.containsKey(pile.id())) throw new IllegalArgumentException("Duplicate pile");
        Set<UUID> ids = new HashSet<>();
        piles.values().forEach(p -> p.cards().forEach(c -> ids.add(c.id())));
        for (Copy copy : pile.cards()) if (!ids.add(copy.id())) throw new IllegalArgumentException("Duplicate card copy");
        piles.put(pile.id(), pile); changed();
    }
    public void move(UUID id, Pose pose) {
        Pile old = require(id); piles.put(id, new Pile(id, old.cards(), old.name(), pose)); if (id.equals(inspected)) inspected = null; changed();
    }
    /** One validated cutover for a complete gesture, including right-click pickups and inspector insertion. */
    public void place(List<Pick> picks, UUID targetId, int index, Pose pose, boolean inspect) {
        Objects.requireNonNull(targetId); Objects.requireNonNull(pose);
        if (picks.isEmpty() || picks.size() > MAX_GESTURE_PICKS) throw new IllegalArgumentException("Invalid gesture selections");
        List<Copy> moving = new ArrayList<>(); Set<UUID> chosen = new HashSet<>(); Set<UUID> sources = new HashSet<>();
        for (Pick pick : picks) {
            Pile source = require(pick.pile()); sources.add(source.id());
            var selected = pick.copy() == null ? source.cards() : source.cards().stream().filter(c -> c.id().equals(pick.copy())).toList();
            if (selected.isEmpty()) throw new IllegalArgumentException("Missing card copy");
            for (Copy card : selected) {
                if (!chosen.add(card.id())) throw new IllegalArgumentException("Duplicate gesture copy"); moving.add(card);
            }
        }
        Pile target = piles.get(targetId);
        List<Copy> destination = new ArrayList<>(target == null ? List.of() : target.cards().stream().filter(c -> !chosen.contains(c.id())).toList());
        if (index < -1 || index > destination.size()) throw new IllegalArgumentException("Invalid insertion index");
        destination.addAll(index == -1 ? destination.size() : index, moving);
        if (inspect && destination.size() < 2) throw new IllegalArgumentException("Inspector needs a pile");
        String name = target == null ? "" : target.name();
        if (target == null && picks.size() == 1 && picks.getFirst().copy() == null) name = require(picks.getFirst().pile()).name();
        Pile replacement = new Pile(targetId, destination, name, target == null || sources.contains(targetId) ? pose : target.pose());
        Map<UUID, Pile> next = new LinkedHashMap<>(piles);
        for (UUID sourceId : sources) {
            Pile source = require(sourceId); var remaining = source.cards().stream().filter(c -> !chosen.contains(c.id())).toList();
            if (remaining.isEmpty()) next.remove(sourceId);
            else next.put(sourceId, new Pile(sourceId, remaining, source.name(), source.pose()));
        }
        next.put(targetId, replacement);
        // Replacing the inspector returns its former pile to the felt at the supplied departure position.
        if (inspect && inspected != null && !inspected.equals(targetId) && next.containsKey(inspected)) {
            Pile old = next.get(inspected); next.put(inspected, new Pile(old.id(), old.cards(), old.name(), pose));
        }
        UUID nextActive = active;
        if (active != null && !next.containsKey(active) && sources.contains(active)) nextActive = targetId;
        piles.clear(); piles.putAll(next); active = nextActive;
        if (inspect) inspected = targetId;
        else if (targetId.equals(inspected)) inspected = null;
        changed();
    }
    /** Changes presentation of one owned copy without replacing its identity or affecting deck limits. */
    public void finish(UUID pileId,UUID copyId,String finish) {
        Pile pile=require(pileId);CardFinish.fromId(finish);
        if(pile.cards().stream().noneMatch(c->c.id().equals(copyId)))throw new IllegalArgumentException("Missing card copy");
        var cards=pile.cards().stream().map(c->c.id().equals(copyId)?new Copy(c.id(),c.definition(),finish,c.foilSeed()):c).toList();
        piles.put(pileId,new Pile(pile.id(),cards,pile.name(),pile.pose()));changed();
    }
    /** Export a selected copy, or the whole pile when copyId is null. */
    public Pile remove(UUID pileId,UUID copyId) {
        if(copyId==null)return remove(pileId);
        Pile pile=require(pileId);
        Copy copy=pile.cards().stream().filter(c->c.id().equals(copyId)).findFirst().orElseThrow(()->new IllegalArgumentException("Missing card copy"));
        if(pile.cards().size()==1)return remove(pileId);
        var remaining=pile.cards().stream().filter(c->!c.id().equals(copyId)).toList();
        piles.put(pileId,new Pile(pileId,remaining,pile.name(),pile.pose()));changed();
        return new Pile(UUID.randomUUID(),List.of(copy),"",pile.pose());
    }
    public void rename(UUID id, String name) {
        Pile old = require(id); piles.put(id, new Pile(id, old.cards(), name, old.pose())); changed();
    }
    public boolean activate(UUID id) {
        if (id != null && !eligibility(id).valid()) return false;
        active = id; revision++; return true;
    }
    public void merge(UUID sourceId, UUID targetId) {
        if (sourceId.equals(targetId)) throw new IllegalArgumentException("Same pile");
        place(List.of(new Pick(sourceId, null)), targetId, -1, require(targetId).pose(), targetId.equals(inspected));
    }
    public void transfer(UUID sourceId, UUID copyId, UUID targetId, Pose splitPose) {
        if (sourceId.equals(targetId)) throw new IllegalArgumentException("Same pile");
        Pile target = piles.get(targetId);
        place(List.of(new Pick(sourceId, copyId)), targetId, -1, target == null ? splitPose : target.pose(), targetId.equals(inspected));
    }
    public void reorder(UUID id, List<UUID> order) {
        Pile pile = require(id);
        Map<UUID, Copy> byId = new HashMap<>(); pile.cards().forEach(c -> byId.put(c.id(), c));
        if (order.size() != byId.size() || new HashSet<>(order).size() != byId.size() || !byId.keySet().containsAll(order))
            throw new IllegalArgumentException("Order must contain each copy exactly once");
        piles.put(id, new Pile(id, order.stream().map(byId::get).toList(), pile.name(), pile.pose())); changed();
    }
    /** Minecraft transfer boundary must commit inventory insertion together with this removal. */
    public Pile remove(UUID id) {
        Pile pile = require(id); piles.remove(id); changed(); return pile;
    }
    private Pile require(UUID id) {
        Pile pile = piles.get(id); if (pile == null) throw new IllegalArgumentException("Missing pile"); return pile;
    }
    private void changed() { reconcileActive(); revision++; }
    private void reconcileActive() {
        if (active != null && (!piles.containsKey(active) || !eligibility(active).valid())) active = null;
        if (inspected != null && (!piles.containsKey(inspected) || piles.get(inspected).cards().size() < 2)) inspected = null;
    }
}
