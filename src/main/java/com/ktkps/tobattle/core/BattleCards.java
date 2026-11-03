package com.ktkps.tobattle.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import static com.ktkps.tobattle.core.EffectRuntime.*;
import static com.ktkps.tobattle.core.CardDefinition.Type;
import static com.ktkps.tobattle.core.BattleChange.Kind.*;

/** Instance lifecycle: creation, inheritance, return, control and definition replacement. */
final class BattleCards {
    private final BattleExecution execution;
    private final BattleState state;
    final BattleZones zones;
    BattleCards(BattleExecution execution) { this.execution = execution; state = execution.state; zones = new BattleZones(state, execution.work); }
    private CardResult skipped(long card, String reason) { return new CardResult(Outcome.SKIPPED, card, reason); }
    private CardResult applied(BattleState.Card card) { return new CardResult(Outcome.APPLIED, card.id, card.zone == Battle.Zone.VOID ? "void" : ""); }
    private void participant(UUID id) { if (!state.players.containsKey(id)) throw new IllegalArgumentException("Unknown participant"); }
    private boolean face(BattleState.Card card) { return card.zone == Battle.Zone.PLAY_AREA && card.id == state.players.get(card.controller).hero; }
    private String admission(UUID controller, CardDefinition definition, long excluding) {
        var building=BattleBuildings.error(state,controller,definition,excluding,false,1);
        if(building!=null)return building;
        return definition.type()==Type.CREATURE && zones.cards(controller,Battle.Zone.PLAY_AREA).stream()
                .filter(card -> card.id!=excluding && card.type()==Type.CREATURE).count()>=state.players.get(controller).creatureLimit?"creature_limit":null;
    }
    private BattleState.Card allocate(UUID controller, CardDefinition definition, Battle.Zone requested, com.ktkps.tobattle.core.BoardGeometry.Pose pose) {
        execution.work.step(); participant(controller);
        if (state.cards.size() >= 8192) throw new IllegalStateException("Card instance budget exceeded");
        var destination = zones.admit(controller, requested, 0);
        var card = new BattleState.Card(++state.nextCard, controller, definition, destination, pose, state.turn);
        card.created = !state.initializing; state.cards.put(card.id, card); zones.place(card, destination); return card;
    }
    BattleState.Card initial(UUID controller, CardDefinition definition, Battle.Zone zone, BoardGeometry.Pose pose) {
        var card = allocate(controller, definition, zone, pose); installDefinition(card); return card;
    }
    void installDefinition(BattleState.Card card) {
        for (var entry : card.definition.listeners().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            var listener = entry.getValue();
            for(int layer=1;layer<=(card.type()==Type.BUILDING && listener.perLevel()?card.buildingLevel:1);layer++) {
                var resource = execution.content.programs().get(listener.program());
                var instance = state.programs.instance(card.id, card.form, resource, execution.runtime, execution.work);
                var subscription = listener.subscription(entry.getKey());
                if(card.type()==Type.BUILDING && listener.perLevel())subscription=new Subscription(subscription.key()+"/level/"+layer,subscription.event(),subscription.handler(),
                        subscription.condition(),subscription.active(),subscription.zones(),subscription.once(),subscription.lastKnown(),subscription.lifetime(),
                        subscription.scope(),subscription.cardBound(),subscription.retainOnReturn(),subscription.priority());
                if (execution.triggers.hasDefinition(card.id, instance.id(), subscription.key())) continue;
                execution.runtime.validateSubscription(resource, subscription, execution.work);
                execution.triggers.register(card.id, instance.id(), resource.id(), 0, subscription, card.form, card.controller, card.definition.data(), true, 0, 0);
            }
        }
    }
    CardResult create(String definition, UUID controller, Battle.Zone destination, boolean top) {
        return create(definition,controller,destination,top,InitialCharacteristics.DEFAULT);
    }
    CardResult create(String definition, UUID controller, Battle.Zone destination, boolean top, InitialCharacteristics initial) {
        participant(controller); var template = execution.content.card(definition); initial.validate(template);
        if (destination == Battle.Zone.SACRIFICE_AREA || destination == Battle.Zone.VOID) throw new IllegalArgumentException("Invalid creation destination");
        String capacityError=destination == Battle.Zone.PLAY_AREA?admission(controller, template, 0):null;
        if(capacityError!=null)return skipped(0,capacityError);
        var card = allocate(controller, template, destination, execution.placement(controller));
        card.initial=initial; card.attack=initial.attack(template); card.health=card.maximumHealth=initial.maximumHealth(template);
        card.durability=initial.durability(template); card.cost=initial.cost(template); installDefinition(card);
        finishCreation(card, destination, top, "CREATE"); return applied(card);
    }
    private void finishCreation(BattleState.Card card, Battle.Zone requested, boolean top, String cause) {
        if (card.zone == Battle.Zone.PLAY_AREA) activate(card);
        if (top && card.zone != Battle.Zone.VOID) zones.top(card);
        execution.change(CARD_CREATED, card.id, cause);
        execution.publish(execution.fact(BattleSignal.Kind.CARD_CREATED.key(), card, null, card.zone, cause, 0, Map.of()));
        if (requested == Battle.Zone.HAND && card.zone == Battle.Zone.VOID)
            execution.publish(execution.fact(BattleSignal.Kind.CARD_DESTROYED.key(), card, null, card.zone, "HAND_OVERFLOW", 0, Map.of()));
        if (card.zone == Battle.Zone.PLAY_AREA) entered(card, null, cause);
        execution.settle();
    }
    private void activate(BattleState.Card card) {
        if(card.type()==Type.CREATURE){
            var used=new java.util.HashSet<Integer>();
            for(var other:state.cards.values())if(other.id!=card.id && other.zone==Battle.Zone.PLAY_AREA
                    && other.type()==Type.CREATURE && other.controller.equals(card.controller))used.add(other.creatureSlot);
            if(card.creatureSlot<0 || card.creatureSlot>=state.players.get(card.controller).creatureLimit || used.contains(card.creatureSlot)){
                int slot=0;while(used.contains(slot))slot++;
                if(slot>=state.players.get(card.controller).creatureLimit)throw new IllegalStateException("Creature admission was not reserved");
                card.creatureSlot=slot;
            }
        }
        else if(card.type()==Type.BUILDING){execution.buildings.enter(card);}
        else if (card.type() == Type.HERO) {
            var player = state.players.get(card.controller); var old = state.cards.get(player.hero);
            if (old != null && old.id != card.id) {
                old.health = 0; execution.depart(old, Battle.Zone.VOID, "HERO_REPLACED");
                player.hero = card.id;
                execution.change(HERO_REPLACED, card.id, "HERO_REPLACED");
            } else player.hero = card.id;
            if (card.automaticAttemptTurn == state.turn) { player.heroAutomaticAttemptTurn = state.turn; player.heroAutomaticAttempts = Math.max(player.heroAutomaticAttempts, card.automaticAttempts); }
        } else if (card.type() == Type.WEAPON) {
            var old = zones.cards(card.controller, Battle.Zone.PLAY_AREA).stream().filter(candidate -> candidate.id != card.id && candidate.type() == Type.WEAPON).findFirst().orElse(null);
            if (old != null) { execution.modifiers.add(old.id, old.id, Property.DURABILITY, Operation.SET, 0, Term.permanent(), false); execution.modifiers.refresh(); execution.depart(old, old.departure(), "WEAPON_REPLACED"); }
        }
    }
    void placeOnBoard(BattleState.Card card, BoardGeometry.Pose pose) {
        if(execution.buildings.absorb(card))return;
        Battle.Zone from = card.zone;
        card.revealed = !card.definition.concealed();
        // Retire the hero through the participant pointer; settle weapons with the incoming card already on the board.
        boolean reserve=card.type()==Type.HERO || card.type()==Type.CREATURE || card.type()==Type.BUILDING;
        if (reserve) activate(card);
        card.pose = pose == null ? execution.placement(card.controller) : pose; card.enteredTurn = state.turn;
        var moved = execution.move(card, Battle.Zone.PLAY_AREA, "ENTER_BOARD");
        if (!reserve) activate(card);
        execution.change(CARD_ENTERED_BOARD, card.id, "ENTER_BOARD");
        entered(card, from, "ENTER_BOARD"); execution.publish(moved.toArray(BattleTriggers.Delivery[]::new)); execution.settle();
    }
    private void entered(BattleState.Card card, Battle.Zone from, String cause) {
        long id = card.id;
        execution.schedule(next -> { var current = next.card(id); if (current.zone == Battle.Zone.PLAY_AREA) next.hook(current, CardDefinition.Hook.ENTER_BOARD, null); });
        execution.publish(execution.fact(BattleSignal.Kind.CARD_ENTERED_BOARD.key(), card, from, Battle.Zone.PLAY_AREA, cause, 0, Map.of()));
    }
    CardResult copy(long sourceId, UUID controller, Battle.Zone destination, boolean top) {
        participant(controller); var original = execution.card(sourceId);
        if (original.zone == Battle.Zone.VOID) return skipped(sourceId, "terminal_zone");
        if (destination == Battle.Zone.SACRIFICE_AREA || destination == Battle.Zone.VOID) throw new IllegalArgumentException("Invalid copy destination");
        String capacityError=destination == Battle.Zone.PLAY_AREA?admission(controller, original.definition, 0):null;
        if(capacityError!=null)return skipped(0,capacityError);
        var card = allocate(controller, original.definition, destination, execution.placement(controller));
        card.initial=original.initial;
        card.finish=original.finish;
        card.presentation=original.presentation;
        card.foilSeed=original.foilSeed;
        card.buildingLevel=original.buildingLevel;card.buildingHealthBonus=original.buildingHealthBonus;
        card.attack = original.attack; card.maximumHealth = original.maximumHealth;
        card.health = original.zone == Battle.Zone.PLAY_AREA ? original.health : original.maximumHealth;
        card.revealed = original.revealed; card.cleanupAllowed = original.cleanupAllowed; card.attackCount = original.attackCount;
        card.tags=original.tags;card.receivesRetaliation=original.receivesRetaliation;card.retaliationAllowed=original.retaliationAllowed; card.departure = original.departure; card.cost = original.cost; card.properties = original.properties; card.durability = original.durability; card.attackAllowed = original.attackAllowed; card.entryAttackAllowed = original.entryAttackAllowed; card.targetPriority = original.targetPriority;
        var modifiers = execution.modifiers.copyTo(sourceId, card.id, destination == Battle.Zone.PLAY_AREA);
        var programs = state.programs.copyInstances(sourceId, original.form, card.id, destination == Battle.Zone.PLAY_AREA);
        var registrations = execution.triggers.copyRegistrations(sourceId, original.form, card.id, programs, modifiers);
        java.util.function.UnaryOperator<ProgramData.Reference> remap = reference -> {
            if (reference.kind() == ProgramData.Kind.CARD && reference.identity().equals(Long.toString(sourceId))) return new ProgramData.Reference(reference.battle(), reference.kind(), Long.toString(card.id));
            var mapped = reference.kind() == ProgramData.Kind.PROGRAM ? programs : reference.kind() == ProgramData.Kind.REGISTRATION ? registrations : reference.kind() == ProgramData.Kind.MODIFIER ? modifiers : Map.<Long, Long>of();
            if (!mapped.isEmpty()) { Long id = mapped.get(Long.parseLong(reference.identity())); if (id != null) return new ProgramData.Reference(reference.battle(), reference.kind(), Long.toString(id)); }
            return reference;
        };
        state.programs.remapCopied(java.util.Set.copyOf(programs.values()), remap);
        execution.modifiers.remapCopied(modifiers, remap);
        installDefinition(card);
        execution.publish(execution.fact(BattleSignal.Kind.CARD_COPIED.key(), card, null, card.zone, "COPY", 0,
                Map.of("original", new ProgramData.Reference(execution.id, ProgramData.Kind.CARD, Long.toString(sourceId)))));
        finishCreation(card, destination, top, "COPY"); return applied(card);
    }
    CardResult returned(long id) { return returned(id, false); }
    CardResult returned(long id, boolean preserveEffects) {
        var card = execution.card(id);
        if (card.zone != Battle.Zone.PLAY_AREA || card.type() != Type.CREATURE || card.health <= 0) return skipped(id, "not_a_living_board_creature");
        if (!preserveEffects) {
            execution.modifiers.returned(id); execution.triggers.returned(id); state.programs.returned(id, card.form);
        }
        var moved = execution.move(card, Battle.Zone.HAND, "RETURN");
        execution.modifiers.refresh(); card.health = card.maximumHealth;
        execution.change(CARD_RETURNED, card.id, "RETURN");
        execution.publish(moved.toArray(BattleTriggers.Delivery[]::new));
        execution.publish(execution.fact(BattleSignal.Kind.CARD_RETURNED.key(), card, Battle.Zone.PLAY_AREA, card.zone, "RETURN", 0, Map.of()));
        execution.settle(); return applied(card);
    }
    CardResult move(long id, Battle.Zone destination, boolean top, String cause) {
        var card = execution.card(id);
        if (face(card)) return skipped(id, "active_hero");
        if (card.zone == Battle.Zone.VOID) return skipped(id, "terminal_zone");
        if (destination == Battle.Zone.SACRIFICE_AREA) throw new IllegalArgumentException("Sacrifice requires its own action");
        if (card.zone == destination) { if (top) zones.top(card); return applied(card); }
        if (destination == Battle.Zone.VOID) return execution.destroy(id);
        if (destination == Battle.Zone.ASH) { execution.burn(id, "EFFECT"); return applied(card); }
        if (destination == Battle.Zone.HAND && card.zone == Battle.Zone.PLAY_AREA && card.type() == Type.CREATURE) {
            var result = returned(id); if (top && card.zone == Battle.Zone.HAND) zones.top(card); return result;
        }
        if (destination == Battle.Zone.PLAY_AREA) {
            String capacityError=admission(card.controller, card.definition, id);
        if(capacityError!=null)return skipped(id,capacityError);
            placeOnBoard(card, null);
        } else {
            var moved = execution.move(card, destination, cause);
            if (top && card.zone != Battle.Zone.VOID) zones.top(card);
            execution.change(CARD_UPDATED, card.id, "CHANGE");
            execution.publish(moved.toArray(BattleTriggers.Delivery[]::new)); execution.settle();
        }
        return applied(card);
    }
    CardResult control(long id, UUID controller) {
        participant(controller); var card = execution.card(id);
        if (face(card) || card.zone == Battle.Zone.VOID) return skipped(id, "protected_card");
        if (card.controller.equals(controller)) return applied(card);
        String capacityError=card.zone == Battle.Zone.PLAY_AREA?admission(controller, card.definition, id):null;
        if(capacityError!=null)return skipped(id,capacityError);
        UUID previous = card.controller; card.controller = controller; zones.place(card, card.zone); execution.modifiers.resetSource(id); execution.triggers.reactivate(id);
        if (card.zone == Battle.Zone.PLAY_AREA) activate(card);
        if (card.zone == Battle.Zone.HAND && zones.admit(controller, card.zone, id) == Battle.Zone.VOID) execution.depart(card, Battle.Zone.VOID, "HAND_OVERFLOW");
        execution.change(CARD_UPDATED, card.id, "CHANGE");
        execution.publish(execution.fact(BattleSignal.Kind.CONTROLLER_CHANGED.key(), card, null, null, "CONTROL", 0,
                Map.of("before", previous.toString(), "after", controller.toString())));
        execution.settle(); return applied(card);
    }
    CardResult transform(long id, String definition) {
        var card = execution.card(id); var template = execution.content.card(definition);
        if (card.zone == Battle.Zone.VOID) return skipped(id, "terminal_zone");
        if (face(card) && template.type() != Type.HERO) return skipped(id, "hero_type_required");
        String capacityError=card.zone == Battle.Zone.PLAY_AREA?admission(card.controller, template, id):null;
        if(capacityError!=null)return skipped(id,capacityError);
        String previous = card.definition.id(); execution.triggers.transformed(id); execution.modifiers.transformed(id);
        card.presentation=null;
        card.form++; card.playedDisplayCost=null; card.initial=InitialCharacteristics.DEFAULT; card.buildingLevel=1;card.buildingHealthBonus=0;card.demolition=false;card.buildingSlot=Battle.BuildingSlot.NONE;card.definition = template; card.revealed = !template.concealed(); card.cleanupAllowed = template.cleanup(); card.attackCount = 1; card.attack = template.attack(); card.health = card.maximumHealth = template.maxHealth(); card.durability = template.durability();
        card.tags=template.tags();card.receivesRetaliation=true;card.retaliationAllowed=template.type()==Type.CREATURE; card.departure = template.departure(); card.cost = template.cost(); card.properties = template.properties().initial(); card.attackAllowed = true; card.entryAttackAllowed = false; card.targetPriority = 0;
        card.healthSource = card.healthGroup = 0; card.healthActor = null; card.healthCause = "TRANSFORM";
        installDefinition(card); if (card.zone == Battle.Zone.PLAY_AREA) activate(card);
        execution.change(CARD_UPDATED, card.id, "CHANGE");
        execution.publish(execution.fact(BattleSignal.Kind.CARD_TRANSFORMED.key(), card, null, null, "TRANSFORM", 0, Map.of("previous", previous)));
        execution.settle(); return applied(card);
    }
}
