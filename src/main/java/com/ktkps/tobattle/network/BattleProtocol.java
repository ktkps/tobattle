package com.ktkps.tobattle.network;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Version 7 transport values. Never contains Lua source or an unfiltered kernel transition. */
public final class BattleProtocol {
    public static final UUID NO_BATTLE = new UUID(0, 0);
    private BattleProtocol() {}
    public enum Action { PLAY, SACRIFICE, END_TURN, GRAB, MOVE, RELEASE, SYNC, SURRENDER, ACKNOWLEDGE_RESULT, TOGGLE_ATTACK_SKIP, CHOOSE }
    public enum Result { APPLIED, REFUSED, FAILED, SYNCED }
    public enum Kind { STATE, RECEIPT, CLOSED, UNAVAILABLE }
    public record Request(UUID battle, UUID request, long revision, Action action, long card, BoardGeometry.Pose pose, UUID choice, List<Integer> selected, boolean cancel) {
        public Request(UUID battle, UUID request, long revision, Action action, long card, BoardGeometry.Pose pose) {
            this(battle, request, revision, action, card, pose, null, List.of(), false);
        }
        public Request {
            selected = List.copyOf(selected);
            if (selected.size() > 256 || selected.stream().anyMatch(index -> index < 0 || index >= 256)) throw new IllegalArgumentException("Invalid choice indices");
            if (action == Action.CHOOSE ? choice == null : choice != null || !selected.isEmpty() || cancel) throw new IllegalArgumentException("Invalid choice response");
            Objects.requireNonNull(battle); Objects.requireNonNull(request); Objects.requireNonNull(action);
            if (revision < 0) throw new IllegalArgumentException("Negative revision");
            boolean needsCard = action == Action.PLAY || action == Action.SACRIFICE || action == Action.MOVE || action == Action.GRAB || action == Action.RELEASE || action == Action.TOGGLE_ATTACK_SKIP;
            if (needsCard ? card <= 0 : card != 0) throw new IllegalArgumentException("Invalid command card");
            if (action == Action.MOVE && pose == null || pose != null && action != Action.MOVE && action != Action.PLAY) throw new IllegalArgumentException("Invalid command pose");
        }
    }
    public record Ack(UUID request, UUID battle, Result result, long revision, String reason) {
        public Ack { Objects.requireNonNull(request); Objects.requireNonNull(battle); Objects.requireNonNull(result); Objects.requireNonNull(reason); }
    }
    public record Fact(String name, Map<String, String> values, Battle.CardView card) {
        public Fact { Objects.requireNonNull(name); values = Map.copyOf(values); }
    }
    /** Sequence orders publications, revision orders game changes. A sync can have a new sequence with the same revision. */
    public record Message(long sequence, UUID viewer, UUID battle, Kind kind, Ack ack, Battle.View snapshot, List<Fact> facts) {
        public Message {
            if (sequence <= 0) throw new IllegalArgumentException("Invalid publication sequence");
            Objects.requireNonNull(viewer); Objects.requireNonNull(battle); Objects.requireNonNull(kind);
            facts = List.copyOf(facts);
            if ((kind == Kind.STATE) != (snapshot != null)) throw new IllegalArgumentException("Invalid snapshot kind");
            if (snapshot != null && !snapshot.id().equals(battle)) throw new IllegalArgumentException("Snapshot battle mismatch");
        }
    }
}
