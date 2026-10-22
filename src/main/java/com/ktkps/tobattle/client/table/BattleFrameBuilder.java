package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.ClientBattleState;
import com.ktkps.tobattle.client.animation.BattleAnimator;
import com.ktkps.tobattle.client.animation.CardStateTransition;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import java.util.*;

/** Takes one value snapshot after animation and motion; owns only stable hand hover continuity. */
public final class BattleFrameBuilder {
    private long handHover;
    private BattleFrame.HandRegion handRegion=BattleFrame.HandRegion.create(new BattleLayout(640,360),List.of(),0,false,Set.of());
    public int hover(BattleAnimator animator,BattleLayout layout,float x,float y,boolean enabled){
        var ids=animator.hand(true).stream().map(card -> card.id).toList();
        var moving=new HashSet<Long>();
        animator.hand(true).stream().filter(card -> card.motion.owner()!=TableMovement.Owner.LAYOUT).forEach(card -> moving.add(card.id));
        handRegion=BattleFrame.HandRegion.create(layout,ids,handHover,enabled,moving);
        handHover=handRegion.pick(x,y);return ids.indexOf(handHover);
    }
    public void clearHover(){handHover=0;}
    public BattleFrame capture(ClientBattleState model,BattleAnimator animator,BattleInteraction input,
                               BattleLayout layout,float mouseX,float mouseY,boolean interactive){
        var header=model.displayedView();var viewer=animator.viewer();
        Map<Long,BattleFrame.Card> copied=new LinkedHashMap<>();
        var visible=new ArrayList<BattleAnimator.Card>(animator.visibleCards());
        visible.sort(Comparator.comparingInt((BattleAnimator.Card card) -> card.shown().zone()!=Battle.Zone.HAND?1
                :card.shown().controller().equals(viewer)?2:0).thenComparingLong(card -> card.shown().zone()==Battle.Zone.PLAY_AREA?card.stackOrder:0));
        for(var card:animator.cards()){
            if(card.retired || card.shown()==null)continue;
            float life=Math.max(0,1-.18f*card.dissolve)*card.scale;
            float flipWidth=(float)Math.abs(Math.cos(card.flip*Math.PI));
            if(card.transition!=null && card.transition.kind()==CardStateTransition.Kind.TRANSFORM)
                flipWidth*=(float)Math.abs(Math.cos(card.transition.progress()*Math.PI));
            var geometry=new BattleFrame.Geometry(card.x(),card.y(),card.angle(),card.width*life*flipWidth,card.height*life);
            BattleFrame.Geometry marker=null;var stats=card.shown().visibleStats();
            boolean changingForm=card.transition!=null && (card.transition.kind()==CardStateTransition.Kind.TRANSFORM
                    || card.transition.kind()==CardStateTransition.Kind.DEPARTURE);
            if(header!=null && stats!=null && life>.01f && card.burn==0 && card.dissolve==0 && !changingForm && card.shown().zone()==Battle.Zone.PLAY_AREA && card.shown().controller().equals(header.activePlayer())
                    && (header.stage()==Battle.Stage.ACTIVE || header.stage()==Battle.Stage.ATTACKS)
                    && (stats.type()==CardDefinition.Type.CREATURE || stats.type()==CardDefinition.Type.HERO) && (stats.attackReady() || stats.attackSkipped())){
                double rad=Math.toRadians(geometry.angle());float distance=geometry.height()/2+6;
                marker=new BattleFrame.Geometry(geometry.x()+(float)Math.sin(rad)*distance,geometry.y()-(float)Math.cos(rad)*distance,geometry.angle(),geometry.width()+4,12);
            }
            int order=0;
            if(input.choice()!=null && input.choice().ordered())for(var option:input.choice().options())
                if(option.card()==card.id)order=input.selected().indexOf(option.index())+1;
            var gesture=card.identity.gesture();
            boolean awaitingChoice=gesture!=null && gesture.phase()==ClientBattleState.GesturePhase.CHOICE;
            copied.put(card.id,new BattleFrame.Card(card.id,card.shown(),card.identity.presentationBefore(),card.transition,geometry,card.flip,awaitingChoice,card.burn,card.dissolve,
                    card.stackOrder,card.inFlight || card.shown().zone()==Battle.Zone.HAND && card.motion.owner()!=TableMovement.Owner.LAYOUT,
                    0,marker,input.candidate(card.id),input.selectedCard(card.id),order));
        }
        long hovered=handHover;
        if(hovered==0 && interactive){
            for(int i=visible.size()-1;i>=0;i--){
                var card=copied.get(visible.get(i).id);if(card==null)continue;
                if(card.shown().zone()==Battle.Zone.HAND && card.shown().controller().equals(viewer) && !card.inFlight() && card.id()!=input.held())continue;
                if(card.marker()!=null && card.marker().hit(mouseX,mouseY) || card.hit(mouseX,mouseY,viewer)){hovered=card.id();break;}
            }
        }
        long top=hovered,held=input.held();
        visible.sort(Comparator.comparingInt(card -> card.id==held?3:copied.get(card.id)!=null && copied.get(card.id).inFlight()?2:card.id==top?1:0));
        List<BattleFrame.Card> objects=new ArrayList<>();
        for(int i=0;i<visible.size();i++){
            var old=copied.get(visible.get(i).id);if(old==null)continue;
            var card=new BattleFrame.Card(old.id(),old.shown(),old.presentationBefore(),old.transition(),old.geometry(),old.flip(),old.awaitingChoice(),old.burn(),old.dissolve(),old.stackOrder(),old.inFlight(),
                    BattleUiTheme.OBJECTS+BattleUiTheme.OBJECT_SPAN*i/Math.max(1,visible.size()),old.marker(),old.candidate(),old.selected(),old.selectionOrder());
            objects.add(card);copied.put(card.id(),card);
        }
        var liveCards=copied.values().stream().map(BattleFrame.Card::shown).toList();
        var view=header==null?null:new Battle.View(header.id(),header.revision(),header.stage(),header.turn(),header.activePlayer(),header.hero(),header.reversed(),header.winner(),header.draw(),header.resources(),liveCards,header.choice(),header.opponentResources());
        Map<UUID,String> names=new LinkedHashMap<>();
        if(model.sessionInfo()!=null)model.sessionInfo().participants().forEach(person -> names.put(person.id(),person.name()));
        return new BattleFrame(viewer,view,layout,copied,objects,animator.hand(true).stream().map(card -> card.id).toList(),handRegion,hovered,
                held,input.dragging(),animator.busy(),input.ready(),input.canSurrender(),model.available(),input.feedback(),model.secondsRemaining(),animator.turnTransition(),animator.result(),
                input.choice(),input.boardChoice(),input.selected(),input.canConfirm(),model.history().entries(),animator.impacts(),animator.burns(),names,mouseX,mouseY,System.nanoTime());
    }
}
