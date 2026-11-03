package com.ktkps.tobattle.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Authoritative command boundary. No Minecraft, transport or presentation dependencies. */
public final class Battle {
    public enum Zone { PLAY_AREA, SACRIFICE_AREA, HAND, DRAW, DISCARD, VOID, ASH }
    public enum Stage { MULLIGAN, START, ACTIVE, END_LOCK, ATTACKS, END_EFFECTS, CLEANUP, WAITING, FINISHED, FAULTED }
    public enum Status { APPLIED, REFUSED, FAILED }
    /** Definition and cosmetic finish travel together through the initial shuffle. */
    public record CardPrint(String definition, String finish, int foilSeed) {
        public CardPrint(String definition,String finish){this(definition,finish,0);}
        public CardPrint { CardDefinition.requireId(definition); finish=CardFinish.fromId(finish).id(); }
    }
    public record HeroVitals(int health,int maximumHealth) {
        public HeroVitals {if(health<=0||maximumHealth<health)throw new IllegalArgumentException("Invalid initial hero health");}
    }
    public record Participant(UUID id, CardPrint hero, List<CardPrint> cards,HeroVitals vitals, String name) {
        public Participant(UUID id,CardPrint hero,List<CardPrint> cards,HeroVitals vitals){this(id,hero,cards,vitals,null);}
        public Participant(UUID id,CardPrint hero,List<CardPrint> cards){this(id,hero,cards,null);}
        public Participant { Objects.requireNonNull(id); Objects.requireNonNull(hero); cards = List.copyOf(cards); }
        public Participant(UUID id, String hero, List<String> deck) {
            this(id,new CardPrint(hero,CardFinish.STANDARD.id()),deck.stream().map(card -> new CardPrint(card,CardFinish.STANDARD.id())).toList());
        }
    }
    public record Event(long sequence, BattleChange.Kind kind, Map<UUID, BattleChange> projections, String diagnostic) {
        public Event { Objects.requireNonNull(kind); projections = Map.copyOf(projections); }
        public Set<UUID> viewers() { return projections.keySet(); }
    }
    /** Server-internal facts; these must pass through visibility filtering before network delivery. */
    public record Transition(Status status, String reason, long revision, List<Event> events) {
        public Transition { events = List.copyOf(events); }
    }
    public enum BuildingSlot { NONE, PERSONAL, SHARED }
    public enum SlotKind { CREATURE, BUILDING, SHARED_BUILDING }
    /** Public occupancy, independent of card face visibility and physical coordinates. */
    public record SlotClaim(SlotKind kind,int index){
        public SlotClaim{Objects.requireNonNull(kind);if(index<0 || kind!=SlotKind.CREATURE && index!=0)throw new IllegalArgumentException("Invalid slot claim");}
    }
    public record Stats(CardDefinition.Type type, int attack, int health, int maximumHealth, int durability,
                        boolean attackAllowed, boolean entryAttackAllowed, int targetPriority,
                        boolean attackReady, boolean attackSkipped,int level,BuildingSlot buildingSlot,boolean demolition,Set<String> tags) {
        public boolean rangedAttack(){return tags.contains(CardDefinition.RANGED_ATTACK_TAG);}
        public Stats {
            Objects.requireNonNull(type);Objects.requireNonNull(buildingSlot);
            tags=Set.copyOf(tags);if(tags.size()>64)throw new IllegalArgumentException("Too many visible tags");tags.forEach(CardDefinition::requireId);
            if(level<1 || level>4 || type!=CardDefinition.Type.BUILDING && (level!=1 || buildingSlot!=BuildingSlot.NONE || demolition))
                throw new IllegalArgumentException("Invalid building attributes");
        }
        public Stats(CardDefinition.Type type,int attack,int health,int maximumHealth,int durability,boolean attackAllowed,
                     boolean entryAttackAllowed,int targetPriority,boolean attackReady,boolean attackSkipped){
            this(type,attack,health,maximumHealth,durability,attackAllowed,entryAttackAllowed,targetPriority,attackReady,attackSkipped,1,BuildingSlot.NONE,false,Set.of());
        }
    }
    public record CardView(long id, UUID controller, Zone zone, String visibleDefinition, Stats visibleStats,
                           BoardGeometry.Pose pose, Face face, Long attackTarget, long zoneOrder,SlotClaim slot) {}
    /** Allowlisted visual data only. Definition data and executable programs never enter the face. */
    public record Art(String item, String entity, String frame, long seed, String finish, int foilSeed, UUID participant) {
        public Art(String item,String entity,String frame,long seed,String finish,int foilSeed){this(item,entity,frame,seed,finish,foilSeed,null);}
        public Art(String item,String entity,String frame,long seed){this(item,entity,frame,seed,CardFinish.STANDARD.id(),0);}
        public Art withFinish(String value,int foilSeed){return new Art(item,entity,frame,seed,value,foilSeed,participant);}
        public Art {
            finish=CardFinish.fromId(finish).id();
            item = visualId(item); entity = visualId(entity);
            frame = Set.of("common", "rare", "mythic", "legendary").contains(frame == null ? "" : frame) ? frame : "common";
        }
        private static String visualId(String value) {
            return value != null && value.length() <= 128 && value.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+") ? value : "";
        }
    }
    /** Display-only definitions authored by the datapack; they never enable a mechanic. */
    public record Keyword(String title,String description) {
        public Keyword {
            Objects.requireNonNull(title);Objects.requireNonNull(description);
            if(title.isBlank() || title.length()>64 || description.length()>1024)
                throw new IllegalArgumentException("Invalid keyword text");
        }
    }
    /** Public printed reference values; independent of current gameplay and paid display cost. */
    public record PrintedNumbers(int cost,int attack,int health,int durability) {}
    public record Face(String name, String description, int cost, Art art,List<Keyword> keywords,PrintedNumbers printed,int displayCost) {
        public Face(String name,String description,int cost,Art art,List<Keyword> keywords){this(name,description,cost,art,keywords,new PrintedNumbers(cost,0,0,0),cost);}
        public Face {Objects.requireNonNull(printed);keywords=List.copyOf(keywords);if(keywords.size()>12)throw new IllegalArgumentException("Too many keyword definitions");}
        public Face(String name,String description,int cost,Art art){this(name,description,cost,art,List.of());}
        public Face(String name, String description, int cost) { this(name, description, cost, new Art("", "", "common", 0)); }
        public Face withFinish(String value,int foilSeed) {
            return new Face(name,description,cost,(art==null?new Art("","","common",0):art).withFinish(value,foilSeed),keywords,printed,displayCost);
        }
    }
    public static Face face(CardDefinition definition, int cost) {
        Object raw = definition.data().get("tobattle:appearance");
        Map<?, ?> data = raw instanceof Map<?, ?> map ? map : Map.of();
        List<Keyword> keywords=new ArrayList<>();
        if(data.containsKey("keywords")) {
            if(!(data.get("keywords") instanceof List<?> entries) || entries.size()>12)throw new IllegalArgumentException("Invalid appearance keywords");
            for(var entry:entries){
                if(!(entry instanceof Map<?,?> fields) || !(fields.get("title") instanceof String title)
                        || !(fields.get("description") instanceof String description))throw new IllegalArgumentException("Invalid keyword definition");
                keywords.add(new Keyword(title,description));
            }
        }
        return new Face(definition.name(), definition.description(), cost,
                new Art(data.get("item") instanceof String item ? item : "", data.get("entity") instanceof String entity ? entity : "",
                        data.get("frame") instanceof String frame ? frame : "common", definition.id().hashCode()),keywords,new PrintedNumbers(definition.cost(),definition.attack(),definition.maxHealth(),definition.durability()),cost);
    }
    public record ChoiceOption(int index, long card, Face face, Stats stats) {}
    public record ChoiceView(UUID token, String prompt, int minimum, int maximum, boolean ordered,
                             boolean cancelable, int timeoutTicks, List<ChoiceOption> options,long source) {
        public ChoiceView { options = List.copyOf(options); }
    }
    public record Opening(boolean ready,boolean opponentReady,boolean canReplace){}
    public record View(UUID id, long revision, Stage stage, long turn, UUID activePlayer, long hero, boolean reversed,
                       UUID winner, boolean draw, Map<String, Integer> resources, List<CardView> cards, ChoiceView choice,
                       Map<String, Integer> opponentResources,Opening opening) {
        public View { resources = Map.copyOf(resources); cards = List.copyOf(cards); opponentResources = Map.copyOf(opponentResources); }
    }
    private final UUID id = UUID.randomUUID();
    private final Thread owner = Thread.currentThread();
    private final BattleContent content;
    private final EffectRuntime effects;
    private BattleState state = new BattleState();

    public Battle(BattleContent content, EffectRuntime effects, Participant first, Participant second) {
        this(content, effects, first, second, UUID.randomUUID().getMostSignificantBits());
    }
    public Battle(BattleContent content, EffectRuntime effects, Participant first, Participant second, long randomSeed) {
        this.content = Objects.requireNonNull(content); this.effects = Objects.requireNonNull(effects);
        if (first.id.equals(second.id)) throw new IllegalArgumentException("Battle needs two distinct participants");
        state.active = first.id; state.turn = 1; state.randomSeed = state.randomState = randomSeed;
        BattleExecution execution = execution(state, new ArrayList<>());
        addParticipant(execution, first, 30, 0);
        addParticipant(execution, second, -30, 180);
        state.initializing = false;
        state.stage=Stage.MULLIGAN;
    }

    private void addParticipant(BattleExecution execution, Participant participant, double y, double angle) {
        CardDefinition hero = content.card(participant.hero.definition());
        if (hero.type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Expected a hero definition");
        if (participant.cards.size() < 6) throw new IllegalArgumentException("Initial deck needs at least six cards");
        participant.cards.forEach(card -> content.card(card.definition()));
        var shuffled=execution.random.shuffled(participant.cards);
        execution.random.remember("initial_shuffle/"+participant.id,shuffled.stream()
                .map(card -> new ProgramData.Reference(id,ProgramData.Kind.DEFINITION,card.definition())).toList());
        BattleState.Player player = new BattleState.Player();
        player.name = participant.name();
        state.players.put(participant.id, player);
        var heroCard=execution.cards.initial(participant.id, hero, Zone.PLAY_AREA, new BoardGeometry.Pose(-84, y, angle));
        if(participant.vitals()!=null){heroCard.initial=new EffectRuntime.InitialCharacteristics(null,participant.vitals().maximumHealth(),null,null);heroCard.maximumHealth=participant.vitals().maximumHealth();heroCard.health=participant.vitals().health();}
        heroCard.finish=participant.hero.finish();heroCard.foilSeed=participant.hero.foilSeed();player.hero=heroCard.id;
        int index = 0;
        for (CardPrint print : shuffled) {
            var card=execution.cards.initial(participant.id, content.card(print.definition()), index++ < 6 ? Zone.HAND : Zone.DRAW,
                    new BoardGeometry.Pose(0, y, angle));
            card.finish=print.finish();card.foilSeed=print.foilSeed();
        }
    }

    /** Trusted host reads the current hero even when lethal resolution retired its board card. */
    public int heroHealth(UUID participant){checkThread();var player=state.players.get(participant);if(player==null)throw new IllegalArgumentException("Unknown participant");return state.cards.get(player.hero).health;}
    public String endingReason(){checkThread();return state.endingReason;}

    public Transition sacrifice(UUID actor, long cardId, long expectedRevision) {
        checkThread();
        String error = sacrificeError(actor,cardId,expectedRevision);
        if(error!=null)return refusal(error);
        return accept(execution -> execution.sacrifice(execution.state.cards.get(cardId)));
    }

    /** All plays share this boundary; a chosen target is validated before payment. */
    public Transition play(UUID actor, long cardId, long expectedRevision) {
        return play(actor, cardId, expectedRevision, null);
    }
    public Transition play(UUID actor, long cardId, long expectedRevision, BoardGeometry.Pose pose) {
        checkThread();
        String error=playError(actor,cardId,expectedRevision);
        if(error!=null)return refusal(error);
        return accept(execution -> execution.requestPlay(actor, cardId, Set.of(Zone.HAND), false, pose, ignored -> {}));
    }

    private String playError(UUID actor,long cardId,long expectedRevision){
        String error = activeCommand(actor, expectedRevision);
        if (error != null) return error;
        error = BattleExecution.playError(state, actor, cardId, Set.of(Zone.HAND), false);
        if (error != null) return error;
        try {
            if (!BattleTargeting.playable(new BattleExecution(id, content, effects, state, new ArrayList<>(), new EffectRuntime.Work()), state.cards.get(cardId))) return "play_condition_failed";
        } catch (RuntimeException failure) {
            System.getLogger(Battle.class.getName()).log(System.Logger.Level.WARNING, "Play check failed in battle " + id, failure);
            return "play_check_failed";
        }
        return null;
    }
    private String sacrificeError(UUID actor,long cardId,long revision){
        String error=activeCommand(actor,revision);
        return error!=null?error:ownHand(actor,state.cards.get(cardId))?null:"card_not_in_own_hand";
    }
    /** Read-only admission query. Commands and this query use the same checks; no effects are simulated. */
    public record AvailableActions(List<Long> plays,List<Long> sacrifices,Map<Long,BuildingSlot> buildingSlots){
        public static final AvailableActions EMPTY=new AvailableActions(List.of(),List.of(),Map.of());
        public AvailableActions{plays=List.copyOf(plays);sacrifices=List.copyOf(sacrifices);buildingSlots=Map.copyOf(buildingSlots);}
    }
    public AvailableActions availableActions(UUID actor){
        checkThread();if(activeCommand(actor,state.revision)!=null)return AvailableActions.EMPTY;
        List<Long> plays=new ArrayList<>(),sacrifices=new ArrayList<>();Map<Long,BuildingSlot> slots=new java.util.HashMap<>();
        for(var card:state.cards.values())if(ownHand(actor,card)){
            if(sacrificeError(actor,card.id,state.revision)==null)sacrifices.add(card.id);
            if(playError(actor,card.id,state.revision)==null){
                plays.add(card.id);
                if(card.type()==CardDefinition.Type.BUILDING){
                    var duplicate=BattleBuildings.duplicate(state,actor,card.definition,card.id);
                    slots.put(card.id,duplicate==null?BattleBuildings.free(state,actor,card.id):duplicate.buildingSlot);
                }
            }
        }
        return new AvailableActions(plays,sacrifices,slots);
    }

    public Transition endTurn(UUID actor, long expectedRevision) {
        checkThread();
        String error = activeCommand(actor, expectedRevision);
        return error == null ? accept(execution -> new TurnFlow(execution).end()) : refusal(error);
    }
    public Transition toggleDemolition(UUID actor,long cardId,long expectedRevision){
        checkThread();String error=activeCommand(actor,expectedRevision);
        if(error!=null)return refusal(error);
        var card=state.cards.get(cardId);
        if(card==null || card.zone!=Zone.PLAY_AREA || card.type()!=CardDefinition.Type.BUILDING || !card.controller.equals(actor))
            return refusal("not_an_allied_building");
        return accept(e -> e.buildings.toggle(e.card(cardId)));
    }

    /** Changes only the voluntary automatic-attack choice for this turn, not effect-imposed attack rules. */
    public Transition toggleAttackSkip(UUID actor, long cardId, long expectedRevision) {
        checkThread();
        String error = activeCommand(actor, expectedRevision);
        if (error != null) return refusal(error);
        BattleState.Card card = state.cards.get(cardId);
        if (card == null || card.zone != Zone.PLAY_AREA || !card.controller.equals(actor)
                || card.type() != CardDefinition.Type.CREATURE && card.type() != CardDefinition.Type.HERO) {
            return refusal("not_an_allied_character");
        }
        BattleCombat combat = new BattleCombat(state);
        if (!combat.attackSkipped(card) && !combat.readyToAttack(card)) return refusal("attack_not_ready");
        return accept(execution -> execution.toggleAttackSkip(execution.state.cards.get(cardId)));
    }

    /** Trusted board-layout port. The host supplies positions; the kernel owns spatial attack rules. */
    public void arrange(Map<Long, BoardGeometry.Pose> positions) {
        checkThread();
        if (!tableMovementAllowed()) return;
        positions.forEach((id, pose) -> {
            var card = state.cards.get(id);
            if (card != null && card.zone == Zone.PLAY_AREA) card.pose = Objects.requireNonNull(pose);
        });
    }
    public boolean tableMovementAllowed() {checkThread();return state.rulesStage()==Stage.ACTIVE;}
    /** A released gesture changes the shared layout atomically, including while selecting a target. */
    public Transition reposition(UUID actor, long cardId, long expectedRevision, BoardGeometry.Pose pose) {
        checkThread();
        if (!state.players.containsKey(actor)) return refusal("not_a_participant");
        if (state.revision != expectedRevision) return refusal("stale_command");
        if (!tableMovementAllowed()) return refusal("table_locked");
        var card = state.cards.get(cardId);
        if (card == null || card.zone != Zone.PLAY_AREA || pose == null) return refusal("not_a_board_card");
        if (Math.abs(pose.x()) > 150 || Math.abs(pose.y()) > 130) return refusal("outside_table");
        return accept(e -> {
            e.state.cards.get(cardId).pose = pose;
            e.change(BattleChange.Kind.CARD_POSITIONED, cardId, "REPOSITION");
        });
    }
    /** Surrender is permitted regardless of whose turn it is. */
    public Transition surrender(UUID actor, long expectedRevision) {
        checkThread();
        if (expectedRevision != state.revision) return refusal("stale_command");
        return concede(actor, "SURRENDER");
    }
    /** Trusted connection-lifecycle input; it cannot change an already fixed outcome. */
    public Transition disconnected(UUID actor) {
        checkThread();
        return concede(actor, "DISCONNECT");
    }
    private Transition concede(UUID actor, String reason) {
        if (!state.players.containsKey(actor)) return refusal("not_a_participant");
        if (state.stage == Stage.FINISHED || state.stage == Stage.FAULTED) return refusal("battle_stopped");
        UUID winner = state.players.keySet().stream().filter(player -> !player.equals(actor)).findFirst().orElseThrow();
        return accept(execution -> execution.finish(winner, false, reason));
    }
    /** Trusted rule-host operation; not a free command available to participants. */
    public Transition replaceHero(UUID participant, String definition) {
        checkThread();
        if (!state.players.containsKey(participant) || state.stage == Stage.WAITING || state.stage == Stage.FINISHED || state.stage == Stage.FAULTED) {
            return refusal("invalid_participant_or_stage");
        }
        if (content.card(definition).type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Expected hero");
        return accept(execution -> execution.replaceHero(participant, definition));
    }

    /** Server-only wait port. Client choices and timeout policies are supplied by the choice subsystem. */
    public record Pending(UUID token, UUID actor, String reason) {}
    public Pending pending() {
        checkThread(); var waiting = state.programs.waiting;
        return waiting == null ? null : new Pending(waiting.token(), waiting.actor(), waiting.reason());
    }
    public Transition resume(UUID actor, UUID token, long expectedRevision, Map<String, Object> response) {
        checkThread(); var waiting = state.programs.waiting;
        if (state.stage != Stage.WAITING || waiting == null || waiting.choice() != null) return refusal("no_pending_execution");
        if (state.revision != expectedRevision) return refusal("stale_command");
        if (!waiting.actor().equals(actor) || !waiting.token().equals(token)) return refusal("invalid_wait_response");
        Map<String, Object> data;
        try { data = ProgramData.record(response); }
        catch (IllegalArgumentException invalid) { return refusal("invalid_response_data"); }
        return accept(execution -> {
            var pending = execution.state.programs.waiting;
            execution.state.programs.frames.get(pending.execution()).fiber().resume(data);
            execution.state.programs.waiting = null;
            execution.stage(pending.previousStage());
        });
    }
    public Transition choose(UUID actor, UUID token, long expectedRevision, List<Integer> indices, boolean cancel) {
        checkThread(); var waiting = state.programs.waiting;
        if (state.revision != expectedRevision) return refusal("stale_command");
        if (waiting == null || waiting.choice() == null || !waiting.actor().equals(actor) || !waiting.token().equals(token)) return refusal("invalid_choice_token");
        String error = BattleChoices.validate(waiting.choice(), indices, cancel);
        if (error != null) return refusal(error);
        var selected = BattleChoices.selected(state, waiting.choice(), indices);
        return completeChoice(selected, cancel ? "cancelled" : selected.isEmpty() ? "skipped" : "applied");
    }
    /** Trusted timer input; sessions supply elapsed ticks, never a client deadline. */
    public Transition expireChoice(UUID token) {
        checkThread(); var waiting = state.programs.waiting;
        if (waiting == null || waiting.choice() == null || !waiting.token().equals(token) || waiting.choice().spec().timeoutTicks() == 0) return refusal("no_expiring_choice");
        return completeChoice(List.of(), waiting.choice().expiration());
    }
    public int choiceTimeoutTicks() { checkThread(); var wait = state.programs.waiting; return wait == null || wait.choice() == null ? 0 : wait.choice().spec().timeoutTicks(); }
    private Transition completeChoice(List<ProgramData.Reference> selected, String status) {
        return accept(e -> {
            var waiting = e.state.programs.waiting; e.state.programs.waiting = null;
            e.stage(waiting.previousStage()); e.completeChoice(waiting, selected, status);
        });
    }
    public void close() {
        checkThread(); state.programs.clear(); state.triggers.clear(); state.actions.clear();
        if (state.stage != Stage.FINISHED) state.stage = Stage.FAULTED;
    }

    public long revision() { checkThread(); return state.revision; }
    public Transition mulligan(UUID actor,boolean replace,long revision){
        checkThread();
        if(revision!=state.revision)return refusal("stale_command");
        if(!state.players.containsKey(actor))return refusal("not_a_participant");
        if(state.stage!=Stage.MULLIGAN || state.players.get(actor).openingReady)return refusal("opening_already_ready");
        if(replace && !BattleOpening.canReplace(state,actor))return refusal("opening_replacement_unavailable");
        return accept(e -> BattleOpening.decide(e,actor,replace));
    }
    public Transition expireOpening(){
        checkThread();
        return state.stage==Stage.MULLIGAN?accept(BattleOpening::expire):refusal("opening_finished");
    }
    public View view(UUID viewer) {
        checkThread();
        BattleState.Player player = state.players.get(viewer);
        if (player == null) throw new IllegalArgumentException("Not a participant");
        var projection = state.copy();
        projection.programs.work = new EffectRuntime.Work();
        var descriptions = new BattleDescriptions(execution(projection, new ArrayList<>()), viewer);
        return new View(id, state.revision, state.stage, state.turn, state.active, player.hero, !state.players.keySet().iterator().next().equals(viewer),
                state.winner, state.draw, player.resources(), visibleCards(state, viewer).stream().sorted(java.util.Comparator.comparingLong(CardView::id)).map(descriptions::project).toList(), descriptions.project(BattleChoices.project(state, content, viewer)),
                state.players.entrySet().stream().filter(entry -> !entry.getKey().equals(viewer)).findFirst().orElseThrow().getValue().resources(),
                state.stage==Stage.MULLIGAN?new Opening(player.openingReady,state.players.entrySet().stream().filter(entry -> !entry.getKey().equals(viewer)).findFirst().orElseThrow().getValue().openingReady,BattleOpening.canReplace(state,viewer)):null);
    }
    static List<CardView> visibleCards(BattleState state, UUID viewer) {
        List<CardView> result = new ArrayList<>();
        for (BattleState.Card card : BattleZones.ordered(state)) {
            if (card.zone == Zone.VOID) continue;
            result.add(cardView(state, card, viewer));
        }
        return List.copyOf(result);
    }
    static List<CardView> ruleCards(BattleState state, UUID viewer,EffectRuntime.Access access) {
        return BattleZones.ordered(state).stream().filter(card -> card.zone != Zone.VOID)
                .map(card -> cardView(state, card, viewer, card.faceVisibleTo(viewer) || access==EffectRuntime.Access.RULES
                        || access==EffectRuntime.Access.OWN && card.controller.equals(viewer))).toList();
    }
    static Map<Long, Map<String, Object>> attributes(BattleState state, UUID viewer,EffectRuntime.Access access) {
        Map<Long, Map<String, Object>> result = new java.util.LinkedHashMap<>();
        for (var card : state.cards.values()) if (card.zone != Zone.VOID && (card.faceVisibleTo(viewer) || access==EffectRuntime.Access.RULES
                || access==EffectRuntime.Access.OWN && card.controller.equals(viewer)))
            result.put(card.id, Map.of("properties", BattleModifiers.values(card), "data", card.definition.data()));
        return Map.copyOf(result);
    }
    static CardView cardView(BattleState state, BattleState.Card card, UUID viewer) {
        return cardView(state, card, viewer, card.faceVisibleTo(viewer));
    }
    static CardView cardView(BattleState state, BattleState.Card card, UUID viewer, boolean visible) {
        BattleCombat combat = new BattleCombat(state);
        return new CardView(card.id, card.controller, card.zone, visible ? card.definition.id() : null,
                visible ? new Stats(card.type(), card.attack, card.health, card.maximumHealth, card.durability,
                        card.attackAllowed, card.entryAttackAllowed, card.targetPriority,
                        (state.stage == Stage.ACTIVE || state.stage == Stage.ATTACKS) && combat.canAutoAttack(card), combat.attackSkipped(card),
                        card.type()==CardDefinition.Type.BUILDING?card.buildingLevel:1,
                        card.zone==Zone.PLAY_AREA && card.type()==CardDefinition.Type.BUILDING?card.buildingSlot:BuildingSlot.NONE,card.demolition,card.tags) : null,
                card.zone == Zone.PLAY_AREA ? card.pose : null,
                visible ? cardFace(state,card).withFinish(card.finish,card.foilSeed) : null,
                visible && (state.stage == Stage.ACTIVE || state.stage == Stage.ATTACKS) && combat.canAutoAttack(card)
                        ? combat.target(card).id : null, card.zone == Zone.DRAW || card.zone == Zone.VOID ? 0 : card.order,
                card.zone!=Zone.PLAY_AREA?null:card.type()==CardDefinition.Type.CREATURE && card.creatureSlot>=0?new SlotClaim(SlotKind.CREATURE,card.creatureSlot)
                    :card.type()==CardDefinition.Type.BUILDING?new SlotClaim(card.buildingSlot==BuildingSlot.SHARED?SlotKind.SHARED_BUILDING:SlotKind.BUILDING,0):null);
    }
    static long creatureCount(BattleState state, UUID owner) {
        return state.cards.values().stream().filter(card -> card.zone == Zone.PLAY_AREA
                && card.type() == CardDefinition.Type.CREATURE && card.controller.equals(owner)).count();
    }
    private static Face cardFace(BattleState state,BattleState.Card card) {
        var raw=face(card.definition,card.cost);
        var printed=new PrintedNumbers(card.initial.cost(card.definition),card.initial.attack(card.definition),
                Math.addExact(card.initial.maximumHealth(card.definition),card.buildingHealthBonus),card.initial.durability(card.definition));
        int display=card.playedDisplayCost!=null?card.playedDisplayCost:card.cost;
        var face=new Face(raw.name(),raw.description(),raw.cost(),raw.art(),raw.keywords(),printed,display);
        if(card.presentation!=null)return new Face(card.presentation.name(),face.description(),card.cost,card.presentation.art(),face.keywords(),printed,display);
        if(Boolean.TRUE.equals(card.definition.data().get("tobattle:base_hero"))) {
            var art=face.art();var name=state.players.get(card.controller).name;
            return new Face(name==null?face.name():name,face.description(),card.cost,
                    new Art(art.item(),art.entity(),art.frame(),art.seed(),art.finish(),art.foilSeed(),card.controller),face.keywords(),printed,display);
        }
        return face;
    }
    private String activeCommand(UUID actor, long revision) {
        if (revision != state.revision) return "stale_command";
        if (!state.players.containsKey(actor)) return "not_a_participant";
        if (state.stage != Stage.ACTIVE || !actor.equals(state.active)) return "not_active_player";
        return null;
    }
    private static boolean ownHand(UUID actor, BattleState.Card card) {
        return card != null && card.zone == Zone.HAND && card.controller.equals(actor);
    }
    private BattleExecution execution(BattleState target, List<Event> events) {
        if (target.programs.work == null) {
            target.programs.work = new EffectRuntime.Work(); target.programs.root++;
        }
        return new BattleExecution(id, content, effects, target, events, target.programs.work);
    }
    private Transition accept(Consumer<BattleExecution> action) {
        BattleState draft = state.copy();
        draft.journal.baseline(draft, content);
        List<Event> events = new ArrayList<>();
        if (draft.programs.waiting == null) {
            draft.programs.work = new EffectRuntime.Work(); draft.programs.root++;
        }
        BattleExecution execution = execution(draft, events);
        draft.programs.action++; draft.programs.boundary++;
        Status status = Status.APPLIED;
        String reason = "";
        try { action.accept(execution); if(draft.stage!=Stage.MULLIGAN){execution.settle(); execution.drain();} }
        catch (RuntimeException failure) {
            // Accepted actions are never replayed or rolled back after a paid, committed effect step.
            status = Status.FAILED; reason = "execution_failed root=" + draft.programs.root + " action=" + draft.programs.action + ": " + failure.getMessage();
            if (reason.length() > 4096) reason = reason.substring(0, 4096);
            if (draft.stage != Stage.FINISHED) draft.stage = Stage.FAULTED;
            draft.programs.clear(); draft.triggers.clear(); draft.actions.clear();

            execution.failure(reason);
        }
        draft.revision++; state = draft;
        return new Transition(status, reason, state.revision, events);
    }
    private Transition refusal(String reason) { return new Transition(Status.REFUSED, reason, state.revision, List.of()); }
    private void checkThread() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Battle accessed outside its server thread");
    }
}
