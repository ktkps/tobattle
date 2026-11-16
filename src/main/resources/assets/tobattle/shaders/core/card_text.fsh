#version 150
uniform sampler2D Sampler0;
uniform float Intensity;
uniform float Opacity;
uniform float Brightness;
uniform vec2 Burn;
in vec2 glyphUV;
flat in vec4 glyphBounds;
in vec2 cardUV;
in vec4 vertexColor;
out vec4 fragColor;
#moj_import <tobattle:card_burn_clip.glsl>

// Integrate source texel coverage over the destination pixel footprint.
// No atlas filtering changes, binary alpha cutoff, or intermediate card-sized text image.
vec4 glyphCoverage(){
    ivec2 size=textureSize(Sampler0,0);
    vec2 p=glyphUV*vec2(size);
    vec2 footprint=clamp(abs(dFdx(p))+abs(dFdy(p)),vec2(.001),vec2(4.0));
    vec2 low=max(p-footprint*.5,glyphBounds.xy*vec2(size)),high=min(p+footprint*.5,glyphBounds.zw*vec2(size));
    if(any(lessThanEqual(high,low)))return vec4(0.0);
    ivec2 first=ivec2(floor(low)),last=ivec2(floor(high));
    vec4 sum=vec4(0.0);
    for(int y=0;y<5;y++){
        int sy=first.y+y;if(sy>last.y)break;
        float wy=max(0.0,min(high.y,float(sy+1))-max(low.y,float(sy)));
        for(int x=0;x<5;x++){
            int sx=first.x+x;if(sx>last.x)break;
            float wx=max(0.0,min(high.x,float(sx+1))-max(low.x,float(sx)));
            vec4 sample=texelFetch(Sampler0,clamp(ivec2(sx,sy),ivec2(0),size-1),0);
            // Intensity font atlases store their coverage in red rather than alpha.
            float coverage=mix(sample.a,sample.r,Intensity);
            vec3 color=Intensity>.5?vec3(1.0):sample.rgb;
            sum+=vec4(color*coverage,coverage)*(wx*wy);
        }
    }
    return sum/(footprint.x*footprint.y);
}
void main(){
    if(cardBurnCut(cardUV,Burn))discard;
    vec4 glyph=glyphCoverage();
    if(glyph.a<.001)discard;
    vec3 color=glyph.rgb/max(glyph.a,.001)*vertexColor.rgb;
    float alpha=glyph.a*vertexColor.a*Opacity;
    fragColor=vec4(clamp(color*Brightness,0.0,1.0)*alpha,alpha);
}
