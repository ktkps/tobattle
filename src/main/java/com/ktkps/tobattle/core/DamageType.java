package com.ktkps.tobattle.core;

import java.util.Map;

/** Category of the hit, independent of the card which caused it. */
public enum DamageType {
    PHYSICAL("physical"), MAGICAL("magical");
    public static final String KEY="tobattle:damage_type";
    private final String key;
    DamageType(String key){this.key=key;}
    public String key(){return key;}
    public static DamageType from(Map<String,Object> data){
        Object value=data.get(KEY);
        if(value==null)return MAGICAL;
        if(value instanceof String text)for(var type:values())if(type.key.equals(text))return type;
        throw new IllegalArgumentException("damage_type must be physical or magical");
    }
}
