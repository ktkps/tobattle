package com.ktkps.tobattle.ai;

import com.ktkps.tobattle.core.*;
import java.util.*;

/** Bounded, visible-only position search. Forecasts are supplied by the combat kernel. */
public final class BoardTactics {
    private static final int MAX_CANDIDATES=16,MAX_MOVERS=16;
    public record Style(double threatWeight,double futureWeight,double improvement,double closeChoice){
        public static final Style BALANCED=new Style(.65,.3,2,.35);
        public static final Style CAUTIOUS=new Style(.9,.2,3,.2);
        public static final Style BOLD=new Style(.45,.4,2,.5);
        public Style{if(!Double.isFinite(threatWeight)||!Double.isFinite(futureWeight)||!Double.isFinite(improvement)||!Double.isFinite(closeChoice)
                ||threatWeight<0||futureWeight<0||improvement<=0||closeChoice<0||closeChoice>=improvement)throw new IllegalArgumentException("Invalid tactical style");}
    }
    private record Evaluation(double value,int safety) {}
    public record Move(long card,BoardGeometry.Pose pose,double improvement) {}
    private BoardTactics(){}

    public static Search deployment(BattleTactics.Position position,long card){return new Search(position,card,Set.of(),Style.BALANCED);}
    public static Search movement(BattleTactics.Position position,Set<Long> attempted){return new Search(position,0,attempted,Style.BALANCED);}
    public static Search deployment(BattleTactics.Position position,long card,Style style){return new Search(position,card,Set.of(),style);}
    public static Search movement(BattleTactics.Position position,Set<Long> attempted,Style style){return new Search(position,0,attempted,style);}
    /** One step evaluates at most one candidate (three bounded kernel forecasts). */
    public static final class Search {
        private record Candidate(BattleTactics.Unit unit,BoardGeometry.Pose pose,boolean baseline) {}
        private final BattleTactics.Position position;
        private final boolean pending;
        private final List<Candidate> candidates=new ArrayList<>();
        private int index;
        private Evaluation baseline;
        private final Style style;
        private int bestSafety=-1;
        private double bestRank=Double.NEGATIVE_INFINITY;
        private Move best;
        private BoardGeometry.Pose landing;
        private double landingScore=Double.NEGATIVE_INFINITY;
        private Search(BattleTactics.Position position,long card,Set<Long> attempted,Style style){
            this.position=position;this.style=Objects.requireNonNull(style);pending=card!=0;
            if(pending){var unit=find(position,card);candidates(position,unit,false).forEach(p->candidates.add(new Candidate(unit,p,false)));}
            else position.units().stream().filter(u->(u.type()==CardDefinition.Type.CREATURE||u.type()==CardDefinition.Type.HERO||u.type()==CardDefinition.Type.STRUCTURE)&&!attempted.contains(u.id()))
                    .sorted(Comparator.comparingLong(BattleTactics.Unit::id)).limit(MAX_MOVERS).forEach(u->{
                        candidates.add(new Candidate(u,u.pose(),true));
                        candidates(position,u,true).stream().filter(p->BoardGeometry.distanceSquared(p,u.pose())>=1).forEach(p->candidates.add(new Candidate(u,p,false)));
                    });
        }
        public boolean step(){
            if(index>=candidates.size())return true;
            var candidate=candidates.get(index++);
            var value=evaluate(position,candidate.unit(),candidate.pose(),pending,style);
            double variety=variety(position,candidate.unit().id(),candidate.pose())*style.closeChoice();
            if(pending){
                int safety=value==null?2:value.safety();
                double score=(value==null?-distanceToHero(position,candidate.unit(),candidate.pose())*.001:value.value())+variety;
                if(safety>bestSafety||safety==bestSafety&&score>landingScore){bestSafety=safety;landingScore=score;landing=candidate.pose();}
            }else if(candidate.baseline())baseline=value;
            else if(value!=null&&baseline!=null){
                double gain=value.value()-baseline.value();
                double threshold=style.improvement()*(candidate.unit().type()==CardDefinition.Type.HERO?2:1);
                boolean opposingHero=candidate.unit().type()==CardDefinition.Type.HERO&&!candidate.unit().controller().equals(position.viewer());
                boolean improves=value.safety()>baseline.safety()||!opposingHero&&value.safety()==baseline.safety()&&gain>threshold;
                double rank=gain+variety;
                if(improves&&(value.safety()>bestSafety||value.safety()==bestSafety&&rank>bestRank)){
                    bestSafety=value.safety();bestRank=rank;best=new Move(candidate.unit().id(),candidate.pose(),gain);
                }
            }
            return index>=candidates.size();
        }
        public void finish(){index=candidates.size();}
        public Move move(){if(index<candidates.size())throw new IllegalStateException("Search incomplete");return best;}
        public BoardGeometry.Pose landing(){if(index<candidates.size())throw new IllegalStateException("Search incomplete");return landing;}
    }

    private static BattleTactics.Unit find(BattleTactics.Position p,long id){return p.units().stream().filter(u->u.id()==id).findFirst().orElseThrow();}
    private static List<BoardGeometry.Pose> candidates(BattleTactics.Position p,BattleTactics.Unit unit,boolean board){
        var options=new LinkedHashSet<BoardGeometry.Pose>();
        // Rows follow each controller's draw pile; only the column is a tactical decision.
        double row=BoardGeometry.startingHero(!p.participants().getFirst().equals(unit.controller())).y();
        var columns=new LinkedHashSet<Double>();
        p.units().stream().filter(u->u.id()!=unit.id()&&u.type()!=CardDefinition.Type.ITEM)
                .sorted(Comparator.comparingInt((BattleTactics.Unit u)->u.type()==CardDefinition.Type.HERO?0:1).thenComparingLong(BattleTactics.Unit::id))
                .forEach(u->{columns.add(u.pose().x());columns.add(u.pose().x()-22);columns.add(u.pose().x()+22);if(unit.ready()){columns.add(u.pose().x()-3);columns.add(u.pose().x()+3);}});
        for(double x:new double[]{-65,-40,-15,10,35,60})columns.add(x);
        for(double x:columns){
            // A slight row stagger permits overlap without hiding a whole card under another.
            double stagger=(variety(p,unit.id(),new BoardGeometry.Pose(x,row,unit.pose().angle()))-.5)*2;
            var pose=BoardGeometry.bound(new BoardGeometry.Pose(x,row+stagger,unit.pose().angle()));
            if(clear(p,unit.id(),pose))options.add(pose);
            if(options.size()>=MAX_CANDIDATES)break;
        }
        return List.copyOf(options);
    }
    private static double variety(BattleTactics.Position p,long card,BoardGeometry.Pose pose){
        long hash=p.viewer().getMostSignificantBits()^p.viewer().getLeastSignificantBits()^p.turn()*31^card*131
                ^Double.doubleToLongBits(pose.x())^Long.rotateLeft(Double.doubleToLongBits(pose.y()),23);
        hash=(hash^(hash>>>30))*0xbf58476d1ce4e5b9L;hash=(hash^(hash>>>27))*0x94d049bb133111ebL;
        return ((hash^(hash>>>31))>>>11)*0x1.0p-53;
    }
    private static void add(BattleTactics.Position p,BattleTactics.Unit u,Set<BoardGeometry.Pose> options,BoardGeometry.Pose pose){
        if(BoardGeometry.inside(pose)&&clear(p,u.id(),pose))options.add(pose);
    }
    public static boolean clear(BattleTactics.Position p,long id,BoardGeometry.Pose pose){
        if(!BoardGeometry.inside(pose)||p.unknown().stream().anyMatch(u->u.blocksRays()&&!BoardGeometry.separations(pose,u.pose()).isEmpty()))return false;
        var overlapping=p.units().stream().filter(u->u.id()!=id&&u.type()!=CardDefinition.Type.ITEM&&!BoardGeometry.separations(pose,u.pose()).isEmpty()).toList();
        if(overlapping.isEmpty())return true;
        var moving=find(p,id);
        if(moving.type()!=CardDefinition.Type.CREATURE||!moving.ready()||!moving.controller().equals(p.viewer())
                ||overlapping.stream().anyMatch(u->u.type()!=CardDefinition.Type.CREATURE||!u.ready()||!u.controller().equals(p.viewer())||BoardGeometry.distanceSquared(pose,u.pose())<4))return false;
        var result=BattleTactics.analyze(p,Map.of(id,pose));if(result.status()!=BattleTactics.Status.BASELINE)return false;
        var targets=new HashMap<Long,Long>();result.strikes().forEach(strike->targets.putIfAbsent(strike.source(),strike.target()));
        var target=targets.get(id);if(target==null||p.units().stream().noneMatch(u->u.id()==target&&u.type()==CardDefinition.Type.CREATURE&&!u.controller().equals(p.viewer())))return false;
        return overlapping.stream().allMatch(u->target.equals(targets.get(u.id())));
    }
    private static double distanceToHero(BattleTactics.Position p,BattleTactics.Unit u,BoardGeometry.Pose pose){
        return p.units().stream().filter(h->h.controller().equals(u.controller())&&h.type()==CardDefinition.Type.HERO)
                .mapToDouble(h->BoardGeometry.distanceSquared(pose,h.pose())).min().orElse(0);
    }
    private static Evaluation evaluate(BattleTactics.Position p,BattleTactics.Unit moving,BoardGeometry.Pose pose,boolean pending,Style style){
        var positions=Map.of(moving.id(),pose);
        var current=BattleTactics.analyze(p,positions);if(current.status()!=BattleTactics.Status.BASELINE)return null;
        double value=score(p,current);
        if(current.winner()!=null||current.draw())return new Evaluation(value,current.winner()!=null&&current.winner().equals(p.viewer())?3:current.draw()?2:0);
        var after=after(p,current,positions);
        if(moving.controller().equals(p.viewer())&&moving.type()!=CardDefinition.Type.STRUCTURE&&(pending||!moving.ready())&&after.units().stream().anyMatch(u->u.id()==moving.id())){
            var opportunity=forecast(after,p.viewer(),moving.id());
            var result=BattleTactics.analyze(opportunity,Map.of());if(result.status()!=BattleTactics.Status.BASELINE)return null;
            value+=style.futureWeight()*score(opportunity,result);
        }
        var enemy=p.participants().stream().filter(a->!a.equals(p.viewer())).findFirst().orElseThrow();
        var threat=forecast(after,enemy,0);
        var response=BattleTactics.analyze(threat,Map.of());if(response.status()!=BattleTactics.Status.BASELINE)return null;
        double movementCost=.01;
        double distance=pending?0:Math.abs(moving.pose().x()-pose.x());
        return new Evaluation(value+style.threatWeight()*score(threat,response)-distance*movementCost,
                enemy.equals(response.winner())?1:2);
    }
    /** Continue from shared-kernel results: a defeated enemy must not attack in the threat estimate. */
    private static BattleTactics.Position after(BattleTactics.Position p,BattleTactics.Result result,Map<Long,BoardGeometry.Pose> poses){
        var remaining=new HashMap<Long,BattleTactics.Remaining>();result.remaining().forEach(r->remaining.put(r.card(),r));
        var units=p.units().stream().filter(u->remaining.containsKey(u.id())&&remaining.get(u.id()).zone()==Battle.Zone.PLAY_AREA).map(u->{
            var r=remaining.get(u.id());
            return new BattleTactics.Unit(u.id(),u.controller(),u.type(),r.pose(),r.attack(),r.health(),u.maximumHealth(),r.durability(),u.maximumDurability(),r.armor(),u.tags(),false,
                    u.remainingAttacks(),u.attackAllowed(),u.retaliationAllowed(),u.receivesRetaliation(),u.minimumHealth(),u.targetPriority(),u.equipped());
        }).toList();
        return new BattleTactics.Position(p.viewer(),p.active(),p.turn(),p.participants(),units,p.unknown());
    }
    private static BattleTactics.Position forecast(BattleTactics.Position p,UUID active,long futureOwn){
        var units=p.units().stream().map(u->{
            boolean ready=u.controller().equals(active)&&u.attackAllowed()&&(futureOwn==0||u.id()==futureOwn||u.ready());
            return new BattleTactics.Unit(u.id(),u.controller(),u.type(),u.pose(),u.attack(),u.health(),u.maximumHealth(),u.durability(),u.maximumDurability(),u.armor(),u.tags(),ready,
                    u.remainingAttacks(),u.attackAllowed(),u.retaliationAllowed(),u.receivesRetaliation(),u.minimumHealth(),u.targetPriority(),u.equipped());
        }).toList();
        return new BattleTactics.Position(p.viewer(),active,p.turn()+1,p.participants(),units,p.unknown());
    }
    private static double score(BattleTactics.Position p,BattleTactics.Result result){
        if(result.winner()!=null)return result.winner().equals(p.viewer())?100000:-100000;
        if(result.draw())return -1000;
        var remaining=new HashMap<Long,BattleTactics.Remaining>();result.remaining().forEach(r->remaining.put(r.card(),r));
        double score=0;
        for(var unit:p.units()){
            var after=remaining.get(unit.id());if(after==null)continue;
            double loss;
            if(unit.type()==CardDefinition.Type.CREATURE||unit.type()==CardDefinition.Type.ITEM&&unit.maximumHealth()==0){
                loss=Math.max(0,unit.health()-after.health());
                if(after.zone()!=Battle.Zone.PLAY_AREA)loss+=8+unit.attack();
            }else loss=Math.max(0,unit.health()-after.health())*(unit.type()==CardDefinition.Type.HERO?4:1)
                    +(after.zone()!=Battle.Zone.PLAY_AREA?12:0);
            loss+=Math.max(0,unit.armor()-after.armor())*.5;
            score+=unit.controller().equals(p.viewer())?-loss:loss;
        }
        return score;
    }
}
