package com.ktkps.tobattle.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Mutable state is confined to the battle's owning thread and current execution. */
final class BattleState {
    static final class Card {
        final long id;
        final UUID owner;
        UUID controller;
        CardDefinition definition;
        Battle.Face presentation;
        boolean created;
        String finish=CardFinish.STANDARD.id();
        int foilSeed;
        long order, form;
        // Attack/maximumHealth are derived by BattleModifiers; health stores damage/healing state.
        int attack, health, maximumHealth, durability, targetPriority, cost, attackCount = 1, automaticAttempts;
        EffectRuntime.InitialCharacteristics initial = EffectRuntime.InitialCharacteristics.DEFAULT;
        Integer playedDisplayCost;
        int buildingLevel=1,buildingHealthBonus;
        int creatureSlot=-1;
        Battle.BuildingSlot buildingSlot=Battle.BuildingSlot.NONE;
        boolean demolition;
        Map<String, Object> properties = Map.of();
        java.util.Set<String> tags;
        int minimumHealth;
        boolean receivesRetaliation=true;
        boolean retaliationAllowed;
        CardDefinition.Departure departure;
        long enteredTurn, automaticAttemptTurn, skippedAttackTurn, continuousSince;
        long healthSource;
        long healthGroup;
        UUID healthActor;
        String healthCause = "INITIAL";
        boolean attackAllowed = true, entryAttackAllowed, revealed, cleanupAllowed;
        Battle.Zone zone;
        BoardGeometry.Pose pose;
        Card(long id, UUID owner, CardDefinition definition, Battle.Zone zone, BoardGeometry.Pose pose, long turn) {
            this.id = id; this.owner = owner; this.controller = owner; this.definition = definition; this.zone = zone; this.pose = pose;
            attack = definition.attack(); health = maximumHealth = definition.maxHealth();
            tags = definition.tags(); departure = definition.departure();
            retaliationAllowed=definition.type()==CardDefinition.Type.CREATURE;
            revealed = !definition.concealed(); cleanupAllowed = definition.cleanup();
            durability = definition.durability(); cost = definition.cost(); properties = definition.properties().initial(); enteredTurn = turn;
        }
        Card copy() {
            Card copy = new Card(id, owner, definition, zone, pose, enteredTurn);
            copy.controller = controller; copy.created = created; copy.finish=finish; copy.foilSeed=foilSeed; copy.order = order; copy.form = form;
            copy.presentation = presentation;
            copy.attackCount = attackCount; copy.automaticAttempts = automaticAttempts; copy.revealed = revealed; copy.cleanupAllowed = cleanupAllowed;
            copy.cost = cost; copy.properties = properties; copy.tags=tags;copy.receivesRetaliation=receivesRetaliation;copy.retaliationAllowed=retaliationAllowed; copy.departure = departure;
            copy.initial=initial;copy.playedDisplayCost=playedDisplayCost;copy.minimumHealth=minimumHealth;
            copy.attack = attack; copy.health = health; copy.maximumHealth = maximumHealth; copy.durability = durability;
            copy.targetPriority = targetPriority; copy.automaticAttemptTurn = automaticAttemptTurn;
            copy.skippedAttackTurn = skippedAttackTurn;
            copy.buildingLevel=buildingLevel;copy.buildingHealthBonus=buildingHealthBonus;
            copy.buildingSlot=buildingSlot;copy.demolition=demolition;
            copy.creatureSlot=creatureSlot;
            copy.continuousSince = continuousSince;
            copy.attackAllowed = attackAllowed; copy.entryAttackAllowed = entryAttackAllowed;
            copy.healthSource = healthSource; copy.healthGroup = healthGroup; copy.healthActor = healthActor; copy.healthCause = healthCause;
            return copy;
        }
        CardDefinition.Type type() { return definition.type(); }
        boolean faceVisibleTo(UUID viewer) {
            return zone == Battle.Zone.PLAY_AREA && (revealed || controller.equals(viewer)) || zone == Battle.Zone.DISCARD || zone == Battle.Zone.ASH
                    || zone == Battle.Zone.HAND && controller.equals(viewer);
        }
        Battle.Zone departure() {
            return switch (departure) {
                case ASH -> Battle.Zone.ASH;
                case VOID -> Battle.Zone.VOID;
                case DEFAULT -> type() == CardDefinition.Type.SPELL ? Battle.Zone.DISCARD : Battle.Zone.VOID;
            };
        }
    }
    static final class Player {
        String name;
        boolean openingReady;
        long hero, heroAutomaticAttemptTurn, heroSkippedAttackTurn;
        int heroAutomaticAttempts;
        int energy = 1, maximum = 1, cap = 9, creatureLimit = 4, handLimit = 10, fatigue = 1;
        final Map<String, Integer> tokens = new LinkedHashMap<>();
        Player copy() {
            Player copy = new Player();
            copy.name = name;
            copy.openingReady=openingReady;
            copy.hero = hero; copy.heroAutomaticAttemptTurn = heroAutomaticAttemptTurn; copy.energy = energy; copy.maximum = maximum;
            copy.heroAutomaticAttempts = heroAutomaticAttempts; copy.heroSkippedAttackTurn = heroSkippedAttackTurn;
            copy.cap = cap; copy.creatureLimit = creatureLimit; copy.handLimit = handLimit; copy.fatigue = fatigue;
            copy.tokens.putAll(tokens); return copy;
        }
        Map<String, Integer> resources() {
            Map<String, Integer> result = new LinkedHashMap<>();
            result.put("energy", energy); result.put("maximum_energy", maximum); result.put("energy_cap", cap);
            result.put("creature_limit", creatureLimit); result.put("hand_limit", handLimit);
            result.put("next_fatigue_damage", fatigue);
            tokens.forEach((key, value) -> result.put("token:" + key, value)); return result;
        }
    }
    final Map<UUID, Player> players = new LinkedHashMap<>();
    final Map<Long, Card> cards = new LinkedHashMap<>();
    final Map<BattleModifiers.Boundary, Long> boundaries = new LinkedHashMap<>();
    final Map<Long, BattleModifiers.Modifier> modifiers = new LinkedHashMap<>();
    final Map<Long, BattleModifiers.Provider> providers = new LinkedHashMap<>();
    BattleActions.State actions = new BattleActions.State();
    BattlePrograms programs = new BattlePrograms();
    BattleJournal journal = new BattleJournal();
    BattleTriggers.State triggers = new BattleTriggers.State();
    String endingReason="";
    Battle.Stage stage = Battle.Stage.START;
    UUID active, winner;
    boolean draw;
    boolean initializing = true;
    long nextCard, revision, sequence, turn, signalSequence, modifierSequence, modifierExpiryTurn, effectGroup, nextOrder, randomSeed, randomState, randomSequence;
    final java.util.List<BattleRandom.Decision> randomHistory = new java.util.ArrayList<>();
    int randomHistoryWeight;
    Battle.Stage rulesStage() { return programs.waiting == null ? stage : programs.waiting.previousStage(); }
    BattleState copy() {
        BattleState copy = new BattleState();
        players.forEach((id, player) -> copy.players.put(id, player.copy()));
        cards.forEach((id, card) -> copy.cards.put(id, card.copy()));
        copy.modifiers.putAll(modifiers); copy.providers.putAll(providers); copy.boundaries.putAll(boundaries);
        copy.programs = programs.copy(); copy.journal = journal.copy(); copy.actions = actions.copy();
        copy.triggers = triggers.copy(); copy.effectGroup = effectGroup;
        copy.nextOrder = nextOrder; copy.randomSeed = randomSeed; copy.randomState = randomState; copy.randomSequence = randomSequence; copy.randomHistory.addAll(randomHistory); copy.randomHistoryWeight = randomHistoryWeight;
        copy.endingReason=endingReason;
        copy.stage = stage; copy.active = active; copy.winner = winner; copy.draw = draw;
        copy.initializing = initializing;
        copy.nextCard = nextCard; copy.revision = revision; copy.sequence = sequence; copy.turn = turn;
        copy.signalSequence = signalSequence;
        copy.modifierSequence = modifierSequence;
        copy.modifierExpiryTurn = modifierExpiryTurn;
        return copy;
    }
}
