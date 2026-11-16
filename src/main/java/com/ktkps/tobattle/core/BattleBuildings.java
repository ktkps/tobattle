package com.ktkps.tobattle.core;

import java.util.UUID;
import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.CardDefinition.Type;
import static com.ktkps.tobattle.core.BattleChange.Kind.*;

/** Owns building admission, one shared slot, upgrades and voluntary demolition. No presentation state. */
final class BattleBuildings {
    private final BattleExecution execution;
    private final BattleState state;
    BattleBuildings(BattleExecution execution){this.execution=execution;state=execution.state;}
    static Card duplicate(BattleState state,UUID controller,CardDefinition definition,long excluding){
        return state.cards.values().stream().filter(c -> c.id!=excluding && c.zone==Battle.Zone.PLAY_AREA && c.type()==Type.STRUCTURE
                && c.controller.equals(controller) && c.definition.id().equals(definition.id())).findFirst().orElse(null);
    }
    static Battle.BuildingSlot free(BattleState state,UUID controller,long excluding){
        boolean personal=false,shared=false;
        for(var card:state.cards.values())if(card.id!=excluding && card.zone==Battle.Zone.PLAY_AREA && card.type()==Type.STRUCTURE){
            personal|=card.buildingSlot==Battle.BuildingSlot.PERSONAL && card.controller.equals(controller);
            shared|=card.buildingSlot==Battle.BuildingSlot.SHARED;
        }
        return !personal?Battle.BuildingSlot.PERSONAL:!shared?Battle.BuildingSlot.SHARED:Battle.BuildingSlot.NONE;
    }
    static String error(BattleState state,UUID controller,CardDefinition definition,long excluding,boolean upgrade,int levels){
        if(definition.type()!=Type.STRUCTURE)return null;
        var existing=duplicate(state,controller,definition,excluding);
        if(existing!=null)return upgrade?(existing.buildingLevel+levels>4?"building_maximum_level":null):"duplicate_building";
        return free(state,controller,excluding)==Battle.BuildingSlot.NONE?"building_limit":null;
    }
    void enter(Card card){
        var slot=free(state,card.controller,card.id);
        if(slot==Battle.BuildingSlot.NONE || duplicate(state,card.controller,card.definition,card.id)!=null)
            throw new IllegalStateException("Building admission was not reserved");
        card.buildingSlot=slot;card.demolition=false;
    }
    boolean absorb(Card copy){
        if(copy.type()!=Type.STRUCTURE)return false;
        var existing=duplicate(state,copy.controller,copy.definition,copy.id);if(existing==null)return false;
        if(existing.buildingLevel+copy.buildingLevel>4)throw new IllegalStateException("Building level overflow");
        int previousLevel=existing.buildingLevel;
        existing.buildingLevel+=copy.buildingLevel;
        existing.buildingHealthBonus=Math.addExact(existing.buildingHealthBonus,copy.maximumHealth);
        execution.cards.installDefinition(existing);
        execution.modifiers.refresh();
        execution.change(BUILDING_UPGRADED,existing.id,copy.id,0,null,"UPGRADE");
        execution.depart(copy,Battle.Zone.VOID,"BUILDING_ABSORBED");
        execution.publish(execution.fact(BattleSignal.Kind.BUILDING_UPGRADED.key(),existing,null,null,"UPGRADE",0,
                java.util.Map.of("previous_level",previousLevel,"added_levels",copy.buildingLevel,"level",existing.buildingLevel,
                        "absorbed",new ProgramData.Reference(execution.id,ProgramData.Kind.CARD,Long.toString(copy.id)))));
        return true;
    }
    void toggle(Card card){card.demolition=!card.demolition;execution.change(DEMOLITION_CHANGED,card.id,"DEMOLITION");}
    boolean queued(Card card){return card.zone==Battle.Zone.PLAY_AREA && card.controller.equals(state.active)
            && card.type()==Type.STRUCTURE && card.demolition;}
    void demolish(Card card){card.demolition=false;execution.depart(card,Battle.Zone.VOID,"DEMOLITION");execution.settle();}
}
