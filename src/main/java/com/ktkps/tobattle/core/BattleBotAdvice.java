package com.ktkps.tobattle.core;

import java.util.*;

/** Advisory policy over visible legal targets. Never executes a card effect or grants an action. */
final class BattleBotAdvice {
    static Battle.BotAdvice query(BattleExecution e,UUID actor){
        var avoid=new HashSet<Long>();
        for(var source:e.state.cards.values())if(source.zone==Battle.Zone.HAND&&source.controller.equals(actor)){
            var choice=BattleTargeting.query(e,source);if(choice==null)continue;
            String intent=intent(source);
            long safe=choice.options().stream().filter(ref->ref.kind()!=ProgramData.Kind.CARD
                    ||score(e,actor,intent,Long.parseLong(ref.identity()))>=(source.type()==CardDefinition.Type.SPELL&&intent.equals("heal")?1:0)).count();
            if((source.type()==CardDefinition.Type.SPELL&&safe==0)||safe<choice.minimum())avoid.add(source.id);
        }
        var choice=BattleChoices.project(e.state,e.content,actor);var selected=new ArrayList<Integer>();
        if(choice!=null){
            var source=e.state.cards.get(choice.source());String intent=source==null?"any":intent(source);
            choice.options().stream().filter(o->o.card()==0||score(e,actor,intent,o.card())>=0)
                    .sorted(Comparator.comparingDouble((Battle.ChoiceOption o)->o.card()==0?0:score(e,actor,intent,o.card())).reversed().thenComparingInt(Battle.ChoiceOption::index))
                    .forEach(o->selected.add(o.index()));
        }
        return new Battle.BotAdvice(avoid,selected);
    }
    private static String intent(BattleState.Card card){return (String)card.definition.data().getOrDefault("tobattle:ai_target","any");}
    private static double score(BattleExecution e,UUID actor,String intent,long id){
        var card=e.state.cards.get(id);if(card==null)return -1;
        boolean ally=card.controller.equals(actor);
        if((intent.equals("harm")||intent.equals("enemy"))&&ally)return -1;
        if((intent.equals("benefit")||intent.equals("ally")||intent.equals("heal"))&&!ally)return -1;
        if(!card.faceVisibleTo(actor))return 0;
        if(intent.equals("heal"))return Math.max(0,card.maximumHealth-card.health);
        if(intent.equals("harm"))return 100+card.attack-Math.min(80,card.health);
        return 0;
    }
}
