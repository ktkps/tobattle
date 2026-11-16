#version 150

uniform sampler2D SubjectSampler;
uniform sampler2D BackgroundSampler;
uniform sampler2D FoilMaskSampler;
uniform float FoilColorSeed;
uniform float SilverFoil;
uniform float OverlayOnly;
uniform vec3 OverlayBounds;
uniform float LivingArt;
uniform vec2 ArtMotion;
uniform vec3 SubjectMotion;
uniform vec2 SubjectAnchor;
uniform vec2 Burn;
uniform float Opacity;
uniform float Brightness;
in vec3 materialLight;
in vec3 surfaceNormal;
in vec2 cardUV;
in vec4 vertexColor;
out vec4 fragColor;

#moj_import <tobattle:foil_material.glsl>
#moj_import <tobattle:collector_pose.glsl>
#moj_import <tobattle:collector_foil.glsl>
#moj_import <tobattle:card_burn_clip.glsl>

// Deform the artwork locally. The print boundary, reading panels and light source stay fixed.
vec2 flowingArtwork(vec2 uv){
    float edge=smoothstep(0.0,0.08,uv.x)*smoothstep(0.0,0.08,1.0-uv.x)
              *smoothstep(0.0,0.05,uv.y)*(1.0-smoothstep(0.55,0.76,uv.y));
    vec2 current=vec2(sin(ArtMotion.x+uv.y*5.4)+0.35*sin(ArtMotion.y+uv.x*7.2),
                      cos(ArtMotion.y+uv.x*4.0)+0.30*sin(ArtMotion.x+uv.y*3.1));
    return uv+current*vec2(0.036,0.028)*edge*LivingArt;
}
vec4 movingSubject(vec2 uv){
    vec2 p=(uv-SubjectAnchor)*vec2(144.0,200.0)-SubjectMotion.xy;
    float c=cos(SubjectMotion.z),s=sin(SubjectMotion.z);
    p=vec2(c*p.x+s*p.y,-s*p.x+c*p.y);
    vec2 source=SubjectAnchor+p/vec2(144.0,200.0);
    if(any(lessThan(source,vec2(0.0)))||any(greaterThan(source,vec2(1.0))))return vec4(0.0);
    return texture(SubjectSampler,vec2(source.x,1.0-source.y));
}
void main() {
    if (SilverFoil > 0.5) {
        // Low-poly silver: facet normals provide the shape, with broad restrained lighting.
        vec3 n = normalize(surfaceNormal);
        vec3 lightDirection = normalize(vec3(-0.45, 0.65, 0.85));
        float diffuse = max(0.0, dot(n, lightDirection));
        float highlight = pow(max(0.0, dot(n, normalize(lightDirection + vec3(0.0, 0.0, 1.0)))), 12.0);
        float silver = 0.43 + 0.26 * diffuse + 0.12 * highlight;
        // Simple coarse seal marks, without normal-map ripples or screen-space pixelation.
        float seal = step(0.45, abs(cardUV.y - 0.5));
        float groove = mod(floor(cardUV.x * 32.0), 2.0);
        silver -= seal * groove * 0.07;
        // Half-alpha is the explicit inner shell material tag, not transparency.
        bool interior = vertexColor.a < 0.75;
        vec3 wrapperPrint = interior ? vec3(1.0) : texture(SubjectSampler, vec2(cardUV.x, 1.0-cardUV.y)).rgb;
        vec3 printed = vec3(silver * 0.98, silver, silver * 1.02) * wrapperPrint;
        vec2 foilMasks = texture(FoilMaskSampler, vec2(cardUV.x, 1.0-cardUV.y)).rg;
        if (interior) foilMasks = vec2(0.0);
        float foilMask = foilMasks.r;
        if (foilMask > 0.001) {
            vec3 coating = metal(cardUV, 0.65, 0.8, 1100.0, wrapperPrint, 0.7, 0.2);
            printed = mix(printed, coating, foilMask * 0.65);
        }
        if (foilMasks.g > 0.001) {
            // Hidden ornament changes only the reflected spectrum, never the base print.
            vec2 spectrum = diffraction(viewDirection(cardUV), normalize(vec3(0.60,-0.25,1.0)), vec2(0.796,0.605), 1100.0, 0.8);
            float reflection = smoothstep(0.10,0.65,spectrum.y);
            printed = mix(printed, wavelength(spectrum.x), foilMasks.g * reflection * 0.70);
        }
        fragColor = vec4(printed * vertexColor.rgb, 1.0);
        return;
    }
    vec2 p = cardUV * vec2(144.0, 200.0);
    vec3 bounds=OverlayOnly>0.5?OverlayBounds:vec3(144.0,200.0,8.0);
    vec2 halfSize=bounds.xy*0.5;
    vec2 edge = abs(p-halfSize)-(halfSize-vec2(bounds.z));
    float distanceToEdge = length(max(edge, 0.0)) + min(max(edge.x, edge.y), 0.0) - bounds.z;
    if (distanceToEdge >= 0.0) discard;
    float rounded = 1.0 - smoothstep(-0.65, 0.0, distanceToEdge);
    if(OverlayOnly>0.5){
        if(cardBurnCut(cardUV,Burn))discard;
        // Collector foil lies over the whole finished card, lettering included.
        vec4 foil=collectorFoil(cardUV,distanceToEdge)*rounded;
        fragColor=vec4(foil.rgb*Brightness*Opacity*vertexColor.rgb,foil.a*Opacity);
        return;
    }
    vec4 subject = movingSubject(cardUV);
    vec3 base = texture(BackgroundSampler,flowingArtwork(cardUV)).rgb;
    // The art stays honest; the foil itself is drawn by the overlay pass above the lettering.
    vec3 color=base*0.94;
    // Original colored print is opaque above the coating; no gray lift or hue replacement.
    color=color*(1.0-subject.a)+subject.rgb;
    float alpha = rounded * vertexColor.a;
    fragColor = vec4(clamp(color, 0.0, 1.0) * vertexColor.rgb * alpha, alpha);
}
