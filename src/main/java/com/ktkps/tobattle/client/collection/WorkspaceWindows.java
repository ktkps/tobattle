package com.ktkps.tobattle.client.collection;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import com.ktkps.tobattle.client.render.GuiRenderScope;
import java.util.*;
import java.nio.file.*;

/** Back-to-front ownership order and a single captured pointer for desktop windows. */
final class WorkspaceWindows {
    private final List<WorkspaceWindow> windows=new ArrayList<>();
    private final Map<String,WorkspaceWindowGeometry.Rect> defaults=new HashMap<>();
    private final Path file=Minecraft.getInstance().gameDirectory.toPath().resolve("config/tobattle-admin-windows.json");
    private WorkspaceWindow captured,focused;
    private int operation,capturedButton;
    private double grabX,grabY;
    private int startX,startY,startW,startH;
    private int width,height;
    private float scale=1;
    private WorkspaceWindow titleClicked;
    private long titleClickedAt;
    private boolean restoreOnDrag;
    WorkspaceWindows(WorkspaceWindow...entries){
        windows.addAll(List.of(entries));for(var window:windows)defaults.put(window.id,window.bounds());
        try{
            if(Files.exists(file)){
                Map<String,int[]> values=new Gson().fromJson(Files.readString(file),new TypeToken<Map<String,int[]>>(){}.getType());
                var zoom=values.get("_scale");if(zoom!=null&&zoom.length==1)scale=new WorkspaceScale(zoom[0]/1000f).value();
                for(var window:windows){var value=values.get(window.id);if(window.persistent()&&value!=null&&value.length>=5){window.x=value[0];window.y=value[1];window.width=value[2];window.height=value[3];window.open=value[4]!=0;window.positioned=true;window.restored=window.bounds();window.maximized=false;}}
            }
        }catch(Exception ignored){/* A damaged local layout must not prevent opening the editor. */}
    }
    float scale(){return scale;}
    void scale(float value){scale=value;}
    void cancelPointer(){if(captured!=null)captured.cancelPointer();captured=null;titleClicked=null;restoreOnDrag=false;}
    private void placeDefault(WorkspaceWindow window){
        boolean maximize=window.maximized;var size=defaults.get(window.id);window.maximized=false;window.width=Math.min(size.width(),Math.max(1,width-16));window.height=Math.min(size.height(),Math.max(1,height-WorkspaceSkin.BAR-12));window.x=(width-window.width)/2;window.y=WorkspaceSkin.BAR+6;window.positioned=true;if(maximize){window.restored=window.bounds();window.maximized=true;}window.constrain(width,height);
    }
    void resize(int width,int height){this.width=width;this.height=height;for(var window:windows){window.blur();if(!window.positioned)placeDefault(window);else window.constrain(width,height);}}
    WorkspaceWindow at(double x,double y){for(int i=windows.size()-1;i>=0;i--){var w=windows.get(i);if(w.open&&(w.contains(x,y)||w.overlayContains(x,y)||w.resizeAt(x,y)!=0))return w;}return null;}
    private void closeWindow(WorkspaceWindow window){window.open=false;window.blur();if(captured==window)cancelPointer();if(focused==window)focused=windows.stream().filter(w->w.open).reduce((a,b)->b).orElse(null);save();}
    void hide(String id){for(var w:windows)if(w.id.equals(id)){closeWindow(w);return;}}
    void show(String id){var window=windows.stream().filter(w->w.id.equals(id)).findFirst().orElseThrow();if(!window.open&&window.maximized){window.maximized=false;if(window.restored!=null)window.bounds(window.restored);if(width>0&&height>0)window.constrain(width,height);}
        window.open=true;focus(window);save();}
    private void focus(WorkspaceWindow window){for(var w:windows)if(w!=window)w.blur();focused=window;windows.remove(window);windows.add(window);}
    boolean press(double x,double y,int button){
        if(focused!=null&&focused.open&&focused.dismissOverlay(x,y))return true;
        if(captured!=null)return true;var window=at(x,y);if(window==null){for(var w:windows)w.blur();focused=null;return false;}
        focus(window);
        boolean overlay=window.overlayContains(x,y);
        boolean header=!overlay&&WorkspaceWindow.at(x,y,window.x,window.y,window.width,WorkspaceWindow.HEADER);
        if(button==0&&header&&x>=window.x+window.width-22){closeWindow(window);return true;}
        if(button==0&&header&&x>=window.x+window.width-42){window.toggleMaximized(width,height);save();return true;}
        long now=System.nanoTime();
        if(button==0&&header&&titleClicked==window&&now-titleClickedAt<350_000_000L){titleClicked=null;window.toggleMaximized(width,height);save();return true;}
        int edge=button==0&&!overlay?window.resizeAt(x,y):0;
        operation=edge!=0?edge:button==0&&header?-1:0;restoreOnDrag=operation==-1&&window.maximized;
        if(header&&operation==-1){
            titleClicked=window;titleClickedAt=now;
        }
        if(operation!=0)window.blur();
        captured=window;capturedButton=button;grabX=x;grabY=y;startX=window.x;startY=window.y;startW=window.width;startH=window.height;
        if(operation==0)window.click(x,y,button);return true;
    }
    boolean move(double x,double y){
        if(captured==null)return false;
        if(operation==-1){
            if(restoreOnDrag){if(Math.hypot(x-grabX,y-grabY)<=4)return true;captured.toggleMaximized(width,height);captured.x=(int)x-captured.width/2;captured.y=(int)y-10;captured.constrain(width,height);startX=captured.x;startY=captured.y;grabX=x;grabY=y;restoreOnDrag=false;titleClicked=null;}
            captured.x=startX+(int)(x-grabX);captured.y=startY+(int)(y-grabY);if(Math.hypot(x-grabX,y-grabY)>4)titleClicked=null;}
        else if(operation>0)captured.bounds(WorkspaceWindowGeometry.resize(new WorkspaceWindowGeometry.Rect(startX,startY,startW,startH),operation,(int)(x-grabX),(int)(y-grabY),Math.min(captured.minimumWidth(),Math.max(1,width-8)),Math.min(captured.minimumHeight(),Math.max(1,height-WorkspaceSkin.BAR-8))));
        else captured.move(x,y);
        captured.constrain(width,height);return true;
    }
    boolean release(double x,double y,int button){if(captured==null)return false;if(button!=capturedButton)return true;var window=captured;captured=null;restoreOnDrag=false;if(operation==0)window.release(x,y,button);if(focused!=null&&!focused.open)focused=windows.stream().filter(w->w.open).reduce((a,b)->b).orElse(null);save();return true;}
    boolean scroll(double x,double y,double amount){var window=at(x,y);if(window==null)return false;window.scroll(x,y,amount);return true;}
    boolean key(int key,int scan,int modifiers){return focused!=null&&focused.open&&focused.key(key,scan,modifiers);}
    boolean character(char c,int modifiers){return focused!=null&&focused.open&&focused.character(c,modifiers);}
    boolean typing(){return focused!=null&&focused.open&&focused.typing();}
    boolean closeOverlay(){return focused!=null&&focused.open&&focused.closeOverlay();}
    boolean closeTop(){for(int i=windows.size()-1;i>=0;i--)if(windows.get(i).open){closeWindow(windows.get(i));return true;}return false;}
    void render(GuiGraphics g,int mx,int my){
        int first=0;for(int i=0;i<windows.size();i++)if(windows.get(i).open&&windows.get(i).maximized)first=i;
        for(int i=first;i<windows.size();i++){var w=windows.get(i);if(!w.open)continue;
            try(var pose=GuiRenderScope.pose(g)){g.pose().translate(0,0,2600+i*180);boolean hovered=at(mx,my)==w;w.render(g,hovered?mx:-10000,hovered?my:-10000,w==focused);}
        }
    }
    void save(){try{var values=new LinkedHashMap<String,int[]>();values.put("_scale",new int[]{Math.round(scale*1000)});for(var w:windows){if(!w.persistent())continue;var rect=w.maximized&&w.restored!=null?w.restored:w.bounds();values.put(w.id,new int[]{rect.x(),rect.y(),rect.width(),rect.height(),w.open?1:0,w.maximized?1:0});}Files.createDirectories(file.getParent());Files.writeString(file,new Gson().toJson(values));}catch(java.io.IOException ignored){}}
}
