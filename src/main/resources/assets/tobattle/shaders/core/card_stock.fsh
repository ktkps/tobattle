#version 150
uniform vec2 StockTilt;
uniform vec2 Burn;
uniform float Opacity;
uniform float Brightness;
in vec2 cardUV;
in vec4 vertexColor;
out vec4 fragColor;
#moj_import <tobattle:card_burn_clip.glsl>

void main(){
    vec2 p=cardUV*vec2(144.0,200.0),q=abs(p-vec2(72.0,100.0))-vec2(64.0,92.0);
    float edge=length(max(q,0.0))+min(max(q.x,q.y),0.0)-8.0;
    if(edge>=0.0||cardBurnCut(cardUV,Burn))discard;
    float axis=dot(cardUV-vec2(0.48,0.40)-StockTilt*0.85,normalize(vec2(0.82,0.57)));
    float reflection=1.0-smoothstep(0.025,0.16,abs(axis));
    // A local varnish reflection capped at 4.5%; no all-over whitening of the print.
    float alpha=reflection*min(length(StockTilt)*0.14,0.045)*Opacity*(1.0-smoothstep(-0.65,0.0,edge));
    fragColor=vec4(vec3(0.90,0.95,1.0)*Brightness*vertexColor.rgb*alpha,alpha);
}
