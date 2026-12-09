package com.ktkps.tobattle.client.cards;

import com.ktkps.tobattle.core.Battle;
import java.util.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;


/** One lifetime per received copy: deal, settle, hover and turn share the same spring body. */
public final class CardFanScene {
    private static final float ASPECT=200f/144,FLIP_SECONDS=.38f;
    private final boolean deck;
    public record Print(UUID id,Battle.Face face,Battle.Stats stats){public Print{Objects.requireNonNull(id);Objects.requireNonNull(face);}}
    private List<Card> cards;
    private final ArrayDeque<Event> events=new ArrayDeque<>();
    private final long started;
    private long frame,collectingAt;
    private int width,height,focus,hovered=-1;
    private boolean initialized;
    private boolean interactive=true;
    public void interactive(boolean value){interactive=value;if(!value)hovered=-1;}
    private float travel,worldUnit;
    public enum EventKind { OPEN,DEAL,HOVER,TURN_START,TURN,BROWSE }
    public record Event(EventKind kind,int index){}
    public enum Click { NONE,TURN,INSPECT }
    public record Pose(float x,float y,float width,float height,float printWidth,float angle,float tiltX,float tiltY,float lift){}
    public static final class Card {
        private Print print;
        private int index;
        private final float phase;
        private final Spring x=new Spring(),y=new Spring(),size=new Spring(),roll=new Spring(),hover=new Spring(),tiltX=new Spring(),tiltY=new Spring();
        private long turnedAt=Long.MIN_VALUE;
        private boolean dealt,turnSent,inFan;
        private float tap,resolvedDepth;
        private Pose pose=new Pose(0,0,1,ASPECT,1,0,0,0,0);
        private Pose collectFrom;
        private Card(Print print,int index){this.print=print;this.index=index;phase=(print.id().getLeastSignificantBits()&65535)/65535f*6.283185f;}
        public UUID id(){return print.id();}
        public Battle.Face face(){return print.face();}
        public Battle.Stats stats(){return print.stats();}
        public int index(){return index;}
        public Pose pose(){return pose;}
        public boolean dealt(){return dealt;}
    }
    /** Exact damped oscillator step: stable at different refresh rates, with a small overshoot. */
    private static final class Spring {
        float value,velocity;
        void set(float value){this.value=value;velocity=0;}
        void step(float target,float dt){
            float damping=17,frequency=25,omega=(float)Math.sqrt(frequency*frequency-damping*damping);
            float e=value-target,c=(float)Math.cos(omega*dt),s=(float)Math.sin(omega*dt),decay=(float)Math.exp(-damping*dt);
            value=target+decay*(e*c+(velocity+damping*e)/omega*s);
            velocity=decay*(velocity*c-(damping*velocity+frequency*frequency*e)/omega*s);
        }
    }
    public CardFanScene(List<Print> prints,boolean deck,long now){
        if(prints.isEmpty()||prints.stream().map(Print::id).distinct().count()!=prints.size())throw new IllegalArgumentException("Empty or duplicate fan identities");
        this.deck=deck;started=frame=now;
        var list=new ArrayList<Card>();for(int i=0;i<prints.size();i++)list.add(new Card(prints.get(i),i));cards=List.copyOf(list);
        events.add(new Event(EventKind.OPEN,-1));
    }

    public void reconcile(List<Print> prints){
        if(prints.isEmpty()||prints.stream().map(Print::id).distinct().count()!=prints.size())throw new IllegalArgumentException("Invalid fan identities");
        var existing=new HashMap<UUID,Card>();for(var card:cards)existing.put(card.id(),card);
        var next=new ArrayList<Card>();int index=0;for(var print:prints){var card=existing.get(print.id());if(card==null){card=new Card(print,index);card.x.set(width*.5f);card.y.set(height*.47f);card.size.set(baseWidth());card.inFan=true;}card.index=index++;card.print=print;next.add(card);}
        cards=List.copyOf(next);focus=Math.min(focus,Math.max(0,cards.size()-9));travel=Math.min(travel,Math.max(0,cards.size()-9));hovered=-1;
    }
    public List<Card> cards(){return cards;}
    public boolean stacked(){return deck||cards.size()>8;}
    public int focus(){return focus;}
    public float fanOffset(){return travel;}
    public List<Card> visible(){return stacked()?cards.stream().filter(c->c.inFan).toList():cards;}
    public int hiddenLeft(){return stacked()?(int)cards.stream().filter(c->!c.inFan&&c.index<travel).count():0;}
    public int hiddenRight(){return stacked()?cards.size()-visible().size()-hiddenLeft():0;}
    /** Stock surfaces are actual received cards, nearest to the fan first. Never a back-only proxy. */
    public List<Card> stock(boolean left){
        if(!stacked()||collecting())return List.of();
        return cards.stream().filter(c->!c.inFan&&(c.index<travel)==left)
            .sorted(left?Comparator.comparingInt(Card::index).reversed():Comparator.comparingInt(Card::index)).limit(3).toList();
    }
    private List<Card> surfaces(){
        var result=new ArrayList<>(visible());result.addAll(stock(true));result.addAll(stock(false));return result;
    }
    public List<Card> drawable(){
        var result=surfaces();
        result.sort(Comparator.comparingDouble(this::depth));return result;
    }
    private float center(){return travel+(Math.min(9,cards.size())-1)*.5f;}
    private float baseWidth(){return Math.min(132,Math.min(height*.32f/ASPECT,width*.105f));}
    private boolean selectable(Card card){return !stacked()||Math.abs(card.index-center())<=4.05f;}
    public int hiddenCount(){return cards.size()-visible().size();}
    public Card focused(){return cards.get(Math.min(cards.size()-1,(int)travel+4));}
    public float depth(Card card){return card.resolvedDepth;}
    private float restingDepth(Card card){
        if(collectingAt!=0)return .06f-(cards.size()-1-card.index)*.002f;
        // Follow the actual spring position, not the wheel target: depth cannot jump ahead of motion.
        float distance=Math.abs(card.x.value-width*.5f)/Math.max(1,baseWidth()*.68f);
        float stockLayer=Math.min(8,Math.max(0,Math.abs(card.index-center())-5.5f));
        return (stacked()?.065f-Math.min(5.5f,distance)*.027f-ease((distance-4)/1.5f)*.075f-stockLayer*.002f:0)+(hovered==card.index?.035f:0);
    }
    /** Resolve the entire rotated stock volume, using the same world scale as rendering. */
    public void resolveDepths(float unit){
        worldUnit=unit;
        var ordered=surfaces();
        ordered.sort(Comparator.comparingInt((Card c)->c.index==hovered?1:0).thenComparingDouble(this::restingDepth));
        var placed=new ArrayList<Card>();var bounds=new ArrayList<float[]>();
        for(var card:ordered){
            var extent=extent(card.pose);float z=restingDepth(card);
            if(!collecting())for(int i=0;i<placed.size();i++){
                var other=placed.get(i);var e=bounds.get(i);
                boolean overlap=Math.abs(card.pose.x-other.pose.x)<extent[0]+e[0]+2&&Math.abs(card.pose.y-other.pose.y)<extent[1]+e[1]+2;
                if(overlap||card.index==hovered)z=Math.max(z,other.resolvedDepth+(e[2]+extent[2]+1.5f)*unit);
            }
            card.resolvedDepth=z;placed.add(card);bounds.add(extent);
        }
    }
    private static float[] extent(Pose p){
        var rotation=new Quaternionf().rotateZ((float)Math.toRadians(-p.angle)).rotateX((float)Math.toRadians(-p.tiltX)).rotateY((float)Math.toRadians(p.tiltY));
        var x=new Vector3f(p.printWidth*.5f,0,0).rotate(rotation);
        var y=new Vector3f(0,p.width*ASPECT*.5f,0).rotate(rotation);
        var z=new Vector3f(0,0,p.width/.60f*.002f).rotate(rotation);
        return new float[]{Math.abs(x.x)+Math.abs(y.x)+Math.abs(z.x),Math.abs(x.y)+Math.abs(y.y)+Math.abs(z.y),Math.abs(x.z)+Math.abs(y.z)+Math.abs(z.z)};
    }
    public int hovered(){return hovered;}
    public double seconds(long now){return Math.max(0,(now-started)/1e9);}
    private float delay(int index){return .23f+(stacked()?Math.min(index,4)*.035f:index*.075f);}
    public boolean layoutReady(long now){return initialized&&seconds(now)>delay(cards.size()-1)+.48;}
    public boolean faceUp(Card card,long now){return deck||card.turnedAt!=Long.MIN_VALUE&&(now-card.turnedAt)>=190_000_000L;}
    public boolean turning(Card card,long now){return card.turnedAt!=Long.MIN_VALUE&&(now-card.turnedAt)<380_000_000L;}
    public float revealAge(Card card,long now){return card.turnedAt==Long.MIN_VALUE?-1:(now-card.turnedAt)/1e9f-FLIP_SECONDS*.5f;}
    public Card latestFace(long now){Card latest=null;for(var card:cards)if(card.turnedAt!=Long.MIN_VALUE&&faceUp(card,now)&&(latest==null||card.turnedAt>latest.turnedAt))latest=card;return latest;}
    public boolean ready(long now){
        if(!layoutReady(now))return false;
        if(deck)return true;
        for(var card:cards)if(!faceUp(card,now)||turning(card,now))return false;return true;
    }
    public Card cardAt(double x,double y){if(!interactive)return null;int index=hit(x,y);return index<0?null:cards.get(index);}
    /** Drop targeting is geometric; freezing hover while carrying another card must not disable it. */
    public boolean containsSurface(double x,double y){for(var card:drawable())if(contains(card,x,y))return true;return false;}
    /** Index in the remaining deck, after removing the cards carried by this gesture. */
    public int insertionIndex(double x,double y,Set<UUID> moving){
        var available=drawable().stream().filter(c->!moving.contains(c.id())).toList();
        var anchor=available.stream().min(Comparator.comparingDouble((Card c)->Math.abs(c.pose.x-x)).thenComparingDouble(c->-depth(c))).orElse(null);
        if(anchor==null)return 0;
        int boundary=anchor.index+(x>=anchor.pose.x?1:0);
        return (int)cards.stream().filter(c->c.index<boundary&&!moving.contains(c.id())).count();
    }
    public void collect(long now){if(collectingAt!=0)return;var shown=drawable();if(stacked())for(var card:cards)card.inFan=shown.contains(card)||card.index==cards.size()-1;collectingAt=now;hovered=-1;for(var card:cards)card.collectFrom=card.pose;}
    public float collectionAge(long now){return collectingAt==0?-1:Math.max(0,(now-collectingAt)/1e9f);}
    public boolean collecting(){return collectingAt!=0;}
    public boolean collected(long now){return collectingAt!=0&&now-collectingAt>=700_000_000L;}
    private void collectPoses(long now){
        float time=(now-collectingAt)/1e9f;
        for(var card:cards){
            var from=card.collectFrom;float join=ease((time-Math.min(card.index,8)*.008f)/.24f);
            float w=Math.min(120,height*.21f);
            float x=from.x+(width*.5f-from.x)*join,y=from.y+(height*.50f-from.y)*join;
            float size=from.width+(w-from.width)*join;
            card.pose=new Pose(x,y,size,size*ASPECT,from.printWidth+(size-from.printWidth)*join,from.angle*(1-join),from.tiltX*(1-join),from.tiltY*(1-join),0);
        }
    }
    public void update(int width,int height,double mouseX,double mouseY,long now){
        now=Math.max(now,frame);float dt=Math.min(.1f,(now-frame)/1e9f);frame=now;this.width=width;this.height=height;
        if(!initialized){initializeBodies();initialized=true;}
        if(collectingAt!=0){collectPoses(now);resolveDepths(worldUnit>0?worldUnit:1f/height);return;}
        if(stacked())travel+=Math.clamp(focus-travel,-dt*9,dt*9);
        int previous=hovered;hovered=interactive&&layoutReady(now)?hit(mouseX,mouseY):-1;
        if(hovered>=0&&hovered!=previous){var card=cards.get(hovered);card.tap=.06f;events.add(new Event(EventKind.HOVER,hovered));}
        for(var card:cards)if(!card.turnSent&&card.turnedAt!=Long.MIN_VALUE&&faceUp(card,now)){
            card.turnSent=true;card.tap+=.025f+(switch(card.face().art().frame()){case "rare"->1;case "mythic"->2;case "legendary"->3;default->0;})*.025f;events.add(new Event(EventKind.TURN,card.index));
        }
        for(int local=0;local<cards.size();local++){
            var card=cards.get(local);boolean born=seconds(now)>=delay(local);
            if(born&&!card.dealt){card.dealt=true;if(!stacked()||local==0)events.add(new Event(EventKind.DEAL,card.index));}
            float[] target=target(local);
            if(born){card.x.step(target[0],dt);card.y.step(target[1],dt);card.size.step(target[2],dt);card.roll.step(target[3],dt);}
            if(stacked()){
                boolean crossing=local>=Math.floor(travel)-2&&local<=Math.ceil(travel)+10;
                if(crossing)card.inFan=true;
                else if(Math.abs(card.x.value-target[0])<.5f&&Math.abs(card.y.value-target[1])<.5f)card.inFan=false;
            }
            boolean over=hovered==card.index;
            card.hover.step(over?1:0,dt);
            float mx=Math.clamp(((float)mouseX-card.x.value)/Math.max(1,card.size.value)*2,-1,1),my=Math.clamp(((float)mouseY-card.y.value)/Math.max(1,card.size.value*ASPECT)*2,-1,1);
            float time=(float)seconds(now),h=card.hover.value;
            float spread=stacked()?1-ease((Math.abs(card.x.value-width*.5f)/Math.max(1,baseWidth()*.68f)-4)/1.5f):1;
            card.tiltX.step(over?-my*9:(float)Math.sin(time*1.25f+card.phase)*1.3f*spread,dt);
            card.tiltY.step(over?mx*12:(float)Math.cos(time*1.1f+card.phase)*1.8f*spread,dt);
            card.tap*=(float)Math.exp(-dt*13);
            float flip=flipScale(card,now),s=1+h*.13f+card.tap;
            float w=Math.max(1,card.size.value*s),bob=(float)Math.sin(time*1.55f+card.phase)*.7f*spread;
            float impulse=card.turnedAt==Long.MIN_VALUE?0:(float)(Math.sin((now-card.turnedAt)/1e9*32)*Math.exp(-(now-card.turnedAt)/1e9*9))*3;
            float roll=card.roll.value+Math.clamp(-card.x.velocity*.015f,-8,8)+(float)Math.sin(time*.9f+card.phase)*.45f*spread+impulse;
            card.pose=new Pose(card.x.value,card.y.value-h*12+bob,w,w*ASPECT*(1+(1-flip)*.035f),Math.max(.012f,flip)*w,roll,card.tiltX.value,card.tiltY.value,Math.max(0,h)*10+card.tap*45);
        }
        resolveDepths(worldUnit>0?worldUnit:1f/height);
    }
    private void initializeBodies(){
        int local=0;for(var card:cards){
            float source=Math.min(Math.min(width,height)*.22f,target(local)[2]*1.18f);int offset=stacked()?Math.min(local,4):local;
            card.x.set(width*.5f+offset*.8f);card.y.set(height*.30f+offset*.7f);card.y.velocity=-height*.65f;card.size.set(source);card.roll.set(-9+offset*1.8f);
            card.inFan=!stacked()||local<=10;card.hover.set(0);card.tiltX.set(0);card.tiltY.set(0);card.dealt=false;card.tap=0;local++;
        }
    }
    private float[] target(int index){
        if(!stacked())return slot(index,cards.size(),width,height);
        float center=center();
        float relative=Math.clamp(index-center,-5.5f,5.5f),distance=Math.abs(relative),fold=ease((distance-4)/1.5f);
        float base=baseWidth(),w=base*(1-Math.min(distance,4)*.055f);
        float layer=Math.min(8,Math.max(0,Math.abs(index-center)-5.5f));
        return new float[]{width*.5f+relative*base*.68f+Math.signum(relative)*layer*.6f,height*.47f+base*(distance*distance*.018f*(1-fold)+.65f*fold)+layer*.8f,w,relative*4*(1-fold)};
    }
    private float flipScale(Card card,long now){
        if(card.turnedAt==Long.MIN_VALUE)return 1;
        float t=Math.clamp((now-card.turnedAt)/1e9f/FLIP_SECONDS,0,1);
        if(t<.5f)return 1-ease(t*2);
        float u=(t-.5f)*2,v=u-1;
        return 1+2.1f*v*v*v+1.1f*v*v;
    }
    private static float[] slot(int index,int count,int width,int height){
        int rows=count>5?2:1,columns=(count+rows-1)/rows,row=index/columns,column=index%columns;
        int inRow=Math.min(columns,count-row*columns);
        float gap=Math.max(6,width*.012f),heightLimit=height*(rows==1?.29f:.24f);
        float w=Math.max(1,Math.min(132,Math.min(heightLimit/ASPECT,Math.min((width*.82f-gap*(columns-1))/columns,(height-120f)/(rows*ASPECT+(rows-1)*.16f)))));
        float norm=inRow==1?0:(column-(inRow-1)*.5f)/Math.max(1,(inRow-1)*.5f);
        return new float[]{width*.5f+(column-(inRow-1)*.5f)*(w+gap),height*.49f+(row-(rows-1)*.5f)*(w*ASPECT+gap)+norm*norm*3,w,norm*3};
    }
    private int hit(double mx,double my){
        if(hovered>=0&&selectable(cards.get(hovered))&&contains(cards.get(hovered),mx,my))return hovered;
        if(stacked()){for(var card:visible().stream().sorted(java.util.Comparator.comparingDouble((Card c)->depth(c)).reversed()).toList())if(selectable(card)&&contains(card,mx,my))return card.index;return -1;}
        var visible=visible();for(int i=visible.size()-1;i>=0;i--)if(contains(visible.get(i),mx,my))return visible.get(i).index;return -1;
    }
    private static boolean contains(Card card,double mx,double my){
        if(!card.dealt)return false;var p=card.pose;
        var q=new Quaternionf().rotateZ((float)Math.toRadians(p.angle)).rotateX((float)Math.toRadians(p.tiltX)).rotateY((float)Math.toRadians(p.tiltY));
        var x=new Vector3f(1,0,0).rotate(q);var y=new Vector3f(0,1,0).rotate(q);
        float det=x.x*y.y-y.x*x.y;if(Math.abs(det)<.01f)return false;
        double dx=mx-p.x,dy=my-p.y,u=(y.y*dx-y.x*dy)/det,v=(-x.y*dx+x.x*dy)/det;
        return Math.abs(u)<=p.width*.5f&&Math.abs(v)<=p.height*.5f;
    }
    public Click click(double mx,double my,long now){
        if(!interactive||!layoutReady(now))return Click.NONE;
        int index=hit(mx,my);if(index<0)return Click.NONE;var card=cards.get(index);
        if(faceUp(card,now)&&!turning(card,now))return Click.INSPECT;
        if(card.turnedAt!=Long.MIN_VALUE)return Click.NONE;
        card.turnedAt=now;card.tap=.04f;events.add(new Event(EventKind.TURN_START,index));return Click.TURN;
    }
    public boolean browse(int delta,long now){
        if(!interactive||!stacked()||collecting())return false;
        if(!layoutReady(now))return false;for(var card:visible())if(turning(card,now))return false;
        int next=Math.clamp(focus+delta,0,Math.max(0,cards.size()-9));if(next==focus)return false;
        focus=next;hovered=-1;events.add(new Event(EventKind.BROWSE,focus));return true;
    }
    public List<Event> takeEvents(){var list=List.copyOf(events);events.clear();return list;}
    private static float ease(float value){float t=Math.clamp(value,0,1);return t*t*(3-2*t);}
}
