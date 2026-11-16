package com.ktkps.tobattle.client.table;

/** Shared layout metrics and explicit drawing bands. Card-local depth never escapes a flat surface. */
public final class BattleUiTheme {
    private BattleUiTheme() {}
    public static final float TABLE = 0, PILES = 20, OBJECTS = 100, OBJECT_SPAN = 700;
    public static final float HUD = 1000, EFFECTS = 1050, HISTORY = 1100, PREVIEW = 1200, CHOICE = 1400, OUTCOME = 1700, MENU = 1900;
    public static final int CARD_WIDTH = 144, CARD_HEIGHT = 200, GALLERY_SIZE = 5;
    public static final int ALLY_COLOR=0xFF72DB8C,ENEMY_COLOR=0xFFF07170;
    public static BattleFrame.Rect endTurn(BattleLayout layout) { return new BattleFrame.Rect(8,layout.height/2-10,68,20); }
    public static BattleFrame.Rect historyStrip(BattleLayout layout) {return new BattleFrame.Rect(layout.width-32,3,30,layout.height-6);}
    public static BattleFrame.Rect historyIcon(BattleLayout layout,int index) {
        var strip=historyStrip(layout);return new BattleFrame.Rect(strip.x()+3,strip.y()+6+index*28,24,24);
    }
    public static float galleryX(BattleLayout layout,int index,int count,int page) {
        int first=page*GALLERY_SIZE, visible=Math.min(GALLERY_SIZE,count-first);
        return layout.width/2+(index-first-(visible-1)/2f)*84;
    }
    public static BattleFrame.Rect galleryCard(BattleLayout layout,int index,int count,int page) {
        return new BattleFrame.Rect(galleryX(layout,index,count,page)-36,layout.height/2-76,72,100);
    }
}
