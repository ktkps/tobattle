package com.ktkps.tobattle.booster;

import com.ktkps.tobattle.core.CardDefinition;
import java.util.*;

/** Data-owned contents and public wrapper metadata; contains no reward or rendering state. */
public record BoosterDefinition(String id,Map<String,String> name,Integer cards,String deck,int cost,
                                List<Guarantee> guarantees,Style style,double holographicChance,Map<String,String> description){
    public BoosterDefinition(String id,Map<String,String> name,Integer cards,String deck,int cost,List<Guarantee> guarantees,Style style,double holographicChance){
        this(id,name,cards,deck,cost,guarantees,style,holographicChance,Map.of());
    }
    public record Guarantee(String rarity,int count){
        public Guarantee{rank(rarity);if(count<1||count>100)throw new IllegalArgumentException("Invalid guarantee count");}
    }
    public record CompositePose(float headX,float headY,float headZ,float headPitch,float headYaw,float headRoll,
                                float viewYaw,float viewPitch,float scale,float bodyCenterY,float leftArmPitch,
                                float rightArmPitch,float leftArmRoll,float rightArmRoll,float leftLegPitch,float rightLegPitch){
        private static float degrees(float radians){return (float)Math.toDegrees(radians);}
        public static final CompositePose DEFAULT=new CompositePose(-.5f,-7,1.5f,0,0,0,-35,-16,65,.40f,degrees(-1.48f),degrees(-1.55f),degrees(-.08f),degrees(.05f),degrees(-.12f),degrees(.12f));
        public CompositePose{
            for(float value:new float[]{headX,headY,headZ,headPitch,headYaw,headRoll,viewYaw,viewPitch,scale,bodyCenterY,leftArmPitch,rightArmPitch,leftArmRoll,rightArmRoll,leftLegPitch,rightLegPitch})if(!Float.isFinite(value))throw new IllegalArgumentException("Non-finite mascot pose");
            if(Math.abs(headX)>32||Math.abs(headY)>32||Math.abs(headZ)>32||Math.abs(bodyCenterY)>2||scale<16||scale>128||Math.abs(viewYaw)>80||Math.abs(viewPitch)>80)throw new IllegalArgumentException("Mascot pose outside bounds");
            for(float angle:new float[]{headPitch,headYaw,headRoll,leftArmPitch,rightArmPitch,leftArmRoll,rightArmRoll,leftLegPitch,rightLegPitch})if(Math.abs(angle)>180)throw new IllegalArgumentException("Mascot angle outside bounds");
        }
    }
    public record Subject(String type,String id,String pose,String effect,String secondary,String secondaryPose,CompositePose composition){
        public Subject(String type,String id,String pose,String effect,String secondary,String secondaryPose){this(type,id,pose,effect,secondary,secondaryPose,CompositePose.DEFAULT);}
        public Subject(String type,String id){this(type,id,"portrait","none",null,"head");}
        public Subject(String type,String id,String pose,String effect){this(type,id,pose,effect,null,"head");}
        public Subject(String type,String id,String pose,String effect,String secondary){this(type,id,pose,effect,secondary,"head");}
        public Subject{
            Objects.requireNonNull(composition);
            if(!Set.of("entity","item","texture").contains(type))throw new IllegalArgumentException("Unknown booster subject type");CardDefinition.requireId(id);
            if(!Set.of("portrait","head","head_angry","floating_head").contains(pose)||!Set.of("none","split_sepia_holo","split_holo").contains(effect))throw new IllegalArgumentException("Invalid mascot presentation");
            if(secondary!=null)CardDefinition.requireId(secondary);
            if(pose.equals("floating_head")&&(secondary==null||!type.equals("entity")))throw new IllegalArgumentException("Floating head needs a body and head entity");
            if(!Set.of("portrait","head","head_angry").contains(secondaryPose))throw new IllegalArgumentException("Invalid secondary pose");
        }
    }
    public record Layout(float logoAngle,float editionAngle,int logoY,int editionY,int artY){
        public static final Layout DEFAULT=new Layout(-2,1,81,119,250);
        public Layout{if(!Float.isFinite(logoAngle)||!Float.isFinite(editionAngle)||Math.abs(logoAngle)>15||Math.abs(editionAngle)>15||logoY<40||logoY>100||editionY<80||editionY>170||artY<180||artY>265)throw new IllegalArgumentException("Invalid wrapper layout");}
    }
    public record Ornament(Map<String,String> text,float angle){
        public Ornament{text=Map.copyOf(text);if(text.isEmpty()||text.size()>16||text.values().stream().anyMatch(t->t.isBlank()||t.length()>48)||!Float.isFinite(angle)||Math.abs(angle)>60)throw new IllegalArgumentException("Invalid foil ornament");}
        public String localized(String language){return text.getOrDefault(language,text.getOrDefault("en_us",text.values().stream().sorted().findFirst().orElse("")));}
    }
    public record Style(String background,String accent,String pattern,Subject subject,Map<String,String> editionName,Layout layout,Ornament ornament){
        public Style(String background,String accent,String pattern){this(background,accent,pattern,null,Map.of(),Layout.DEFAULT,null);}
        public Style(String background,String accent,String pattern,Subject subject){this(background,accent,pattern,subject,Map.of(),Layout.DEFAULT,null);}
        public Style{
            editionName=Map.copyOf(editionName);Objects.requireNonNull(layout);
            if(editionName.size()>16||editionName.values().stream().anyMatch(s->s.isBlank()||s.length()>80))throw new IllegalArgumentException("Invalid edition name");
            if(background==null||!background.matches("#[0-9a-fA-F]{6}")||accent==null||!accent.matches("#[0-9a-fA-F]{6}"))throw new IllegalArgumentException("Expected #RRGGBB colors");
            if(pattern==null||pattern.length()>64)throw new IllegalArgumentException("Invalid pattern seed");
        }
    }
    public com.ktkps.tobattle.core.CardFinish rollFinish(java.util.random.RandomGenerator random){
        if(random.nextDouble()>=holographicChance)return com.ktkps.tobattle.core.CardFinish.STANDARD;
        var finishes=com.ktkps.tobattle.core.CardFinish.HOLOGRAPHIC;
        return finishes.get(random.nextInt(finishes.size()));
    }
    public BoosterDefinition{
        if(!Double.isFinite(holographicChance)||holographicChance<0||holographicChance>1)throw new IllegalArgumentException("holographic_chance must be between 0 and 1");
        CardDefinition.requireId(id);name=Map.copyOf(name);description=description==null?Map.of():Map.copyOf(description);guarantees=List.copyOf(guarantees);Objects.requireNonNull(style);
        if(description.size()>16||description.values().stream().anyMatch(s->s.isBlank()||s.length()>240))throw new IllegalArgumentException("Invalid localized booster description");
        if(name.isEmpty()||name.size()>16||name.values().stream().anyMatch(s->s.isBlank()||s.length()>80))throw new IllegalArgumentException("Invalid localized booster name");
        if((cards==null)==(deck==null))throw new IllegalArgumentException("Specify exactly one of cards or deck");
        if(cards!=null&&(cards<1||cards>100))throw new IllegalArgumentException("Card count must be 1..100");
        if(deck!=null){CardDefinition.requireId(deck);if(!guarantees.isEmpty())throw new IllegalArgumentException("Deck boosters cannot have rarity guarantees");}
        if(cost<0||guarantees.size()>16||cards!=null&&guarantees.stream().mapToInt(Guarantee::count).sum()>cards)throw new IllegalArgumentException("Invalid cost or guarantees");
    }
    public String description(String language){return description.getOrDefault(language,description.getOrDefault("en_us",description.values().stream().sorted().findFirst().orElse("")));}
    public String title(String language){return name.getOrDefault(language,name.getOrDefault("en_us",name.values().stream().sorted().findFirst().orElse(id)));}
    public static int rank(String rarity){return switch(rarity){case "common"->0;case "rare"->1;case "mythic"->2;case "legendary"->3;default->throw new IllegalArgumentException("Unknown rarity: "+rarity);};}
}
