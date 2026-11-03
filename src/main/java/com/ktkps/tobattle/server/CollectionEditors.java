package com.ktkps.tobattle.server;

import com.ktkps.tobattle.content.CollectionContent;
import com.ktkps.tobattle.core.CardDefinition;
import java.util.*;

/** Main-thread editing sessions are the locks. Tokens protect a reopened editor from late CLOSE packets. */
public final class CollectionEditors {
    public record Session(UUID id, UUID editor, boolean administrator, String entity, CollectionContent content) {}
    private final Map<UUID,Session> sessions=new HashMap<>();
    public Session get(UUID editor){return sessions.get(editor);}
    public Session owner(String entity){return sessions.values().stream().filter(s->s.administrator()&&!s.entity().isEmpty()&&s.entity().equals(entity)).findFirst().orElse(null);}
    public Optional<Session> open(UUID editor,boolean administrator,String entity,CollectionContent content){
        Objects.requireNonNull(editor);Objects.requireNonNull(entity);Objects.requireNonNull(content);
        if(!entity.isEmpty())CardDefinition.requireId(entity);
        if(!administrator&&!entity.isEmpty())throw new IllegalArgumentException("Personal collection has no entity type");
        var owner=entity.isEmpty()?null:owner(entity);
        if(owner!=null&&!owner.editor().equals(editor))return Optional.empty();
        var session=new Session(UUID.randomUUID(),editor,administrator,entity,content);sessions.put(editor,session);return Optional.of(session);
    }
    public boolean close(UUID editor,UUID token){var current=get(editor);return current!=null&&current.id().equals(token)&&sessions.remove(editor,current);}
    public Session release(UUID editor){return sessions.remove(editor);}
    public void refresh(UUID editor,CollectionContent content){var old=get(editor);if(old!=null)sessions.put(editor,new Session(old.id(),old.editor(),old.administrator(),old.entity(),content));}
    public List<Session> all(){return List.copyOf(sessions.values());}
    public void clear(){sessions.clear();}
}
