package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.*;
import net.minecraft.client.Minecraft;
import java.util.Map;

/** Datapack translations follow the viewer's language, including retained historical faces. */
public final class ClientCardTexts {
    private static TextCatalog catalog=TextCatalog.EMPTY;
    private ClientCardTexts(){}
    public static void install(TextCatalog value){catalog=value;com.ktkps.tobattle.client.render.BattleCardRenderer.clear();}
    public static String language(){return Minecraft.getInstance().getLanguageManager().getSelected();}
    public static String text(String reference){return catalog.text(reference,language(),Map.of());}
    public static String name(Battle.Face face){return (face.namePrefix()+catalog.text(face.name(),language(),face.textValues())).strip();}
    public static String description(Battle.Face face){return catalog.text(face.description(),language(),face.values());}
    public static String type(Battle.Face face,CardDefinition.Type type){return text(face.typeLabel().isEmpty()?"@tobattle.type."+type.name().toLowerCase(java.util.Locale.ROOT):face.typeLabel());}
    public static String keyword(String text,Battle.Face face){return catalog.text(text,language(),face.values());}
}
