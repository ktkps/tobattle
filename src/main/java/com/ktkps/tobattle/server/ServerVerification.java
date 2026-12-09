package com.ktkps.tobattle.server;

import com.ktkps.tobattle.collection.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import java.util.*;

/** Read-only diagnostics for a running server. Destructive lifecycle tests belong to isolated GameTest worlds. */
public final class ServerVerification {
    private ServerVerification() {}
    public static List<String> run(MinecraftServer server){
        var result=new ArrayList<String>();var registry=server.registryAccess();
        var outcomes=WorldBattleResults.get(server).save(new CompoundTag(),registry);
        equal(outcomes,WorldBattleResults.load(outcomes,registry).save(new CompoundTag(),registry));result.add("PASS terminal outcome storage");
        var rewards=WorldBoosterRewards.Data.get(server.overworld()).save(new CompoundTag(),registry);
        equal(rewards,WorldBoosterRewards.Data.load(rewards,registry).save(new CompoundTag(),registry));result.add("PASS reward storage");
        var mobs=CollectionPersistence.MobCollectionsData.get(server).save(new CompoundTag(),registry);
        equal(mobs,CollectionPersistence.MobCollectionsData.load(mobs,registry).save(new CompoundTag(),registry));result.add("PASS mob collection storage");
        var rules=ServerContent.current(server).collection().rules();
        for(var player:server.getPlayerList().getPlayers()){
            var snapshot=player.getData(CollectionPersistence.PLAYER);
            equal(snapshot,CollectionStorage.readSnapshot(CollectionStorage.write(snapshot)));
            CardCollection.restore(rules,snapshot);result.add("PASS collection "+player.getUUID());
        }
        return List.copyOf(result);
    }
    private static void equal(Object expected,Object actual){if(!Objects.equals(expected,actual))throw new IllegalStateException("Storage roundtrip changed data");}
}
