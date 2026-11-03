#version 150
uniform float AuraTime;
uniform float AuraSeed;
uniform float AuraPower;
in vec2 flameUV;
in vec4 vertexColor;
out vec4 fragColor;

// Coherent low-frequency noise keeps the small halo irregular without isolated flame tips.
float hash(vec2 p){
    vec3 v=fract(vec3(p.xyx)*vec3(0.1031,0.1030,0.0973));
    v+=dot(v,v.yzx+33.33+AuraSeed);
    return fract((v.x+v.y)*v.z);
}
float noise(vec2 p){
    vec2 cell=floor(p),f=fract(p);f=f*f*(3.0-2.0*f);
    return mix(mix(hash(cell),hash(cell+vec2(1,0)),f.x),mix(hash(cell+vec2(0,1)),hash(cell+vec2(1,1)),f.x),f.y);
}
float fbm(vec2 p){
    float sum=0.0,amplitude=0.57;
    for(int i=0;i<4;i++){
        sum+=amplitude*noise(p);
        p=mat2(1.8,1.1,-1.1,1.8)*p+vec2(13.1,7.7);
        amplitude*=0.47;
    }
    return sum;
}
float boxDistance(vec2 p,vec2 halfSize){
    vec2 q=abs(p)-halfSize;
    return length(max(q,0.0))+min(max(q.x,q.y),0.0);
}
void main(){
    // Local fixed pixel grid: rotating/scaling a card never causes screen-space shimmer.
    vec2 p=(floor(flameUV*vec2(192.0,260.0)/3.0)+0.5)*3.0-vec2(96.0,130.0);
    float time=AuraTime;
    vec2 flow=p*0.027+vec2(time*0.11,time*0.34);
    vec2 warp=vec2(noise(flow*0.65+vec2(0.0,time*0.08)),noise(flow*0.72+vec2(17.0,3.0)))-0.5;
    float variation=fbm(flow+warp*0.65+AuraSeed*vec2(0.71,0.37));
    // Rounded card envelope with gentle moving bulges, rather than long tongues.
    float distance=boxDistance(p+warp*3.0,vec2(43.0,62.0))-5.0;
    float upward=smoothstep(-50.0,70.0,-p.y);
    float reach=clamp(8.5+AuraPower*0.7+upward*0.8+(variation-0.5)*22.0,3.0,15.0);
    float heat=1.0-smoothstep(-1.5,reach,distance);
    if(heat<0.035)discard;
    float band=floor(heat*6.0)/6.0;
    vec3 tint=vertexColor.rgb;
    vec3 color=mix(tint*0.48,tint,band);
    color=mix(color,vec3(0.94,0.97,1.0),smoothstep(0.72,1.0,band)*0.25);
    float alpha=heat*0.68*vertexColor.a;
    fragColor=vec4(color,alpha);
}
