package com.ktkps.tobattle.core;
import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.content.*;
import java.nio.file.Path;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
public final class StandardCardsAcceptance {
 public static void main(String[] args)throws Exception{
  var root=Path.of(args[0]);var checks=new Checks();var catalog=ContentCatalog.load(new PackResources(root.resolve("src/main/datapack")));var content=catalog.collection().battle();
  checks.run("standard catalog: 102 definitions, physical hero and legal decks",()->{
   equal(102,content.cards().size());check(!catalog.collection().decks().isEmpty(),"No decks");for(var deck:catalog.collection().decks().values()){check(catalog.collection().rules().validate(deck.cards()).valid(),"Invalid deck "+deck);equal(1L,deck.cards().stream().filter(deck.hero()::equals).count());check(!deck.drawCards().contains(deck.hero()),"Hero in draw");}
  });
  checks.run("legacy: ranged classification is only a tag",()->{
   var f=new CardDesignAcceptance(content);var ranged=f.card("llama",CardDesignAcceptance.A,Battle.Zone.PLAY_AREA);check(ranged.tags.contains(CardDefinition.RANGED_ATTACK_TAG),"Missing ranged tag");equal(ranged.definition.attack(),ranged.attack);equal(ranged.definition.maxHealth(),ranged.health);check(ranged.receivesRetaliation,"Tag suppressed retaliation");
  });
  checks.run("legacy: taunt remains authored as target priority",()->{
   var f=new CardDesignAcceptance(content);var attacker=f.card("llama",CardDesignAcceptance.A,Battle.Zone.PLAY_AREA);var target=f.card("club",CardDesignAcceptance.B,Battle.Zone.PLAY_AREA);check(target.targetPriority>0,"Missing Lua priority");equal(target.id,f.e.combat.target(attacker).id);
  });
  checks.run("legacy: translated dynamic descriptions use the actual outgoing damage bonus",()->{
   var f=new CardDesignAcceptance(content);var spell=f.card("creature_secret",CardDesignAcceptance.A,Battle.Zone.HAND);var frost=f.card("frost",CardDesignAcceptance.A,Battle.Zone.PLAY_AREA);f.run(frost,"tobattle_catalog:effects",null);
   var shown=new BattleDescriptions(f.e,CardDesignAcceptance.A).project(Battle.cardView(f.e.state,spell,CardDesignAcceptance.A));
   equal(8,shown.face().values().get("value_1"));
   check(catalog.texts().text(shown.face().description(),"en_us",shown.face().values()).contains("8 damage"),"Unresolved English value");
   check(catalog.texts().text(shown.face().description(),"ru_ru",shown.face().values()).contains("8 ед. урона"),"Unresolved Russian value");
   for(var card:content.cards().values())for(var language:List.of("en_us","ru_ru"))check(!catalog.texts().text(card.name(),language,Map.of()).startsWith("tobattle"),"Unresolved name "+card.id());
  });
  StartingHeroesAcceptance.run(checks,catalog);
  StandardCommonAcceptance.run(checks,catalog,root);
  StandardRevisionAcceptance.run(checks,catalog);
  checks.finish(root.resolve("build/reports/standardCardsAcceptance"));
 }
}
