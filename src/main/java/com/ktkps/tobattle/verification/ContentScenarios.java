package com.ktkps.tobattle.verification;

import com.google.gson.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Optional author-owned scenarios. Commands exercise real deck draws, admission and card programs. */
public final class ContentScenarios {
    public record Step(String action, int actor, String card, List<Integer> selected, Integer health, Integer count, Battle.Zone zone) {
        public Step { selected=List.copyOf(selected); }
    }
    public record Scenario(String id,long seed,String first,String second,List<Step> steps) {
        public Scenario { steps=List.copyOf(steps); }
    }
    private ContentScenarios() {}
    public static List<Scenario> load(ResourceManager manager,Map<String,com.ktkps.tobattle.content.MinecraftBattleDecks.Deck> decks) throws IOException {
        var files=manager.listResources("tobattle/tests",id->id.getPath().endsWith(".json"));
        if(files.size()>256)throw new IllegalArgumentException("Too many content scenarios");
        var result=new ArrayList<Scenario>();
        for(var entry:files.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            try(var reader=entry.getValue().openAsReader()) {
                char[] buffer=new char[65537];int size=0,n;
                while(size<buffer.length&&(n=reader.read(buffer,size,buffer.length-size))>0)size+=n;
                if(size>65536)throw new IllegalArgumentException("Scenario exceeds 64 KiB");
                var json=JsonParser.parseString(new String(buffer,0,size)).getAsJsonObject();
                fields(json,Set.of("schema","seed","first","second","steps"));
                if(integer(json.get("schema"))!=1)throw new IllegalArgumentException("Unsupported scenario schema");
                String first=json.get("first").getAsString(),second=json.get("second").getAsString();
                if(!decks.containsKey(first)||!decks.containsKey(second))throw new IllegalArgumentException("Missing scenario deck: "+first+" or "+second);
                long seed=json.get("seed").getAsBigDecimal().longValueExact();
                var steps=new ArrayList<Step>();
                for(var raw:json.getAsJsonArray("steps")) {
                    var step=raw.getAsJsonObject();fields(step,Set.of("action","actor","card","selected","health","count","zone"));
                    String action=step.get("action").getAsString();
                    if(!Set.of("play","sacrifice","choose","end_turn","assert").contains(action))throw new IllegalArgumentException("Unknown scenario action: "+action);
                    int actor=integer(step.get("actor"));if(actor<0||actor>1)throw new IllegalArgumentException("actor must be 0 or 1");
                    String card=step.has("card")?step.get("card").getAsString():null;
                    var selected=new ArrayList<Integer>();if(step.has("selected"))for(var index:step.getAsJsonArray("selected"))selected.add(integer(index));
                    Integer health=step.has("health")?integer(step.get("health")):null,count=step.has("count")?integer(step.get("count")):null;
                    var zone=step.has("zone")?Battle.Zone.valueOf(step.get("zone").getAsString().toUpperCase(Locale.ROOT)):null;
                    if(action.equals("assert")&&health==null&&count==null)throw new IllegalArgumentException("Assertion requires health or count");
                    if(count!=null&&(card==null||zone==null))throw new IllegalArgumentException("Count assertion requires card and zone");
                    if((action.equals("play")||action.equals("sacrifice"))&&card==null)throw new IllegalArgumentException("Action requires card");
                    steps.add(new Step(action,actor,card,selected,health,count,zone));
                }
                if(steps.isEmpty()||steps.size()>2000)throw new IllegalArgumentException("Scenario needs 1..2000 steps");
                result.add(new Scenario(entry.getKey().toString(),seed,first,second,steps));
            }catch(RuntimeException e){throw new IllegalArgumentException(entry.getKey()+": "+e.getMessage(),e);}
        }
        return List.copyOf(result);
    }
    private static int integer(JsonElement value){return value.getAsBigDecimal().intValueExact();}
    private static void fields(JsonObject object,Set<String> allowed){if(!allowed.containsAll(object.keySet()))throw new IllegalArgumentException("Unknown scenario field");}
    public static void run(com.ktkps.tobattle.content.ContentCatalog snapshot,Scenario scenario,BooleanSupplier cancelled) {
        UUID a=new UUID(0,1),b=new UUID(0,2);var ids=List.of(a,b);
        var first=snapshot.collection().decks().get(scenario.first());var second=snapshot.collection().decks().get(scenario.second());
        var battle=new Battle(snapshot.collection().battle(),new LuaEffectRuntime(),new Battle.Participant(a,first.hero(),first.drawCards()),new Battle.Participant(b,second.hero(),second.drawCards()),scenario.seed());
        int index=0;
        try {
            applied(battle.mulligan(a,false,battle.revision()));applied(battle.mulligan(b,false,battle.revision()));
            for(var step:scenario.steps()) {
                if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
                index++;UUID actor=ids.get(step.actor());var view=battle.view(actor);
                switch(step.action()) {
                    case "play","sacrifice"->{long id=view.cards().stream().filter(c->actor.equals(c.controller())&&c.zone()==Battle.Zone.HAND&&step.card().equals(c.visibleDefinition())).mapToLong(Battle.CardView::id).findFirst().orElseThrow(()->new IllegalStateException("Card is not in hand: "+step.card()));applied(step.action().equals("play")?battle.play(actor,id,battle.revision()):battle.sacrifice(actor,id,battle.revision()));}
                    case "end_turn"->applied(battle.endTurn(actor,battle.revision()));
                    case "choose"->{if(view.choice()==null)throw new IllegalStateException("No choice for actor");applied(battle.choose(actor,view.choice().token(),battle.revision(),step.selected(),false));}
                    case "assert"->{
                        if(step.health()!=null){int actual=view.cards().stream().filter(c->c.id()==view.hero()).findFirst().orElseThrow().visibleStats().health();if(actual!=step.health())throw new IllegalStateException("Hero health: expected="+step.health()+", actual="+actual);}
                        if(step.count()!=null){long actual=view.cards().stream().filter(c->actor.equals(c.controller())&&step.card().equals(c.visibleDefinition())&&c.zone()==step.zone()).count();if(actual!=step.count())throw new IllegalStateException("Card count: expected="+step.count()+", actual="+actual);}
                    }
                    default->throw new IllegalStateException("Unknown action");
                }
                if(battle.view(a).stage()==Battle.Stage.FAULTED)throw new IllegalStateException("Battle faulted");
            }
        }catch(RuntimeException e){throw new IllegalStateException(scenario.id()+" step="+index+" seed="+scenario.seed()+": "+e.getMessage(),e);}
        finally{battle.close();}
    }
    private static void applied(Battle.Transition result){if(result.status()!=Battle.Status.APPLIED)throw new IllegalStateException(result.status()+": "+result.reason());}
}
