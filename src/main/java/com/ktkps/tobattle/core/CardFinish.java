package com.ktkps.tobattle.core;

import java.util.Arrays;
import java.util.List;

/** Stable per-copy finish identifiers, shared by collection storage and permitted battle faces. */
public enum CardFinish {
    STANDARD("standard"),
    HOLO_DIAMONDS("holo_diamonds"),
    HOLO_FAN("holo_fan"),
    HOLO_WAVES("holo_waves"),
    HOLO_RINGS("holo_rings"),
    HOLO_CRYSTALS("holo_crystals"),
    HOLO_SATIN("holo_satin"),
    HOLO_MOIRE("holo_moire"),
    HOLO_FLOW("holo_flow");

    public static final List<CardFinish> HOLOGRAPHIC = Arrays.stream(values()).filter(CardFinish::holographic).toList();
    private final String id;
    CardFinish(String id) { this.id = id; }
    public String id() { return id; }
    public boolean holographic() { return this != STANDARD; }
    public static CardFinish fromId(String id) {
        for (var finish : values()) if (finish.id.equals(id)) return finish;
        throw new IllegalArgumentException("Unknown card finish: " + id);
    }
}
