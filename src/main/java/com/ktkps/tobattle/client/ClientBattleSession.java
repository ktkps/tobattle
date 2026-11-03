package com.ktkps.tobattle.client;

import com.ktkps.tobattle.client.animation.BattleAnimator;
import com.ktkps.tobattle.client.animation.CardArrangement;
import com.ktkps.tobattle.client.audio.BattleAudio;
import com.ktkps.tobattle.client.table.*;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.SceneProtocol;
import com.mojang.logging.LogUtils;
import java.util.Set;
import java.util.UUID;

/** One battle lifetime and one frame cycle, independent of the current Minecraft Screen. */
public final class ClientBattleSession {
    private final UUID battle;
    private final ClientBattleConnection connection;
    private final TableMovement movement;
    private final BattleAnimator animator;
    private final BattleAudio audio=new BattleAudio();
    private final BattleInteraction interaction;
    private final BattleFrameBuilder frames = new BattleFrameBuilder();
    private BattleLayout layout = new BattleLayout(640,360);
    private BattleFrame currentFrame;
    public ClientBattleSession(ClientBattleConnection connection,UUID battle,UUID viewer) {
        this.connection=connection;this.battle=battle;
        movement=new TableMovement(battle,viewer,connection.state(),connection::motion);
        animator=new BattleAnimator(connection.state(),viewer,movement,new CardArrangement(connection.state(),viewer),audio::play);
        interaction=new BattleInteraction(connection,movement,viewer);
    }
    public UUID battle(){return battle;}
    public BattleInteraction interaction(){return interaction;}
    public void clickSound(){audio.play(BattleAudio.Cue.CLICK);}
    public void skipResultAnimation(){animator.skipResultAnimation();skipRewardAnimation();}
    public void skipTerminalPresentation(){animator.skipTerminalPresentation();skipRewardAnimation();}
    private void skipRewardAnimation(){
        long now=System.nanoTime();com.ktkps.tobattle.client.BattleRewardClient.start(battle,now);
        var offer=com.ktkps.tobattle.client.BattleRewardClient.offer(battle);
        com.ktkps.tobattle.client.BattleRewardClient.skip(battle,now);
        if(offer!=null&&!offer.boosters().isEmpty())audio.play(BattleAudio.Cue.REWARD_FAN);
    }
    public boolean press(long id,float x,float y){
        if(animator.locked(id) || !interaction.press(id,x,y))return false;animator.raise(id);return true;
    }
    public void resize(BattleLayout layout){
        this.layout=layout;interaction.resize(layout);
        movement.project(layout,connection.state().view()!=null && connection.state().view().reversed());
        frames.clearHover();
    }
    public void motion(SceneProtocol.Update update){
        try{
            movement.receive(update);
            if(update.battle().equals(battle) && update.status()==SceneProtocol.Status.GRANTED)animator.raise(update.object());
        }catch(RuntimeException failure){recover(failure);}
    }
    public void accept(BattleProtocol.Message message){
        if(message.baseline()){interaction.cancelGesture(false);audio.clear();}
        boolean interrupt=message.facts().stream().anyMatch(change -> change.outcome()!=null
                && Set.of("SURRENDER","DISCONNECT").contains(change.outcome().reason()));
        if(message.kind()==BattleProtocol.Kind.CLOSED || interrupt || message.snapshot()!=null && message.snapshot().stage()==Battle.Stage.FAULTED){
            interaction.cancelGesture(false);movement.reset();connection.state().clearGestures();frames.clearHover();audio.clear();
        }
        try{
            movement.publication(message);animator.accept(message);
            if(message.baseline() && message.snapshot()!=null)movement.synchronize();
            interaction.animating(animator.busy());interaction.displayed();
        }catch(RuntimeException failure){recover(failure);}
    }
    private void recover(RuntimeException failure){
        LogUtils.getLogger().error("Cannot present battle {}; restoring accepted baseline",battle,failure);
        interaction.cancelGesture(false);movement.reset();connection.state().clearGestures();animator.recover();frames.clearHover();audio.clear();
        interaction.animating(false);interaction.displayed();
    }
    public BattleFrame frame(BattleLayout layout,float mouseX,float mouseY,boolean interactive){
        this.layout=layout;
        try{
            interaction.update();interaction.move(mouseX,mouseY);
            double dt=animator.advance(layout);
            if(interaction.held()!=0 && animator.locked(interaction.held()))interaction.cancelGesture(false);
            interaction.animating(animator.busy());interaction.displayed();
            int hover=frames.hover(animator,layout,mouseX,mouseY,interactive && animator.opening()==null && !interaction.dragging() && interaction.choice()==null);
            interaction.advanceMotion();
            animator.arrange(layout,hover,dt);
            movement.arrangeTokens(dt);
        }catch(RuntimeException failure){recover(failure);animator.arrange(layout,-1,0);movement.arrangeTokens(0);}
        currentFrame=frames.capture(connection.state(),animator,interaction,layout,mouseX,mouseY,interactive);
        if(currentFrame.result()!=null){
            long now=System.nanoTime();com.ktkps.tobattle.client.BattleRewardClient.start(battle,now);
            for(var cue:com.ktkps.tobattle.client.BattleRewardClient.advance(battle,now))audio.play(switch(cue){
                case PROGRESS->BattleAudio.Cue.REWARD_PROGRESS;case PENALTY->BattleAudio.Cue.WEAKEN;
                case REWARD->BattleAudio.Cue.REWARD_POP;case FAN->BattleAudio.Cue.REWARD_FAN;
            });
        }
        var info=connection.state().sessionInfo();var displayed=currentFrame.view();
        audio.timer(displayed!=null && displayed.activePlayer().equals(currentFrame.viewer()) && displayed.stage()==Battle.Stage.ACTIVE
                && info!=null && !info.paused(),currentFrame.secondsRemaining());
        interaction.frame(currentFrame);animator.collect(interaction.held());return currentFrame;
    }
    public void tickWithoutScreen(){frame(layout,0,0,false);}
    public void close(){interaction.cancelGesture(false);animator.clear();movement.clear();connection.state().clearGestures();audio.clear();frames.clearHover();currentFrame=null;interaction.frame(null);}
}
