package com.ktkps.tobattle.scene;

import com.ktkps.tobattle.core.Battle;
import java.util.*;

/** Bounded presentation of public slot facts. Never grants capacity or changes a card. */
public final class SlotTokens {
    public static final int INDIVIDUAL_LIMIT=256;
    private SlotTokens(){}
    public record Token(long id,Battle.SlotKind kind,UUID participant,int side,int index,int units,long occupant){
        public boolean available(){return units>0;}
    }
    /** Cards have positive IDs, scene-only tokens negative IDs; zero identifies no object. */
    public static boolean isToken(long id){return id<0;}
    public static long id(Battle.SlotKind kind,int side,int index){
        return kind==Battle.SlotKind.ITEM?-1_000_000-2L*index-side:kind==Battle.SlotKind.SHARED_STRUCTURE?-1:kind==Battle.SlotKind.STRUCTURE?-2-side:-4-2L*index-side;
    }
    public static List<Token> project(Battle.View view,UUID viewer,Collection<Battle.CardView> cards){
        if(view==null)return List.of();
        var opponent=cards.stream().map(Battle.CardView::controller).filter(p -> !p.equals(viewer)).findFirst().orElse(null);
        if(opponent==null)return List.of();
        List<Token> result=new ArrayList<>();
        for(UUID participant:List.of(viewer,opponent)){
            int side=participant.equals(viewer)?(view.reversed()?1:0):(view.reversed()?0:1);
            int limit=Math.max(0,(participant.equals(viewer)?view.resources():view.opponentResources()).getOrDefault("creature_limit",0));
            var occupied=new TreeMap<Integer,Long>();long building=0;
            for(var card:cards)if(card.controller().equals(participant) && card.zone()==Battle.Zone.PLAY_AREA && card.slot()!=null){
                if(card.slot().kind()==Battle.SlotKind.CREATURE)occupied.put(card.slot().index(),card.id());
                if(card.slot().kind()==Battle.SlotKind.STRUCTURE)building=card.id();
            }
            // A lowered limit does not kill existing creatures. Out-of-range occupants still consume capacity.
            int hole=0;
            for(var entry:List.copyOf(occupied.entrySet()))if(entry.getKey()>=limit){
                while(hole<limit && occupied.containsKey(hole))hole++;
                if(hole<limit)occupied.put(hole++,entry.getValue());
            }
            for(int i=0;i<Math.min(limit,INDIVIDUAL_LIMIT);i++){
                long occupant=occupied.getOrDefault(i,0L);int units=occupant==0?1:0;
                if(i==INDIVIDUAL_LIMIT-1 && limit>INDIVIDUAL_LIMIT){
                    int used=(int)occupied.keySet().stream().filter(index -> index>=INDIVIDUAL_LIMIT-1 && index<limit).count();
                    units=Math.max(0,limit-(INDIVIDUAL_LIMIT-1)-used);occupant=0;
                }
                result.add(new Token(id(Battle.SlotKind.CREATURE,side,i),Battle.SlotKind.CREATURE,participant,side,i,units,occupant));
            }
            result.add(new Token(id(Battle.SlotKind.STRUCTURE,side,0),Battle.SlotKind.STRUCTURE,participant,side,0,building==0?1:0,building));
            int itemLimit=Math.max(0,(participant.equals(viewer)?view.resources():view.opponentResources()).getOrDefault("item_limit",0));
            var items=new TreeMap<Integer,Long>();
            for(var card:cards)if(card.zone()==Battle.Zone.PLAY_AREA&&card.controller().equals(participant)&&card.slot()!=null&&card.slot().kind()==Battle.SlotKind.ITEM)items.put(card.slot().index(),card.id());
            int itemHole=0;for(var entry:List.copyOf(items.entrySet()))if(entry.getKey()>=itemLimit){while(itemHole<itemLimit&&items.containsKey(itemHole))itemHole++;if(itemHole<itemLimit)items.put(itemHole++,entry.getValue());}
            for(int i=0;i<Math.min(itemLimit,INDIVIDUAL_LIMIT);i++){
                long occupant=items.getOrDefault(i,0L);int units=occupant==0?1:0;
                if(i==INDIVIDUAL_LIMIT-1&&itemLimit>INDIVIDUAL_LIMIT){int used=(int)items.keySet().stream().filter(index->index>=INDIVIDUAL_LIMIT-1&&index<itemLimit).count();units=Math.max(0,itemLimit-(INDIVIDUAL_LIMIT-1)-used);occupant=0;}
                result.add(new Token(id(Battle.SlotKind.ITEM,side,i),Battle.SlotKind.ITEM,participant,side,i,units,occupant));
            }
        }
        long shared=cards.stream().filter(c -> c.zone()==Battle.Zone.PLAY_AREA && c.slot()!=null && c.slot().kind()==Battle.SlotKind.SHARED_STRUCTURE)
                .mapToLong(Battle.CardView::id).findFirst().orElse(0);
        result.add(new Token(-1,Battle.SlotKind.SHARED_STRUCTURE,null,0,0,shared==0?1:0,shared));
        return List.copyOf(result);
    }
}
