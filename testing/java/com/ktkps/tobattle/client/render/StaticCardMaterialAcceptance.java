package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.*;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Static model/material identity depends on pixels and pose, not on card copy or destination lettering. */
public final class StaticCardMaterialAcceptance {
    private StaticCardMaterialAcceptance(){}
    public static void run(){
        String[] assets={"minecraft:trident","minecraft:anvil","minecraft:amethyst_block"};
        CardDefinition.Type[] types={CardDefinition.Type.ITEM,CardDefinition.Type.SPELL,CardDefinition.Type.STRUCTURE};
        for(int a=0;a<assets.length;a++){
            var materialKeys=new HashSet<BattleCardRenderer.FaceKey>();var subjects=new HashSet<BattleCardArt.SubjectKey>();
            for(int copy=0;copy<300;copy++){
                var art=new Battle.Art(assets[a],"",copy%2==0?"rare":"legendary",91).withFinish("standard",copy*7919);
                var face=new Battle.Face("name "+copy,"description "+copy,copy%10,art);
                materialKeys.add(BattleCardRenderer.faceKey(face,stats(types[a],3,copy%4+1,false,Set.of()),0,2,""));
                subjects.add(BattleCardArt.subjectKey(art,types[a],false,"",2));
            }
            equal(1,materialKeys.size());equal(1,subjects.size());
        }
        var art=new Battle.Art("minecraft:trident","","rare",91);
        var face=new Battle.Face("a","b",1,art);var stats=stats(CardDefinition.Type.ITEM,3,1,false,Set.of());
        var key=BattleCardRenderer.faceKey(face,stats,0,2,"");
        check(!key.equals(BattleCardRenderer.faceKey(face,stats(CardDefinition.Type.ITEM,0,1,false,Set.of()),0,2,"")),"Missing attack badge shares material");
        check(!key.equals(BattleCardRenderer.faceKey(face,stats(CardDefinition.Type.ITEM,3,1,false,Set.of(CardDefinition.RANGED_ATTACK_TAG)),0,2,"")),"Ranged frame shares melee material");
        check(!key.equals(BattleCardRenderer.faceKey(face,stats(CardDefinition.Type.ITEM,3,1,true,Set.of()),0,2,"")),"Demolition overlay is lost");
        check(!key.equals(BattleCardRenderer.faceKey(face,stats,0,3,"")),"Resolution is ignored");
        check(!key.equals(BattleCardRenderer.faceKey(face,stats,0,2,"different skin")),"Appearance is ignored");
        check(!key.equals(BattleCardRenderer.faceKey(new Battle.Face("a","b",1,new Battle.Art("minecraft:anvil","","rare",91)),stats,0,2,"")),"Different models share material");
        check(!key.equals(BattleCardRenderer.faceKey(null,stats,0,2,"")),"Hidden face shares permitted image");
        equal(BattleCardArt.subjectKey(art,CardDefinition.Type.ITEM,false,"",2),BattleCardArt.subjectKey(new Battle.Art("minecraft:trident","","rare",1001),CardDefinition.Type.ITEM,false,"",2));
        var anvil=new Battle.Art("minecraft:anvil","","rare",91);
        check(!BattleCardArt.subjectKey(anvil,CardDefinition.Type.SPELL,false,"",2).equals(BattleCardArt.subjectKey(new Battle.Art("minecraft:anvil","","rare",1001),CardDefinition.Type.SPELL,false,"",2)),"Seeded spell rotation is ignored");
        var holo=art.withFinish("holographic",37);
        check(!BattleCardArt.subjectKey(art,CardDefinition.Type.ITEM,false,"",2).equals(BattleCardArt.subjectKey(holo,CardDefinition.Type.ITEM,false,"",2)),"Finish staging is ignored");
        System.out.println("PASS static card assets: 300 trident/anvil/block copies share each material and model; text/numbers/crystal seed excluded, framing/visibility/pose retained");
    }
    private static Battle.Stats stats(CardDefinition.Type type,int attack,int n,boolean demolition,Set<String> tags){
        return new Battle.Stats(type,attack,n,n+10,n,n+10,false,false,0,false,n,Battle.BuildingSlot.NONE,demolition,tags,0,0);
    }
}
