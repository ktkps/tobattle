package com.ktkps.tobattle.core;

import java.util.*;
import java.util.regex.*;

/** Projects authored numeric slots using the same outgoing transformations as rule actions. */
final class BattleDescriptions {
    private static final Pattern SLOT = Pattern.compile("\\{([+-]?\\d+)\\}");
    private final BattleExecution execution;
    private final UUID viewer;
    BattleDescriptions(BattleExecution execution, UUID viewer) { this.execution = execution; this.viewer = viewer; }

    Battle.ChoiceView project(Battle.ChoiceView choice) {
        if (choice == null) return null;
        var options = choice.options().stream().map(option -> {
            if (option.card() == 0 || option.face() == null) return option;
            var card = execution.card(option.card());
            var raw = Battle.cardView(execution.state, card, viewer);
            // Only the face already revealed by this choice is projected, never a hidden option.
            var shown = new Battle.CardView(raw.id(), raw.controller(), raw.zone(), raw.visibleDefinition(), option.stats(), raw.pose(),
                    option.face(), raw.attacks(), raw.zoneOrder(), raw.slot());
            return new Battle.ChoiceOption(option.index(), option.card(), project(shown).face(), option.stats());
        }).toList();
        return new Battle.ChoiceView(choice.token(), choice.prompt(), choice.minimum(), choice.maximum(), choice.ordered(),
                choice.cancelable(), choice.timeoutTicks(), options, choice.source());
    }

    Battle.CardView project(Battle.CardView view) {
        if (view.face() == null) return view;
        var card = execution.card(view.id());
        var raw = card.definition.data().get("tobattle:description_values");
        if(raw instanceof Map<?,?> named){
            var values=new TreeMap<String,Integer>();
            for(var entry:named.entrySet()){
                if(!(entry.getKey() instanceof String name)||!name.matches("[a-z][a-z0-9_]*")||!(entry.getValue() instanceof Map<?,?> binding))throw new IllegalArgumentException("Invalid named description value");
                values.put(name,value(card,binding,card.definition.descriptionBase(binding)));
            }
            var f=view.face();
            return new Battle.CardView(view.id(),view.controller(),view.zone(),view.visibleDefinition(),view.visibleStats(),view.pose(),new Battle.Face(f.name(),f.description(),f.cost(),f.art(),f.keywords(),f.printed(),f.displayCost(),values,f.typeLabel(),f.textValues(),f.namePrefix()),view.attacks(),view.zoneOrder(),view.slot());
        }
        if(!view.face().description().contains("{"))return view;
        var bindings = raw instanceof List<?> list ? list : List.of();
        var matcher = SLOT.matcher(view.face().description());
        var text = new StringBuffer(); int index = 0;
        while (matcher.find()) {
            int base = Integer.parseInt(matcher.group(1));
            var binding = index < bindings.size() && bindings.get(index) instanceof Map<?, ?> map ? map : Map.of();
            index++;
            int value=value(card,binding,base);
            String replacement = Integer.toString(value);
            if (matcher.group(1).startsWith("+") && value > 0) replacement = "+" + replacement;
            matcher.appendReplacement(text, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(text);
        var face = view.face();
        return new Battle.CardView(view.id(), view.controller(), view.zone(), view.visibleDefinition(), view.visibleStats(), view.pose(),
                new Battle.Face(face.name(), text.toString(), face.cost(), face.art(), face.keywords(),face.printed(),face.displayCost(),face.values(),face.typeLabel(),face.textValues(),face.namePrefix()), view.attacks(), view.zoneOrder(), view.slot());
    }
    private int value(BattleState.Card card,Map<?,?> binding,int base){
        int value=base;
        if(binding.get("program") instanceof String program&&binding.get("field") instanceof String field){
            value=execution.state.programs.instances.entrySet().stream().filter(entry->entry.getKey().source()==card.id&&entry.getKey().form()==card.form&&entry.getKey().program().equals(program))
                    .map(entry->entry.getValue().values().get(field)).filter(Number.class::isInstance).map(Number.class::cast).mapToInt(Number::intValue).findFirst().orElse(base);
        }else if(binding.get("kind") instanceof String kind&&Set.of("damage","heal").contains(kind))value=execution.actions.quote(kind,card.id,base,viewer);
        if(card.type()==CardDefinition.Type.STRUCTURE)value=Math.multiplyExact(value,card.buildingLevel);
        return value;
    }

}
