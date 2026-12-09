package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import com.ktkps.tobattle.core.CardFinish;
import org.joml.Vector3f;

/** Art direction only: portrait framing, object placement and the scene behind it. */
public record CardArtStage(Portrait portrait, Item item, Scene scene, boolean collectible) {
    public record Lights(float keyX, float keyY, float keyZ, float fillX, float fillY, float fillZ) {
        Vector3f key() { return new Vector3f(keyX, keyY, keyZ).normalize(); }
        Vector3f fill() { return new Vector3f(fillX, fillY, fillZ).normalize(); }
    }

    public record Portrait(float anchorX, float anchorY, float widthFill, float zoom,
                           float yawOffset, float tilt, float roll, float headYaw, float headPitch,
                           Lights lights) {}

    public record Item(float anchorX, float anchorY, float size, float rotation,
                       float seededRotation, float yaw, Lights lights) {}

    /** Coordinates are fractions of the full 144x200 print, including thumbnail crops. */
    public record Scene(float focusX, float focusY, float radiusX, float radiusY,
                        float angle, float bend, float twist, float groundY) {}

    public record Frame(float x, float y, float scale, float top, float spanX, float spanY) {}

    record CreatureFraming(float focusY, float bottom, float itemSize) {}

    static Frame creatureFrame(Portrait stage, float width, CreatureFraming framing,
                               float bodyWidth, float bodyHeight, float eyeHeight,
                               float facing, float rollDegrees, float breath) {
        // Project the entity footprint instead of reserving extra depth for every creature.
        float footprint = Math.max(.2f, bodyWidth);
        double yaw = Math.toRadians(facing), tilt = Math.toRadians(stage.tilt()), roll = Math.toRadians(rollDegrees);
        float spanX = (float)((Math.abs(Math.cos(yaw)) + Math.abs(Math.sin(yaw))) * footprint);
        float spanY = (float)(Math.cos(tilt) * bodyHeight + Math.abs(Math.sin(tilt)) * spanX);
        float rolledX = (float)(Math.cos(roll) * spanX + Math.abs(Math.sin(roll)) * spanY);
        float rolledY = (float)((Math.cos(roll) * spanY + Math.abs(Math.sin(roll)) * spanX) * breath);
        float top = 4, bottom = framing.bottom() - 4;
        float targetHeight = Math.min(bottom - top, framing.itemSize() * 1.15f);
        float scale = Math.min(width * .86f / rolledX, targetHeight / rolledY);
        float eyeOffset = (float)((Math.clamp(eyeHeight, 0, bodyHeight) - bodyHeight / 2)
                * Math.cos(tilt) * Math.cos(roll) * breath);
        // Allow a small shift around the item line before shrinking a tall silhouette.
        float focusSlack = 8;
        float aboveEye = rolledY / 2 - eyeOffset, belowEye = rolledY / 2 + eyeOffset;
        if (aboveEye > 0) scale = Math.min(scale, (framing.focusY() - top + focusSlack) / aboveEye);
        if (belowEye > 0) scale = Math.min(scale, (bottom - framing.focusY() + focusSlack) / belowEye);
        float halfHeight = rolledY * scale / 2;
        float y = Math.clamp(framing.focusY() + eyeOffset * scale, top + halfHeight, Math.max(top + halfHeight, bottom - halfHeight));
        return new Frame(width * stage.anchorX(), y, scale, y - halfHeight, rolledX, rolledY);
    }

    private static final Lights STUDIO = new Lights(-.65f, -.85f, 1, .65f, -.15f, .35f);
    public static final Portrait INVENTORY_PORTRAIT = new Portrait(.5f, .5f, .88f, 1, 0, -15, 0, 0, 0, null);
    private static final Scene ORDINARY_SCENE = new Scene(.5f, .32f, .40f, .37f, 0, 0, 0, .56f);

    private static final CardArtStage HERO = new CardArtStage(
            new Portrait(.5f, .41f, .94f, 1.12f, -18, -8, -2, 12, -3, STUDIO),
            new Item(.5f, .30f, 88, -8, .15f, 0, STUDIO),
            new Scene(.49f, .30f, .34f, .37f, -.2f, .55f, .42f, .57f), true);
    private static final CardArtStage CREATURE = new CardArtStage(
            new Portrait(.49f, .40f, .95f, 1.13f, -10, -9, -2, -14, -4, STUDIO),
            new Item(.5f, .30f, 88, -8, .15f, 0, STUDIO),
            new Scene(.48f, .32f, .37f, .32f, -.35f, .65f, -.65f, .56f), true);
    private static final CardArtStage WEAPON = new CardArtStage(
            INVENTORY_PORTRAIT,
            new Item(.51f, .32f, 84, 20, 0, 0, STUDIO),
            new Scene(.51f, .29f, .30f, .39f, -.65f, .12f, .12f, .53f), true);
    private static final CardArtStage STRUCTURE = new CardArtStage(
            INVENTORY_PORTRAIT,
            new Item(.5f, .29f, 80, 0, 0, -10, STUDIO),
            new Scene(.50f, .32f, .38f, .30f, .10f, .15f, 0, .52f), true);
    private static final CardArtStage SPELL = new CardArtStage(
            INVENTORY_PORTRAIT,
            new Item(.5f, .30f, 88, -8, .15f, 0, STUDIO),
            new Scene(.50f, .29f, .35f, .35f, .65f, -.2f, 1.45f, .55f), true);

    public static CardArtStage select(Battle.Art art, CardDefinition.Type type) {
        if (art != null && CardFinish.fromId(art.finish()).holographic()) return collectible(type);
        float size = switch (type) { case STRUCTURE -> 66; case ITEM -> 72; case SPELL -> 76; default -> 72; };
        float rotation = type == CardDefinition.Type.ITEM ? -12 : 0;
        float seeded = type == CardDefinition.Type.STRUCTURE || type == CardDefinition.Type.ITEM ? 0 : .5f;
        return new CardArtStage(INVENTORY_PORTRAIT,
                new Item(.5f, .28f, size, rotation, seeded, 0, null), ORDINARY_SCENE, false);
    }

    public static CardArtStage collectible(CardDefinition.Type type) {
        return switch (type) {
            case HERO -> HERO; case CREATURE -> CREATURE; case ITEM -> WEAPON;
            case STRUCTURE -> STRUCTURE; case SPELL -> SPELL;
        };
    }

    /** Preserve square thumbnail framing while scaling the full-card composition above. */
    public Portrait portrait(boolean square) {
        if (!square || !collectible) return portrait;
        return new Portrait(portrait.anchorX(), .5f, .92f, 1, portrait.yawOffset(), portrait.tilt(),
                portrait.roll(), portrait.headYaw(), portrait.headPitch(), portrait.lights());
    }

    public Item item(boolean square) {
        if (!square) return item;
        double turn=Math.toRadians(Math.abs(item.rotation())+5);
        float size=collectible?Math.min(112,126/(float)(Math.cos(turn)+Math.sin(turn))):104;
        return new Item(item.anchorX(), .5f, size,
                item.rotation(), item.seededRotation(), item.yaw(), item.lights());
    }

    static float itemRotation(Battle.Art art,CardDefinition.Type type,boolean square){
        var item=select(art,type).item(square);
        if(item.seededRotation()==0)return item.rotation();
        return item.rotation()+CardBgGenerator.getItemRotation(Long.toString(art.seed()),true)*item.seededRotation();
    }
    /** Rotation pivot follows the lower grip of a weapon; other objects sway around their centre. */
    public org.joml.Vector2f pivot(CardDefinition.Type type,boolean square) {
        var placement=item(square);
        float x=placement.anchorX()*144,y=placement.anchorY()*(square?144:200);
        if(type==CardDefinition.Type.ITEM){
            double rotation=Math.toRadians(placement.rotation());
            x-=(float)Math.sin(rotation)*placement.size()*.22f;
            y+=(float)Math.cos(rotation)*placement.size()*.22f;
        }
        return new org.joml.Vector2f(x/144,y/200);
    }

    public static Frame frame(Portrait stage, float width, float height, float centerY,
                              float bodyWidth, float bodyHeight, float facing) {
        return frame(stage,width,height,centerY,bodyWidth,bodyHeight,facing,stage.roll(),1);
    }
    public static Frame frame(Portrait stage, float width, float height, float centerY,
                              float bodyWidth, float bodyHeight, float facing,float rollDegrees,float breath) {
        float bw = Math.max(.2f, bodyWidth), bh = Math.max(.2f, bodyHeight), depth = bw * 1.8f;
        double a = Math.toRadians(facing), t = Math.toRadians(stage.tilt()), roll = Math.toRadians(rollDegrees);
        float spanX = (float)(Math.abs(Math.cos(a))*bw + Math.abs(Math.sin(a))*depth);
        float spanZ = (float)(Math.abs(Math.sin(a))*bw + Math.abs(Math.cos(a))*depth);
        float spanY = (float)(Math.cos(t)*bh + Math.abs(Math.sin(t))*spanZ);
        float rolledX = (float)(Math.abs(Math.cos(roll))*spanX + Math.abs(Math.sin(roll))*spanY);
        float rolledY = (float)(Math.abs(Math.cos(roll))*spanY + Math.abs(Math.sin(roll))*spanX);
        float widthScale = width * stage.widthFill() / rolledX;
        float scale = Math.min(widthScale, height * Math.min(centerY, 1-centerY)*2*.94f / rolledY);
        scale = Math.min(widthScale, scale * stage.zoom());
        rolledY*=breath;
        float x = width * stage.anchorX();
        float y = height * (stage.equals(INVENTORY_PORTRAIT) ? centerY : stage.anchorY());
        if (!stage.equals(INVENTORY_PORTRAIT)) y = Math.max(y, rolledY*scale*.5f + height*.02f);
        return new Frame(x, y, scale, y-rolledY*scale*.5f, rolledX, rolledY);
    }
}
