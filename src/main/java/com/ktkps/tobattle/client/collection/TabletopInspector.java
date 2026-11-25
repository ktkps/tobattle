package com.ktkps.tobattle.client.collection;

/** Geometry ported from legacy TabletopCascadeInspector: 88px tray, 72px cards, adaptive overlap. */
public record TabletopInspector(float x, float y, float width, float bottom, int count) {
    public static final float AREA_WIDTH = 88, CARD_WIDTH = 72, CARD_HEIGHT = 100;
    public float ribbonX() { return x + 4; }
    public float ribbonY() { return y + 4; }
    public float ribbonWidth() { return width - 8; }
    public float ribbonHeight() { return 20; }
    public float cardX() { return x + (width - CARD_WIDTH) / 2; }
    public float cardsTop() { return ribbonY() + ribbonHeight() + 6; }
    public float step() { return count <= 1 ? 0 : Math.max(0, Math.min(CARD_HEIGHT * .5f, (bottom - 6 - cardsTop() - CARD_HEIGHT) / (count - 1))); }
    /** Four pixels retain the next card's rounded top corners; the rest is fully covered. */
    public float exposedHeight(int index,float expansion,int raised){
        int next=index+1;if(next==raised)next++;
        if(next>=count)return CARD_HEIGHT;
        float distance=(next-index)*step()*Math.clamp(expansion,0,1);
        return distance<=0?0:Math.min(CARD_HEIGHT,distance+4);
    }
    public float cardY(int index) { return cardsTop() + index * step(); }
    public boolean contains(double mx, double my) { return mx >= x && mx <= x + width && my >= y && my <= bottom; }
    public boolean ribbon(double mx, double my) { return mx >= ribbonX() && mx <= ribbonX() + ribbonWidth() && my >= ribbonY() && my <= ribbonY() + ribbonHeight(); }
    public int cardAt(double mx, double my) {
        if (mx < cardX() || mx > cardX() + CARD_WIDTH) return -1;
        for (int index = count - 1; index >= 0; index--) {
            float height = index == count - 1 ? CARD_HEIGHT : step();
            if (my >= cardY(index) && my < cardY(index) + height) return index;
        }
        return -1;
    }
    public int insertAt(double my) {
        for (int index = 0; index < count; index++) if (my < cardY(index) + step() / 2) return index;
        return count;
    }
}
