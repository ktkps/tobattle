#version 150
uniform vec2 SceneFocus;
uniform vec2 SceneRadius;
uniform vec4 SceneFlow;
uniform vec3 PaletteDark;
uniform vec3 PaletteMid;
uniform vec3 PaletteLight;
uniform float Variation;
in vec2 printUV;
out vec4 fragColor;
float squared(float v){return v*v;}
vec3 inkMix(vec3 a,vec3 b,float t){return floor(mix(a,b,t)*255.0+0.5)/255.0;}
void main(){
    float phase=Variation*0.37,angle=SceneFlow.x+(Variation-3.5)*0.025;
    float c=cos(angle),s=sin(angle),bend=SceneFlow.y,twist=SceneFlow.z;
    float dx=printUV.x-SceneFocus.x,dy=(printUV.y-SceneFocus.y)*1.35;
    float d=dx*dx+dy*dy+0.12;
    float flow=dx*c+dy*s+bend*(dx*dx-dy*dy)+twist*dx*dy/d;
    float inlay=smoothstep(-0.28,0.28,sin(flow*14.0+phase));
    float focus=squared(dx/SceneRadius.x)+squared((printUV.y-SceneFocus.y)/SceneRadius.y);
    float glow=exp(-focus*1.3);
    float key=exp(-squared((dx+0.15)/0.25)-squared((printUV.y-SceneFocus.y+0.10)/0.20));
    float ground=exp(-squared(dx/0.33)-squared((printUV.y-SceneFlow.w)/0.026));
    float shade=clamp(0.12+glow*0.30+key*0.13+inlay*0.055-ground*0.10,0.0,1.0);
    vec3 base=shade<0.5?inkMix(PaletteDark,PaletteMid,shade*2.0):inkMix(PaletteMid,PaletteLight,shade*2.0-1.0);
    base=inkMix(base,PaletteLight,inlay*0.025*glow);
    float reading=smoothstep(0.54,0.74,printUV.y);
    vec3 quiet=inkMix(PaletteDark,PaletteMid,0.55+clamp(printUV.y-0.74,0.0,0.26)*0.16);
    fragColor=vec4(inkMix(base,quiet,reading),1.0);
}
