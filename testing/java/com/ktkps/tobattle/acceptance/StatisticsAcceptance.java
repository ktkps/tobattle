package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.statistics.BattleStatistics;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Known numerators/denominators across ownership, opponent, conditions and content epochs. */
final class StatisticsAcceptance {
    private static BattleStatistics.Side side(UUID actor,boolean player,String entity,boolean seen){return new BattleStatistics.Side(actor,player,entity,"test:hero",Map.of("test:card",4),20,Map.of(),player,seen?Set.of("test:card"):Set.of(),seen?Set.of("test:card"):Set.of(),Set.of(),seen?Set.of("test:card"):Set.of(),Set.of("test:token"),Set.of("test:token"));}
    private static BattleStatistics.Query query(int owner,int opponent,String version,int condition){return new BattleStatistics.Query(1,owner,opponent,"",0,version,condition,0,0,"","");}
    static void run(Checks checks){
        checks.run("statistics: matchup counts a battle once and separates both exact starting decks",()->{
            var player=side(UUID.randomUUID(),true,"minecraft:player",true);var pig=side(UUID.randomUUID(),false,"minecraft:pig",false);
            var otherDeck=new BattleStatistics.Side(player.actor(),true,"minecraft:player",player.hero(),Map.of("test:other",2),20,Map.of(),false,Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),Set.of());
            var otherPigDeck=new BattleStatistics.Side(pig.actor(),false,"minecraft:pig",pig.hero(),Map.of("test:pig_card",1),20,Map.of(),false,Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),Set.of());
            var matches=List.of(new BattleStatistics.Match(UUID.randomUUID(),1,10,"v1","COMPLETE","",player.actor(),false,3,List.of(player,pig)),new BattleStatistics.Match(UUID.randomUUID(),1,20,"v1","COMPLETE","",pig.actor(),false,3,List.of(pig,player)),new BattleStatistics.Match(UUID.randomUUID(),1,30,"v1","COMPLETE","",null,true,3,List.of(otherDeck,pig)),new BattleStatistics.Match(UUID.randomUUID(),1,40,"v1","COMPLETE","",player.actor(),false,3,List.of(player,otherPigDeck)));
            var query=new BattleStatistics.Query(3,0,0,"",0,"v1",0,0,0,"","");var report=BattleStatistics.report(matches,query,100);
            equal(3,report.rows().size());equal(4L,report.rows().stream().mapToLong(BattleStatistics.Row::games).sum());
            var paired=report.rows().stream().filter(r->r.games()==2).findFirst().orElseThrow();equal(1L,paired.wins());equal(1L,paired.losses());
            var pair=report.matchups().get(paired.id());check(pair.left().player()&&!pair.right().player(),"All-sides orientation does not consistently put the player first");equal(player.deck(),pair.left().deck());equal(pig.deck(),pair.right().deck());
            equal(1L,report.rows().stream().mapToLong(BattleStatistics.Row::draws).sum());
        });
        checks.run("statistics: specific player and all-player cohorts retain correct outcomes and pick denominators",()->{
            var a=UUID.randomUUID();var b=UUID.randomUUID();var pig=side(UUID.randomUUID(),false,"minecraft:pig",false);
            var alice=new BattleStatistics.Side(a,true,"minecraft:player","test:hero",Map.of("test:card",4),20,Map.of(),true,Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),"Alice");
            var bob=new BattleStatistics.Side(b,true,"minecraft:player","test:hero",Map.of("test:other",1),20,Map.of(),true,Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),"Bob");
            var matches=List.of(new BattleStatistics.Match(UUID.randomUUID(),1,10,"v1","COMPLETE","",a,false,3,List.of(alice,pig)),new BattleStatistics.Match(UUID.randomUUID(),1,20,"v1","COMPLETE","",pig.actor(),false,3,List.of(bob,pig)));
            var all=BattleStatistics.report(matches,new BattleStatistics.Query(1,1,0,"",0,"v1",0,0,0,"",""),100);equal(2L,all.participants());equal(1L,all.wins());equal(1L,all.losses());equal(2L,all.cardRates().get("test:card").population());
            var selected=BattleStatistics.report(matches,new BattleStatistics.Query(1,1,0,"",0,"v1",0,0,0,"","",0,0,0,a),100);equal(1L,selected.matches());equal(1L,selected.wins());equal(0L,selected.losses());equal(1L,selected.cardRates().get("test:card").population());equal(2,selected.players().size());check(selected.players().stream().anyMatch(p->p.id().equals(b)&&p.name().equals("Bob")),"Player list shrank to the current filter");
            var pvp=new BattleStatistics.Match(UUID.randomUUID(),1,30,"v1","COMPLETE","",b,false,3,List.of(alice,bob));
            var filtered=BattleStatistics.report(List.of(pvp),new BattleStatistics.Query(3,1,0,"",0,"v1",0,0,0,"","",0,0,0,b),100);equal(1L,filtered.rows().getFirst().wins());equal(bob.deck(),filtered.matchups().get(filtered.rows().getFirst().id()).left().deck());
        });
        checks.run("statistics: PvP mirrors are single battles without an arbitrary advertised win rate",()->{
            var a=side(UUID.randomUUID(),true,"minecraft:player",false);var b=side(UUID.randomUUID(),true,"minecraft:player",false);var match=new BattleStatistics.Match(UUID.randomUUID(),1,10,"v1","COMPLETE","",b.actor(),false,3,List.of(a,b));
            var report=BattleStatistics.report(List.of(match),new BattleStatistics.Query(3,1,1,"",0,"v1",0,0,0,"",""),100);equal(1,report.rows().size());equal(1L,report.rows().getFirst().games());check(report.matchups().values().iterator().next().mirror(),"Unidentified mirror sides pretend to provide a meaningful directional win rate");
            var personal=BattleStatistics.report(List.of(match),new BattleStatistics.Query(3,1,1,"",0,"v1",0,0,0,"","",0,0,0,b.actor()),100);equal(1L,personal.rows().getFirst().wins());check(!personal.matchups().values().iterator().next().mirror(),"Specific player lost their own mirror outcome");
            var gson=new com.google.gson.Gson();var json=gson.toJson(report);var restored=gson.fromJson(json,BattleStatistics.Report.class);equal(report,restored);
        });

        checks.run("statistics: card ranking includes all tiles and denominators past the former page limit",()->{
            var actor=UUID.randomUUID();var deck=new HashMap<String,Integer>();for(int i=0;i<80;i++)deck.put("test:card_"+i,1);
            var side=new BattleStatistics.Side(actor,true,"minecraft:player","test:hero",deck,20,Map.of(),true,Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),Set.of());
            var match=new BattleStatistics.Match(UUID.randomUUID(),1,10,"v1","COMPLETE","",actor,false,3,List.of(side,side(UUID.randomUUID(),false,"minecraft:zombie",false)));
            var report=BattleStatistics.report(List.of(match),query(1,0,"v1",0),100);
            equal(report.totalRows(),report.rows().size());check(report.rows().size()>24,"Card ranking is still paginated");for(var row:report.rows()){var rates=report.cardRates().get(row.id());check(rates!=null,"Missing card denominator beyond page limit");equal(1L,rates.population());equal(1L,rates.included());}
        });
        checks.run("admin localisation: English and Russian expose the same nonempty keys",()->{
            var parser=new com.google.gson.Gson();
            var ru=parser.fromJson(new String(StatisticsAcceptance.class.getResourceAsStream("/assets/tobattle/lang/ru_ru.json").readAllBytes(),java.nio.charset.StandardCharsets.UTF_8),com.google.gson.JsonObject.class);
            var en=parser.fromJson(new String(StatisticsAcceptance.class.getResourceAsStream("/assets/tobattle/lang/en_us.json").readAllBytes(),java.nio.charset.StandardCharsets.UTF_8),com.google.gson.JsonObject.class);
            var keys=ru.keySet().stream().filter(k->k.startsWith("admin.tobattle.")).collect(java.util.stream.Collectors.toSet());
            equal(keys,en.keySet().stream().filter(k->k.startsWith("admin.tobattle.")).collect(java.util.stream.Collectors.toSet()));
            for(String key:keys)check(!ru.get(key).getAsString().isBlank()&&!en.get(key).getAsString().isBlank(),"Empty translation: "+key);
        });
        checks.run("statistics: copies are one participation, player/mob denominators are independent",()->{
            var player=UUID.randomUUID();var mob=UUID.randomUUID();long now=10_000;
            var record=new BattleStatistics.Match(UUID.randomUUID(),100,now,"v1","COMPLETE","SURRENDER",player,false,4,List.of(side(player,true,"minecraft:player",true),side(mob,false,"minecraft:zombie",false)));
            var all=BattleStatistics.report(List.of(record),query(0,0,"v1",0),now);equal(1L,all.matches());equal(2L,all.participants());equal(1L,all.wins());equal(1L,all.losses());
            var row=all.rows().stream().filter(r->r.id().equals("test:card")).findFirst().orElseThrow();equal(2L,row.games());equal(1L,row.wins());check(row.winrate()==.5,"Combined sides are not a balanced denominator");
            var players=BattleStatistics.report(List.of(record),query(1,2,"v1",0),now);equal(1L,players.participants());equal(1L,players.wins());
            var mobs=BattleStatistics.report(List.of(record),query(2,1,"v1",0),now);equal(1L,mobs.losses());
            var seen=BattleStatistics.report(List.of(record),query(0,0,"v1",1),now);equal(1L,seen.rows().getFirst().games());
            check(all.rows().stream().noneMatch(r->r.id().equals("test:token")),"Created token entered starting deck use rate");
            var created=BattleStatistics.report(List.of(record),query(0,0,"v1",5),now);equal("test:token",created.rows().getFirst().id());equal(2L,created.rows().getFirst().games());
            equal(0L,BattleStatistics.report(List.of(record),query(1,1,"v1",0),now).participants());
        });
        checks.run("statistics: faults, pending, draws and content epochs never become fake losses",()->{
            var a=UUID.randomUUID();var b=UUID.randomUUID();var sides=List.of(side(a,true,"minecraft:player",true),side(b,false,"minecraft:zombie",false));
            var records=new ArrayList<BattleStatistics.Match>();
            for(String status:List.of("PENDING","ERROR","ABORTED","COMPLETE"))records.add(new BattleStatistics.Match(UUID.randomUUID(),100,200,"v1",status,"",null,true,5,sides));
            records.add(new BattleStatistics.Match(UUID.randomUUID(),100,200,"v2","COMPLETE","",a,false,5,sides));
            var report=BattleStatistics.report(records,query(1,0,"v1",0),1000);equal(1L,report.participants());equal(1L,report.draws());equal(0L,report.losses());equal(1L,report.errors());equal(1L,report.interrupted());
            check(Double.isNaN(report.rows().getFirst().winrate()),"Draw-only data pretends to be a zero win rate");
            var threshold=new BattleStatistics.Query(1,1,0,"",0,"v1",0,30,0,"","");check(BattleStatistics.report(records,threshold,1000).rows().isEmpty(),"Small samples enter default ranking");
            var missing=new BattleStatistics.Query(1,0,0,"minecraft:skeleton",0,"",0,0,0,"","");equal(0L,BattleStatistics.report(records,missing,1000).participants());
        });
        checks.run("statistics: custom completion interval is inclusive at start and exclusive at end",()->{
            var a=side(UUID.randomUUID(),true,"minecraft:player",true);var b=side(UUID.randomUUID(),false,"minecraft:zombie",false);var matches=new ArrayList<BattleStatistics.Match>();
            for(long end:new long[]{199,200,250,300})matches.add(new BattleStatistics.Match(UUID.randomUUID(),10,end,"v1","COMPLETE","",a.actor(),false,3,List.of(a,b)));
            var q=new BattleStatistics.Query(0,1,0,"",0,"",0,0,0,"","",0,200,300);var report=BattleStatistics.report(matches,q,1000);
            equal(2L,report.matches());equal(2L,report.participants());equal(2L,report.timeline().stream().mapToLong(BattleStatistics.Point::matches).sum());equal(200L,report.from());equal(300L,report.until());
            rejects(()->new BattleStatistics.Query(0,0,0,"",0,"",0,0,0,"","",0,300,200),"Invalid statistics");
        });
        checks.run("statistics: hourly graph fills gaps and counts battles once while keeping participant results",()->{
            long hour=3_600_000L,now=100*24*hour,start=now-24*hour;var a=side(UUID.randomUUID(),true,"minecraft:player",true);var b=side(UUID.randomUUID(),false,"minecraft:zombie",false);
            var win=new BattleStatistics.Match(UUID.randomUUID(),start-1,start+hour,"v1","COMPLETE","",a.actor(),false,3,List.of(a,b));var draw=new BattleStatistics.Match(UUID.randomUUID(),start+2*hour,start+3*hour,"v1","COMPLETE","",null,true,3,List.of(a,b));
            var q=new BattleStatistics.Query(0,0,0,"",0,"",0,0,0,"","",0,start,now);var report=BattleStatistics.report(List.of(win,draw),q,now);
            equal(hour,report.interval());equal(24,report.timeline().size());equal(2L,report.timeline().stream().mapToLong(BattleStatistics.Point::matches).sum());equal(1L,report.timeline().stream().mapToLong(BattleStatistics.Point::wins).sum());equal(1L,report.timeline().stream().mapToLong(BattleStatistics.Point::losses).sum());check(report.timeline().stream().filter(p->p.matches()==0).count()==22,"Empty hours are missing from chart");
        });
        checks.run("statistics: short sessions and brushed ranges use minute resolution",()->{
            long start=86_400_000L;var a=side(UUID.randomUUID(),true,"minecraft:player",true);var b=side(UUID.randomUUID(),false,"minecraft:zombie",false);
            var match=new BattleStatistics.Match(UUID.randomUUID(),start,start+60_000,"v1","COMPLETE","",a.actor(),false,3,List.of(a,b));
            var query=new BattleStatistics.Query(0,0,0,"",0,"",0,0,0,"","",0,start,start+300_000);var report=BattleStatistics.report(List.of(match),query,start+300_000);
            equal(60_000L,report.interval());equal(5,report.timeline().size());equal(1L,report.timeline().stream().mapToLong(BattleStatistics.Point::matches).sum());
        });
        checks.run("statistics: card pick rate uses the population before filtering by that card",()->{
            var player=UUID.randomUUID();var mob=UUID.randomUUID();var withCard=side(player,true,"minecraft:player",true);var opponent=side(mob,false,"minecraft:zombie",false);
            var noCard=new BattleStatistics.Side(player,true,"minecraft:player","test:hero",Map.of("test:other",4),20,Map.of(),true,Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),Set.of());
            var matches=List.of(new BattleStatistics.Match(UUID.randomUUID(),1,10,"v1","COMPLETE","",player,false,3,List.of(withCard,opponent)),new BattleStatistics.Match(UUID.randomUUID(),1,20,"v1","COMPLETE","",null,true,3,List.of(withCard,opponent)),new BattleStatistics.Match(UUID.randomUUID(),1,30,"v1","COMPLETE","",mob,false,3,List.of(noCard,opponent)));
            var query=new BattleStatistics.Query(1,1,0,"",0,"",0,0,0,"","test:card");var report=BattleStatistics.report(matches,query,100);var rates=report.cardRates().get("test:card");
            equal(2L,report.participants());equal(3L,rates.population());equal(2L,rates.included());equal(1L,rates.wins());equal(0L,rates.losses());equal(1L,rates.draws());equal(1,rates.actors());check(Math.abs(rates.pickrate()-2d/3)<.00001,"Card filter made its pick rate 100 percent");equal(1d,rates.winrate());
            check(rates.included()!=8,"Four copies were counted as four deck picks");
        });
        checks.run("statistics: exact composition groups independently of physical copies",()->{
            var a=side(UUID.randomUUID(),true,"minecraft:player",true);var b=side(UUID.randomUUID(),false,"minecraft:zombie",true);
            var m=new BattleStatistics.Match(UUID.randomUUID(),1,2,"v1","COMPLETE","",a.actor(),false,3,List.of(a,b));
            var q=new BattleStatistics.Query(2,0,0,"",0,"v1",0,0,0,"","");var report=BattleStatistics.report(List.of(m),q,100);equal(1,report.rows().size());equal(2L,report.rows().getFirst().games());equal(Map.of("test:card",4),report.rows().getFirst().deck());
            rejects(()->new BattleStatistics.Query(1,3,0,"",0,"",0,0,0,"",""),"Invalid statistics");
        });
    }
}
