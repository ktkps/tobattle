#version 150
uniform sampler2D SubjectSampler;
uniform sampler2D BackgroundSampler;
uniform float CoarsePass;
uniform sampler2D FoilMaskSampler;
uniform float FoilColorSeed;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
in vec3 materialLight;
in vec3 surfaceNormal;
in vec3 sceneLight;
in vec2 cardUV;
in vec4 vertexColor;
out vec4 fragColor;

#moj_import <tobattle:foil_material.glsl>

void main() {
    // Alpha carries a material tag: inner foil, exposed side, or printed face.
    bool interior = vertexColor.a < 0.65;
    bool fin = vertexColor.a >= 0.72 && vertexColor.a < 0.82;
    vec2 uv = vec2(cardUV.x, 1.0-cardUV.y);
    // Extend the printed edge into the seal before blending to bare foil.
    vec2 printUV = vec2(uv.x, clamp(uv.y, 0.051, 0.949));
    vec3 printColor = interior ? vec3(1.0) : (CoarsePass > 0.5 ? texture(BackgroundSampler, (floor(printUV*vec2(160.0,100.0))+0.5)/vec2(160.0,100.0)).rgb : texture(SubjectSampler, printUV).rgb);
    vec2 masks = interior ? vec2(0.0) : texture(FoilMaskSampler, uv).rg;
    if (CoarsePass > 0.5) masks.r = 0.0;
    vec3 n = normalize(surfaceNormal);
    // One sheet covers the whole circumference; only the end seals, rear lap
    // and inner wall expose aluminium. Printed sides use the same foil mask.
    float seal = smoothstep(0.435, 0.478, abs(cardUV.y - 0.5));
    float lap = fin ? 1.0 - smoothstep(0.001, 0.014, uv.x) : 0.0;
    float metalArea = interior ? 1.0 : max(seal, lap);
    vec3 keyLight=normalize(Light0_Direction);
    vec3 fillLight=normalize(Light1_Direction);
    float diffuse = clamp(max(0.0,dot(n,keyLight))*.8+max(0.0,dot(n,fillLight))*.2,0.0,1.0);
    diffuse=floor(diffuse*6.0+0.5)/6.0;
    vec3 color = printColor * (0.78 + diffuse * 0.22);

    // Original restrained silver response: broad reflection bands broken by
    // small foil creases. Sheet coordinates stay continuous around the sides.
    vec2 pixel = floor(vec2((cardUV.x * 640.0 - 176.0) / 4.0, cardUV.y * 100.0));
    float angle = n.x * 0.65 + n.y * 0.35;
    float crease = floor((pixel.x + pixel.y * 0.4) / 5.0) * 0.045;
    float band = abs(fract(pixel.y / 38.0 + pixel.x / 96.0 + angle + crease) - 0.5);
    float reflection = 1.0 - smoothstep(0.04, 0.19, band);
    float glint = 1.0 - smoothstep(0.015, 0.045, band);
    reflection=floor(reflection*8.0+0.5)/8.0;
    glint=floor(glint*5.0+0.5)/5.0;
    float silver = 0.37 + 0.20 * diffuse + 0.25 * reflection + 0.16 * glint;
    if (!interior) {
        float grooves = mod(floor((fin ? pixel.y : pixel.x) / 2.0), 2.0);
        silver -= grooves * 0.09;
    }
    if (interior) silver *= 0.82 + 0.18 * cardUV.y;
    vec3 foil = vec3(silver * 0.96, silver * 0.98, silver);
    color = mix(color, foil, metalArea);
    masks *= 1.0 - metalArea;
    if (masks.r > 0.001) {
        vec3 coating = metal(cardUV, 0.65, 0.8, 1100.0, printColor, 0.7, 0.2);
        color = mix(color, coating, masks.r * 0.65);
    }
    if (masks.g > 0.001) {
        // No visible ink outside the reflection. At the neutral pose the finite
        // highlight is centred on the front panel, then follows the tilted normal.
        vec2 panel=(uv-.5)*vec2(640.0/288.0,1.0);
        vec2 field=panel+vec2(n.x,-n.y)*.85;
        float radius=length(field/vec2(.28,.30));
        float shine=(1.0-smoothstep(.18,1.0,radius))*smoothstep(0.0,.3,n.z);
        vec3 tint=foilHue(uv.x*.90+uv.y*.45+(n.x-n.y)*.25+.12);
        vec3 lettering=tint*(.90+shine*.35)+vec3(shine*.08);
        color=mix(color,reflectionColor(lettering),masks.g*shine);
    }
    float ink = interior ? 0.0 : texture(FoilMaskSampler,uv).b * (1.0-metalArea);
    fragColor = vec4(color * sceneLight * vertexColor.rgb, CoarsePass < -0.5 ? 0.5+0.5*ink : 1.0);
}
