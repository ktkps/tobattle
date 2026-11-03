package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.booster.BoosterOpening;
import com.ktkps.tobattle.client.render.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import java.util.*;

/** Receipt-driven presentation; revealing a card never awards it a second time. */
public final class BoosterReveal {
    private final BoosterOpening.Receipt receipt;
    private final OpeningRevealState state;
    private final List<CollectionPileRenderer.Card> prints;
    private int hovered=-1,spreadSound=-1,largeIndex;
    private final boolean[] sounded;
    private int previousHover=-1;
    private record Position(float x,float y,float angle,float width){}
    public BoosterReveal(BoosterOpening.Receipt receipt,long now){
        this.receipt=receipt;state=new OpeningRevealState(receipt,now);
        sounded=new boolean[receipt.cards().size()];
        prints=receipt.cards().stream().map(c->new CollectionPileRenderer.Card(c.face(),c.stats())).toList();
        sound(SoundEvents.ARMOR_EQUIP_LEATHER.value(),1.05f,.65f);
        sound(SoundEvents.BEACON_ACTIVATE,1.6f,.22f);
    }
    private double seconds(long now){return state.seconds(now);}
    public float align(long now){return state.align(now);}
    public float topFlight(long now){return state.topFlight(now);}
    public float slide(long now){return state.slide(now);}
    public boolean wrapperVisible(long now){return state.wrapperVisible(now);}
    private boolean fan(){return state.fan();}
    public boolean ready(long now){return state.ready(now);}
    private Position position(int index,int width,int height,long now){
        int count=receipt.cards().size();
        var target=BoosterFanLayout.position(index,count,width,height);
        float spread=ease((float)((seconds(now)-1.48-index*.025)/.40));
        float scale=Math.min(width*.72f,height*.72f),stackWidth=scale*.43f;
        float shift=(count-1-index)*.65f*(1-spread);
        return new Position(width*.5f+(target.x()-width*.5f)*spread+shift,height*.5f+(target.y()-height*.5f)*spread+shift,target.angle()*spread,stackWidth+(target.width()-stackWidth)*spread);
    }

    public void render(GuiGraphics g,Font font,int width,int height,int mx,int my,long now){
        if(receipt.deck()){
            float t=ease((float)((seconds(now)-1.48)/.4));
            float initial=Math.min(width*.72f,height*.72f)*.43f/72;
            float size=initial+(Math.min(2.3f,Math.min(width/160f,height/170f))-initial)*t;
            String language=Minecraft.getInstance().getLanguageManager().getSelected();
            CollectionPileRenderer.render(g,font,prints,receipt.title(language),false,width*.5f,height*(.5f-.03f*t),0,size,100,false);
            hovered=-1;return;
        }
        if(fan()){
            hovered=-1;
            if(seconds(now)>=2.1)for(int i=receipt.cards().size()-1;i>=0;i--)if(hit(position(i,width,height,now),mx,my)){hovered=i;break;}
            for(int i=0;i<receipt.cards().size();i++)aura(g,i,position(i,width,height,now),i==hovered,now);
            for(int i=0;i<receipt.cards().size();i++)if(i!=hovered)card(g,font,i,position(i,width,height,now),false,now);
            if(hovered>=0)card(g,font,hovered,position(hovered,width,height,now),true,now);
        }else{
            float t=ease((float)((seconds(now)-1.48)/.4));
            float initial=Math.min(width*.72f,height*.72f)*.43f;
            float w=initial+(Math.min(140,height*.35f)-initial)*t;var p=new Position(width*.5f,height*(.5f-.04f*t),0,w);
            aura(g,largeIndex,p,hit(p,mx,my)&&seconds(now)>2.1,now);
            for(int i=4;i>0;i--)BattleCardRenderer.print(g,font,null,null,p.x+i*2,p.y+i*2,w,w*200/144,0,100+i,false,i==4);
            hovered=hit(p,mx,my)&&seconds(now)>2.1?largeIndex:-1;
            card(g,font,largeIndex,p,hovered>=0,now);
            g.drawCenteredString(font,(largeIndex+1)+" / "+receipt.cards().size(),width/2,(int)(p.y+w*.8f),0xFFD9E3EC);
        }
        if(hovered!=previousHover){
            if(hovered>=0&&state.flippedAt(hovered)==Long.MIN_VALUE)sound(SoundEvents.AMETHYST_BLOCK_HIT,1.75f,.18f);
            previousHover=hovered;
        }
        if(seconds(now)>=1.48&&spreadSound<receipt.cards().size()-1){
            int step=Math.min(receipt.cards().size()-1,(int)((seconds(now)-1.48)/.055));
            if(step>spreadSound){spreadSound=step;sound(SoundEvents.BOOK_PAGE_TURN,1.0f+Math.min(8,step)*.04f,.22f);}
        }
    }
    private void aura(GuiGraphics g,int index,Position p,boolean hover,long now){
        var card=receipt.cards().get(index);
        if(hover||state.flippedAt(index)!=Long.MIN_VALUE)BoosterAura.render(g,p.x,p.y,p.width,p.angle,rarityColor(card.face().art().frame()),(float)seconds(now),rarity(card.face().art().frame()),card.copy().foilSeed());
    }
    private void card(GuiGraphics g,Font font,int index,Position p,boolean hover,long now){
        var card=receipt.cards().get(index);float flip=state.flip(index,now);
        int color=rarityColor(card.face().art().frame());
        if(flip>=.5f&&!sounded[index]){
            sounded[index]=true;int rarity=rarity(card.face().art().frame());
            if(rarity==3){sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,1f,.65f);sound(SoundEvents.TOTEM_USE,1.3f,.45f);}
            else if(rarity==2){sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,1.35f,.45f);sound(SoundEvents.BELL_BLOCK,1.3f,.4f);}
            else if(rarity==1){sound(SoundEvents.PLAYER_LEVELUP,1.4f,.5f);sound(SoundEvents.EXPERIENCE_ORB_PICKUP,1.2f,.6f);}
        }
        float faceWidth=p.width*Math.max(.015f,Math.abs((float)Math.cos(flip*Math.PI)));
        BattleCardRenderer.print(g,font,card.face(),card.stats(),p.x,p.y,p.width==0?0:faceWidth,p.width*200/144,p.angle,hover?170:110+index*2,flip>=.5f,true);
        if(state.flippedAt(index)!=Long.MIN_VALUE){
            float t=(now-state.flippedAt(index))/650_000_000f;
            int count=28+rarity(card.face().art().frame())*12;
            if(t>0&&t<1)for(int i=0;i<count;i++){
                double angle=i*Math.PI*2/count+index*.27;float distance=12+t*p.width*(.65f+(i%5)*.10f);
                int x=Math.round((p.x+(float)Math.cos(angle)*distance)/2)*2,y=Math.round((p.y+(float)Math.sin(angle)*distance*.75f)/2)*2;
                int size=t>.7f?2:2+i%3;
                g.fill(x,y,x+size,y+size,((int)((1-t)*210)<<24)|(color&0xFFFFFF));
            }
        }
    }
    /** True only for a separate click after the final flip has completed. */
    public boolean click(long now){
        if(ready(now))return true;
        if(seconds(now)<2.1||hovered<0||receipt.deck())return false;
        if(!fan()&&state.flippedAt(largeIndex)!=Long.MIN_VALUE&&state.flip(largeIndex,now)>=1&&largeIndex<receipt.cards().size()-1)largeIndex++;
        int index=fan()?hovered:largeIndex;
        if(state.reveal(index,now))sound(SoundEvents.BOOK_PAGE_TURN,1.3f,.7f);
        return false;
    }
    public boolean deck(){return receipt.deck();}
    public static int rarity(String name){return switch(name){case "rare"->1;case "mythic"->2;case "legendary"->3;default->0;};}
    private static int rarityColor(String rarity){return switch(rarity){case "rare"->0xFF67AFFF;case "mythic"->0xFFC17AFF;case "legendary"->0xFFFFC45E;default->0xFFD8E1E8;};}
    private static boolean hit(Position p,double x,double y){double a=Math.toRadians(-p.angle),dx=x-p.x,dy=y-p.y;return Math.abs(dx*Math.cos(a)-dy*Math.sin(a))<=p.width/2&&Math.abs(dx*Math.sin(a)+dy*Math.cos(a))<=p.width*100/144;}
    private static float ease(float t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
    public static void sound(net.minecraft.sounds.SoundEvent event,float pitch,float volume){Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event,pitch,volume));}
}
