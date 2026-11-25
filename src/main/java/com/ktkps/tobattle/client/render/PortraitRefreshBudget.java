package com.ktkps.tobattle.client.render;

import java.util.*;

/** Render-thread admission for reusable portraits. Cold captures remain mandatory; warm updates are fair and bounded. */
final class PortraitRefreshBudget {
    static final int LIMIT=6;
    static final long NANOS=2_000_000;
    static final class Ticket {long seen=-1,updated=Long.MIN_VALUE;boolean pending;}
    private final Set<Ticket> tickets=Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Ticket> selected=Collections.newSetFromMap(new IdentityHashMap<>());
    private long frame,cost;private int spent;
    void beginFrame(){
        frame++;cost=0;spent=0;selected.clear();
        tickets.stream().filter(t->t.pending&&t.seen==frame-1).sorted(Comparator.comparingLong(t->t.updated)).limit(LIMIT).forEach(selected::add);
    }
    boolean request(Ticket t,boolean due,boolean cold){
        tickets.add(t);t.seen=frame;t.pending=due;
        if(!due){selected.remove(t);return false;}
        if(!cold&&(spent>=LIMIT||cost>=NANOS||(!selected.isEmpty()&&!selected.contains(t))))return false;
        spent++;selected.remove(t);t.updated=frame;t.pending=false;return true;
    }
    void complete(long nanos){cost+=Math.max(0,nanos);}
    void forget(Ticket t){tickets.remove(t);selected.remove(t);}
    void clear(){tickets.clear();selected.clear();frame=cost=spent=0;}
}
