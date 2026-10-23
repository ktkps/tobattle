package com.ktkps.tobattle.network;

import com.ktkps.tobattle.scene.SceneMotion;
import java.util.Objects;
import java.util.UUID;

/** Ephemeral motion is ordered independently of gameplay revisions. Carries no card faces. */
public final class SceneProtocol {
    private SceneProtocol() {}
    public enum Operation { CLAIM, SAMPLE, RELEASE, CANCEL, SETTLE, SYNC }
    public enum Status { GRANTED, SAMPLE, RELEASED, REVOKED, DENIED, ENDED, SETTLED, RESTORED }
    public record Lease(UUID gesture, long generation) {
        public Lease { Objects.requireNonNull(gesture); if (generation <= 0) throw new IllegalArgumentException("Invalid lease"); }
    }
    public record Command(UUID battle, long object, UUID gesture, long generation, long sequence, Operation operation, SceneMotion.State state,SceneMotion.Bounds bounds,boolean docked) {
        public Command {
            Objects.requireNonNull(battle); Objects.requireNonNull(gesture); Objects.requireNonNull(operation); Objects.requireNonNull(state);
            Objects.requireNonNull(bounds);
            if(docked && (object>=0 || operation!=Operation.SETTLE))throw new IllegalArgumentException("Only a settled token can dock");
            if ((operation==Operation.SYNC)!=(object==0) || generation < 0 || sequence < 0) throw new IllegalArgumentException("Invalid motion command");
        }
    }
    public record Update(UUID battle, long object, UUID gesture, UUID owner, long generation, long sequence,
                         long tick, Status status, UUID request, SceneMotion.State state,SceneMotion.Bounds bounds,boolean docked) {
        public Update {
            Objects.requireNonNull(battle); Objects.requireNonNull(gesture); Objects.requireNonNull(owner);
            Objects.requireNonNull(status); Objects.requireNonNull(state);
            Objects.requireNonNull(bounds);
            if(docked && (object>=0 || status!=Status.SETTLED && status!=Status.RESTORED))throw new IllegalArgumentException("Invalid token residence");
            if ((status==Status.ENDED)!=(request!=null)) throw new IllegalArgumentException("Invalid motion result correlation");
            if (object==0 || generation < 0 || sequence < 0 || tick < 0) throw new IllegalArgumentException("Invalid motion update");
        }
    }
}
