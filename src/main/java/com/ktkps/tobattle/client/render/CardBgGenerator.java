package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.util.FastColor;

/**
 * Процедурный генератор фонов арта на всю карту (размер 144x200).
 * Использует байеровский дизеринг (Bayer 4x4 matrix), 14 выверенных трехцветных палитр,
 * световое гало в центре (Gaussian glow), виньетку и 7 семейств процедурных узоров.
 * Детерминирован по сиду (Java String.hashCode + SplitMix64).
 */
public final class CardBgGenerator {

    public static final int AW = 144;
    public static final int AH = 200;

    private static final float[][] B4 = {
        { 0f / 16f,  8f / 16f,  2f / 16f, 10f / 16f },
        { 12f / 16f,  4f / 16f, 14f / 16f,  6f / 16f },
        {  3f / 16f, 11f / 16f,  1f / 16f,  9f / 16f },
        { 15f / 16f,  7f / 16f, 13f / 16f,  5f / 16f }
    };

    /**
     * 14 кураторских гармоничных палитр (Dark, Mid, Light)
     */
    public static final int[][] PALETTES = {
        { 0x161242, 0x3446AA, 0x78DCEB }, // 0: индиго -> циан
        { 0x3C0A1C, 0xAA2832, 0xFFBE50 }, // 1: бордо -> янтарь
        { 0x083028, 0x1E8C64, 0xAAF0BE }, // 2: изумруд -> мята
        { 0x1E0E46, 0x7832AA, 0xFF8CC8 }, // 3: космос -> розовый
        { 0x182232, 0x466482, 0xBECEF0 }, // 4: сталь -> лёд
        { 0x122818, 0x468232, 0xD2EB6E }, // 5: лес -> лайм
        { 0x32103C, 0xC8465A, 0xFFAA5A }, // 6: закат
        { 0x06243A, 0x106E8C, 0x6EE6DC }, // 7: океан
        { 0x2C160E, 0x965024, 0xF0C864 }, // 8: ржавчина -> золото
        { 0x0E122C, 0x3C3C8C, 0xBEAAF0 }, // 9: ночь -> лаванда
        { 0x320814, 0xA0183C, 0xFF8296 }, // 10: кармин -> роза
        { 0x242214, 0x786E3C, 0xEBEC96 }, // 11: олива -> песок
        { 0x241040, 0x285A96, 0x6EE6C8 }, // 12: фиолет -> бирюза
        { 0x141418, 0x503C3C, 0xFF963C }  // 13: графит -> оранж
    };

    public static final class Rng {
        private long s;

        public Rng(long seed) {
            this.s = seed;
        }

        public long next() {
            s += 0x9E3779B97F4A7C15L;
            long z = s;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            return z ^ (z >>> 31);
        }

        public float f() {
            return (float) ((next() >>> 11) / (double) (1L << 53));
        }

        public float rng(float a, float b) {
            return a + (b - a) * f();
        }

        public int i(int n) {
            return (int) Math.floorMod(next(), n);
        }
    }

    public static int javaHash(String s) {
        if (s == null) return 0;
        int h = 0;
        for (int i = 0; i < s.length(); i++) {
            h = 31 * h + s.charAt(i);
        }
        return h;
    }

    private static int lerpColor(int c1, int c2, float t) {
        int r1 = (c1 >> 16) & 0xFF;
        int g1 = (c1 >> 8) & 0xFF;
        int b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF;
        int g2 = (c2 >> 8) & 0xFF;
        int b2 = c2 & 0xFF;
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (r << 16) | (g << 8) | b;
    }

    private static int getPaletteColor(int[] pal, float t) {
        if (t < 0.5f) {
            return lerpColor(pal[0], pal[1], t * 2.0f);
        } else {
            return lerpColor(pal[1], pal[2], (t - 0.5f) * 2.0f);
        }
    }

    /**
     * Возвращает угол поворота предмета для карты (в градусах).
     */
    public static float getItemRotation(String cardId, boolean rotateAllowed) {
        if (!rotateAllowed) return 0.0f;
        Rng r = new Rng(javaHash(cardId) ^ 0xABCDEFL);
        float ang = (r.f() * 2f - 1f) * 14f;
        if (Math.abs(ang) < 5f) {
            ang = (ang >= 0) ? 5f : -5f;
        }
        return ang;
    }

    /** Seeded shape and palette used by procedural booster artwork. */
    private record Profile(int palette,int family,float cx,float cy,float angle,float phase,int rays,
                          float diamonds,float dots,float wavesF,float wavesG,float rings,float stripes,float glowRadius) {}

    private static Profile profile(Rng r){
        int palIdx = r.i(PALETTES.length);
        int fam = r.i(7); // 7 типов узоров

        float cx = AW / 2f + r.rng(-6f, 6f);
        float cy = AH * .36f + r.rng(-5f, 5f);

        float th = r.rng(0f, (float) (2 * Math.PI));
        float ph = r.rng(0f, 6.28f);

        // Параметры для узоров
        int raysK = 6 + r.i(5);
        float diamondS = r.rng(14f, 22f);
        float dotsS = r.rng(10f, 14f);
        float wavesF = r.rng(0.16f, 0.26f);
        float wavesG = r.rng(0.05f, 0.10f);
        float ringsF = r.rng(0.35f, 0.60f);
        float stripesS = r.rng(8f, 15f);

        float glowRadius = r.rng(30f, 42f);
        return new Profile(palIdx,fam,cx,cy,th,ph,raysK,diamondS,dotsS,wavesF,wavesG,ringsF,stripesS,glowRadius);
    }

    /** Генерирует пиксельный фон всей карты в виде NativeImage 144x200. */
    /** Type-based scene, independent of individual card identity and rarity. */
    public static NativeImage generate(com.ktkps.tobattle.core.CardDefinition.Type type, int variant) {
        NativeImage image=new NativeImage(AW,AH,false);
        int[] palette=switch(type) {
            case HERO -> new int[]{0x111B2B,0x43576A,0x85928C};
            case CREATURE -> new int[]{0x101D20,0x3C5651,0x829079};
            case ITEM -> new int[]{0x131B26,0x3C5267,0x8597A0};
            case STRUCTURE -> new int[]{0x1E1B19,0x565447,0x99927A};
            case SPELL -> new int[]{0x18162D,0x49456D,0x8792B0};
        };
        int[] colors=PALETTES[Math.floorMod(variant,PALETTES.length)];
        // Shared palette variants, muted toward the type material rather than tied to any card ID.
        for(int i=0;i<3;i++)palette[i]=lerpColor(palette[i],colors[i],.52f);
        for(int y=0;y<AH;y++)for(int x=0;x<AW;x++) {
            double dx=(x-72)/72.0,dy=(y-55)/65.0;
            double glow=Math.exp(-(dx*dx*2+dy*dy));
            double pattern=pattern(type,x,y);
            // The original woven fringe comes from ordered dithering across color bands,
            // not independent random pixels. Keep its contrast low against the subject.
            double fade=1-Math.clamp((y-90)/55.0,0,1);
            float t=(float)Math.clamp(.14+glow*.55+pattern*1.6,0,1);
            float bayer=B4[y&3][x&3];
            int band=Math.clamp((int)Math.floor(t*6+(bayer-.5f)*.9f+.5f),0,6);
            int smooth=getPaletteColor(palette,t);
            int woven=getPaletteColor(palette,band/6f);
            int rgb=lerpColor(smooth,woven,(float)(.65*fade));
            image.setPixelRGBA(x,y,FastColor.ABGR32.color(255,rgb&255,(rgb>>8)&255,(rgb>>16)&255));
        }
        return image;
    }
    /** Continuous background shapes, before Bayer quantization. */
    private static double pattern(com.ktkps.tobattle.core.CardDefinition.Type type,double x,double y) {
        return switch(type) {
            case HERO -> Math.cos(Math.atan2(y-55,x-72)*8)*.025;
            case CREATURE -> Math.sin(x*.065+Math.sin(y*.07)*2)*Math.cos(y*.045)*.06;
            case ITEM -> Math.cos((x+y*.45)*.18)*.045;
            case STRUCTURE -> Math.cos(y*.12)*.018+Math.cos(x*.095)*.018;
            case SPELL -> Math.cos(Math.sqrt((x-72)*(x-72)+(y-55)*(y-55))*.28)*.05;
        };
    }

    public static NativeImage generate(String cardId) {
        return generate(cardId,AW);
    }

    /** Wider physical print, evaluated as one field instead of repeated card tiles. */
    public static NativeImage generate(String cardId,int width) {
        Rng r = new Rng(javaHash(cardId));
        Profile shape=profile(r);
        int[] pal=PALETTES[shape.palette()];
        int fam=shape.family(),raysK=shape.rays();
        float cx=shape.cx()+(width-AW)*.5f,cy=shape.cy(),ph=shape.phase();
        float cosTh=(float)Math.cos(shape.angle()),sinTh=(float)Math.sin(shape.angle());
        float diamondS=shape.diamonds(),dotsS=shape.dots(),wavesF=shape.wavesF(),wavesG=shape.wavesG();
        float ringsF=shape.rings(),stripesS=shape.stripes(),glowRadius=shape.glowRadius();

        int N = 7;
        int[] palArr = new int[N];
        for (int i = 0; i < N; i++) {
            palArr[i] = getPaletteColor(pal, (float) i / (N - 1));
        }

        NativeImage image = new NativeImage(width, AH, false);

        for (int y = 0; y < AH; y++) {
            for (int x = 0; x < width; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float rr = (float) Math.hypot(dx, dy);

                // Направленный градиент
                float t0 = (dx * cosTh + dy * sinTh) / (AW * 0.75f) + 0.5f;
                t0 = Math.max(0f, Math.min(1f, t0));

                // Узор
                float p = 0f;
                float amp = 0.15f;

                switch (fam) {
                    case 0 -> { // Лучи из центра
                        float angle = (float) Math.atan2(dy, dx);
                        p = (float) Math.sin(angle * raysK + ph);
                        p *= Math.min(1f, Math.max(0f, rr / 40.0f));
                        amp = 0.22f;
                    }
                    case 1 -> { // Ромбы (приглушенная амплитуда 0.19)
                        float a = ((x + y) / diamondS) % 1.0f;
                        if (a < 0) a += 1.0f;
                        float b = ((x - y) / diamondS) % 1.0f;
                        if (b < 0) b += 1.0f;
                        p = (Math.abs(a - 0.5f) + Math.abs(b - 0.5f) - 0.5f) * 2.0f;
                        amp = 0.19f;
                    }
                    case 2 -> { // Точки (приглушенная амплитуда 0.20)
                        float row = (float) Math.floor(y / dotsS);
                        float gx = ((x + (row % 2) * dotsS / 2f) % dotsS);
                        if (gx < 0) gx += dotsS;
                        gx -= dotsS / 2f;
                        float gy = (y % dotsS);
                        if (gy < 0) gy += dotsS;
                        gy -= dotsS / 2f;
                        float d = (float) Math.hypot(gx, gy);
                        p = (d < dotsS * 0.24f) ? 1.0f : -0.25f;
                        amp = 0.20f;
                    }
                    case 3 -> { // Волны
                        p = (float) Math.sin(y * wavesF + Math.sin(x * wavesG + ph) * 2.2);
                        amp = 0.17f;
                    }
                    case 4 -> { // Кольца
                        p = (float) Math.sin(rr * ringsF + ph);
                        amp = 0.15f;
                    }
                    case 5 -> { // Диагональные полосы скорости (Speed stripes)
                        float s = ((x + y) / stripesS) % 1.0f;
                        if (s < 0) s += 1.0f;
                        p = (float) Math.sin(s * Math.PI * 2 + ph);
                        amp = 0.20f;
                    }
                    case 6 -> { // Гексагоны / соты
                        float hx = (float) ((x * Math.sqrt(3) / 3 - y / 3) / 10.0);
                        float hy = (float) ((2.0 * y / 3) / 10.0);
                        p = (float) (Math.sin(hx * 6.28) * Math.cos(hy * 6.28));
                        amp = 0.19f;
                    }
                }

                // Гауссово свечение в центре
                float glow = (float) Math.exp(-Math.pow(rr / glowRadius, 2));

                // Итоговая яркость
                float v = 0.12f + 0.42f * t0 + amp * p + 0.62f * glow;

                // Виньетка по краям
                float vEdge = Math.min(1f, Math.max(0f, rr / 80.0f));
                v *= 1f - 0.28f * (vEdge * vEdge);
                v = Math.max(0f, Math.min(1f, v));

                // Байеровский дизеринг 4x4
                float bayer = B4[y & 3][x & 3];
                int idx = Math.min(N - 1, Math.max(0, (int) Math.floor(v * (N - 1) + (bayer - 0.5f) * 0.9f + 0.5f)));

                int rgb = palArr[idx];
                int rCol = (rgb >> 16) & 0xFF;
                int gCol = (rgb >> 8) & 0xFF;
                int bCol = rgb & 0xFF;

                // В NativeImage пиксели сохраняются в формате ABGR
                image.setPixelRGBA(x, y, FastColor.ABGR32.color(255, bCol, gCol, rCol));
            }
        }

        // Искры / звёзды на периферии
        int sparkCount = 5 + r.i(4);
        int lightRgb = palArr[N - 1];
        int midRgb = palArr[N - 3];
        int lightAbgr = FastColor.ABGR32.color(255, lightRgb & 0xFF, (lightRgb >> 8) & 0xFF, (lightRgb >> 16) & 0xFF);
        int midAbgr = FastColor.ABGR32.color(255, midRgb & 0xFF, (midRgb >> 8) & 0xFF, (midRgb >> 16) & 0xFF);

        int[][] crossOffsets = { {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1} };

        for (int s = 0; s < sparkCount; s++) {
            int sx = 6 + r.i(width - 12);
            int sy = 6 + r.i(AH - 12);
            if (Math.hypot(sx - cx, sy - cy) < 36) continue;

            for (int[] off : crossOffsets) {
                int px = sx + off[0];
                int py = sy + off[1];
                if (px >= 0 && px < width && py >= 0 && py < AH) {
                    image.setPixelRGBA(px, py, (off[0] == 0 && off[1] == 0) ? lightAbgr : midAbgr);
                }
            }
        }

        return image;
    }
}
