package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.client.*;
import com.ktkps.tobattle.client.table.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.A;
import static com.ktkps.tobattle.acceptance.BattleFixture.B;

public final class CardClashAcceptance {
 private static CardDefinition definition(String id,CardDefinition.Type type,int attack,int health,int durability){return new CardDefinition(id,type,0,attack,health,durability,CardDefinition.Departure.DEFAULT,Set.of(),id,"",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);}
 private static BattleProtocol.Message wire(BattleProtocol.Message message){var out=new java.io.ByteArrayOutputStream();for(var part:BattlePayloads.encode(message))out.writeBytes(part.bytes());return BattlePayloads.decode(out.toByteArray());}
 public static void run(Checks checks,BattleContent base,java.util.function.BiConsumer<ClientBattleState,BattleProtocol.Message> receive){
  checks.run("starting heroes: directly right of draw pile at the same height in both cameras",()->{
   check(BoardGeometry.inside(new BoardGeometry.Pose(-75.78076822165245,5.8909281337012285,359.1584458886857)),"Rounded edge pose rejected by one floating-point bit");
   check(!BoardGeometry.inside(new BoardGeometry.Pose(-90,0,359.1584458886857)),"Outside pose admitted");
   for(var size:List.of(new int[]{1280,720},new int[]{1920,1080},new int[]{900,1000},new int[]{2560,1080})){
    var layout=new BattleLayout(size[0],size[1]);
    for(boolean reversed:List.of(false,true))for(boolean own:List.of(false,true)){
     var hero=layout.board(BoardGeometry.startingHero(own==reversed),reversed);var draw=layout.pile(Battle.Zone.DRAW,own);
     check(Math.abs(hero.y()-draw.y())<1e-4,"Hero and draw pile have different heights");
     check(Math.abs(hero.x()-draw.x()-layout.cardWidth-6)<1e-4,"Hero is not directly right of draw pile");
     check(draw.x()-layout.cardWidth/2>=0,"Draw pile is clipped");
    }
   }
  });
  checks.run("clash geometry: shared wind-up, accelerating contact and settled landing",()->{
   for(int angle:new int[]{0,37,90,180,270})for(boolean overlap:List.of(false,true)){
    var source=new BoardGeometry.Pose(-20,30,angle);var target=overlap?source:new BoardGeometry.Pose(30,-20,180);var path=CardClash.between(source,target);
    var a=BoardGeometry.edge(path.sourceContact(),CardSide.FRONT);var b=BoardGeometry.edge(path.targetContact(),CardSide.FRONT);
    if(!path.overlapping()){check(Math.hypot(a.x()-b.x(),a.y()-b.y())<1e-6,"Edges do not meet");check(BoardGeometry.distanceSquared(target,path.targetContact())<=2.4*2.4+1e-6,"Target crossed the table");}
    else check(BoardGeometry.distanceSquared(source,path.sourceContact())<4&&BoardGeometry.distanceSquared(target,path.targetContact())<1,"Overlap was forcibly separated");
    equal(source.angle(),path.sourceContact().angle());equal(target.angle(),path.targetContact().angle());
    for(int i=0;i<=100;i++){var frame=path.approach(i/100.0);check(Double.isFinite(frame.source().x())&&Double.isFinite(frame.target().y()),"Invalid overlap trajectory");}
    equal(source,path.recover(1).source());check(BoardGeometry.distanceSquared(target,path.recover(1).target())<1e-8,"Target did not return");
    var back=path.approach(path.alignmentFraction()+(1-path.alignmentFraction())*.5);var direction=path.away(false);
    check((back.source().x()-path.sourceAligned().x())*direction[0]+(back.source().y()-path.sourceAligned().y())*direction[1]<0,"Missing attacker wind-up");
    check((back.target().x()-target.x())*direction[0]+(back.target().y()-target.y())*direction[1]>0,"Missing target wind-up");
    check(CardClash.approachLift(1)==CardClash.recoveryLift(0)&&Math.abs(CardClash.approachPitch(1)-CardClash.recoveryPitch(0))<1e-5,"Surface discontinuity at impact");
    check(CardClash.recoveryLift(1)==0&&CardClash.recoveryPitch(1)==0,"Surface did not land");
    equal(path.sourceContact(),path.recover(CardClash.CONTACT_HOLD/CardClash.RECOVERY*.9).source());
    equal(CardClash.recoveryLift(0),CardClash.recoveryLift(CardClash.CONTACT_HOLD/CardClash.RECOVERY*.9));
    check(CardClash.recoveryLift(CardClash.LANDING)==0&&CardClash.recoveryPitch(CardClash.LANDING)>0,"Edge landing lost its tilt");
    check(CardClash.recoveryPitch(.95)<0,"Missing single settling rock");
    if(!path.overlapping()){
     double early=BoardGeometry.distanceSquared(path.approach(.8).source(),path.approach(.85).source());
     double late=BoardGeometry.distanceSquared(path.approach(.95).source(),path.approach(1).source());
     check(late>early*4,"Attack brakes before contact instead of accelerating");
    }
   }
   check(com.ktkps.tobattle.client.render.AttackMarkerGeometry.y(0,80)<com.ktkps.tobattle.client.render.AttackMarkerGeometry.y(40,80),"Chevron is not pointing forward");
  });
  checks.run("death flight: seeded variation, inertia, landing and identical trajectory for both viewers",()->{
   var from=new BoardGeometry.Pose(0,0,37);var a=CardImpactFlight.create(from,0,-1,42);var b=CardImpactFlight.create(from,0,-1,42);var different=CardImpactFlight.create(from,0,-1,123);
   for(int i=0;i<=100;i++)equal(a.sample(i*.01),b.sample(i*.01));check(!a.sample(.5).equals(different.sample(.5)),"No variation between impacts");
   var early=a.sample(.06).pose();var after=a.sample(.08).pose();var late=a.sample(.44).pose();var later=a.sample(.46).pose();check(Math.sqrt(BoardGeometry.distanceSquared(early,after))>Math.sqrt(BoardGeometry.distanceSquared(late,later)),"Flight does not lose momentum");
   check(a.sample(.2).lift()>0&&a.sample(.6).lift()==0,"Missing flight and landing");check(a.sample(.5).pose().y()<0,"Ejection reversed the hit direction");
   check(Math.abs(Math.IEEEremainder(a.sample(.5).pose().angle()-from.angle(),360))>10,"No impact spin");equal(a.sample(.6),a.sample(.9));
  });
  checks.run("attack return: lateral alignment never changes the authoritative rest position",()->{
   var source=new BoardGeometry.Pose(-50,24,0);var target=new BoardGeometry.Pose(50,-24,180);var path=CardClash.between(source,target);
   equal(50.0,path.sourceAligned().x());equal(source,path.recover(1).source());equal(target,path.recover(1).target());
  });
  for(var scenario:List.of("survive","lateral","hero lateral","target dies","source dies","both die","burns","overlap","hero attacks","hero dies"))checks.run("clash presentation: "+scenario+" in both views",()->{
   boolean heroAttack=scenario.equals("hero attacks"),heroTarget=scenario.equals("hero dies")||scenario.equals("hero lateral"),both=scenario.equals("both die"),sourceDies=both||scenario.equals("source dies");int attack=scenario.equals("hero dies")?50:4,ownHealth=sourceDies?1:20,enemyHealth=scenario.equals("target dies")||scenario.equals("burns")||both?1:12;
   var definitions=new HashMap<>(base.cards());definitions.put("test:clash_source",definition("test:clash_source",CardDefinition.Type.CREATURE,attack,ownHealth,0));definitions.put("test:clash_target",definition("test:clash_target",CardDefinition.Type.CREATURE,2,enemyHealth,0));definitions.put("test:clash_weapon",definition("test:clash_weapon",CardDefinition.Type.ITEM,4,0,4));if(scenario.equals("burns"))definitions.put("test:clash_target",new CardDefinition("test:clash_target",CardDefinition.Type.CREATURE,0,2,1,0,CardDefinition.Departure.ASH,Set.of(),"Burning target","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true));var content=new BattleContent(definitions,base.programs());
   try(var f=new BattleFixture(content,List.of(heroAttack?"test:clash_weapon":"test:clash_source"),heroTarget?List.of("test:clash_weapon"):List.of("test:clash_target"),20)){
    f.play(A,heroAttack?"test:clash_weapon":"test:clash_source");if(heroAttack)f.equip(A,f.find(A,"test:clash_weapon",Battle.Zone.PLAY_AREA));f.end();f.play(B,heroTarget?"test:clash_weapon":"test:clash_target");if(heroTarget)f.equip(B,f.find(B,"test:clash_weapon",Battle.Zone.PLAY_AREA));f.end();
    long source=heroAttack?f.view(A).hero():f.find(A,"test:clash_source",Battle.Zone.PLAY_AREA),target=heroTarget?f.view(B).hero():f.find(B,"test:clash_target",Battle.Zone.PLAY_AREA);
    var sourceHome=new BoardGeometry.Pose(0,30,0);var targetHome=scenario.equals("overlap")?sourceHome:new BoardGeometry.Pose(scenario.equals("hero lateral")?50:scenario.equals("lateral")?7:0,-15,180);f.battle.arrange(Map.of(source,sourceHome,target,targetHome));
    var baselines=new HashMap<UUID,BattleProtocol.Message>();for(var viewer:List.of(A,B))baselines.put(viewer,wire(new BattleProtocol.Message(1,viewer,f.view(viewer).id(),BattleProtocol.Kind.STATE,null,f.view(viewer),List.of(),null,true)));
    var preview=f.battle.attackPreview(A,Map.of());check(preview.damage().containsKey(target),"No target damage forecast");equal(sourceDies,preview.damage().containsKey(source)&&preview.damage().get(source).lethal());
    var buf=new FriendlyByteBuf(Unpooled.buffer());try{var snapshot=new SceneProtocol.Targets(f.view(A).id(),1,preview.attacks(),preview.skipped(),preview.damage());BattlePayloads.TargetUpdate.CODEC.encode(buf,new BattlePayloads.TargetUpdate(snapshot));equal(snapshot,BattlePayloads.TargetUpdate.CODEC.decode(buf).value());}finally{buf.release();}
    f.applied(f.battle.toggleAttackSkip(A,source,f.battle.revision()));var skipped=f.battle.attackPreview(A,Map.of());check(skipped.skipped().contains(source)&&!skipped.attacks().containsKey(source),"Skip did not replace arrow");equal(Map.of(),skipped.damage());f.applied(f.battle.toggleAttackSkip(A,source,f.battle.revision()));
    f.events.clear();f.end();long revision=f.battle.revision();var resting=new HashMap<Long,BoardGeometry.Pose>();
    for(var viewer:List.of(A,B)){
     var model=new ClientBattleState();var initial=baselines.get(viewer);receive.accept(model,initial);var layout=new BattleLayout(1280,720);var movement=new TableMovement(initial.battle(),viewer,model,command->{});var animator=new BattleAnimator(model,viewer,movement,new CardArrangement(model,viewer),cue->{});animator.accept(initial);animator.arrange(layout,-1,0);
     var sourceIdentity=model.cards().get(source);var targetIdentity=model.cards().get(target);
     var update=wire(new BattleProtocol.Message(2,viewer,initial.battle(),BattleProtocol.Kind.STATE,null,f.view(viewer),f.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).toList()));receive.accept(model,update);animator.accept(update);
     boolean contact=false,bothMoved=false,kicked=false,faded=false,windupGlow=false,heroGone=false;BoardGeometry.Pose vanishedHero=null;long start=System.nanoTime();double kickAt=-1,fadeAt=-1;long dead=scenario.equals("source dies")?source:scenario.equals("target dies")||scenario.equals("burns")||both||scenario.equals("hero dies")?target:0;
     for(int tick=0;tick<1000&&animator.busy();tick++){
      animator.advance(layout,start+tick*10_000_000L);animator.arrange(layout,-1,.01);var s=animator.card(source);var t=animator.card(target);
      if(!contact)windupGlow|=animator.executingDamage().containsKey(target);
      if(!contact&&!animator.impacts().isEmpty()){
       var path=CardClash.between(sourceHome,targetHome);var a=BoardGeometry.edge(s.motion.visualPose(),CardSide.FRONT);var b=BoardGeometry.edge(t.motion.visualPose(),CardSide.FRONT);if(!path.overlapping())check(Math.hypot(a.x()-b.x(),a.y()-b.y())<1,"Damage was not displayed at edge contact");contact=true;
      }
      if(!contact)bothMoved|=BoardGeometry.distanceSquared(s.motion.visualPose(),sourceHome)>.1&&BoardGeometry.distanceSquared(t.motion.visualPose(),targetHome)>.01;
      if(dead!=0){var card=animator.card(dead);var atContact=dead==source?CardClash.between(sourceHome,targetHome).sourceContact():CardClash.between(sourceHome,targetHome).targetContact();
       if(!card.retired&&card.dissolve==0&&card.burn==0&&contact&&BoardGeometry.distanceSquared(card.motion.visualPose(),atContact)>16){kicked=true;if(kickAt<0)kickAt=tick*.01;}
       if(card.dissolve>0||card.burn>0){faded=true;if(fadeAt<0)fadeAt=tick*.01;}
       if(scenario.equals("hero dies")){
        if(heroGone){check(card.retired,"Dead hero reappeared before match result");check(BoardGeometry.distanceSquared(vanishedHero,card.motion.pose())<1e-6,"Dead hero returned home after death");}
        if(card.retired&&!heroGone){heroGone=true;vanishedHero=card.motion.pose();}
       }
      }
      equal(revision,f.battle.revision());
     }
     check(contact&&bothMoved&&windupGlow&&!animator.busy(),"Incomplete two-card collision or wind-up prediction");
     if(dead!=0){check(kicked&&faded&&fadeAt-kickAt>.15,"Death did not recoil, rest and then fade");check(animator.visibleCards().stream().noneMatch(c->c.id==dead),"Dead card returned to board");var last=animator.card(dead).motion.pose();var prior=resting.putIfAbsent(dead,last);if(prior!=null&&!scenario.equals("burns")){check(BoardGeometry.distanceSquared(prior,last)<1e-4,"Clients disagree on resting position");check(Math.abs(Math.IEEEremainder(prior.angle()-last.angle(),360))<.01,"Clients disagree on resting rotation");}}
     if(!sourceDies){var settled=f.view(viewer).cards().stream().filter(c->c.id()==source).findFirst().orElseThrow().pose();check(BoardGeometry.distanceSquared(animator.card(source).motion.pose(),settled)<1e-4,"Survivor did not land at the server position");}
     if(dead!=target&&!both)check(BoardGeometry.distanceSquared(animator.card(target).motion.pose(),targetHome)<1e-4,"Survivor target did not return");
     if(scenario.equals("hero dies")){long weapon=targetIdentity.confirmed().visibleStats().weapon();check(weapon!=0&&animator.card(weapon).retired,"Defeated hero left a standalone weapon");equal(Battle.Zone.PLAY_AREA,model.cards().get(weapon).confirmed().zone());}
     check(model.cards().get(source)==sourceIdentity&&model.cards().get(target)==targetIdentity,"Animation replaced card identity");animator.clear();
    }
   }
  });
 }
}
