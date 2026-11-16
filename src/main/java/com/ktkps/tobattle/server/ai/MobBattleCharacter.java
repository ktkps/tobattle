package com.ktkps.tobattle.server.ai;

import com.ktkps.tobattle.ai.BoardTactics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;
import java.util.function.IntSupplier;

/** A mob keeps its tactical character in entity persistence across battles and world reloads. */
public final class MobBattleCharacter {
    private static final String KEY="tobattle:battle_character";
    public enum Character {
        BALANCED("balanced",BoardTactics.Style.BALANCED),
        CAUTIOUS("cautious",BoardTactics.Style.CAUTIOUS),
        BOLD("bold",BoardTactics.Style.BOLD);
        private final String id;
        private final BoardTactics.Style style;
        Character(String id,BoardTactics.Style style){this.id=id;this.style=style;}
        public BoardTactics.Style style(){return style;}
    }
    private MobBattleCharacter(){}
    public static BoardTactics.Style style(Mob mob){
        return resolve(mob.getPersistentData(),()->mob.getRandom().nextInt(4)).style();
    }
    static Character resolve(CompoundTag data,IntSupplier roll){
        String saved=data.getString(KEY);
        for(var character:Character.values())if(character.id.equals(saved))return character;
        int value=roll.getAsInt();
        if(value<0||value>=4)throw new IllegalArgumentException("Character roll outside [0,4)");
        var character=value<2?Character.BALANCED:value==2?Character.CAUTIOUS:Character.BOLD;
        data.putString(KEY,character.id);
        return character;
    }
}
