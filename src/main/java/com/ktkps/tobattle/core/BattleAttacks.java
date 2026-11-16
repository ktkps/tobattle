package com.ktkps.tobattle.core;

import java.util.*;
import java.util.function.Consumer;
import static com.ktkps.tobattle.core.EffectRuntime.*;

/** One attack lifecycle for the turn queue and authored calls, including costs and revalidation. */
final class BattleAttacks {
    private final BattleExecution e;
    BattleAttacks(BattleExecution execution) { e = execution; }
    private record Ticket(long attacker, long form, UUID actor, long target, long targetForm, UUID defender,
                          boolean forced, long weapon, Consumer<Map<String, Object>> complete) {}

    void attack(long attackerId, Long targetId, boolean forced, Consumer<Map<String, Object>> complete) {
        e.work.step(); var attacker = e.card(attackerId);
        var target = targetId == null ? e.combat.target(attacker) : e.card(targetId);
        String error = e.combat.attackError(attacker, target, forced);
        if (error != null) { complete.accept(Map.of("status", "skipped", "reason", error)); return; }
        if (!forced) e.combat.reserveAutomatic(attacker);
        var weapon = attacker.type() == CardDefinition.Type.HERO ? e.combat.weapon(attacker.controller) : null;
        var ticket = new Ticket(attackerId, attacker.form, attacker.controller, target.id, target.form, target.controller,
                forced, weapon == null ? 0 : weapon.id, complete);
        String cost = attacker.definition.programs().get(CardDefinition.Hook.ATTACK_COST);
        if (cost == null || !attacker.effectsEnabled) { afterCost(ticket, Outcome.APPLIED, Map.of()); return; }
        var parameters = new LinkedHashMap<>(attacker.definition.data());
        parameters.put("engine:attack", Map.of("amount", e.combat.attack(attacker), "forced", forced));
        e.runProgram(attacker.id, attacker.form, cost, "run", attacker.controller, parameters, List.of(target.id), null, "ATTACK_COST",
                (next, outcome, result) -> new BattleAttacks(next).afterCost(ticket, outcome, result));
    }
    private String revalidate(Ticket ticket) {
        var attacker = e.card(ticket.attacker()); var target = e.card(ticket.target());
        if (attacker.form != ticket.form() || !attacker.controller.equals(ticket.actor()) || target.form != ticket.targetForm()
                || !target.controller.equals(ticket.defender())) return "attack_subject_changed";
        String error = e.combat.attackError(attacker, target, true);
        var weapon = attacker.type() == CardDefinition.Type.HERO ? e.combat.weapon(attacker.controller) : null;
        return error != null ? error : (weapon == null ? 0 : weapon.id) != ticket.weapon() ? "weapon_changed" : null;
    }
    private void afterCost(Ticket ticket, Outcome outcome, Map<String, Object> result) {
        if (outcome != Outcome.APPLIED) { ticket.complete().accept(Map.of("status", "stopped", "reason", "cost_stopped")); return; }
        Object allowed = result.getOrDefault("allowed", true);
        if (!(allowed instanceof Boolean)) throw new IllegalArgumentException("Attack cost result needs boolean allowed");
        if (!((Boolean) allowed)) { ticket.complete().accept(Map.of("status", "refused", "reason", "attack_cost_refused")); return; }
        Integer amount = null;
        if (result.containsKey("amount")) {
            if (!(result.get("amount") instanceof Integer value) || value < 0) throw new IllegalArgumentException("Attack cost amount needs nonnegative integer");
            amount = (Integer) result.get("amount");
        }
        String error = revalidate(ticket);
        if (error != null) { ticket.complete().accept(Map.of("status", "skipped", "reason", error)); return; }
        Integer quote = amount;
        var completionObservers=e.triggers.capture(BattleSignal.Kind.ATTACK_FINISHED.key(),e.state.players.keySet());
        var startingAttacker=e.snapshots(e.card(ticket.attacker()));
        var sourcePose=e.card(ticket.attacker()).pose;var targetPose=e.card(ticket.target()).pose;
        e.inAction(BattleChange.ActionKind.ATTACK, ticket.attacker(), ticket.target(),CardSide.FRONT,BoardGeometry.incoming(sourcePose,targetPose), () -> {
            e.schedule(next -> new BattleAttacks(next).resolve(ticket, quote, completionObservers, startingAttacker));
            e.publish(e.fact(BattleSignal.Kind.ATTACK_STARTED.key(), e.card(ticket.attacker()), null, null, "ATTACK", 0,
                    Map.of("target", ref(ticket.target()), "forced", ticket.forced()), e.state.players.keySet(), e.snapshots(e.card(ticket.attacker())), ticket.attacker(), ticket.actor()));
        });
    }
    private void resolve(Ticket ticket, Integer quote, List<BattleTriggers.Candidate> startObservers, Map<UUID,Battle.CardView> startingAttacker) {
        String error = revalidate(ticket);
        if (error != null) { finish(ticket, "skipped", error, List.of(),startObservers,0,startingAttacker); return; }
        var attacker = e.card(ticket.attacker()); var target = e.card(ticket.target());
        var observers=e.triggers.capture(BattleSignal.Kind.ATTACK_FINISHED.key(),e.state.players.keySet());
        var committedAttacker=e.snapshots(attacker);
        int attack=quote == null ? e.combat.attack(attacker) : quote;
        var hits = new ArrayList<Hit>();
        hits.add(new Hit(target.id, attack, attacker.id, Map.of(DamageType.KEY,DamageType.PHYSICAL.key(),"origin", "attack", "forced", ticket.forced()), ticket.actor()));
        if (attacker.receivesRetaliation && e.combat.canRetaliate(target))
            hits.add(new Hit(attacker.id, e.combat.attack(target), target.id, Map.of(DamageType.KEY,DamageType.PHYSICAL.key(),"origin", "retaliation"), ticket.defender()));
        // Damage, retaliation and the equipped weapon's wear share the health transaction.
        var results = new ArrayList<HealthResult>();
        e.schedule(next -> new BattleAttacks(next).finish(ticket, "applied", "", results,observers,attack,committedAttacker));
        results.addAll(e.applyDamage(hits, ticket.weapon() == 0 ? null : e.card(ticket.weapon())));
        if (e.finished()) {
            e.actionFinished("applied"); return;
        }
    }
    private void finish(Ticket ticket, String status, String reason, List<HealthResult> results,List<BattleTriggers.Candidate> observers,int attack,Map<UUID,Battle.CardView> attackerSnapshot) {
        e.actionFinished(status);
        var outcomes=results.stream().map(result -> Map.<String,Object>of("target",ref(result.target()),"amount",result.amount(),
                "before",result.before(),"after",result.after(),"status",result.outcome().name().toLowerCase(Locale.ROOT))).toList();
        e.schedule(next -> ticket.complete().accept(Map.of("status",status,"reason",reason,"attacker",ref(ticket.attacker()),
                "target",ref(ticket.target()),"results",outcomes)));
        var values=new LinkedHashMap<String,Object>();
        values.put("target",ref(ticket.target())); values.put("forced",ticket.forced()); values.put("skipped",!status.equals("applied"));
        values.put("attack",attack); if(ticket.weapon()!=0)values.put("weapon",ref(ticket.weapon()));
        values.put("results",outcomes);
        var completed=e.fact(BattleSignal.Kind.ATTACK_FINISHED.key(), e.card(ticket.attacker()), null, null, "ATTACK", 0,
                values,
                e.state.players.keySet(), attackerSnapshot, ticket.attacker(), ticket.actor());
        e.publish(new BattleTriggers.Delivery(completed.event(),observers));
    }
    private ProgramData.Reference ref(long card) { return new ProgramData.Reference(e.id, ProgramData.Kind.CARD, Long.toString(card)); }
}
