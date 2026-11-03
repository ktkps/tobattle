package com.ktkps.tobattle.client.audio;

import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Session-owned sound palette, voice lifetime and overlap limits. No rules, animation clock or drawing. */
public final class BattleAudio {
    public enum Cue { OWN_TURN, ENEMY_TURN, DRAW, PLAY, RETURN, BURN, DESTROY, ATTACK, DAMAGE, HEAL, BOOST, WEAKEN, TRANSFORM, HERO_ARRIVAL, VICTORY, DEFEAT, REWARD_PROGRESS, REWARD_POP, REWARD_FAN, CLICK, TIMER }
    private final EnumMap<Cue,Long> lastPlayed=new EnumMap<>(Cue.class);
    private final List<SoundInstance> voices=new ArrayList<>();
    private int timerSecond=-1;

    public void play(Cue cue) {
        try {
            long now=System.nanoTime();
            // Parallel damage/death groups should sound like one impact, rather than a stack of identical voices.
            if(now-lastPlayed.getOrDefault(cue,0L)<80_000_000L)return;
            lastPlayed.put(cue,now);
            var manager=Minecraft.getInstance().getSoundManager();
            voices.removeIf(voice -> !manager.isActive(voice));
            while(voices.size()>=12)manager.stop(voices.removeFirst());
            SoundEvent sound=switch(cue){
                case OWN_TURN -> SoundEvents.NOTE_BLOCK_CHIME.value();
                case ENEMY_TURN -> SoundEvents.NOTE_BLOCK_BASS.value();
                case DRAW, PLAY, RETURN -> SoundEvents.BOOK_PAGE_TURN;
                case BURN -> SoundEvents.FIRECHARGE_USE;
                case DESTROY -> SoundEvents.ITEM_BREAK;
                case ATTACK -> SoundEvents.PLAYER_ATTACK_SWEEP;
                case DAMAGE -> SoundEvents.PLAYER_ATTACK_STRONG;
                case HEAL -> SoundEvents.EXPERIENCE_ORB_PICKUP;
                case BOOST -> SoundEvents.AMETHYST_BLOCK_CHIME;
                case WEAKEN -> SoundEvents.NOTE_BLOCK_BASS.value();
                case TRANSFORM -> SoundEvents.ENCHANTMENT_TABLE_USE;
                case HERO_ARRIVAL -> SoundEvents.NOTE_BLOCK_CHIME.value();
                case VICTORY -> SoundEvents.NOTE_BLOCK_BELL.value();
                case DEFEAT -> SoundEvents.NOTE_BLOCK_DIDGERIDOO.value();
                case REWARD_PROGRESS -> SoundEvents.AMETHYST_BLOCK_CHIME;
                case REWARD_POP -> SoundEvents.UI_TOAST_CHALLENGE_COMPLETE;
                case REWARD_FAN -> SoundEvents.PLAYER_LEVELUP;
                case CLICK, TIMER -> SoundEvents.UI_BUTTON_CLICK.value();
            };
            float pitch=switch(cue){
                case OWN_TURN, HEAL, BOOST, REWARD_POP -> 1.15f;
                case RETURN -> 1.3f;
                case ENEMY_TURN, BURN, DEFEAT -> .8f;
                case TIMER -> 1.5f+Math.max(0,15-timerSecond)*.035f;
                default -> 1;
            };
            float volume=switch(cue){case BURN, DAMAGE, ATTACK -> .35f; case CLICK, TIMER, REWARD_PROGRESS -> .4f; case REWARD_POP, REWARD_FAN -> .7f; default -> .55f;};
            var voice=SimpleSoundInstance.forUI(sound,pitch,volume);
            voices.add(voice);manager.play(voice);
        }catch(RuntimeException failure){
            LogUtils.getLogger().warn("Cannot play ToBattle audio cue {}",cue,failure);
        }
    }
    /** Timer is confirmed presentation state; widget rendering never starts sounds. */
    public void timer(boolean running,float remaining) {
        if(!running || remaining<=0 || remaining>15){timerSecond=-1;return;}
        int second=(int)Math.ceil(remaining);
        if(second!=timerSecond){timerSecond=second;play(Cue.TIMER);}
    }
    public void clear() {
        var manager=Minecraft.getInstance().getSoundManager();
        voices.forEach(manager::stop);voices.clear();lastPlayed.clear();timerSecond=-1;
    }
}
