package com.ktkps.tobattle.client.render;

/** Exactly one local art comparison is active. Nothing here belongs to a saved card copy. */
public enum CardArtPreview {
    SAVED, PRISMATIC, LIVING;

    private static CardArtPreview selected=SAVED;
    public static CardArtPreview selected(){return selected;}
    public static void select(CardArtPreview value){selected=java.util.Objects.requireNonNull(value);}
}
