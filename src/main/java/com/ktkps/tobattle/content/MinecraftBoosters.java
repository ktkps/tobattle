package com.ktkps.tobattle.content;

import com.google.gson.*;
import com.ktkps.tobattle.booster.BoosterDefinition;
import com.ktkps.tobattle.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import java.util.*;
import java.io.IOException;

/** Pool membership is the physical datapack supplying the winning booster resource. */
public final class MinecraftBoosters{
    public record Catalog(Map<String,BoosterDefinition> definitions,Map<String,List<String>> pools,Map<String,MinecraftBattleDecks.Deck> decks){
        public Catalog{definitions=Map.copyOf(definitions);pools=Map.copyOf(pools);decks=Map.copyOf(decks);}
    }
    private MinecraftBoosters(){}
    public static Catalog load(ResourceManager manager)throws IOException{
        var content=MinecraftBattleContent.load(manager);var loadedDecks=MinecraftBattleDecks.loadAll(manager,content);
        var decks=new LinkedHashMap<String,MinecraftBattleDecks.Deck>();loadedDecks.forEach((id,deck)->decks.put(id.toString(),deck));
        var files=manager.listResources("tobattle/boosters",id->id.getPath().endsWith(".json"));
        if(files.size()>128)throw new IllegalArgumentException("Too many booster definitions");
        var cards=manager.listResources("tobattle/cards",id->id.getPath().endsWith(".json"));
        var editions=manager.listResources("tobattle",id->id.getPath().equals("tobattle/edition.json"));
        var definitions=new LinkedHashMap<String,BoosterDefinition>();var pools=new LinkedHashMap<String,List<String>>();
        for(var entry:files.entrySet()){
            String path=entry.getKey().getPath();String id=entry.getKey().getNamespace()+":"+path.substring("tobattle/boosters/".length(),path.length()-5);
            try(var reader=entry.getValue().openAsReader()){
                char[] buffer=new char[16385];int length=0,n;while(length<buffer.length&&(n=reader.read(buffer,length,buffer.length-length))>0)length+=n;
                if(length>16384)throw new IllegalArgumentException("Booster definition too large");
                var json=JsonParser.parseString(new String(buffer,0,length)).getAsJsonObject();
                if(!Set.of("schema","name","cards","deck","cost","guarantees","style","holographic_chance","description").containsAll(json.keySet())||json.get("schema").getAsBigDecimal().intValueExact()!=1)throw new IllegalArgumentException("Invalid booster schema");
                var names=new LinkedHashMap<String,String>();json.getAsJsonObject("name").entrySet().forEach(e->names.put(e.getKey(),e.getValue().getAsString()));
                var descriptions=new LinkedHashMap<String,String>();
                if(json.has("description"))json.getAsJsonObject("description").entrySet().forEach(e->descriptions.put(e.getKey(),e.getValue().getAsString()));
                var guarantees=new ArrayList<BoosterDefinition.Guarantee>();
                if(json.has("guarantees"))for(var raw:json.getAsJsonArray("guarantees")){var g=raw.getAsJsonObject();guarantees.add(new BoosterDefinition.Guarantee(g.get("rarity").getAsString(),g.get("count").getAsBigDecimal().intValueExact()));}
                var s=json.getAsJsonObject("style");BoosterDefinition.Subject subject=null;
                var editionNames=new LinkedHashMap<String,String>();
                BoosterDefinition.Ornament ornament=null;
                var owned=editions.values().stream().filter(e->e.sourcePackId().equals(entry.getValue().sourcePackId())).toList();
                if(owned.size()>1)throw new IllegalArgumentException("Only one edition mascot per datapack is allowed");
                if(!owned.isEmpty())try(var editionReader=owned.getFirst().openAsReader()){
                    char[] chars=new char[8193];int size=0,read;while(size<chars.length&&(read=editionReader.read(chars,size,chars.length-size))>0)size+=read;
                    if(size>8192)throw new IllegalArgumentException("Edition metadata too large");
                    var edition=JsonParser.parseString(new String(chars,0,size)).getAsJsonObject();
                    if(edition.get("schema").getAsInt()!=1)throw new IllegalArgumentException("Invalid edition schema");
                    edition.getAsJsonObject("name").entrySet().forEach(e->editionNames.put(e.getKey(),e.getValue().getAsString()));
                    var visual=edition.getAsJsonObject("mascot");
                    subject=new BoosterDefinition.Subject(visual.get("type").getAsString(),visual.get("id").getAsString(),visual.has("pose")?visual.get("pose").getAsString():"portrait",visual.has("effect")?visual.get("effect").getAsString():"none",visual.has("secondary")?visual.get("secondary").getAsString():null,visual.has("secondary_pose")?visual.get("secondary_pose").getAsString():"head",composition(visual));
                    if(edition.has("ornament")){var o=edition.getAsJsonObject("ornament");var text=new LinkedHashMap<String,String>();o.getAsJsonObject("text").entrySet().forEach(e->text.put(e.getKey(),e.getValue().getAsString()));ornament=new BoosterDefinition.Ornament(text,o.get("angle").getAsFloat());}
                }
                var layout=BoosterDefinition.Layout.DEFAULT;
                if(s.has("layout")){var l=s.getAsJsonObject("layout");layout=new BoosterDefinition.Layout(l.get("logo_angle").getAsFloat(),l.get("edition_angle").getAsFloat(),l.get("logo_y").getAsInt(),l.get("edition_y").getAsInt(),l.get("art_y").getAsInt());}
                var style=new BoosterDefinition.Style(s.get("background").getAsString(),s.get("accent").getAsString(),s.get("pattern").getAsString(),subject,editionNames,layout,ornament);
                if(json.has("holographic_chance")&&(!json.get("holographic_chance").isJsonPrimitive()||!json.getAsJsonPrimitive("holographic_chance").isNumber()))throw new IllegalArgumentException("holographic_chance must be a number");
                var definition=new BoosterDefinition(id,names,json.has("cards")?json.get("cards").getAsBigDecimal().intValueExact():null,json.has("deck")?json.get("deck").getAsString():null,json.get("cost").getAsBigDecimal().intValueExact(),guarantees,style,json.has("holographic_chance")?json.get("holographic_chance").getAsDouble():0,descriptions);
                if(definition.deck()!=null&&!decks.containsKey(definition.deck()))throw new IllegalArgumentException("Unknown booster deck "+definition.deck());
                var pool=new ArrayList<String>();
                for(var card:cards.entrySet())if(Objects.equals(card.getValue().sourcePackId(),entry.getValue().sourcePackId())){
                    String p=card.getKey().getPath();pool.add(card.getKey().getNamespace()+":"+p.substring(15,p.length()-5));
                }
                pool.removeIf(card->!content.card(card).boosterEligible());
                pool.sort(String::compareTo);
                if(definition.cards()!=null){
                    if(pool.isEmpty())throw new IllegalArgumentException("Random booster has an empty datapack pool");
                    for(var g:guarantees)if(pool.stream().noneMatch(c->rarity(content.card(c))>=BoosterDefinition.rank(g.rarity())))throw new IllegalArgumentException("Unsatisfiable rarity guarantee: "+g.rarity());
                }
                definitions.put(id,definition);pools.put(id,List.copyOf(pool));
            }catch(RuntimeException failure){throw new IllegalArgumentException(entry.getKey()+": "+failure.getMessage(),failure);}
        }
        return new Catalog(definitions,pools,decks);
    }
    public static int rarity(CardDefinition card){return BoosterDefinition.rank(Battle.face(card,card.cost()).art().frame());}
    private static BoosterDefinition.CompositePose composition(JsonObject visual){
        var d=BoosterDefinition.CompositePose.DEFAULT;if(!visual.has("composition"))return d;
        var p=visual.getAsJsonObject("composition");
        if(!Set.of("head_x","head_y","head_z","head_pitch","head_yaw","head_roll","view_yaw","view_pitch","scale","body_center_y","left_arm_pitch","right_arm_pitch","left_arm_roll","right_arm_roll","left_leg_pitch","right_leg_pitch").containsAll(p.keySet()))throw new IllegalArgumentException("Unknown mascot pose field");
        return new BoosterDefinition.CompositePose(number(p,"head_x",d.headX()),number(p,"head_y",d.headY()),number(p,"head_z",d.headZ()),number(p,"head_pitch",d.headPitch()),number(p,"head_yaw",d.headYaw()),number(p,"head_roll",d.headRoll()),number(p,"view_yaw",d.viewYaw()),number(p,"view_pitch",d.viewPitch()),number(p,"scale",d.scale()),number(p,"body_center_y",d.bodyCenterY()),number(p,"left_arm_pitch",d.leftArmPitch()),number(p,"right_arm_pitch",d.rightArmPitch()),number(p,"left_arm_roll",d.leftArmRoll()),number(p,"right_arm_roll",d.rightArmRoll()),number(p,"left_leg_pitch",d.leftLegPitch()),number(p,"right_leg_pitch",d.rightLegPitch()));
    }
    private static float number(JsonObject object,String field,float defaultValue){
        if(!object.has(field))return defaultValue;
        var value=object.get(field);
        if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Expected numeric pose field: "+field);
        return value.getAsFloat();
    }
    /** Samples only on the server side; guarantees occupy distinct slots within the total. */
    public static Contents contents(Catalog catalog,BattleContent content,String id,java.util.random.RandomGenerator random){
        var definition=catalog.definitions().get(id);if(definition==null)throw new IllegalArgumentException("Unknown booster: "+id);
        if(definition.deck()!=null){var deck=catalog.decks().get(definition.deck());return new Contents(deck.hero(),deck.cards());}
        var result=new ArrayList<String>();var pool=catalog.pools().get(id);
        for(var guarantee:definition.guarantees()){
            var eligible=pool.stream().filter(card->rarity(content.card(card))>=BoosterDefinition.rank(guarantee.rarity())).toList();
            for(int i=0;i<guarantee.count();i++)result.add(eligible.get(random.nextInt(eligible.size())));
        }
        while(result.size()<definition.cards())result.add(pool.get(random.nextInt(pool.size())));
        for(int i=result.size()-1;i>0;i--){int j=random.nextInt(i+1);Collections.swap(result,i,j);}
        return new Contents(null,result);
    }
    public record Contents(String hero,List<String> cards){public Contents{cards=List.copyOf(cards);}}
}
