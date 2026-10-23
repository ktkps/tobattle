package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.scene.SceneMotion;
import com.ktkps.tobattle.scene.SlotTokens;

/** Initial anchors only. A confirmed physical position supersedes these defaults. */
public final class SlotTokenLayout {
    private SlotTokenLayout(){}
    public static BoardGeometry.Pose home(SlotTokens.Token token,BattleLayout layout,boolean reversed){
        if(token.kind()==Battle.SlotKind.SHARED_BUILDING){
            var end=BattleUiTheme.endTurn(layout);
            return SceneMotion.bound(layout.unproject(end.x()-20,layout.height/2,0,reversed),SceneMotion.Shape.TOKEN);
        }
        boolean own=token.side()==(reversed?1:0);
        float y=layout.height/2+(own?1:-1)*(float)((SceneMotion.HALF_HEIGHT-8)*layout.boardScale);
        float x=layout.width-50;
        if(token.kind()==Battle.SlotKind.CREATURE){
            x=layout.width-134+(token.index()%4)*20;
            y+=(own?-1:1)*(token.index()/4%3)*16;
        }
        return SceneMotion.bound(layout.unproject(x,y,own?0:180,reversed),SceneMotion.Shape.TOKEN);
    }
}
