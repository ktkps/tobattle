package com.ktkps.tobattle.core;

import java.util.Arrays;
import java.util.List;

/** Stable per-copy finish identifiers, shared by collection storage and permitted battle faces. */
public enum CardFinish {
    STANDARD("standard"),
    HOLO("holographic");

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
