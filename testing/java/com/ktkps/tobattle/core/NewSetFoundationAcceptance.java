package com.ktkps.tobattle.core;
import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.collection.DeckRules;
import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import java.nio.file.Path;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.A;
import static com.ktkps.tobattle.core.CardDesignAcceptance.B;
public final class NewSetFoundationAcceptance {
 public static void run(Checks checks,Path root)throws Exception{
  var base=MinecraftBattleContent.load(new PackResources(root.resolve("testing/design-fixtures")));
  checks.run("foundation: subtype stays a tag; item has scalar attack and durability",()->{
   var source=base.cards().values().stream().filter(c->c.type()==CardDefinition.Type.ITEM).findFirst().orElseThrow();check(source.durability()>0,"No durability");equal(0,source.maxHealth());check(source.tags().contains("tobattle:weapon"),"Missing subtype tag");equal("@tobattle.weapon",source.typeLabel());
  });
  checks.run("foundation: starting hero is part of 20..100 total cards and excluded from draw",()->{
   var rules=new HashMap<String,DeckRules.Card>();rules.put("test:hero",new DeckRules.Card(false,true,true));var list=new ArrayList<String>();list.add("test:hero");for(int i=0;i<19;i++){String id="test:card"+i/4;rules.put(id,new DeckRules.Card(false));list.add(id);}var validator=new DeckRules(rules);check(validator.validate(list).valid(),"20 including hero rejected");check(!validator.validate(list.subList(0,19)).valid(),"19 cards accepted");check(!validator.validate(list.subList(1,list.size())).valid(),"No hero accepted");list.add("test:hero");check(!validator.validate(list).valid(),"Duplicate hero accepted");
   var resources=new PackResources(root.resolve("testing/fixtures"));var loaded=MinecraftBattleContent.load(resources);for(var deck:MinecraftBattleDecks.loadAll(resources,loaded).values()){equal(1L,deck.cards().stream().filter(deck.hero()::equals).count());check(!deck.drawCards().contains(deck.hero()),"Hero in draw");}
  });
  checks.run("foundation: creatures retain damage across cleanup",()->{
   var f=new CardDesignAcceptance(base);var unit=f.card("fiend",A,Battle.Zone.PLAY_AREA);f.e.applyDamage(List.of(new EffectRuntime.Hit(unit.id,2)));f.e.drain();int health=unit.health;new TurnFlow(f.e).end();f.e.drain();equal(health,unit.health);
  });
  checks.run("foundation: datapack translations and snapshots remain language independent",()->{
   var texts=new TextCatalog(Map.of("en_us",Map.of("test.card.name","Card","test.card.description","Deal {amount} damage."),"ru_ru",Map.of("test.card.name","Карта")));equal("Card",texts.text("@test.card.name","en_us",Map.of()));equal("Карта",texts.text("@test.card.name","ru_ru",Map.of()));equal("Deal 4 damage.",texts.text("@test.card.description","ru_ru",Map.of("amount",4)));
   var assembly=new com.ktkps.tobattle.network.ContentTextNetwork.Assembly();TextCatalog result=null;for(var packet:com.ktkps.tobattle.network.ContentTextNetwork.packets(texts)){var value=assembly.accept(packet,1);if(value.isPresent())result=value.get();}equal(texts,result);
  });
 }
}
