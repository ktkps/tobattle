package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.booster.*;
import java.nio.file.*;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

public final class BoosterAcceptance{
    public static void main(String[] args)throws Exception{
        var checks=new Checks();var resources=new PackResources(Path.of(args[0]).resolve("testing/fixtures"));
        var content=MinecraftBattleContent.load(resources);
        checks.run("boosters: shipped definitions and physical datapack pool",()->{
            var catalog=MinecraftBoosters.load(resources);equal(2,catalog.definitions().size());
            equal(content.cards().values().stream().filter(com.ktkps.tobattle.core.CardDefinition::collectible).map(com.ktkps.tobattle.core.CardDefinition::id).sorted().toList(),catalog.pools().get("tobattle:standard"));
            equal(5,catalog.definitions().get("tobattle:standard").cards());
            equal("Стандартное издание",catalog.definitions().get("tobattle:standard").title("ru_ru"));
            equal(new BoosterDefinition.Subject("entity","minecraft:zombie","floating_head","none","minecraft:pig"),catalog.definitions().get("tobattle:standard").style().subject());
            equal(catalog.definitions().get("tobattle:standard").style().subject(),catalog.definitions().get("tobattle:starter_deck").style().subject());
        });
        checks.run("boosters: holographic chance is independent and shared by both types",()->{
            var catalog=MinecraftBoosters.load(resources);var base=catalog.definitions().get("tobattle:standard");
            equal(.02,base.holographicChance());equal(0.0,catalog.definitions().get("tobattle:starter_deck").holographicChance());
            for(boolean deck:new boolean[]{false,true})for(double chance:new double[]{0,.02,1}){
                var definition=new BoosterDefinition("test:finish",base.name(),deck?null:5,deck?"test:deck":null,0,List.of(),base.style(),chance);
                var below=new Random(1){@Override public double nextDouble(){return .019;}};
                var boundary=new Random(1){@Override public double nextDouble(){return .02;}};
                equal(chance>0,definition.rollFinish(below).holographic());
                equal(chance==1,definition.rollFinish(boundary).holographic());
                var random=new Random(1234);int successes=0;var finishes=new HashSet<String>();
                for(int i=0;i<10000;i++){var finish=definition.rollFinish(random);if(finish.holographic()){successes++;finishes.add(finish.id());}}
                if(chance==.02){check(successes>140&&successes<260,"Unexpected independent holo rate");equal(com.ktkps.tobattle.core.CardFinish.HOLOGRAPHIC.size(),finishes.size());}
            }
            for(double invalid:new double[]{-.01,1.01,Double.NaN,Double.POSITIVE_INFINITY})rejects(()->new BoosterDefinition("test:bad",base.name(),5,null,0,List.of(),base.style(),invalid),"holographic_chance");
        });
        checks.run("boosters: datapack holo probability validates and defaults to zero",()->{
            var original=Files.readString(Path.of(args[0]).resolve("testing/fixtures/data/tobattle/tobattle/boosters/standard.json"));
            try{
                for(String value:List.of("-0.1","1.1","null","\"0.02\"")){
                    resources.put("tobattle:tobattle/boosters/standard.json",original.replace("\"holographic_chance\": 0.02","\"holographic_chance\": "+value));
                    rejects(()->MinecraftBoosters.load(resources),"holographic_chance");
                }
                resources.put("tobattle:tobattle/boosters/standard.json",original.replace("\"holographic_chance\": 0.02,",""));
                equal(0.0,MinecraftBoosters.load(resources).definitions().get("tobattle:standard").holographicChance());
            }finally{resources.put("tobattle:tobattle/boosters/standard.json",original);}
        });
        checks.run("boosters: deck item label never passes null to translation",()->{
            var catalog=MinecraftBoosters.load(resources);
            var deck=com.ktkps.tobattle.client.booster.BoosterAppearance.contentsLabel(catalog.definitions().get("tobattle:starter_deck"),"ru_ru");
            equal("Стартовый набор",deck.getString());
            equal("Starter Set",com.ktkps.tobattle.client.booster.BoosterAppearance.contentsLabel(catalog.definitions().get("tobattle:starter_deck"),"en_us").getString());
            var cards=(net.minecraft.network.chat.contents.TranslatableContents)com.ktkps.tobattle.client.booster.BoosterAppearance.contentsLabel(catalog.definitions().get("tobattle:standard"),"ru_ru").getContents();
            equal("booster.tobattle.cards",cards.getKey());equal(5,cards.getArgs()[0]);
            var missing=(net.minecraft.network.chat.contents.TranslatableContents)com.ktkps.tobattle.client.booster.BoosterAppearance.contentsLabel(null,"ru_ru").getContents();
            equal("?",missing.getArgs()[0]);
        });
        checks.run("boosters: random contents honor count and guarantee",()->{
            var catalog=MinecraftBoosters.load(resources);var random=new Random(1234);
            for(int i=0;i<100;i++){
                var result=MinecraftBoosters.contents(catalog,content,"tobattle:standard",random);
                equal(5,result.cards().size());equal(null,result.hero());
                check(result.cards().stream().anyMatch(c->MinecraftBoosters.rarity(content.card(c))>=1),"Rare guarantee not satisfied");
            }
        });
        checks.run("boosters: deck contents preserve composition and hero",()->{
            var catalog=MinecraftBoosters.load(resources);var result=MinecraftBoosters.contents(catalog,content,"tobattle:starter_deck",new Random());
            var deck=catalog.decks().get(catalog.definitions().get("tobattle:starter_deck").deck());equal(deck.hero(),result.hero());equal(deck.cards(),result.cards());
        });
        checks.run("boosters: reject cards and deck together",()->{
            var original=Files.readString(Path.of(args[0]).resolve("testing/fixtures/data/tobattle/tobattle/boosters/standard.json"));
            resources.put("tobattle:tobattle/boosters/standard.json",original.replace("\"cards\": 5","\"cards\": 5, \"deck\": \"tobattle_catalog:berserk\""));
            rejects(()->MinecraftBoosters.load(resources),"exactly one");
            resources.put("tobattle:tobattle/boosters/standard.json",original);
        });
        checks.run("boosters: reject unsatisfiable guarantee counts",()->{
            var original=Files.readString(Path.of(args[0]).resolve("testing/fixtures/data/tobattle/tobattle/boosters/standard.json"));
            resources.put("tobattle:tobattle/boosters/standard.json",original.replace("\"count\": 1","\"count\": 6"));
            rejects(()->MinecraftBoosters.load(resources),"guarantees");
        });
        checks.run("boosters: subject kinds and IDs are validated",()->{
            rejects(()->new BoosterDefinition.Subject("script","minecraft:pig"),"subject type");
            rejects(()->new BoosterDefinition.Subject("entity","not an id"),"content ID");
        });
        checks.run("boosters: catalog commits only after all fragments and ignores replay",()->{
            var catalog=MinecraftBoosters.load(new PackResources(Path.of(args[0]).resolve("testing/fixtures")));
            var base=catalog.definitions().get("tobattle:standard");var definitions=new ArrayList<BoosterDefinition>();
            for(int i=0;i<128;i++)definitions.add(new BoosterDefinition("test:b"+i,Map.of("en_us","A😀".repeat(20)),base.cards(),null,base.cost(),base.guarantees(),base.style(),base.holographicChance()));
            var parts=com.ktkps.tobattle.network.BoosterNetwork.packets(definitions);check(parts.size()>1,"Catalog did not fragment");
            var assembly=new com.ktkps.tobattle.network.BoosterNetwork.Assembly();
            for(int i=0;i<parts.size()-1;i++)check(assembly.accept(parts.get(i),i).isEmpty(),"Partial catalog published");
            var complete=assembly.accept(parts.getLast(),parts.size()).orElseThrow();equal(128,complete.size());
            equal(base.style(),complete.get("test:b0").style());equal("A😀".repeat(20),complete.get("test:b0").title("en_us"));
            for(var part:parts)check(assembly.accept(part,100).isEmpty(),"Completed catalog replayed");
            for(var part:parts)equal(part.json(),new String(part.json().getBytes(java.nio.charset.StandardCharsets.UTF_8),java.nio.charset.StandardCharsets.UTF_8));
        });
        checks.run("boosters: incomplete interrupted and expired catalogs never publish",()->{
            var a=new com.ktkps.tobattle.network.BoosterNetwork.Assembly();var first=UUID.randomUUID();var second=UUID.randomUUID();
            check(a.accept(new com.ktkps.tobattle.network.BoosterNetwork.Part(first,0,2,"["),0).isEmpty(),"Early publication");
            equal(Map.of(),a.accept(new com.ktkps.tobattle.network.BoosterNetwork.Part(second,0,1,"[]"),1).orElseThrow());
            check(a.accept(new com.ktkps.tobattle.network.BoosterNetwork.Part(first,1,2,"]"),2).isEmpty(),"Old transfer committed");
            a.clear();a.accept(new com.ktkps.tobattle.network.BoosterNetwork.Part(first,0,2,"["),0);
            check(a.accept(new com.ktkps.tobattle.network.BoosterNetwork.Part(first,1,2,"]"),30001).isEmpty(),"Expired transfer committed");
            rejects(()->a.accept(new com.ktkps.tobattle.network.BoosterNetwork.Part(UUID.randomUUID(),0,1,"[{}]"),30002),"");
            equal(Map.of(),a.accept(new com.ktkps.tobattle.network.BoosterNetwork.Part(UUID.randomUUID(),0,1,"[]"),30003).orElseThrow());
        });
        checks.run("boosters: composition is data owned and rejects invalid transforms",()->{
            var fresh=new PackResources(Path.of(args[0]).resolve("testing/fixtures"));
            var file=Path.of(args[0]).resolve("testing/fixtures/data/tobattle/tobattle/edition.json");
            fresh.put("tobattle:tobattle/edition.json",Files.readString(file).replace("\"head_y\": -7","\"head_y\": -5"));
            var catalog=MinecraftBoosters.load(fresh);equal(-5f,catalog.definitions().get("tobattle:standard").style().subject().composition().headY());
            fresh.put("tobattle:tobattle/edition.json",Files.readString(file).replace("\"scale\": 65","\"scale\": -1"));
            rejects(()->MinecraftBoosters.load(fresh),"pose outside bounds");
        });
        checks.run("boosters: fan separates rotated cards at GUI scales",()->{
            for(int viewport:new int[]{320,640,1280})for(int count=1;count<=10;count++){
                float right=Float.NEGATIVE_INFINITY;
                for(int i=0;i<count;i++){
                    var p=com.ktkps.tobattle.client.booster.BoosterFanLayout.position(i,count,viewport,480);
                    double a=Math.toRadians(p.angle());
                    float half=p.width()*.5f*(float)(Math.cos(a)+200.0/144*Math.abs(Math.sin(a)));
                    check(p.x()-half>=right,"Rotated card overlaps neighbour");
                    check(p.x()-half>=0&&p.x()+half<=viewport,"Card outside screen");
                    right=p.x()+half;
                }
            }
        });
        checks.run("boosters: reveal waits for receipt animation and all flips",()->{
            var state=new com.ktkps.tobattle.client.booster.OpeningRevealState(receipt(content,5,false),0);
            check(state.fan(),"Small random set did not fan");equal(0f,state.align(0));equal(0f,state.slide(0));
            equal(1f,state.align(280_000_000));equal(0f,state.slide(280_000_000));
            equal(0f,state.slide(700_000_000));equal(1f,state.topFlight(700_000_000));
            check(!state.wrapperVisible(1_480_000_000L),"Wrapper never left screen");
            check(!state.reveal(0,1_000_000_000),"Card flipped before layout");
            for(int i=0;i<5;i++)check(state.reveal(i,2_300_000_000L),"Card did not flip");
            check(!state.reveal(0,2_400_000_000L),"Card flipped twice");
            check(!state.ready(2_400_000_000L),"Screen closed during flip");check(state.ready(2_630_000_000L),"Screen did not finish after all flips");
        });
        checks.run("boosters: decks need no flips and large random sets stay stacked",()->{
            var deck=new com.ktkps.tobattle.client.booster.OpeningRevealState(receipt(content,20,true),0);
            check(!deck.fan(),"Deck fanned out");check(!deck.reveal(0,2_300_000_000L),"Deck entered flip mode");
            check(!deck.ready(1_000_000_000L),"Deck closed before presentation");check(deck.ready(2_300_000_000L),"Deck cannot close");
            check(new com.ktkps.tobattle.client.booster.OpeningRevealState(receipt(content,10,false),0).fan(),"10-card set did not fan");
            check(!new com.ktkps.tobattle.client.booster.OpeningRevealState(receipt(content,11,false),0).fan(),"Large set fanned out");
        });
        checks.finish(Path.of(args[1]));
    }
    private static com.ktkps.tobattle.booster.BoosterOpening.Receipt receipt(com.ktkps.tobattle.core.BattleContent content,int count,boolean deck){
        var definition=content.cards().values().stream().sorted(Comparator.comparing(com.ktkps.tobattle.core.CardDefinition::id)).findFirst().orElseThrow();
        var cards=new ArrayList<com.ktkps.tobattle.booster.BoosterOpening.Card>();
        for(int i=0;i<count;i++)cards.add(new com.ktkps.tobattle.booster.BoosterOpening.Card(new com.ktkps.tobattle.collection.CardCollection.Copy(UUID.randomUUID(),definition.id()),com.ktkps.tobattle.core.Battle.face(definition,definition.cost()),com.ktkps.tobattle.core.Battle.Stats.printed(definition)));
        var pile=new com.ktkps.tobattle.collection.CardCollection.Pile(UUID.randomUUID(),cards.stream().map(com.ktkps.tobattle.booster.BoosterOpening.Card::copy).toList(),"Test",new com.ktkps.tobattle.core.BoardGeometry.Pose(0,0,0));
        return new com.ktkps.tobattle.booster.BoosterOpening.Receipt(UUID.randomUUID(),"test:opening",deck,Map.of("en_us","Test"),cards,List.of(pile));
    }
}
