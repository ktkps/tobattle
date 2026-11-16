package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.BattleHistory;
import com.ktkps.tobattle.client.animation.TurnTransition;
import com.ktkps.tobattle.client.animation.DamageImpact;
import com.ktkps.tobattle.client.animation.BurnTrail;
import com.ktkps.tobattle.client.animation.BattleResult;
import com.ktkps.tobattle.client.animation.CardStateTransition;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.scene.SlotTokens;
import java.util.*;

/** Immutable recipient-filtered scene. No live model, Body, animator, entity or command references. */
public record BattleFrame(UUID viewer, Battle.View view, BattleLayout layout, Map<Long, Card> cards,Map<Long,Token> tokens,List<Long> drawOrder,
                          List<Card> objects, List<Long> ownHand, HandRegion handRegion, long hovered,
                          long held, boolean dragging, boolean busy, boolean ready, boolean canSurrender,
                          boolean available, String feedback, float secondsRemaining, TurnTransition turnTransition,BattleResult result,
                          Battle.ChoiceView choice, boolean boardChoice, List<Integer> selected, boolean canConfirm,
                          List<BattleHistory.Entry> history,List<DamageImpact> impacts,List<BurnTrail> burns,
                          Map<UUID,String> names, float mouseX,float mouseY,long timeNanos,com.ktkps.tobattle.client.animation.OpeningPresentation opening,boolean canOpening,
                          boolean confirmedOwnTurn,boolean canEndTurn,Map<Long,List<Battle.AttackRay>> attackTargets,Set<Long> executingAttacks,
                          Set<Long> skippedAttacks,Map<Long,Battle.IncomingDamage> incomingDamage,List<com.ktkps.tobattle.client.animation.EffectFlights.Visual> effectFlights) {
    public BattleFrame {
        attackTargets=Map.copyOf(attackTargets);executingAttacks=Set.copyOf(executingAttacks);cards=Map.copyOf(cards);tokens=Map.copyOf(tokens);drawOrder=List.copyOf(drawOrder); objects=List.copyOf(objects); ownHand=List.copyOf(ownHand);
        selected=List.copyOf(selected); history=List.copyOf(history);impacts=List.copyOf(impacts);burns=List.copyOf(burns);names=Map.copyOf(names);
        effectFlights=List.copyOf(effectFlights);skippedAttacks=Set.copyOf(skippedAttacks);incomingDamage=Map.copyOf(incomingDamage);
    }
    public record Rect(float x,float y,float width,float height) {
        public boolean hit(float px,float py) {return px>=x && px<=x+width && py>=y && py<=y+height;}
    }
    public record Geometry(float x,float y,float angle,float width,float height) {
        public boolean hit(float px,float py) {return BattleLayout.hit(px,py,x,y,angle,width,height);}
    }
    public record Token(SlotTokens.Token shown,Geometry geometry,float layer,float opacity,boolean animated){
        public boolean hit(float x,float y){double dx=x-geometry.x(),dy=y-geometry.y();return opacity>.1f && dx*dx+dy*dy<=geometry.width()*geometry.width()/4;}
    }
    public record Card(long id, Battle.CardView shown, Battle.CardView presentationBefore,CardStateTransition transition,
                       Geometry geometry, float faceStretch,float flip,boolean awaitingChoice,float burn,float dissolve,
                       long stackOrder,boolean inFlight,float layer,
                       boolean candidate,boolean selected,int selectionOrder,float equipmentPulse,float elevation) {
        public float x(){return geometry.x();}
        public float y(){return geometry.y();}
        public float angle(){return geometry.angle();}
        public float width(){return geometry.width();}
        public float height(){return geometry.height();}
        public boolean hit(float px,float py,UUID viewer){
            if(width()<=.01f || height()<=.01f || !geometry.hit(px,py))return false;
            if(burn<=0)return true;
            double rad=Math.toRadians(-(angle()+(shown.controller().equals(viewer)?0:180)));
            double dy=(px-x())*Math.sin(rad)+(py-y())*Math.cos(rad);
            return dy+height()/2<=height()*(1-burn);
        }
    }
    /** Resting hand slots are deliberately stable while the drawn cards rise and spread. */
    public record HandRegion(List<Long> ids,List<Float> centers,float left,float right,float top,float bottom,long previous) {
        public HandRegion {ids=List.copyOf(ids);centers=List.copyOf(centers);}
        public long pick(float x,float y) {
            if(ids.isEmpty() || x<left || x>right || y<top || y>bottom)return 0;
            int chosen=ids.size()-1;
            for(int i=0;i<centers.size()-1;i++)if(x<(centers.get(i)+centers.get(i+1))/2){chosen=i;break;}
            int old=ids.indexOf(previous);
            if(old>=0 && Math.abs(chosen-old)==1 && Math.abs(x-(centers.get(chosen)+centers.get(old))/2)<3)chosen=old;
            return ids.get(chosen);
        }
        public static HandRegion create(BattleLayout layout,List<Long> ids,long previous,boolean enabled,Set<Long> moving) {
            if(!enabled || ids.isEmpty())return new HandRegion(List.of(),List.of(),0,0,0,0,0);
            var resting=new ArrayList<Long>();var centers=new ArrayList<Float>();
            for(int i=0;i<ids.size();i++)if(!moving.contains(ids.get(i))){
                resting.add(ids.get(i));centers.add(layout.hand(i,ids.size(),true,-1).x());
            }
            if(resting.isEmpty())return new HandRegion(List.of(),List.of(),0,0,0,0,0);
            float top=resting.contains(previous)?layout.height-layout.cardHeight-16:layout.height-layout.cardHeight/2;
            return new HandRegion(resting,centers,centers.getFirst()-layout.cardWidth/2,centers.getLast()+layout.cardWidth/2,
                    top,layout.height+2,previous);
        }
    }
    public Card card(long id){return cards.get(id);}
    public Card equippedHero(long weapon){
        var card=card(weapon);if(card==null||card.inFlight())return null;
        var hero=WeaponAttachment.hero(card.shown(),cards.values().stream().map(Card::shown).toList());
        return hero==null?null:card(hero.id());
    }
    public Card hoveredWeapon(){
        var picked=pick(mouseX,mouseY);return picked!=null&&equippedHero(picked.id())!=null?picked:null;
    }
    public Token token(long id){return tokens.get(id);}
    public boolean candidate(long id){var card=card(id);return card!=null && card.candidate();}
    public boolean selectedCard(long id){var card=card(id);return card!=null && card.selected();}
    public String participantName(UUID id){return names.get(id);}
    public List<Card> pile(Battle.Zone zone,boolean own){
        return cards.values().stream().filter(card -> !card.inFlight() && card.shown().zone()==zone
                && card.shown().controller().equals(viewer)==own).sorted(Comparator.comparingLong(card -> card.shown().zoneOrder())).toList();
    }
    public Card pick(float x,float y){
        return cards.get(pickObject(x,y));
    }
    public long pickObject(float x,float y){
        long hand=handRegion.pick(x,y);if(hand!=0)return hand;
        for(int i=drawOrder.size()-1;i>=0;i--){
            long id=drawOrder.get(i);if(id<0){if(tokens.get(id).hit(x,y))return id;continue;}
            var card=cards.get(id);
            if(card.shown().zone()==Battle.Zone.HAND && card.shown().controller().equals(viewer) && !card.inFlight() && card.id()!=held)continue;
            var hero=equippedHero(id);
            if(hero!=null){if(hero.flip()>=.5f&&hero.dissolve()<1&&WeaponAttachment.hit(card,x,y))return id;continue;}
            if(card.hit(x,y,viewer))return card.id();
        }
        return 0;
    }
}
