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
    public record Participant(UUID id, CardPrint hero, List<CardPrint> cards,HeroVitals vitals, String name,Map<String,Double> attributes) {
        public Participant(UUID id,CardPrint hero,List<CardPrint> cards,HeroVitals vitals,String name){this(id,hero,cards,vitals,name,Map.of());}
        public Participant(UUID id,CardPrint hero,List<CardPrint> cards,HeroVitals vitals){this(id,hero,cards,vitals,null);}
        public Participant(UUID id,CardPrint hero,List<CardPrint> cards){this(id,hero,cards,null);}
        public Participant { Objects.requireNonNull(id); Objects.requireNonNull(hero); cards = List.copyOf(cards); attributes=Map.copyOf(attributes); if(attributes.size()>4096)throw new IllegalArgumentException("Too many participant attributes");attributes.keySet().forEach(CardDefinition::requireId);if(attributes.values().stream().anyMatch(v->!Double.isFinite(v)))throw new IllegalArgumentException("Non-finite participant attribute"); }
        public Participant(UUID id, String hero, List<String> deck) {
            this(id,new CardPrint(hero,CardFinish.STANDARD.id()),deck.stream().map(card -> new CardPrint(card,CardFinish.STANDARD.id())).toList());
        }
    }
    public record Observation(long card,UUID owner,UUID controller,String definition,Zone zone,boolean created,UUID actor,String played,boolean playedCreated) {}
    public record AuditCard(long id,UUID owner,String definition,Zone zone,boolean created) {}
    public record Audit(UUID id,List<Participant> participants,List<AuditCard> cards,Stage stage,UUID winner,boolean draw,long turn,UUID active,String reason) {}
    public record Event(long sequence, BattleChange.Kind kind, Map<UUID, BattleChange> projections, String diagnostic,Observation observation) {
        public Event(long sequence,BattleChange.Kind kind,Map<UUID,BattleChange> projections,String diagnostic){this(sequence,kind,projections,diagnostic,null);}
        public Event { Objects.requireNonNull(kind); projections = Map.copyOf(projections); }
        public Set<UUID> viewers() { return projections.keySet(); }
    }
    /** Server-internal facts; these must pass through visibility filtering before network delivery. */
    public record Transition(Status status, String reason, long revision, List<Event> events) {
        public Transition { events = List.copyOf(events); }
    }
    public enum BuildingSlot { NONE, PERSONAL, SHARED }
    public enum SlotKind { CREATURE, STRUCTURE, SHARED_STRUCTURE, ITEM }
    /** Public occupancy, independent of card face visibility and physical coordinates. */
    public record SlotClaim(SlotKind kind,int index){
        public SlotClaim{Objects.requireNonNull(kind);if(index<0 || kind!=SlotKind.CREATURE && kind!=SlotKind.ITEM && index!=0)throw new IllegalArgumentException("Invalid slot claim");}
    }
    public record Stats(CardDefinition.Type type,int attack,int health,int maximumHealth,int durability,int maximumDurability,
                        boolean attackAllowed,boolean entryAttackAllowed,int targetPriority,boolean attackReady,
                        int level,BuildingSlot buildingSlot,boolean demolition,Set<String> tags,long weapon,int armor){
        public Stats{if(armor<0)throw new IllegalArgumentException("Negative armor");Objects.requireNonNull(type);Objects.requireNonNull(buildingSlot);tags=Set.copyOf(tags);tags.forEach(CardDefinition::requireId);if(tags.size()>64||level<1||level>4)throw new IllegalArgumentException("Invalid card stats");}
        public boolean sleeping(){return tags.contains(CardDefinition.SLEEPING_TAG);}
        public boolean rangedAttack(){return tags.contains(CardDefinition.RANGED_ATTACK_TAG);}
        public boolean alive(){return type==CardDefinition.Type.SPELL|| (type==CardDefinition.Type.ITEM?durability>0:health>0);}
        public static Stats printed(CardDefinition d){return new Stats(d.type(),d.attack(),d.maxHealth(),d.maxHealth(),d.durability(),d.durability(),false,false,0,false,1,BuildingSlot.NONE,false,d.tags(),0,d.initialArmor());}
    }
    public record AttackRay(CardSide side,long target,CardSide incoming){}
    public record CardView(long id,UUID controller,Zone zone,String visibleDefinition,Stats visibleStats,BoardGeometry.Pose pose,Face face,List<AttackRay> attacks,long zoneOrder,SlotClaim slot){
        public CardView{attacks=attacks==null?List.of():List.copyOf(attacks);}
    }
    /** Allowlisted visual data only. Definition data and executable programs never enter the face. */
    public record EntityVisual(String profession,Map<String,String> equipment,int yaw,boolean saddled,String pose,String armPose) {
        public EntityVisual(String profession,Map<String,String> equipment,int yaw){this(profession,equipment,yaw,false,"","");}
        public EntityVisual(String profession,Map<String,String> equipment){this(profession,equipment,225);}
        public static final EntityVisual EMPTY=new EntityVisual("",Map.of());
        public EntityVisual {
            for(String value:List.of(pose,armPose))if(value.length()>64||!value.isEmpty()&&!value.matches("[a-z][a-z0-9_]*"))throw new IllegalArgumentException("Invalid entity visual pose name");
            if(yaw<0||yaw>360)throw new IllegalArgumentException("Invalid entity visual yaw");
            profession=profession==null?"":profession;
            if(!profession.isEmpty())CardDefinition.requireId(profession);
            equipment=equipment==null?Map.of():Map.copyOf(equipment);
            for(var entry:equipment.entrySet()) {
                if(!Set.of("head","chest","legs","feet","mainhand","offhand").contains(entry.getKey()))throw new IllegalArgumentException("Unknown visual equipment slot");
                CardDefinition.requireId(entry.getValue());
            }
        }
        static EntityVisual parse(Object raw) {
            if(raw==null)return EMPTY;
            if(!(raw instanceof Map<?,?> fields)||!Set.of("profession","equipment","yaw","saddled","pose","arm_pose").containsAll(fields.keySet()))throw new IllegalArgumentException("Invalid entity visual");
            if(fields.containsKey("saddled")&&!(fields.get("saddled") instanceof Boolean))throw new IllegalArgumentException("Visual saddle must be boolean");
            String profession=fields.get("profession")==null?"":(String)fields.get("profession");var equipment=new java.util.HashMap<String,String>();
            if(fields.get("equipment")!=null) {
                if(!(fields.get("equipment") instanceof Map<?,?> items))throw new IllegalArgumentException("Invalid visual equipment");
                items.forEach((slot,item)->equipment.put((String)slot,(String)item));
            }
            return new EntityVisual(profession,equipment,fields.containsKey("yaw")?(Integer)fields.get("yaw"):225,
                    Boolean.TRUE.equals(fields.get("saddled")),fields.containsKey("pose")?(String)fields.get("pose"):"",
                    fields.containsKey("arm_pose")?(String)fields.get("arm_pose"):"");
        }
    }
    public record Art(String item, String entity, String frame, long seed, String finish, int foilSeed, UUID participant,EntityVisual entityVisual) {
        public Art(String item,String entity,String frame,long seed,String finish,int foilSeed,UUID participant){this(item,entity,frame,seed,finish,foilSeed,participant,EntityVisual.EMPTY);}
        public Art(String item,String entity,String frame,long seed,String finish,int foilSeed){this(item,entity,frame,seed,finish,foilSeed,null);}
        public Art(String item,String entity,String frame,long seed){this(item,entity,frame,seed,CardFinish.STANDARD.id(),0);}
        public Art withFinish(String value,int foilSeed){return new Art(item,entity,frame,seed,value,foilSeed,participant,entityVisual);}
        public Art {
            entityVisual=entityVisual==null?EntityVisual.EMPTY:entityVisual;
            finish=CardFinish.fromId(finish).id();
            item = visualId(item); entity = visualId(entity);
            frame = Set.of("common", "rare", "mythic", "legendary").contains(frame == null ? "" : frame) ? frame : "common";
        }
        private static String visualId(String value) {
            return value != null && value.length() <= 128 && value.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+") ? value : "";
        }
    }
    /** Display-only definitions authored by the datapack; they never enable a mechanic. */
    public record Keyword(String title,String description,String symbol,String tag,String field,int color,boolean preview) {
        public Keyword(String title,String description){this(title,description,"","","",0xDCE8EF,false);}
        public Keyword {
            Objects.requireNonNull(title);Objects.requireNonNull(description);
            Objects.requireNonNull(symbol);Objects.requireNonNull(tag);Objects.requireNonNull(field);
            if(title.isBlank() || title.length()>64 || description.length()>1024)
                throw new IllegalArgumentException("Invalid keyword text");
            if(symbol.length()>16||color<0||color>0xFFFFFF||!Set.of("","target_priority","armor","attack","health","durability").contains(field))throw new IllegalArgumentException("Invalid visual marker");
            if(!tag.isEmpty())CardDefinition.requireId(tag);
        }
        public boolean active(Stats stats){
            if(stats==null||symbol.isEmpty())return false;
            if(!tag.isEmpty())return stats.tags().contains(tag);
            return switch(field){case "target_priority"->stats.targetPriority()>0;case "armor"->stats.armor()>0;case "attack"->stats.attack()>0;case "health"->stats.health()>0;case "durability"->stats.durability()>0;default->true;};
        }
    }
    /** Public printed reference values; independent of current gameplay and paid display cost. */
    public record PrintedNumbers(int cost,int attack,int health,int durability) {}
    public record Face(String name, String description, int cost, Art art,List<Keyword> keywords,PrintedNumbers printed,int displayCost,Map<String,Integer> values,String typeLabel,Map<String,String> textValues,String namePrefix) {
        public Face(String name,String description,int cost,Art art,List<Keyword> keywords,PrintedNumbers printed,int displayCost,Map<String,Integer> values,String typeLabel,Map<String,String> textValues){this(name,description,cost,art,keywords,printed,displayCost,values,typeLabel,textValues,"");}
        public Face(String name,String description,int cost,Art art,List<Keyword> keywords,PrintedNumbers printed,int displayCost,Map<String,Integer> values,String typeLabel){this(name,description,cost,art,keywords,printed,displayCost,values,typeLabel,Map.of());}
        public Face(String name,String description,int cost,Art art,List<Keyword> keywords,PrintedNumbers printed,int displayCost){this(name,description,cost,art,keywords,printed,displayCost,Map.of(),"");}
        public Face(String name,String description,int cost,Art art,List<Keyword> keywords){this(name,description,cost,art,keywords,new PrintedNumbers(cost,0,0,0),cost);}
        public Face {values=Map.copyOf(values);textValues=Map.copyOf(textValues);Objects.requireNonNull(namePrefix);if(namePrefix.length()>128||textValues.size()>32||textValues.entrySet().stream().anyMatch(e->!e.getKey().matches("[a-z][a-z0-9_]*")||e.getValue().length()>256))throw new IllegalArgumentException("Invalid text parameters");Objects.requireNonNull(typeLabel);Objects.requireNonNull(printed);keywords=List.copyOf(keywords);if(keywords.size()>32)throw new IllegalArgumentException("Too many keyword definitions");}
        public Face(String name,String description,int cost,Art art){this(name,description,cost,art,List.of());}
        public Face(String name, String description, int cost) { this(name, description, cost, new Art("", "", "common", 0)); }
        public Face withFinish(String value,int foilSeed) {
            return new Face(name,description,cost,(art==null?new Art("","","common",0):art).withFinish(value,foilSeed),keywords,printed,displayCost,values,typeLabel,textValues,namePrefix);
        }
    }
    public static Face face(CardDefinition definition, int cost) {
        Object raw = definition.data().get("tobattle:appearance");
        Map<?, ?> data = raw instanceof Map<?, ?> map ? map : Map.of();
        List<Keyword> keywords=new ArrayList<>();
        if(data.containsKey("keywords")) {
            if(!(data.get("keywords") instanceof List<?> entries) || entries.size()>32)throw new IllegalArgumentException("Invalid appearance keywords");
            for(var entry:entries){
                if(!(entry instanceof Map<?,?> fields) || !(fields.get("title") instanceof String title)
                        || !(fields.get("description") instanceof String description))throw new IllegalArgumentException("Invalid keyword definition");
                keywords.add(new Keyword(title,description,fields.get("symbol") instanceof String symbol?symbol:"",fields.get("tag") instanceof String tag?tag:"",fields.get("field") instanceof String field?field:"",fields.get("color") instanceof Number color?color.intValue():0xDCE8EF,Boolean.TRUE.equals(fields.get("preview"))));
            }
        }
        var values=new java.util.TreeMap<String,Integer>();
        if(definition.data().get("tobattle:description_values") instanceof Map<?,?> named)for(var entry:named.entrySet()){
            if(!(entry.getKey() instanceof String key)||!key.matches("[a-z][a-z0-9_]*")||!(entry.getValue() instanceof Map<?,?> binding))throw new IllegalArgumentException("Invalid named description value");
            values.put(key,definition.descriptionBase(binding));
        }
        return new Face(definition.name(), definition.description(), cost,
                new Art(data.get("item") instanceof String item ? item : "", data.get("entity") instanceof String entity ? entity : "",
                        data.get("frame") instanceof String frame ? frame : "common", definition.id().hashCode(),CardFinish.STANDARD.id(),0,null,EntityVisual.parse(data.get("entity_visual"))),keywords,new PrintedNumbers(definition.cost(),definition.attack(),definition.maxHealth(),definition.durability()),cost,values,definition.typeLabel(),Map.of("participant_name",""));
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
    /** Server-only analytical snapshot; never a network view or an input to game rules. */
    public Audit audit(){checkThread();return new Audit(id,participants,state.cards.values().stream().map(c->new AuditCard(c.id,c.owner,c.definition.id(),c.zone,c.created)).toList(),state.stage,state.winner,state.draw,state.turn,state.active,endingReason());}
    public BattleContent contentSnapshot(){checkThread();return content;}
    private final BattleContent content;
    private final List<Participant> participants;
    private final EffectRuntime effects;
    private BattleState state = new BattleState();

    public Battle(BattleContent content, EffectRuntime effects, Participant first, Participant second) {
        this(content, effects, first, second, UUID.randomUUID().getMostSignificantBits());
    }
    public Battle(BattleContent content, EffectRuntime effects, Participant first, Participant second, long randomSeed) {
        this.participants=List.of(first,second);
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
        if (hero.type() != CardDefinition.Type.HERO||!hero.tags().contains(CardDefinition.STARTING_HERO_TAG)) throw new IllegalArgumentException("Expected a starting hero definition");
        if (participant.cards.size() < 6) throw new IllegalArgumentException("Initial deck needs at least six cards");
        participant.cards.forEach(card -> {if(content.card(card.definition()).tags().contains(CardDefinition.STARTING_HERO_TAG))throw new IllegalArgumentException("Starting hero must not be in the draw pile");});
        var shuffled=execution.random.shuffled(participant.cards);
        execution.random.remember("initial_shuffle/"+participant.id,shuffled.stream()
                .map(card -> new ProgramData.Reference(id,ProgramData.Kind.DEFINITION,card.definition())).toList());
        BattleState.Player player = new BattleState.Player();
        player.name = participant.name(); player.attributes=participant.attributes();
        state.players.put(participant.id, player);
        var heroCard=execution.cards.initial(participant.id, hero, Zone.PLAY_AREA, BoardGeometry.startingHero(y<0));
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
        if(pose!=null&&!BoardGeometry.inside(pose))return refusal("outside_table");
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
        if(error!=null)return error;
        var card=state.cards.get(cardId);
        if(!ownHand(actor,card))return "card_not_in_own_hand";
        return card.sacrificeAllowed?null:"sacrifice_not_allowed";
    }
    /** Read-only admission query. Commands and this query use the same checks; no effects are simulated. */
    public record AvailableActions(List<Long> plays,List<Long> sacrifices,Map<Long,BuildingSlot> buildingSlots){
        public static final AvailableActions EMPTY=new AvailableActions(List.of(),List.of(),Map.of());
        public AvailableActions{plays=List.copyOf(plays);sacrifices=List.copyOf(sacrifices);buildingSlots=Map.copyOf(buildingSlots);}
    }
    public record BotAdvice(Set<Long> avoidPlays,List<Integer> choices){public BotAdvice{avoidPlays=Set.copyOf(avoidPlays);choices=List.copyOf(choices);}}
    public BotAdvice botAdvice(UUID actor){
        checkThread();if(!state.players.containsKey(actor))throw new IllegalArgumentException("Unknown participant");
        return BattleBotAdvice.query(new BattleExecution(id,content,effects,state.copy(),new ArrayList<>(),new EffectRuntime.Work()),actor);
    }
    public AvailableActions availableActions(UUID actor){
        checkThread();if(activeCommand(actor,state.revision)!=null)return AvailableActions.EMPTY;
        List<Long> plays=new ArrayList<>(),sacrifices=new ArrayList<>();Map<Long,BuildingSlot> slots=new java.util.HashMap<>();
        for(var card:state.cards.values())if(ownHand(actor,card)){
            if(sacrificeError(actor,card.id,state.revision)==null)sacrifices.add(card.id);
            if(playError(actor,card.id,state.revision)==null){
                plays.add(card.id);
                if(card.type()==CardDefinition.Type.STRUCTURE){
                    var duplicate=BattleBuildings.duplicate(state,actor,card.definition,card.id);
                    slots.put(card.id,duplicate==null?BattleBuildings.free(state,actor,card.id):duplicate.buildingSlot);
                }
            }
        }
        return new AvailableActions(plays,sacrifices,slots);
    }

    public Transition endTurn(UUID actor,long expectedRevision){return endTurn(actor,expectedRevision,Map.of());}
    public Transition endTurn(UUID actor,long expectedRevision,Map<Long,BoardGeometry.Pose> positions){
        checkThread();String error=activeCommand(actor,expectedRevision);if(error!=null)return refusal(error);
        return accept(e->{
            positions.forEach((id,pose)->{var card=e.state.cards.get(id);if(card!=null&&card.zone==Zone.PLAY_AREA){
                BattleEquipment.position(e,actor,card,BoardGeometry.bound(pose));e.change(BattleChange.Kind.CARD_POSITIONED,id,"TURN_FREEZE");
            }});
            new TurnFlow(e).end();
        });
    }
    /** Trusted scene port. Stack order never changes zones or authored effect order. */
    public long raiseTableCard(long id){
        checkThread();var card=state.cards.get(id);
        if(card==null||card.zone!=Zone.PLAY_AREA)return 0;
        return card.stackOrder=state.nextStackOrder=Math.incrementExact(Math.max(state.nextStackOrder,state.nextCard));
    }
    public record TableCard(long id,UUID controller,CardDefinition.Type type,BoardGeometry.Pose pose,long order){}
    public List<TableCard> tableCards(){
        checkThread();return state.cards.values().stream().filter(c->c.zone==Zone.PLAY_AREA&&c.alive())
                .map(c->new TableCard(c.id,c.controller,c.type(),c.pose,c.stackOrder)).toList();
    }
    /** Server AI input: only visible board facts, never the private battle state or scripts. */
    public BattleTactics.Position tacticalPosition(UUID viewer){
        checkThread();return BattleTactics.project(state,viewer);
    }
    public BattleTactics.Deployment tacticalDeployment(UUID viewer,long hand){
        checkThread();return BattleTactics.deployment(state,viewer,hand);
    }
    /** Read-only preview through the actual combat selector, with streamed scene poses. */
    public record IncomingDamage(int amount,boolean lethal){public IncomingDamage{if(amount<=0)throw new IllegalArgumentException("Invalid incoming damage");}}
    public record AttackPreview(Map<Long,List<AttackRay>> attacks,Set<Long> skipped,Map<Long,IncomingDamage> damage){
        public AttackPreview{attacks=Map.copyOf(attacks);skipped=Set.copyOf(skipped);damage=Map.copyOf(damage);}
    }
    public AttackPreview attackPreview(UUID viewer,Map<Long,BoardGeometry.Pose> poses){
        checkThread();if(!tableMovementAllowed())return new AttackPreview(Map.of(),Set.of(),Map.of());
        var combat=new BattleCombat(state,poses);var rays=new java.util.LinkedHashMap<Long,List<AttackRay>>();var skipped=new java.util.LinkedHashSet<Long>();
        for(var card:state.cards.values()){
            if(!card.faceVisibleTo(viewer)||!card.controller.equals(state.active)||!card.alive())continue;
            var weapon=card.type()==CardDefinition.Type.HERO?combat.weapon(card.controller):null;
            if(weapon!=null&&!weapon.faceVisibleTo(viewer))continue;
            if(card.zone==Zone.PLAY_AREA&&card.skipOrdinaryAttack&&combat.readyToAttack(card)){skipped.add(card.id);continue;}
            if(!combat.canAutoAttack(card))continue;
            var selected=combat.rays(card);if(!selected.isEmpty())rays.put(card.id,selected);
        }
        return new AttackPreview(rays,skipped,BattleTactics.incoming(BattleTactics.project(state,viewer),poses,rays.keySet()));
    }
    public Transition toggleDemolition(UUID actor,long cardId,long expectedRevision){
        checkThread();String error=activeCommand(actor,expectedRevision);
        if(error!=null)return refusal(error);
        var card=state.cards.get(cardId);
        if(card==null || card.zone!=Zone.PLAY_AREA || card.type()!=CardDefinition.Type.STRUCTURE || !card.controller.equals(actor))
            return refusal("not_an_allied_building");
        return accept(e -> e.buildings.toggle(e.card(cardId)));
    }
    public Transition toggleAttackSkip(UUID actor,long cardId,long expectedRevision){
        checkThread();String error=activeCommand(actor,expectedRevision);if(error!=null)return refusal(error);
        var card=state.cards.get(cardId);
        if(card==null||card.zone!=Zone.PLAY_AREA||!card.controller.equals(actor)
                ||card.type()!=CardDefinition.Type.CREATURE&&card.type()!=CardDefinition.Type.HERO)return refusal("not_an_allied_attacker");
        return accept(e->{var subject=e.card(cardId);subject.skipOrdinaryAttack=!subject.skipOrdinaryAttack;e.change(BattleChange.Kind.CARD_UPDATED,cardId,"ATTACK_PHASE_SKIP");});
    }

    /** Trusted board-layout port. The host supplies positions; the kernel owns spatial attack rules. */
    public void arrange(Map<Long, BoardGeometry.Pose> positions) {
        checkThread();
        if (!tableMovementAllowed()) return;
        positions.forEach((id, pose) -> {
            var card = state.cards.get(id);
            if (card != null && card.zone == Zone.PLAY_AREA) card.pose = BoardGeometry.bound(Objects.requireNonNull(pose));
        });
    }
    public boolean tableMovementAllowed() {checkThread();return state.rulesStage()==Stage.ACTIVE;}
    /** Motion permission without building a rendered/public snapshot. */
    public Zone movableCard(UUID actor,long id){
        checkThread();if(!state.players.containsKey(actor)||!tableMovementAllowed())return null;
        var card=state.cards.get(id);if(card==null)return null;
        if(card.zone==Zone.PLAY_AREA&&card.type()==CardDefinition.Type.SPELL)return card.zone;
        if(!state.active.equals(actor))return null;
        if(card.equipped&&!card.controller.equals(actor))return null;
        if(card.zone==Zone.PLAY_AREA)return card.zone;
        return card.zone==Zone.HAND&&card.controller.equals(actor)&&state.active.equals(actor)
                &&state.stage==Stage.ACTIVE&&state.programs.waiting==null?card.zone:null;
    }
    /** A released gesture changes the shared layout atomically, including while selecting a target. */
    public Transition reposition(UUID actor, long cardId, long expectedRevision, BoardGeometry.Pose pose) {
        checkThread();
        if (!state.players.containsKey(actor)) return refusal("not_a_participant");
        if (state.revision != expectedRevision) return refusal("stale_command");
        if (!tableMovementAllowed()) return refusal("table_locked");
        var card = state.cards.get(cardId);
        if (card == null || card.zone != Zone.PLAY_AREA || pose == null) return refusal("not_a_board_card");
        if (card.type()!=CardDefinition.Type.SPELL&&!state.active.equals(actor)) return refusal("not_active_player");
        if(card.equipped&&!card.controller.equals(actor))return refusal("foreign_equipment");
        if (!BoardGeometry.inside(pose)) return refusal("outside_table");
        return accept(e -> {
            BattleEquipment.position(e,actor,e.state.cards.get(cardId),pose);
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
        var weapon=card.type()==CardDefinition.Type.HERO&&card.zone==Zone.PLAY_AREA?combat.weapon(card.controller):null;
        boolean showWeapon=weapon!=null&&weapon.faceVisibleTo(viewer);
        int attack=showWeapon?weapon.attack:card.type()==CardDefinition.Type.HERO?0:card.attack;
        int durability=showWeapon?weapon.durability:card.durability,maximumDurability=showWeapon?weapon.maximumDurability:card.maximumDurability;
        Set<String> tags=new java.util.HashSet<>(card.tags);if(showWeapon)tags.addAll(weapon.tags);
        boolean showAttack=visible&&(weapon==null||showWeapon);
        Face shown=visible?cardFace(state,card).withFinish(card.finish,card.foilSeed):null;
        if(shown!=null&&showWeapon){
            var printed=new PrintedNumbers(shown.printed().cost(),weapon.initial.attack(weapon.definition),shown.printed().health(),weapon.initial.durability(weapon.definition));
            shown=new Face(shown.name(),shown.description(),shown.cost(),shown.art(),shown.keywords(),printed,shown.displayCost(),shown.values(),shown.typeLabel(),shown.textValues(),shown.namePrefix());
        }
        return new CardView(card.id,card.controller,card.zone,visible?card.definition.id():null,
            visible?new Stats(card.type(),attack,card.health,card.maximumHealth,durability,maximumDurability,card.attackAllowed,card.entryAttackAllowed,card.targetPriority,
                showAttack&&(state.stage==Stage.ACTIVE||state.stage==Stage.ATTACKS)&&combat.canAutoAttack(card),
                card.type()==CardDefinition.Type.STRUCTURE?card.buildingLevel:1,
                card.zone==Zone.PLAY_AREA&&card.type()==CardDefinition.Type.STRUCTURE?card.buildingSlot:BuildingSlot.NONE,card.demolition,tags,showWeapon?weapon.id:0,card.armor):null,
            card.zone==Zone.PLAY_AREA?card.pose:null,shown,
            showAttack&&(state.stage==Stage.ACTIVE||state.stage==Stage.ATTACKS)&&combat.canAutoAttack(card)?combat.rays(card):List.of(),
            card.zone==Zone.DRAW||card.zone==Zone.VOID?0:card.order,
            card.zone!=Zone.PLAY_AREA?null:card.type()==CardDefinition.Type.CREATURE&&card.creatureSlot>=0?new SlotClaim(SlotKind.CREATURE,card.creatureSlot)
                :card.type()==CardDefinition.Type.ITEM&&card.itemSlot>=0?new SlotClaim(SlotKind.ITEM,card.itemSlot)
                :card.type()==CardDefinition.Type.STRUCTURE?new SlotClaim(card.buildingSlot==BuildingSlot.SHARED?SlotKind.SHARED_STRUCTURE:SlotKind.STRUCTURE,0):null);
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
        var face=new Face(raw.name(),raw.description(),raw.cost(),raw.art(),raw.keywords(),printed,display,raw.values(),raw.typeLabel(),raw.textValues(),raw.namePrefix());
        if(card.presentation!=null)return new Face(card.presentation.name(),face.description(),card.cost,card.presentation.art(),face.keywords(),printed,display,face.values(),face.typeLabel(),card.presentation.textValues(),card.presentation.namePrefix());
        if(card.definition.tags().contains(CardDefinition.STARTING_HERO_TAG)) {
            var art=face.art();var name=state.players.get(card.controller).name;
            return new Face(face.name(),face.description(),card.cost,
                    new Art(art.item(),art.entity(),art.frame(),art.seed(),art.finish(),art.foilSeed(),card.controller,art.entityVisual()),face.keywords(),printed,display,face.values(),face.typeLabel(),Map.of("participant_name",name==null?"":name));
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
