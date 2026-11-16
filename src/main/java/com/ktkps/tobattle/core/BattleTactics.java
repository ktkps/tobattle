package com.ktkps.tobattle.core;

import java.util.*;
import static com.ktkps.tobattle.core.EffectRuntime.*;

/** Visible-only baseline combat analysis. Executes shared combat on a program-free projection. */
public final class BattleTactics {
    public static final int MAX_UNITS=128,MAX_SERIES=256;
    public enum Status { BASELINE, UNKNOWN_BLOCKER, INCOMPLETE, BUDGET_EXCEEDED }
    public enum Uncertainty { RULE_EFFECTS_NOT_SIMULATED, HIDDEN_BOARD_OBJECTS }
    public record Unit(long id,UUID controller,CardDefinition.Type type,BoardGeometry.Pose pose,
                       int attack,int health,int maximumHealth,int durability,int maximumDurability,int armor,
                       Set<String> tags,boolean ready,int remainingAttacks,boolean attackAllowed,
                       boolean retaliationAllowed,boolean receivesRetaliation,int minimumHealth,int targetPriority,boolean equipped){
        public Unit{tags=Set.copyOf(tags);Objects.requireNonNull(controller);Objects.requireNonNull(type);Objects.requireNonNull(pose);}
    }
    public record Unknown(long id,UUID controller,BoardGeometry.Pose pose,boolean blocksRays){}
    public record Position(UUID viewer,UUID active,long turn,List<UUID> participants,List<Unit> units,List<Unknown> unknown){
        public Position{participants=List.copyOf(participants);units=List.copyOf(units);unknown=List.copyOf(unknown);}
    }
    public record Deployment(Position position,long upgradeTarget){}
    public record Strike(long source,long target){}
    public record ResourceChange(long card,int before,int after){}
    public record Remaining(long card,Battle.Zone zone,int attack,int health,int durability,int armor,BoardGeometry.Pose pose){}
    public record Result(Status status,Set<Uncertainty> uncertainties,List<Strike> strikes,
                         List<ResourceChange> changes,List<Remaining> remaining,UUID winner,boolean draw){
        public Result{uncertainties=Set.copyOf(uncertainties);strikes=List.copyOf(strikes);changes=List.copyOf(changes);remaining=List.copyOf(remaining);}
    }
    private BattleTactics(){}
    /** Public baseline only: hidden rules and private cards never determine disclosed forecasts. */
    static Map<Long,Battle.IncomingDamage> incoming(Position position,Map<Long,BoardGeometry.Pose> poses,Set<Long> sources){
        var units=position.units().stream().map(u->new Unit(u.id(),u.controller(),u.type(),poses.getOrDefault(u.id(),u.pose()),u.attack(),u.health(),u.maximumHealth(),u.durability(),u.maximumDurability(),u.armor(),u.tags(),sources.contains(u.id()),u.remainingAttacks(),u.attackAllowed(),u.retaliationAllowed(),u.receivesRetaliation(),u.minimumHealth(),u.targetPriority(),u.equipped())).toList();
        var unknown=position.unknown().stream().map(u->new Unknown(u.id(),u.controller(),poses.getOrDefault(u.id(),u.pose()),u.blocksRays())).toList();
        var result=analyze(new Position(position.viewer(),position.active(),position.turn(),position.participants(),units,unknown),Map.of());
        if(result.status()!=Status.BASELINE)return Map.of();
        var amounts=new LinkedHashMap<Long,Integer>();for(var delta:result.changes())if(delta.before()>delta.after())amounts.merge(delta.card(),delta.before()-delta.after(),Math::addExact);
        var forecast=new LinkedHashMap<Long,Battle.IncomingDamage>();
        for(var remaining:result.remaining())if(amounts.containsKey(remaining.card())){
            var unit=units.stream().filter(u->u.id()==remaining.card()).findFirst().orElseThrow();
            if(unit.type()==CardDefinition.Type.ITEM)continue;
            boolean lethal=(unit.type()==CardDefinition.Type.CREATURE||unit.type()==CardDefinition.Type.HERO)&&(remaining.health()<=0||remaining.zone()==Battle.Zone.VOID);
            forecast.put(remaining.card(),new Battle.IncomingDamage(amounts.get(remaining.card()),lethal));
        }
        return Map.copyOf(forecast);
    }
    /** The projection boundary never reads rules or numeric characteristics of a hidden object. */
    static Position project(BattleState state,UUID viewer){
        if(!state.players.containsKey(viewer))throw new IllegalArgumentException("Unknown participant");
        var units=new ArrayList<Unit>();var unknown=new ArrayList<Unknown>();
        for(var card:state.cards.values()){
            if(card.zone!=Battle.Zone.PLAY_AREA)continue;
            if(!card.faceVisibleTo(viewer)){
                var visible=Battle.cardView(state,card,viewer);
                unknown.add(new Unknown(visible.id(),visible.controller(),visible.pose(),visible.slot()!=null));continue;
            }
            if(card.type()==CardDefinition.Type.SPELL)continue;
            units.add(unit(state,card,card.pose,new BattleCombat(state).canAutoAttack(card),false));
        }
        return new Position(viewer,state.active,state.turn,List.copyOf(state.players.keySet()),units,unknown);
    }
    /** Own hand facts only. Entry scripts are deliberately not executed for a planning hypothesis. */
    static Deployment deployment(BattleState state,UUID viewer,long hand){
        var position=project(state,viewer);var card=state.cards.get(hand);
        if(card==null||card.zone!=Battle.Zone.HAND||!card.controller.equals(viewer)||(card.type()!=CardDefinition.Type.CREATURE&&card.type()!=CardDefinition.Type.STRUCTURE))
            throw new IllegalArgumentException("Not an own deployable card in hand");
        if(card.type()==CardDefinition.Type.STRUCTURE){
            var existing=BattleBuildings.duplicate(state,viewer,card.definition,card.id);
            if(existing!=null)return new Deployment(position,existing.id);
        }
        double angle=state.players.keySet().iterator().next().equals(viewer)?0:180;
        var units=new ArrayList<>(position.units());units.add(unit(state,card,new BoardGeometry.Pose(0,0,angle),false,true));
        return new Deployment(new Position(viewer,position.active(),position.turn(),position.participants(),units,position.unknown()),0);
    }
    private static Unit unit(BattleState state,BattleState.Card card,BoardGeometry.Pose pose,boolean ready,boolean hand){
        var player=state.players.get(card.controller);
        int used=hand?0:card.type()==CardDefinition.Type.HERO?(player.heroAutomaticAttemptTurn==state.turn?player.heroAutomaticAttempts:0)
                :(card.automaticAttemptTurn==state.turn?card.automaticAttempts:0);
        return new Unit(card.id,card.controller,card.type(),pose,card.attack,card.health,card.maximumHealth,card.durability,card.maximumDurability,card.armor,card.tags,ready,Math.max(0,card.attackCount-used),
                card.attackAllowed,card.retaliationAllowed,card.receivesRetaliation,
                card.minimumHealth,card.targetPriority,card.equipped);
    }
    public static Result analyze(Position position,Map<Long,BoardGeometry.Pose> moves){
        var uncertainty=EnumSet.of(Uncertainty.RULE_EFFECTS_NOT_SIMULATED);
        if(!position.unknown().isEmpty())uncertainty.add(Uncertainty.HIDDEN_BOARD_OBJECTS);
        if(position.units().size()>MAX_UNITS)return empty(Status.BUDGET_EXCEEDED,uncertainty);
        if(position.unknown().stream().anyMatch(Unknown::blocksRays))return empty(Status.UNKNOWN_BLOCKER,uncertainty);
        var byId=new HashMap<Long,Unit>();position.units().forEach(u->{if(byId.put(u.id(),u)!=null)throw new IllegalArgumentException("Duplicate tactical identity");});
        for(var move:moves.entrySet()){
            var unit=byId.get(move.getKey());
            if(unit==null||unit.type()==CardDefinition.Type.ITEM
                    ||!BoardGeometry.inside(move.getValue())||unit.pose().angle()!=move.getValue().angle())throw new IllegalArgumentException("Illegal tactical placement");
        }
        var state=new BattleState();state.initializing=false;state.stage=Battle.Stage.ACTIVE;state.active=position.active();state.turn=position.turn();
        state.programs.root=1;state.programs.work=new Work();
        position.participants().forEach(p->state.players.put(p,new BattleState.Player()));
        var definitions=new LinkedHashMap<String,CardDefinition>();
        for(var unit:position.units()){
            var definition=new CardDefinition("tactics:unit_"+unit.id(),unit.type(),0,unit.type()==CardDefinition.Type.HERO||unit.type()==CardDefinition.Type.STRUCTURE?0:unit.attack(),
                    unit.type()==CardDefinition.Type.ITEM?0:unit.maximumHealth(),unit.type()==CardDefinition.Type.ITEM?unit.maximumDurability():0,
                    CardDefinition.Departure.DEFAULT,unit.tags(),"Tactical unit","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,false,Access.OWN,false);
            definitions.put(definition.id(),definition);
            var card=new BattleState.Card(unit.id(),unit.controller(),definition,Battle.Zone.PLAY_AREA,moves.getOrDefault(unit.id(),unit.pose()));
            card.health=unit.health();card.durability=unit.durability();card.equipped=unit.equipped();card.order=card.stackOrder=unit.id();
            state.cards.put(card.id,card);state.nextCard=Math.max(state.nextCard,card.id);
            if(unit.type()==CardDefinition.Type.HERO)state.players.get(unit.controller()).hero=unit.id();
        }
        if(state.players.size()!=2||state.players.values().stream().anyMatch(p->p.hero==0))return empty(Status.INCOMPLETE,uncertainty);
        var events=new ArrayList<Battle.Event>();var content=new BattleContent(definitions,Map.of());
        var execution=new BattleExecution(new UUID(0,0),content,NO_PROGRAMS,state,events,state.programs.work);
        for(var unit:position.units()){
            set(execution,unit.id(),Property.ARMOR,unit.armor());
            set(execution,unit.id(),Property.ATTACK_COUNT,unit.ready()?unit.remainingAttacks():0);
            set(execution,unit.id(),Property.ATTACK_ALLOWED,unit.attackAllowed());
            set(execution,unit.id(),Property.RETALIATION_ALLOWED,unit.retaliationAllowed());
            set(execution,unit.id(),Property.RECEIVES_RETALIATION,unit.receivesRetaliation());
            set(execution,unit.id(),Property.MINIMUM_HEALTH,unit.minimumHealth());
            set(execution,unit.id(),Property.TARGET_PRIORITY,unit.targetPriority());
        }
        execution.modifiers.refresh();state.journal.baseline(state,content);events.clear();
        int series=0;
        while(!execution.finished()){
            var next=state.cards.values().stream().filter(execution.combat::canAutoAttack).min(BattleCombat.TABLE_ORDER).orElse(null);
            if(next==null)break;
            if(series++>=MAX_SERIES)return empty(Status.BUDGET_EXCEEDED,uncertainty);
            new BattleAttacks(execution).attack(next.id,null,false,ignored->{});execution.drain();
        }
        var strikes=new ArrayList<Strike>();var changes=new ArrayList<ResourceChange>();
        for(var event:events){
            var change=event.projections().get(position.viewer());if(change==null)continue;
            if(change.kind()==BattleChange.Kind.ACTION_STARTED&&change.action().kind()==BattleChange.ActionKind.ATTACK){
                var action=change.action();strikes.add(new Strike(action.source(),action.target()));
            }
            if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED)
                changes.add(new ResourceChange(change.card().id(),change.health().before(),change.health().after()));
        }
        var remaining=state.cards.values().stream().map(c->new Remaining(c.id,c.zone,c.attack,c.health,c.durability,c.armor,c.pose)).toList();
        return new Result(Status.BASELINE,uncertainty,strikes,changes,remaining,state.winner,state.draw);
    }
    private static void set(BattleExecution e,long id,Property property,Object value){e.modifiers.add(id,id,property,property.equals(Property.ARMOR)?Operation.ADD:Operation.SET,value,Term.permanent(),false);}
    private static Result empty(Status status,Set<Uncertainty> uncertainty){return new Result(status,uncertainty,List.of(),List.of(),List.of(),null,false);}
    private static final EffectRuntime NO_PROGRAMS=new EffectRuntime(){
        private IllegalStateException unavailable(){return new IllegalStateException("Tactical projection must not execute programs");}
        public ProgramData.Schema schema(BattleContent.Program p,Work w){throw unavailable();}
        public Fiber start(BattleContent.Program p,Context c,Work w){throw unavailable();}
        public void validateSubscription(BattleContent.Program p,Subscription s,Work w){throw unavailable();}
        public boolean condition(BattleContent.Program p,String c,Context x,Work w){throw unavailable();}
        public Transform transform(BattleContent.Program p,Subscription s,Context c,Intent i,Work w){throw unavailable();}
    };
}
