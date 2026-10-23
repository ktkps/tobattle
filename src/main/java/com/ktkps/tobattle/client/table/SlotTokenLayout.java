package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.scene.SceneMotion;
import com.ktkps.tobattle.scene.SlotTokens;
import java.util.*;

/** Pure packing and drop regions for personal/shared token homes. No capacity or residence state. */
public final class SlotTokenLayout {
    private SlotTokenLayout(){}
    private static List<SlotTokens.Token> group(SlotTokens.Token token,Collection<SlotTokens.Token> residents){
        var grouped=new ArrayList<>(residents.stream().filter(t -> Objects.equals(t.participant(),token.participant())).toList());
        if(grouped.stream().noneMatch(t -> t.id()==token.id()))grouped.add(token);
        grouped.sort(Comparator.comparingInt((SlotTokens.Token t) -> t.kind().ordinal()).thenComparingInt(SlotTokens.Token::index));
        return grouped;
    }
    public static BoardGeometry.Pose home(SlotTokens.Token token,BattleLayout layout,boolean reversed,Collection<SlotTokens.Token> residents){
        var grouped=group(token,residents);int rank=0;
        while(grouped.get(rank).id()!=token.id())rank++;
        float span=Math.min(140,Math.max(0,grouped.size()-1)*17),step=grouped.size()<2?0:span/(grouped.size()-1);
        boolean own=token.side()==(reversed?1:0);
        var end=BattleUiTheme.endTurn(layout);
        float right=token.participant()==null?end.x()+end.width()+26+span:BattleUiTheme.historyStrip(layout).x()-18;
        float y=token.participant()==null?layout.height/2:layout.resourceLine(own);
        float x=right-rank*step;
        return SceneMotion.bound(layout.unproject(x,y,own?0:180,reversed),SceneMotion.Shape.TOKEN,layout.tokenBounds());
    }
    public static boolean nearHome(SlotTokens.Token token,BattleLayout layout,boolean reversed,float x,float y,Collection<SlotTokens.Token> residents){
        boolean own=token.side()==(reversed?1:0);var end=BattleUiTheme.endTurn(layout);
        float span=Math.min(140,Math.max(0,group(token,residents).size()-1)*17);
        float right=token.participant()==null?end.x()+end.width()+26+span:BattleUiTheme.historyStrip(layout).x()-18;
        float center=token.participant()==null?layout.height/2:layout.resourceLine(own);
        return x>=right-span-14 && x<=right+14 && Math.abs(y-center)<=22;
    }
}
