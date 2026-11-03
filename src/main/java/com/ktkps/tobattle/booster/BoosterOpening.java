package com.ktkps.tobattle.booster;

import com.ktkps.tobattle.collection.CardCollection;
import com.ktkps.tobattle.core.*;
import java.util.*;

/** Immutable, persisted reward receipt. Presentation never grants or modifies rewards. */
public final class BoosterOpening {
    private BoosterOpening(){}
    public record Card(CardCollection.Copy copy,Battle.Face face,Battle.Stats stats){
        public Card{Objects.requireNonNull(copy);Objects.requireNonNull(face);Objects.requireNonNull(stats);}
    }
    public record Receipt(UUID token,String definition,boolean deck,Map<String,String> name,List<Card> cards,List<CardCollection.Pile> delivered){
        public Receipt{
            Objects.requireNonNull(token);CardDefinition.requireId(definition);name=Map.copyOf(name);cards=List.copyOf(cards);delivered=List.copyOf(delivered);
            if(cards.isEmpty()||cards.size()>200||delivered.isEmpty()||delivered.size()>101)throw new IllegalArgumentException("Invalid opening result");
        }
        public String title(String language){return name.getOrDefault(language,name.getOrDefault("en_us",name.values().stream().sorted().findFirst().orElse(definition)));}
    }
    public record Ledger(List<Receipt> receipts){
        public static final Ledger EMPTY=new Ledger(List.of());
        public Ledger{receipts=List.copyOf(receipts);if(receipts.size()>16||receipts.stream().map(Receipt::token).distinct().count()!=receipts.size())throw new IllegalArgumentException("Invalid booster receipts");}
        public Receipt find(UUID token){return receipts.stream().filter(r->r.token().equals(token)).findFirst().orElse(null);}
        public Ledger add(Receipt receipt){var list=new ArrayList<>(receipts);list.removeIf(r->r.token().equals(receipt.token()));list.add(receipt);while(list.size()>16)list.removeFirst();return new Ledger(list);}
    }
}
