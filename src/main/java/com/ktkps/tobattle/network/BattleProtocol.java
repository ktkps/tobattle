package com.ktkps.tobattle.network;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.core.BoardGeometry;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Version 33 transport values. Never contains Lua source or an unfiltered kernel transition. */
public final class BattleProtocol {
    public static final UUID NO_BATTLE = new UUID(0, 0);
    private BattleProtocol() {}
    public enum Action { PLAY, SACRIFICE, END_TURN, SYNC, SURRENDER, ACKNOWLEDGE_RESULT, TOGGLE_ATTACK_SKIP, CHOOSE, REPOSITION, TOGGLE_DEMOLITION, MULLIGAN_REPLACE, MULLIGAN_KEEP }
    public enum Result { APPLIED, REFUSED, FAILED, SYNCED }
    public enum Kind { STATE, RECEIPT, CLOSED, UNAVAILABLE }
    public record Request(UUID battle, UUID request, long revision, Action action, long card, BoardGeometry.Pose pose, UUID choice, List<Integer> selected, boolean cancel, SceneProtocol.Lease lease) {
        public Request(UUID battle, UUID request, long revision, Action action, long card, BoardGeometry.Pose pose) {
            this(battle, request, revision, action, card, pose, null, List.of(), false);
        }
        public Request(UUID battle, UUID request, long revision, Action action, long card, BoardGeometry.Pose pose, UUID choice, List<Integer> selected, boolean cancel) {
            this(battle, request, revision, action, card, pose, choice, selected, cancel, null);
        }
        public Request {
            if (lease != null && action != Action.PLAY && action != Action.SACRIFICE && action != Action.REPOSITION) throw new IllegalArgumentException("Lease outside gesture result");
            selected = List.copyOf(selected);
            if (selected.size() > 256 || selected.stream().anyMatch(index -> index < 0 || index >= 256)) throw new IllegalArgumentException("Invalid choice indices");
            if (action == Action.CHOOSE ? choice == null : choice != null || !selected.isEmpty() || cancel) throw new IllegalArgumentException("Invalid choice response");
            Objects.requireNonNull(battle); Objects.requireNonNull(request); Objects.requireNonNull(action);
            if (revision < 0) throw new IllegalArgumentException("Negative revision");
            boolean needsCard = action == Action.PLAY || action == Action.SACRIFICE || action == Action.TOGGLE_ATTACK_SKIP || action == Action.REPOSITION || action==Action.TOGGLE_DEMOLITION;
            if (needsCard ? card <= 0 : card != 0) throw new IllegalArgumentException("Invalid command card");
            if (pose != null && action != Action.PLAY && action != Action.REPOSITION && action != Action.SACRIFICE || action == Action.REPOSITION && pose == null) throw new IllegalArgumentException("Invalid command pose");
        }
    }
    public record Ack(UUID request, UUID battle, Result result, long revision, String reason) {
        public Ack { Objects.requireNonNull(request); Objects.requireNonNull(battle); Objects.requireNonNull(result); Objects.requireNonNull(reason); }
    }
    public record ParticipantInfo(UUID id, String name) {}
    public record Origin(UUID request, UUID actor) { public Origin { Objects.requireNonNull(request); Objects.requireNonNull(actor); } }
    public record SessionInfo(int remainingTicks, int durationTicks, boolean paused, List<ParticipantInfo> participants) {
        public SessionInfo { participants = List.copyOf(participants); }
    }
    /** Sequence orders publications, revision orders game changes. A sync can have a new sequence with the same revision. */
    public record Message(long sequence, UUID viewer, UUID battle, Kind kind, Ack ack, Battle.View snapshot, List<BattleChange> facts, SessionInfo session, boolean baseline, Origin origin) {
        public Message(long sequence, UUID viewer, UUID battle, Kind kind, Ack ack, Battle.View snapshot, List<BattleChange> facts) {
            this(sequence, viewer, battle, kind, ack, snapshot, facts, null, false, null);
        }
        public Message(long sequence, UUID viewer, UUID battle, Kind kind, Ack ack, Battle.View snapshot, List<BattleChange> facts, SessionInfo session) {
            this(sequence, viewer, battle, kind, ack, snapshot, facts, session, false, null);
        }
        public Message(long sequence, UUID viewer, UUID battle, Kind kind, Ack ack, Battle.View snapshot, List<BattleChange> facts, SessionInfo session, boolean baseline) {
            this(sequence, viewer, battle, kind, ack, snapshot, facts, session, baseline, null);
        }
        public Message {
            if (sequence <= 0) throw new IllegalArgumentException("Invalid publication sequence");
            Objects.requireNonNull(viewer); Objects.requireNonNull(battle); Objects.requireNonNull(kind);
            facts = List.copyOf(facts);
            if (kind != Kind.STATE && (!facts.isEmpty() || baseline || origin != null)) throw new IllegalArgumentException("Changes outside state publication");
            if ((kind == Kind.STATE) != (snapshot != null)) throw new IllegalArgumentException("Invalid snapshot kind");
            if (snapshot != null && !snapshot.id().equals(battle)) throw new IllegalArgumentException("Snapshot battle mismatch");
        }
    }
}
