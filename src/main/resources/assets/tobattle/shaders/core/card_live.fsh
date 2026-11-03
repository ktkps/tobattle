#version 150
uniform float ArtTime;
uniform int Family;
uniform vec4 Shape;
uniform vec4 PatternA;
uniform vec4 PatternB;
uniform vec4 Viewport;
uniform vec3 Dark;
uniform vec3 Mid;
uniform vec3 Light;
uniform vec4 ColorModulator;
in vec2 artUV;
in vec4 vertexColor;
out vec4 fragColor;
const float TAU=6.283185307;

float hash(float n){return fract(sin(n*127.1+Shape.w*71.9)*43758.5453);}

// Backtrace the artwork through downward lanes, with broad folds and lateral eddies.
vec2 flowPosition(vec2 p,float phase,float t){
    float age=(phase-0.5)*10.0;
    float lane=0.5+0.5*sin(p.x*0.045+Shape.w);
    vec2 velocity=vec2(1.8*sin(p.y*0.023+Shape.w),10.0+4.0*lane);
    vec2 q=p-velocity*age;
    q+=vec2(14.0*sin(p.y*0.028-7.0*t+Shape.w)
                +7.0*sin(p.x*0.046+p.y*0.012-11.0*t),
             7.0*sin(p.x*0.036-9.0*t+Shape.w));
    return q;
}

float artwork(vec2 q,float t){
    vec2 center=Shape.xy+vec2(sin(3.0*t+Shape.w)*3.0,sin(4.0*t+Shape.w)*2.0);
    vec2 delta=q-center;
    float radius=length(delta);
    float angle=Shape.z+0.06*sin(t);
    float gradient=clamp(dot(delta,vec2(cos(angle),sin(angle)))/108.0+0.5,0.0,1.0);
    float pattern=0.0,amplitude=0.15;
    if(Family==0){
        float a=radius>0.001?atan(delta.y,delta.x):0.0;
        pattern=sin(a*PatternA.x+Shape.w+0.35*sin(2.0*t))*clamp(radius/40.0,0.0,1.0);
        amplitude=0.22;
    }else if(Family==1){
        vec2 diamond=fract(vec2(q.x+q.y,q.x-q.y)/PatternA.y);
        pattern=(abs(diamond.x-0.5)+abs(diamond.y-0.5)-0.5)*2.0;
        amplitude=0.19;
    }else if(Family==2){
        float row=floor(q.y/PatternA.z);
        vec2 local=mod(vec2(q.x+mod(row,2.0)*PatternA.z*0.5,q.y),PatternA.z)-PatternA.z*0.5;
        float edge=length(local)-PatternA.z*0.24;
        pattern=mix(1.0,-0.25,smoothstep(-0.65,0.65,edge));
        amplitude=0.20;
    }else if(Family==3){
        pattern=sin(q.y*PatternB.x+sin(q.x*PatternB.y+Shape.w)*2.2);
        amplitude=0.17;
    }else if(Family==4){
        pattern=sin(radius*PatternB.z+Shape.w+0.45*sin(3.0*t));
    }else if(Family==5){
        pattern=sin((q.x+q.y)/PatternB.w*TAU+Shape.w);
        amplitude=0.20;
    }else{
        vec2 hex=vec2(q.x*0.5773503-q.y/3.0,2.0*q.y/3.0)/10.0;
        pattern=sin(hex.x*6.28)*cos(hex.y*6.28);
        amplitude=0.19;
    }
    float glow=exp(-pow(radius/PatternA.w,2.0));
    float value=0.12+0.42*gradient+amplitude*pattern+0.62*glow;
    value*=1.0-0.28*pow(clamp(radius/80.0,0.0,1.0),2.0);
    return clamp(value,0.0,1.0);
}

void main(){
    vec2 edge=abs((artUV-0.5)*Viewport.xy)-(Viewport.xy*0.5-Viewport.z);
    float distanceToEdge=length(max(edge,0.0))+min(max(edge.x,edge.y),0.0)-Viewport.z;
    if(distanceToEdge>=0.0)discard;
    float alpha=(1.0-smoothstep(-max(fwidth(distanceToEdge),0.01),0.0,distanceToEdge))*vertexColor.a*ColorModulator.a;

    // Stable logical pixels; only the underlying artwork flows, not the card or pixel grid.
    vec2 p=floor(artUV*vec2(144.0,200.0*Viewport.w))+0.5;
    float t=ArtTime*TAU/120.0;
    float phase=fract(ArtTime/10.0+Shape.w/TAU);
    float otherPhase=fract(phase+0.5);
    // Each stream has zero weight and zero weight slope when its travel resets.
    // The second stream is then fully visible, keeping the flow continuous.
    float weight=0.5-0.5*cos(TAU*phase);
    float value=artwork(flowPosition(p,phase,t),t)*weight
               +artwork(flowPosition(p,otherPhase,t),t)*(1.0-weight);
    // Continuous palette avoids crawling quantization thresholds during slow movement.
    vec3 color=value<0.5?mix(Dark,Mid,value*2.0):mix(Mid,Light,(value-0.5)*2.0);
    for(int i=0;i<7;i++){
        float index=float(i);
        vec2 position=vec2(6.0+hash(index+11.0)*132.0,6.0+hash(index+37.0)*188.0);
        if(length(position-Shape.xy)<36.0)continue;
        vec2 d=abs(p-floor(position));
        float spark=max((1.0-step(0.6,d.x))*(1.0-step(1.6,d.y)),
                        (1.0-step(1.6,d.x))*(1.0-step(0.6,d.y)));
        float glint=0.35+0.25*sin(24.0*t+index);
        color=mix(color,Light,spark*glint);
    }
    fragColor=vec4(color*vertexColor.rgb*ColorModulator.rgb,alpha);
}
