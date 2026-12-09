package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.network.StatisticsNetwork;
import com.ktkps.tobattle.statistics.BattleStatistics;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

/** One aggregate request lifecycle; stale fragments cannot replace a newer selection. */
final class StatisticsReportClient {
    private final java.util.function.Consumer<StatisticsNetwork.Request> send;
    private final java.util.function.LongSupplier clock;
    private BattleStatistics.Report report;
    private BattleStatistics.Query queued;
    private UUID pending;
    private StringBuilder incoming;
    private int next,count;
    private long due,sent;
    private boolean failed;
    StatisticsReportClient(){this(packet->PacketDistributor.sendToServer(packet),System::currentTimeMillis);StatisticsNetwork.install(this::receive);}
    StatisticsReportClient(java.util.function.Consumer<StatisticsNetwork.Request> send,java.util.function.LongSupplier clock){this.send=send;this.clock=clock;}
    BattleStatistics.Report report(){return report;}
    boolean busy(){return queued!=null||pending!=null;}
    boolean failed(){return failed;}
    void request(BattleStatistics.Query query){queued=query;pending=null;incoming=null;failed=false;due=clock.getAsLong()+220;}
    void tick(){
        long now=clock.getAsLong();if(pending!=null&&now-sent>5000){pending=null;incoming=null;failed=true;}
        if(queued==null||now<due)return;var query=queued;queued=null;pending=UUID.randomUUID();sent=now;
        send.accept(new StatisticsNetwork.Request(pending,query));
    }
    void receive(StatisticsNetwork.Reply reply){
        if(!reply.id().equals(pending))return;
        try{
            if(reply.index()==0){incoming=new StringBuilder();next=0;count=reply.count();}
            if(incoming==null||reply.index()!=next||reply.count()!=count||incoming.length()+reply.json().length()>3_072_000)throw new IllegalArgumentException("Statistics fragment order");
            incoming.append(reply.json());next++;
            if(next==count){var parsed=new com.google.gson.Gson().fromJson(incoming.toString(),BattleStatistics.Report.class);if(parsed==null)throw new IllegalArgumentException("Empty statistics");report=parsed;incoming=null;pending=null;failed=false;}
        }catch(RuntimeException invalid){incoming=null;pending=null;failed=true;}
    }
}
