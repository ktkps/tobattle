package com.ktkps.tobattle.statistics;

import java.util.*;

/** Immutable completed match records and explicit participation-based aggregation. No platform or game rules. */
public final class BattleStatistics {
    public static final int RETAIN=5000;
    public record Side(UUID actor,boolean player,String entity,String hero,Map<String,Integer> deck,
                       int health,Map<String,Double> attributes,boolean first,
                       Set<String> seen,Set<String> opening,Set<String> drawn,Set<String> played,Set<String> generated,Set<String> generatedPlayed,String name){
        public Side(UUID actor,boolean player,String entity,String hero,Map<String,Integer> deck,int health,Map<String,Double> attributes,boolean first,Set<String> seen,Set<String> opening,Set<String> drawn,Set<String> played,Set<String> generated,Set<String> generatedPlayed){this(actor,player,entity,hero,deck,health,attributes,first,seen,opening,drawn,played,generated,generatedPlayed,"");}
        public Side{name=name==null?"":name;deck=Map.copyOf(deck);attributes=Map.copyOf(attributes);seen=Set.copyOf(seen);opening=Set.copyOf(opening);drawn=Set.copyOf(drawn);played=Set.copyOf(played);generated=Set.copyOf(generated);generatedPlayed=Set.copyOf(generatedPlayed);}
        public String composition(){return hero+"|"+new TreeMap<>(deck);}
    }
    public record Match(UUID id,long started,long ended,String version,String status,String reason,UUID winner,boolean draw,long turns,List<Side> sides){public Match{sides=List.copyOf(sides);}}
    public record Query(int tab,int owner,int opponent,String entity,int days,String version,int condition,int minimum,int offset,String hero,String card,int sort,long from,long until,UUID player){
        public Query(int tab,int owner,int opponent,String entity,int days,String version,int condition,int minimum,int offset,String hero,String card,int sort,long from,long until){this(tab,owner,opponent,entity,days,version,condition,minimum,offset,hero,card,sort,from,until,null);}
        public Query(int tab,int owner,int opponent,String entity,int days,String version,int condition,int minimum,int offset,String hero,String card,int sort){this(tab,owner,opponent,entity,days,version,condition,minimum,offset,hero,card,sort,0,0);}
        public Query(int tab,int owner,int opponent,String entity,int days,String version,int condition,int minimum,int offset,String hero,String card){this(tab,owner,opponent,entity,days,version,condition,minimum,offset,hero,card,0);}
        public Query{if(from<0||from>253402300799999L||until<0||until>253402300800000L||until!=0&&from>=until||sort<0||sort>1||tab<0||tab>3||owner<0||owner>2||opponent<0||opponent>2||days<0||days>3650||condition<0||condition>5||minimum<0||minimum>1_000_000||offset<0||offset>100_000||entity==null||entity.length()>128||version==null||version.length()>128||hero==null||hero.length()>128||card==null||card.length()>128)throw new IllegalArgumentException("Invalid statistics query");}
    }
    public record Row(String id,String hero,Map<String,Integer> deck,long games,long wins,long losses,long draws,long uses,int actors){public Row{deck=Map.copyOf(deck);}public double winrate(){return wins+losses==0?Double.NaN:wins/(double)(wins+losses);}}
    public record CardRates(long included,long population,long wins,long losses,long draws,int actors){
        public double pickrate(){return population==0?Double.NaN:included/(double)population;}
        public double winrate(){return wins+losses==0?Double.NaN:wins/(double)(wins+losses);}
    }
    public record Player(UUID id,String name){}
    public record Endpoint(boolean player,String entity,String hero,Map<String,Integer> deck){
        public Endpoint{deck=Map.copyOf(deck);}
        static Endpoint of(Side side){return new Endpoint(side.player,side.entity,side.hero,side.deck);}
        String key(){return (player?"0":"1"+entity)+"|"+hero+"|"+new TreeMap<>(deck);}
    }
    public record Matchup(Endpoint left,Endpoint right,boolean mirror){}
    public record Point(long time,long matches,long wins,long losses){}
    public record Report(Query query,long since,long retained,long matches,long participants,long wins,long losses,long draws,long interrupted,long errors,long milliseconds,long turns,int actors,int species,int totalRows,List<Row> rows,List<String> versions,long from,long until,long interval,List<Point> timeline,Map<String,CardRates> cardRates,Map<String,Matchup> matchups,List<Player> players){public Report withPlayers(List<Player> values){return new Report(query,since,retained,matches,participants,wins,losses,draws,interrupted,errors,milliseconds,turns,actors,species,totalRows,rows,versions,from,until,interval,timeline,cardRates,matchups,values);}
        public Report{matchups=Map.copyOf(matchups);players=List.copyOf(players);cardRates=Map.copyOf(cardRates);timeline=List.copyOf(timeline);rows=List.copyOf(rows);versions=List.copyOf(versions);}}
    private static final class Counts{
        final String id,hero;final Map<String,Integer> deck;long games,wins,losses,draws,uses;final Set<UUID> actors=new HashSet<>();
        Counts(String id,String hero,Map<String,Integer> deck){this.id=id;this.hero=hero;this.deck=deck;}
        void add(Match match,Side side,boolean used){games++;if(match.draw)draws++;else if(side.actor.equals(match.winner))wins++;else losses++;if(used)uses++;actors.add(side.actor);}
        Row row(){return new Row(id,hero,deck,games,wins,losses,draws,uses,actors.size());}
    }
    private static boolean eligible(Side side,Side other,Query query){
        return type(side.player,query.owner)&&type(other.player,query.opponent)&&(query.player==null||side.player&&query.player.equals(side.actor))&&(query.entity.isEmpty()||query.entity.equals(other.entity))&&(query.hero.isEmpty()||query.hero.equals(side.hero));
    }
    private static boolean hasCard(Side side,Query query){return query.card.isEmpty()||side.deck.containsKey(query.card)||side.hero.equals(query.card);}
    private static boolean type(boolean player,int filter){return filter==0||player==(filter==1);}
    public static Report report(Collection<Match> records,Query query,long now){
        long since=records.stream().mapToLong(Match::started).min().orElse(0),cutoff=query.from>0?query.from:query.days==0?0:Math.max(0,now-query.days*86_400_000L);
        long end=query.until>0?query.until:Math.max(now+1,query.from+1),start=query.until>0||query.from>0?query.from:cutoff>0?cutoff:Math.min(since==0?Math.max(0,now-86_400_000L):since,now);
        long span=Math.max(1,end-start),interval=span<=2*3_600_000L?60_000L:span<=2*86_400_000L?3_600_000L:span<=120*86_400_000L?86_400_000L:Math.max(7*86_400_000L,((span/160+86_400_000L-1)/86_400_000L)*86_400_000L);
        var timeline=new TreeMap<Long,long[]>();
        long population=0,matches=0,participants=0,wins=0,losses=0,draws=0,interrupted=0,errors=0,milliseconds=0,turns=0;
        var matchups=new HashMap<String,Matchup>();var players=new HashMap<UUID,String>();
        for(var match:records)for(var side:match.sides)if(side.player)players.put(side.actor,side.name.isEmpty()?side.actor.toString():side.name);
        var deckRows=new HashMap<String,Counts>();var rows=new HashMap<String,Counts>();var versions=new TreeSet<String>();var actors=new HashSet<UUID>();var species=new HashSet<String>();
        for(var match:records){if(match.status.equals("PENDING"))continue;versions.add(match.version);if(match.ended<cutoff||match.ended>=end||!query.version.isEmpty()&&!query.version.equals(match.version)||match.sides.size()!=2)continue;boolean included=false;
            for(int i=0;i<2;i++){
                var side=match.sides.get(i);var other=match.sides.get(1-i);
                if(!eligible(side,other,query))continue;
                // Pick and deck win rates use the eligible population before filtering by this card.
                if(match.status.equals("COMPLETE")){population++;if(query.tab==1){var originals=new HashSet<>(side.deck.keySet());originals.add(side.hero);for(String id:originals)deckRows.computeIfAbsent(id,k->new Counts(k,"",Map.of())).add(match,side,false);}else if(!query.card.isEmpty()&&(side.deck.containsKey(query.card)||side.hero.equals(query.card)))deckRows.computeIfAbsent(query.card,k->new Counts(k,"",Map.of())).add(match,side,false);}
                if(!hasCard(side,query))continue;
                included=true;
                if(!match.status.equals("COMPLETE")){if(match.status.equals("ERROR"))errors++;else interrupted++;continue;}
                var point=timeline.computeIfAbsent(Math.floorDiv(match.ended,interval)*interval,k->new long[3]);if(!match.draw)point[side.actor.equals(match.winner)?1:2]++;
                participants++;actors.add(side.actor);if(!side.player)species.add(side.entity);
                if(match.draw)draws++;else if(side.actor.equals(match.winner))wins++;else losses++;
                milliseconds+=Math.max(0,match.ended-match.started);turns+=match.turns;
                if(query.tab==2){String id=side.composition();rows.computeIfAbsent(id,k->new Counts(id,side.hero,side.deck)).add(match,side,true);}
                else if(query.tab==3){/* Paired once below, after checking both eligible orientations. */}
                else{
                    Set<String> definitions=switch(query.condition){case 1->side.seen;case 2->side.played;case 3->side.opening;case 4->side.drawn;case 5->side.generated;default->{var ids=new HashSet<>(side.deck.keySet());ids.add(side.hero);yield ids;}};
                    for(String card:definitions){boolean original=side.deck.containsKey(card)||side.hero.equals(card);if(query.condition!=5&&!original)continue;rows.computeIfAbsent(card,k->new Counts(k,"",Map.of())).add(match,side,query.condition==5?side.generatedPlayed.contains(card):side.played.contains(card));}
                }
            }
            if(included&&match.status.equals("COMPLETE")&&query.tab==3){
                var a=match.sides.get(0);var b=match.sides.get(1);
                boolean firstEligible=eligible(a,b,query)&&hasCard(a,query),secondEligible=eligible(b,a,query)&&hasCard(b,query);
                if(!firstEligible||secondEligible&&Endpoint.of(a).key().compareTo(Endpoint.of(b).key())>0){var swap=a;a=b;b=swap;}
                var left=Endpoint.of(a);var right=Endpoint.of(b);String key=left.key()+" ↔ "+right.key();
                matchups.putIfAbsent(key,new Matchup(left,right,left.equals(right)&&query.player==null));var selected=a;
                rows.computeIfAbsent(key,k->new Counts(k,selected.hero,selected.deck)).add(match,selected,false);
            }
            if(included&&match.status.equals("COMPLETE")){matches++;timeline.computeIfAbsent(Math.floorDiv(match.ended,interval)*interval,k->new long[3])[0]++;}
        }
        Comparator<Row> order=query.sort==1?Comparator.comparingDouble((Row r)->Double.isNaN(r.winrate())?-1:r.winrate()).reversed().thenComparing(Comparator.comparingLong(Row::games).reversed()).thenComparing(Row::id):Comparator.comparingLong(Row::games).reversed().thenComparing(Row::id);
        var sorted=rows.values().stream().map(Counts::row).filter(r->r.wins+r.losses>=query.minimum).sorted(order).toList();
        int first=query.tab==1?0:Math.min(query.offset,sorted.size());
        var visible=sorted.subList(first,query.tab==1?sorted.size():Math.min(first+24,sorted.size()));
        var points=new ArrayList<Point>();for(long bucket=Math.floorDiv(start,interval)*interval;bucket<end&&points.size()<200;bucket+=interval){var values=timeline.getOrDefault(bucket,new long[3]);points.add(new Point(bucket,values[0],values[1],values[2]));}
        var rates=new HashMap<String,CardRates>();var requested=new HashSet<String>();if(query.tab==1)for(var row:visible)requested.add(row.id());if(!query.card.isEmpty())requested.add(query.card);
        for(String id:requested){var c=deckRows.get(id);rates.put(id,c==null?new CardRates(0,population,0,0,0,0):new CardRates(c.games,population,c.wins,c.losses,c.draws,c.actors.size()));}
        return new Report(query,since,records.size(),matches,participants,wins,losses,draws,interrupted,errors,milliseconds,turns,actors.size(),species.size(),sorted.size(),visible,List.copyOf(versions),start,end,interval,points,rates,visible.stream().filter(r->matchups.containsKey(r.id())).collect(java.util.stream.Collectors.toMap(Row::id,r->matchups.get(r.id()))),players.entrySet().stream().map(e->new Player(e.getKey(),e.getValue())).sorted(Comparator.comparing(Player::name,String.CASE_INSENSITIVE_ORDER).thenComparing(p->p.id.toString())).toList());
    }
}
