package com.ktkps.tobattle.content;

import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import com.ktkps.tobattle.verification.ContentScenarios;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.IOException;
import java.util.List;

/** One validated immutable generation of server content, shared by gameplay and diagnostics. */
public record ContentCatalog(CollectionContent collection, MinecraftBoosters.Catalog boosters,
                             List<ContentScenarios.Scenario> scenarios,com.ktkps.tobattle.core.TextCatalog texts) {
    public ContentCatalog { scenarios=List.copyOf(scenarios); }
    public static ContentCatalog load(ResourceManager manager) throws IOException {
        var collection=CollectionContent.load(manager);
        new LuaEffectRuntime().validate(collection.battle());
        var scenarios=ContentScenarios.load(manager,collection.decks());
        for(var scenario:scenarios)for(var step:scenario.steps())if(step.card()!=null){
            try{collection.battle().card(step.card());}
            catch(IllegalArgumentException error){throw new IllegalArgumentException(scenario.id()+": "+error.getMessage(),error);}
        }
        return new ContentCatalog(collection,MinecraftBoosters.load(manager),scenarios,MinecraftContentTexts.load(manager,collection.battle()));
    }
}
