package com.ktkps.tobattle.network;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.core.*;
import java.util.*;

/** Collection wire facts contain public faces only, never scripts or definition data. */
public final class CollectionProtocol {
    private CollectionProtocol() {}
    public enum Action { DROP, RENAME, ACTIVATE, EXPORT, CREATE, CREATE_DECK, SET_FINISH, ARRANGE, DUPLICATE, DELETE, SELECT_MOB, CLOSE }
    public record Command(UUID session, UUID request, long revision, Action action, UUID source,
                          UUID target, UUID copy, BoardGeometry.Pose pose, String text, int slot, List<CardCollection.Pick> picks) {
        public Command(UUID session, UUID request, long revision, Action action, UUID source, UUID target, UUID copy, BoardGeometry.Pose pose, String text, int slot) {
            this(session, request, revision, action, source, target, copy, pose, text, slot, List.of());
        }
        public Command {
            Objects.requireNonNull(session); Objects.requireNonNull(request); Objects.requireNonNull(action);
            if (revision < 0 || text == null || text.length() > 128) throw new IllegalArgumentException("Invalid collection command");
            picks = List.copyOf(picks); if (picks.size() > CardCollection.MAX_GESTURE_PICKS) throw new IllegalArgumentException("Too many picks");
        }
    }
    public record Display(Battle.Face face, Battle.Stats stats,boolean collectible){public Display(Battle.Face face,Battle.Stats stats){this(face,stats,true);}}
    public record MobType(String id,String translationKey,int decks,int invalid,boolean configured){public MobType(String id,String translationKey){this(id,translationKey,0,0,false);}}
    public record Update(UUID session, UUID request, boolean accepted, String message, String entityType,
                         CardCollection.Snapshot collection, Map<UUID, DeckRules.Result> eligibility,
                         Map<String, Display> definitions,List<MobType> mobs,boolean administrator,boolean closed,Map<String,Integer> decks) {
        public Update(UUID session,UUID request,boolean accepted,String message,String entityType,CardCollection.Snapshot collection,Map<UUID,DeckRules.Result> eligibility,Map<String,Display> definitions){this(session,request,accepted,message,entityType,collection,eligibility,definitions,List.of(),!entityType.isEmpty(),false,Map.of());}
        public Update {
            decks=Map.copyOf(decks); mobs=List.copyOf(mobs); eligibility = Map.copyOf(eligibility); definitions = Map.copyOf(definitions);
        }
    }
}
