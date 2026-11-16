package com.ktkps.tobattle.client.audio;

import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Session-owned Minecraft palette, exact occurrence admission and prioritized voice lifetime. */
public final class BattleAudio {
    public enum Cue { OWN_TURN, ENEMY_TURN, DRAW, PLAY, CREATURE, EQUIP, UPGRADE, RETURN, BURN, DESTROY, DEATH, SWING, LAND, DAMAGE, HEAL, BOOST, WEAKEN, TRANSFORM, HERO_ARRIVAL, VICTORY, DEFEAT, REWARD_PROGRESS, REWARD_POP, REWARD_FAN, CLICK, TIMER }
    private record Voice(SoundInstance sound,Cue cue){}
    private final BattleSoundGate gate=new BattleSoundGate();
    private final List<Voice> voices=new ArrayList<>();
    private long localSequence;
    private int timerSecond=-1;

    public void play(Cue cue){play(new BattleSound(cue,0,++localSequence,0,null));}
    public void play(BattleSound request){
        try{
            if(!gate.accept(request,System.nanoTime()))return;
            var cue=request.cue();var manager=Minecraft.getInstance().getSoundManager();
            voices.removeIf(voice->!manager.isActive(voice.sound()));
            // Creature choruses are limited without suppressing separate combat impacts.
            if(cue==Cue.CREATURE||cue==Cue.DEATH)while(voices.stream().filter(v->v.cue()==cue).count()>=2){
                var oldest=voices.stream().filter(v->v.cue()==cue).findFirst().orElseThrow();
                manager.stop(oldest.sound());voices.remove(oldest);
            }
            if(voices.size()>=12){
                var lowest=voices.stream().min(Comparator.comparingInt(v->priority(v.cue()))).orElseThrow();
                if(priority(lowest.cue())>priority(cue))return;
                manager.stop(lowest.sound());voices.remove(lowest);
            }
            var sound=palette(cue);
            if((cue==Cue.CREATURE||cue==Cue.DEATH)&&request.card()!=null&&request.card().face()!=null&&request.card().face().art()!=null){
                var voice=cue==Cue.DEATH?MobCardVoice.findDeath(request.card().face().art().entity()):MobCardVoice.find(request.card().face().art().entity());if(voice!=null)sound=voice;
            }
            float pitch=switch(cue){
                case OWN_TURN,HEAL,BOOST,REWARD_POP -> 1.1f;
                case RETURN -> 1.2f;
                case LAND -> .75f;
                case ENEMY_TURN,BURN,DEFEAT -> .85f;
                case TIMER -> 1.5f+Math.max(0,15-timerSecond)*.035f;
                default -> 1;
            };
            float volume=switch(cue){
                case SWING -> .12f;
                case LAND -> .16f;
                case DRAW,RETURN,CLICK,TIMER,REWARD_PROGRESS -> .22f;
                case UPGRADE -> .2f;
                case BOOST,WEAKEN,TRANSFORM,PLAY,HEAL -> .3f;
                case CREATURE,EQUIP,BURN,DESTROY,DEATH -> .35f;
                case DAMAGE -> .45f;
                case REWARD_POP,REWARD_FAN -> .65f;
                default -> .5f;
            };
            var voice=SimpleSoundInstance.forUI(sound,pitch,volume);
            voices.add(new Voice(voice,cue));manager.play(voice);
        }catch(RuntimeException failure){LogUtils.getLogger().warn("Cannot play ToBattle audio cue {}",request.cue(),failure);}
    }
    private static int priority(Cue cue){
        return switch(cue){case CLICK,TIMER,REWARD_PROGRESS,SWING,LAND->0;case DRAW,RETURN,CREATURE,BOOST,WEAKEN->1;case VICTORY,DEFEAT->3;default->2;};
    }
    static SoundEvent palette(Cue cue){
        return switch(cue){
            case OWN_TURN -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case ENEMY_TURN,WEAKEN -> SoundEvents.NOTE_BLOCK_BASS.value();
            case DRAW -> SoundEvents.BOOK_PAGE_TURN;
            case PLAY -> SoundEvents.ITEM_FRAME_ADD_ITEM;
            case CREATURE -> SoundEvents.GRASS_PLACE;
            case EQUIP -> SoundEvents.ARMOR_EQUIP_IRON.value();
            case UPGRADE -> SoundEvents.ANVIL_USE;
            case RETURN -> SoundEvents.ITEM_PICKUP;
            case BURN -> SoundEvents.FIRECHARGE_USE;
            case DESTROY -> SoundEvents.ITEM_BREAK;
            case DEATH -> SoundEvents.PLAYER_DEATH;
            case SWING -> SoundEvents.PLAYER_ATTACK_SWEEP;
            case LAND -> SoundEvents.WOOD_PLACE;
            case DAMAGE -> SoundEvents.PLAYER_ATTACK_STRONG;
            case HEAL -> SoundEvents.BREWING_STAND_BREW;
            case BOOST,REWARD_PROGRESS -> SoundEvents.AMETHYST_BLOCK_CHIME;
            case TRANSFORM,HERO_ARRIVAL -> SoundEvents.ENCHANTMENT_TABLE_USE;
            case VICTORY -> SoundEvents.NOTE_BLOCK_BELL.value();
            case DEFEAT -> SoundEvents.NOTE_BLOCK_DIDGERIDOO.value();
            case REWARD_POP -> SoundEvents.UI_TOAST_CHALLENGE_COMPLETE;
            case REWARD_FAN -> SoundEvents.PLAYER_LEVELUP;
            case CLICK,TIMER -> SoundEvents.UI_BUTTON_CLICK.value();
        };
    }
    public void timer(boolean running,float remaining){
        if(!running||remaining<=0||remaining>15){timerSecond=-1;return;}
        int second=(int)Math.ceil(remaining);if(second!=timerSecond){timerSecond=second;play(Cue.TIMER);}
    }
    public void clear(){
        var manager=Minecraft.getInstance().getSoundManager();
        voices.forEach(v->manager.stop(v.sound()));voices.clear();gate.clear();timerSecond=-1;
    }
}
