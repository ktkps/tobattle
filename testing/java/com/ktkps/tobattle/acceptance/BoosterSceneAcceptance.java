package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.client.cards.CardFanScene;
import com.ktkps.tobattle.client.inspection.WorldCardInspector;
import com.ktkps.tobattle.client.inspection.WorldInteraction;
import com.ktkps.tobattle.core.BattleContent;
import static com.ktkps.tobattle.acceptance.Checks.*;

final class BoosterSceneAcceptance {
    static void advance(CardFanScene scene,int width,int height,double mx,double my,double from,double to,int fps){
        for(int i=1;i<=Math.ceil((to-from)*fps);i++)scene.update(width,height,mx,my,(long)(Math.min(to,from+i/(double)fps)*1e9));
    }
    private static org.joml.Vector3f corner(int index){return new org.joml.Vector3f((index&1)==0?-.30f:.30f,(index&2)==0?-.60f*100/144:.60f*100/144,(index&4)==0?-.002f:.002f);}
    static void run(BattleContent content){
        for(float fov:new float[]{50,70,110})for(float background:new float[]{0,.18f,.32f}){
            var projection=new org.joml.Matrix4f().setPerspective((float)Math.toRadians(fov),16/9f,.05f,100);
            var root=com.ktkps.tobattle.client.booster.BoosterWorldView.create(projection,new org.joml.Matrix4f(),new org.joml.Quaternionf(),new org.joml.Vector3f(0,0,.08f),960,540,1,1);
            for(int pitch=0;pitch<360;pitch+=20)for(int yaw=0;yaw<360;yaw+=20){
                var rotation=new org.joml.Quaternionf().rotateX((float)Math.toRadians(pitch)).rotateY((float)Math.toRadians(yaw));
                var model=com.ktkps.tobattle.client.inspection.WorldCardInspector.target(root,rotation,background);
                for(int i=0;i<8;i++){
                    var corner=new org.joml.Vector3f((i&1)==0?-.30f:.30f,(i&2)==0?-.60f*100/144:.60f*100/144,(i&4)==0?-.002f:.002f);
                    var view=model.transformPosition(corner);
                    check(view.z<-.05f,"Rotating inspector crosses the camera near plane");
                    var local=new org.joml.Matrix4f(root.pose()).invert().transformPosition(view);
                    check(local.z>background+.039f,"Rotating inspector penetrates the cards behind it");
                }
            }
        }
        for(int pixels:new int[]{720,1080,1440,2160}){
            int capture=com.ktkps.tobattle.client.inspection.WorldCardInspector.captureHeight(pixels);
            check(capture>=pixels*.60f&&capture<=2400,"Inspector print is below its actual display resolution");
        }
        for(float yaw:new float[]{0,.7f,1.5707963f,3.14f})for(float fov:new float[]{50,90,110}){
            var model=new org.joml.Matrix4f().translation(.05f,-.02f,-.9f).rotateY(yaw).scale(.65f);
            var projection=new org.joml.Matrix4f().setPerspective((float)Math.toRadians(fov),16/9f,.05f,100);
            var clip=new org.joml.Matrix4f(projection).mul(model);var inverse=new org.joml.Matrix4f(clip).invert();
            var pixel=new org.joml.Vector3f(.05f,.1f,0);clip.transformProject(pixel);float x=(pixel.x+1)*480,y=(1-pixel.y)*270;
            check(com.ktkps.tobattle.client.inspection.WorldCardInspector.hit(clip,inverse,960,540,x,y),"Inspector cannot grab a rotated card, including its profile");
            if(Math.abs(Math.cos(yaw))>.1){
                var local=com.ktkps.tobattle.client.inspection.WorldCardInspector.local(inverse,960,540,x,y);
                check(Math.abs(local.x-84)<.02f&&Math.abs(local.y-76)<.02f,"Inspector hover does not map to the printed card elements");
            }
        }
        for(float yaw:new float[]{0,.7f,1.5707963f,3.14f}){
            var model=WorldCardInspector.guiModel(960,540,new org.joml.Quaternionf().rotateY(yaw));
            var clip=new org.joml.Matrix4f().setOrtho(0,960,540,0,-4096,4096).mul(model);
            var inverse=new org.joml.Matrix4f(clip).invert();
            var point=clip.transformProject(new org.joml.Vector3f(.05f,.1f,0));
            float x=(point.x+1)*480,y=(1-point.y)*270;
            check(WorldCardInspector.hit(clip,inverse,960,540,x,y),"Workspace inspector misses the rotating card");
            if(Math.abs(Math.cos(yaw))>.1){
                var local=WorldCardInspector.local(inverse,960,540,x,y);
                check(Math.abs(local.x-84)<.02f&&Math.abs(local.y-76)<.02f,"Workspace inspector tooltip misses the printed card");
            }
        }
        var cameraWithoutHandDraw=new org.joml.Quaternionf().rotateY(.77f).rotateX(-.3f);
        var neutralView=new org.joml.Matrix4f().rotation(new org.joml.Quaternionf(cameraWithoutHandDraw).conjugate());
        for(boolean right:new boolean[]{true,false}){
            var anchor=WorldInteraction.handAnchor(neutralView,cameraWithoutHandDraw,right).getTranslation(new org.joml.Vector3f());
            check(anchor.isFinite()&&anchor.z<-.05f&&(right?anchor.x>0:anchor.x<0),"Missing hand render cannot place the inspection on the selected side");
        }
        for(float yaw:new float[]{0,.7f,1.57f,3.14f}){
            var camera=new org.joml.Quaternionf().rotateY(yaw).rotateX(-.3f);
            var local=new org.joml.Matrix3f().rotateX(.12f).rotateY(.2f);
            var world=com.ktkps.tobattle.client.booster.BoosterWorldView.worldNormal(camera,local).transform(new org.joml.Vector3f(0,0,1));
            var expected=new org.joml.Vector3f(0,0,1).mul(local).rotate(camera);
            check(world.distance(expected)<.00001f,"Floating card normals are not in world lighting coordinates");
        }
        for(float side:new float[]{-1,1})for(float fov:new float[]{50,70,110}){
            var projection=new org.joml.Matrix4f().setPerspective((float)Math.toRadians(fov),16/9f,.05f,100);
            var handProjection=new org.joml.Matrix4f().setPerspective((float)Math.toRadians(70),16/9f,.05f,100);
            var actualHand=new org.joml.Matrix4f().translation(side*.48f,-.32f,-.72f).rotateXYZ(.15f,side*.7f,.12f).scale(.55f);
            var clip=new org.joml.Matrix4f(handProjection).mul(actualHand);
            var target=new org.joml.Matrix4f(projection).invert().mul(clip);
            var floating=new org.joml.Matrix4f().translation(0,0,-.9f).rotateY(2.2f).scale(.8f);
            var sourceItem=new org.joml.Matrix4f().translation(0,.0625f,0).rotateY(side*.25f).scale(.75f);
            var targetItem=new org.joml.Matrix4f().translation(0,.0625f,0).rotateY(side*.25f).scale(.8f);
            var arm=new org.joml.Matrix4f(actualHand).mul(new org.joml.Matrix4f(sourceItem).invert());
            var converted=com.ktkps.tobattle.client.inspection.WorldInteraction.retargetHand(projection,clip,sourceItem,targetItem);
            check(new org.joml.Matrix4f(projection).mul(converted).equals(new org.joml.Matrix4f(handProjection).mul(arm).mul(targetItem),.00001f),"Booster-to-deck return retains the wrong item scale");
            var stack=com.ktkps.tobattle.client.booster.BoosterReveal.collectionModel(floating,converted,1f/540,540,40,.70f);
            check(stack.equals(converted,.00001f),"Collected deck does not finish exactly at its real hand model");
            var near=com.ktkps.tobattle.client.booster.BoosterReveal.collectionModel(floating,converted,1f/540,540,40,.69999f);
            check(near.equals(converted,.0002f),"Collected deck snaps at the handoff");
            var returned=com.ktkps.tobattle.client.booster.BoosterWorldView.blend(floating,target,1);
            check(new org.joml.Matrix4f(projection).mul(returned).equals(clip,.00001f),"Return does not match the real hand projection and scale");
            check(com.ktkps.tobattle.client.booster.BoosterWorldView.blend(floating,target,.99999f).equals(target,.0002f),"Hand handoff snaps at the end of the return");
            for(float t:new float[]{.1f,.5f,.9f}){
                var scale=com.ktkps.tobattle.client.booster.BoosterWorldView.blend(floating,target,t).getScale(new org.joml.Vector3f());
                check(scale.x>=Math.min(.8f,target.getScale(new org.joml.Vector3f()).x)-.001f,"Returning pack shrinks below its held size");
            }
        }
        for(int[] size:new int[][]{{320,240},{960,540},{1920,1080}})for(float fov:new float[]{50,70,110})for(float age:new float[]{0,.16f,.32f,2}){
            var projection=new org.joml.Matrix4f().setPerspective((float)Math.toRadians(fov),size[0]/(float)size[1],.05f,100);
            var camera=new org.joml.Quaternionf().rotateY(.7f).rotateX(-.25f);
            var view=new org.joml.Matrix4f().rotation(new org.joml.Quaternionf(camera).conjugate());
            var plane=com.ktkps.tobattle.client.booster.BoosterWorldView.create(projection,view,camera,new org.joml.Vector3f(.04f,-.02f,.01f),size[0],size[1],age,1);
            for(float[] point:new float[][]{{size[0]*.3f,size[1]*.4f},{size[0]*.5f,size[1]*.5f},{size[0]*.7f,size[1]*.6f}}){
                var clip=new org.joml.Vector3f((point[0]-size[0]*.5f)*plane.unit(),(size[1]*.5f-point[1])*plane.unit(),0);
                new org.joml.Matrix4f(projection).mul(plane.pose()).transformProject(clip);
                var cursor=plane.cursor((clip.x+1)*size[0]*.5f,(1-clip.y)*size[1]*.5f);
                check(Math.abs(cursor.x-point[0])<.05f&&Math.abs(cursor.y-point[1])<.05f,"World cursor misses its card during movement/FOV changes");
            }
        }
        var receipt=BoosterAcceptance.receipt(content,5,false);
        var scene=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(receipt,0);var first=scene.cards().getFirst();
        equal(CardFanScene.EventKind.OPEN,scene.takeEvents().getFirst().kind());
        scene.update(960,540,-100,-100,0);
        check(!first.dealt(),"Card appears before its deal event");check(!scene.ready(0),"Unopened cards are ready");
        advance(scene,960,540,-100,-100,0,1.8,60);
        check(scene.layoutReady(1_800_000_000L),"Deal never settles");
        check(scene.cards().getFirst()==first&&first.id().equals(receipt.cards().getFirst().copy().id()),"Deal substitutes another visual identity");
        var pose=first.pose();scene.update(960,540,-100,-100,1_800_000_000L);equal(pose,first.pose());
        advance(scene,960,540,pose.x(),pose.y(),1.8,2.2,60);
        check(first.pose().width()>pose.width()*1.08,"Hover does not lift/enlarge the card");
        check(first.pose().y()<pose.y()-5,"Hover does not raise the card");
        advance(scene,960,540,first.pose().x()+first.pose().width()*.3,first.pose().y()-first.pose().height()*.3,2.2,2.4,60);
        check(Math.abs(first.pose().tiltX())>2&&Math.abs(first.pose().tiltY())>3,"Card does not follow cursor tilt");
        var clicked=first.pose();equal(CardFanScene.Click.TURN,scene.click(clicked.x(),clicked.y(),2_400_000_000L));
        scene.update(960,540,clicked.x(),clicked.y(),2_570_000_000L);
        check(!scene.faceUp(first,2_570_000_000L)&&scene.latestFace(2_570_000_000L)==null,"Face/rarity leaks before the edge-on switch");
        check(first.pose().printWidth()<first.pose().width()*.08,"Flip does not pinch near the edge");
        scene.update(960,540,clicked.x(),clicked.y(),2_610_000_000L);check(scene.faceUp(first,2_610_000_000L),"Flip never exposes the face");
        check(scene.cards().getFirst()==first,"Flip swaps the card instance");
        advance(scene,960,540,-100,-100,2.61,3.2,60);
        check(!scene.ready(3_200_000_000L),"Scene closes with unrevealed cards");
        for(var card:scene.cards())if(card!=first){var p=card.pose();equal(CardFanScene.Click.TURN,scene.click(p.x(),p.y(),3_200_000_000L));}
        scene.update(960,540,-100,-100,3_700_000_000L);check(scene.ready(3_700_000_000L),"Scene cannot finish after all flips");
        equal(CardFanScene.Click.INSPECT,scene.click(first.pose().x(),first.pose().y(),3_700_000_000L));
        equal(CardFanScene.Click.NONE,scene.click(480,507,3_700_000_000L));
        advance(scene,960,540,-100,-100,3.7,20,60);
        equal(CardFanScene.Click.INSPECT,scene.click(first.pose().x(),first.pose().y(),20_000_000_000L));
        check(scene.cards().getFirst()==first,"Inspection substitutes the received copy");
        var deck=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(BoosterAcceptance.receipt(content,20,true),0);advance(deck,960,540,-100,-100,0,1.8,60);
        check(deck.ready(1_800_000_000L),"A fixed deck incorrectly requires flips");
        deck.interactive(false);
        var blocked=deck.focused().pose();deck.update(960,540,blocked.x(),blocked.y(),1_900_000_000L);
        equal(-1,deck.hovered());equal(null,deck.cardAt(blocked.x(),blocked.y()));
        check(deck.containsSurface(blocked.x(),blocked.y()),"Hover lock also disabled geometric drop targeting");
        equal(CardFanScene.Click.NONE,deck.click(blocked.x(),blocked.y(),1_900_000_000L));
        check(!deck.browse(1,1_900_000_000L),"Background fan scrolls through an inspector");
        deck.interactive(true);
        var reconciled=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(BoosterAcceptance.receipt(content,20,true),0);
        advance(reconciled,960,540,-100,-100,0,2,60);var persistent=reconciled.cards().get(5);
        var updated=new java.util.ArrayList<>(reconciled.cards().stream().skip(1).map(c->new CardFanScene.Print(c.id(),c.face(),c.stats())).toList());
        updated.add(new CardFanScene.Print(java.util.UUID.randomUUID(),persistent.face(),persistent.stats()));reconciled.reconcile(updated);
        check(reconciled.cards().contains(persistent),"Confirmed composition refresh replaces a surviving fan body");equal(20,reconciled.cards().size());
        var conveyor=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(BoosterAcceptance.receipt(content,30,true),0);advance(conveyor,960,540,-100,-100,0,2,60);
        float initialX=conveyor.cards().get(8).pose().x();check(conveyor.browse(1,2_000_000_000L),"Downward wheel cannot advance");
        advance(conveyor,960,540,-100,-100,2,2.15,60);check(conveyor.cards().get(8).pose().x()<initialX,"Downward wheel does not move cards from right to left");
        advance(conveyor,960,540,-100,-100,2.15,3,60);float forwardX=conveyor.cards().get(8).pose().x();
        check(conveyor.browse(-1,3_000_000_000L),"Upward wheel cannot reverse");advance(conveyor,960,540,-100,-100,3,3.15,60);
        check(conveyor.cards().get(8).pose().x()>forwardX,"Upward wheel does not move cards from left to right");
        // Check actual rendered corners throughout hover entry and tilt at several FOVs.
        for(int viewportHeight:new int[]{240,540,1080})for(float fov:new float[]{50,70,110}){
            int viewportWidth=viewportHeight*16/9;
            var hoverScene=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(BoosterAcceptance.receipt(content,20,true),0);
            advance(hoverScene,viewportWidth,viewportHeight,-100,-100,0,2,60);
            float unit=2*.9f*(float)Math.tan(Math.toRadians(fov)*.5)/viewportHeight;
            double time=2;
            for(int index=0;index<9;index++){
                var target=hoverScene.cards().get(index).pose();
                double mx=target.x()+target.width()*.28,my=target.y()-target.height()*.28;
                for(int tick=1;tick<=24;tick++){
                    time+=1d/60;hoverScene.update(viewportWidth,viewportHeight,mx,my,(long)(time*1e9));hoverScene.resolveDepths(unit);
                    if(hoverScene.hovered()<0)continue;
                    var selected=hoverScene.cards().get(hoverScene.hovered());
                    float selectedBack=Float.MAX_VALUE;
                    var selectedModel=com.ktkps.tobattle.client.booster.BoosterReveal.cardModel(new org.joml.Matrix4f(),selected,unit,viewportWidth,viewportHeight,hoverScene.depth(selected));
                    for(int corner=0;corner<8;corner++)selectedBack=Math.min(selectedBack,selectedModel.transformPosition(corner(corner)).z);
                    for(var other:hoverScene.drawable())if(other!=selected){
                        var model=com.ktkps.tobattle.client.booster.BoosterReveal.cardModel(new org.joml.Matrix4f(),other,unit,viewportWidth,viewportHeight,hoverScene.depth(other));
                        for(int corner=0;corner<8;corner++)check(model.transformPosition(corner(corner)).z<selectedBack,"Tilted hover card penetrates another card at FOV "+fov);
                    }
                }
            }
        }
        var large=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(BoosterAcceptance.receipt(content,100,false),0);advance(large,640,480,-100,-100,0,2,60);
        var identity=large.cards().getFirst();var beforeBrowse=identity.pose();
        check(large.browse(1,2_000_000_000L),"Large pack cannot be browsed");equal(beforeBrowse,identity.pose());
        check(large.stacked()&&large.focus()==1&&large.visible().size()<=11&&large.hiddenCount()+large.visible().size()==100,"Large pack is not one persistent physical stack");
        check(large.browse(1000,2_000_000_000L)&&large.focus()==91,"Cannot reach the final card");
        advance(large,640,480,-100,-100,2,3.2,60);check(large.browse(-1000,3_200_000_000L),"Cannot return to the first copy");
        check(large.cards().getFirst()==identity,"Browsing substitutes received copies");
        check(deck.stacked()&&deck.browse(100,1_800_000_000L)&&deck.focus()==11,"Fixed deck still behaves as pages");
        advance(deck,960,540,-100,-100,1.8,4,60);var top=deck.focused();
        equal(CardFanScene.Click.INSPECT,deck.click(top.pose().x(),top.pose().y(),4_000_000_000L));
        for(int count:new int[]{20,100,200}){
            var stack=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(BoosterAcceptance.receipt(content,count,true),0);advance(stack,960,540,-100,-100,0,2,60);
            var expected=stack.cards().stream().map(CardFanScene.Card::id).toList();
            for(int i=0;i<=count-9;i++){
                equal(stack.hiddenCount(),stack.hiddenLeft()+stack.hiddenRight());
                check(stack.visible().size()>=9,"Expanded fan lost its visible cards");
                var drawn=stack.drawable();
                check(drawn.stream().map(CardFanScene.Card::id).distinct().count()==drawn.size(),"A card is drawn twice in stock and fan");
                check(drawn.size()<=stack.visible().size()+6,"Stock rendering scales with the entire deck");
                for(boolean left:new boolean[]{true,false})for(var surface:stack.stock(left)){
                    check(stack.cards().get(surface.index())==surface,"Stock substitutes another card identity");
                    check(stack.faceUp(surface,(long)((2+i*.5)*1e9)),"Deck stock loses its revealed face");
                    check(stack.cardAt(surface.pose().x(),surface.pose().y())==null,"Folded stock intercepts fan input");
                    for(var expanded:stack.visible())if(Math.abs(expanded.index()-stack.fanOffset()-4)<=4){
                        float unit=2*.9f*(float)Math.tan(Math.toRadians(110)*.5)/540;
                        var stockModel=com.ktkps.tobattle.client.booster.BoosterReveal.cardModel(new org.joml.Matrix4f(),surface,unit,960,540,stack.depth(surface));
                        var fanModel=com.ktkps.tobattle.client.booster.BoosterReveal.cardModel(new org.joml.Matrix4f(),expanded,unit,960,540,stack.depth(expanded));
                        float stockFront=-Float.MAX_VALUE,fanBack=Float.MAX_VALUE;
                        for(int corner=0;corner<8;corner++){
                            var point=new org.joml.Vector3f((corner&1)==0?-.30f:.30f,(corner&2)==0?-.417f:.417f,(corner&4)==0?-.002f:.002f);
                            stockFront=Math.max(stockFront,stockModel.transformPosition(new org.joml.Vector3f(point)).z);
                            fanBack=Math.min(fanBack,fanModel.transformPosition(point).z);
                        }
                        check(stockFront<fanBack,"Stock geometry crosses in front of expanded cards");
                    }
                }
                equal(i,stack.focus());check(stack.visible().contains(stack.focused())&&stack.visible().size()<=18,"Focused copy is lost while browsing a large deck");
                if(i<count-9){
                    long now=(long)((2+i*.5)*1e9);var unchanged=stack.cards().get(i).pose();
                    check(stack.browse(1,now),"Continuous fan cannot advance");equal(unchanged,stack.cards().get(i).pose());
                    advance(stack,960,540,-100,-100,2+i*.5,2+(i+1)*.5,60);
                    check(stack.fanOffset()>i,"Wheel input did not move fan on its first step");
                }
            }
            equal(expected,stack.cards().stream().map(CardFanScene.Card::id).toList());
        }
        for(var pickup:java.util.List.of(scene,deck,large)){
            pickup.collect(30_000_000_000L);pickup.update(960,540,-100,-100,30_330_000_000L);
            check(pickup.visible().stream().map(pickup::depth).distinct().count()==pickup.visible().size(),"Collected cards share the same depth and flicker");
            float sum=0;for(var card:pickup.cards()){sum+=card.pose().x();check(Math.abs(card.pose().angle())<.01,"Collection does not square the stack");}
            check(Math.abs(sum/pickup.cards().size()-480)<6,"Collection is biased toward the right hand");
            float w=pickup.focused().pose().width();pickup.update(960,540,-100,-100,30_690_000_000L);
            for(var card:pickup.cards())check(Math.abs(card.pose().y()-270)<.01,"Gathered stack drifts away before its hand transform");
            check(Math.abs(w-pickup.focused().pose().width())<.01,"Collected stack shrinks toward a hand");
            check(!pickup.collected(30_690_000_000L)&&pickup.collected(30_710_000_000L),"Receipt finishes before the hand flight completes");
        }
        for(int viewport:new int[]{320,640,1280})for(int count:new int[]{1,5,8}){
            var fit=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(BoosterAcceptance.receipt(content,count,false),0);advance(fit,viewport,480,-100,-100,0,2,60);
            for(var card:fit.visible()){var p=card.pose();check(p.x()-p.width()*.56>0&&p.x()+p.width()*.56<viewport,"Settled card extends past screen");}
        }
        for(int height:new int[]{240,270,360,540,1080})for(int count:new int[]{1,5,8}){
            int width=height*16/9;
            var fit=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(BoosterAcceptance.receipt(content,count,false),0);advance(fit,width,height,-100,-100,0,2,60);
            for(var card:fit.visible()){
                var p=card.pose();check(p.height()<height*.32,"Cards overwhelm the viewport");
                var accent=com.ktkps.tobattle.client.booster.BoosterRevealAccent.geometry(p,"legendary",-.01f,0);
                check(accent.isEmpty(),"Rarity accent appears before face reveal");
                int previous=0;
                for(String rarity:new String[]{"common","rare","mythic","legendary"}){
                    var quads=com.ktkps.tobattle.client.booster.BoosterRevealAccent.geometry(p,rarity,.12f,0);
                    check(quads.size()>=previous,"Rarity does not increase reveal accents");previous=quads.size();
                    for(var quad:quads)for(float value:quad.xy())check(Float.isFinite(value),"Invalid reveal geometry");
                    check(com.ktkps.tobattle.client.booster.BoosterRevealAccent.geometry(p,rarity,2,0).isEmpty(),"Reveal accent never expires");
                }
            }
        }
        var slow=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(receipt,0);var fast=com.ktkps.tobattle.client.booster.BoosterReveal.createScene(receipt,0);
        advance(slow,960,540,-100,-100,0,2,30);advance(fast,960,540,-100,-100,0,2,144);
        for(int i=0;i<5;i++)check(Math.abs(slow.cards().get(i).pose().x()-fast.cards().get(i).pose().x())<.1,"Spring depends on frame rate");
    }
}
