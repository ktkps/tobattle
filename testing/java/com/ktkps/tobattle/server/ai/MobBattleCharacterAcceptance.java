package com.ktkps.tobattle.server.ai;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import java.util.EnumMap;
import static com.ktkps.tobattle.server.ai.MobBattleCharacter.Character;

public final class MobBattleCharacterAcceptance {
    public static void run()throws Exception{
        var counts=new EnumMap<Character,Integer>(Character.class);
        for(int roll=0;roll<4;roll++){
            int choice=roll;var data=new CompoundTag();
            var character=MobBattleCharacter.resolve(data,()->choice);
            counts.merge(character,1,Integer::sum);
            var restored=TagParser.parseTag(data.toString());
            for(int battle=0;battle<3;battle++){
                var same=MobBattleCharacter.resolve(restored,()->{throw new AssertionError("Existing character rerolled");});
                if(same!=character||same.style()!=character.style())throw new AssertionError("Character changed after persistence");
            }
        }
        if(counts.get(Character.BALANCED)!=2||counts.get(Character.CAUTIOUS)!=1||counts.get(Character.BOLD)!=1)
            throw new AssertionError("Character weights must be 50/25/25");
        var damaged=new CompoundTag();damaged.putString("tobattle:battle_character","unknown");
        if(MobBattleCharacter.resolve(damaged,()->3)!=Character.BOLD)throw new AssertionError("Invalid persisted character not repaired");
        MobBattleCharacter.resolve(damaged,()->{throw new AssertionError("Repaired character rerolled");});
        System.out.println("PASS mob character: 50/25/25 weights, stable style across battles and NBT reload, invalid data repaired once");
    }
}
