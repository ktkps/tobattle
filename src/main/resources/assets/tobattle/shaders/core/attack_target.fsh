#version 150
#moj_import <tobattle:card_shape.glsl>
in vec2 screenPoint;
in vec4 vertexColor;
uniform vec4 Card;
uniform float Angle;
uniform vec2 Normal;
// corner radius, lethal forecast, impact flash
uniform vec3 Mark;
uniform vec3 Tint;
uniform float EffectTime;
uniform float Opacity;
uniform vec4 ColorModulator;
out vec4 fragColor;
void main(){
    float c=cos(Angle),s=sin(Angle);
    vec2 delta=screenPoint-Card.xy;
    vec2 p=vec2(c*delta.x+s*delta.y,-s*delta.x+c*delta.y);
    vec2 normal=vec2(c*Normal.x+s*Normal.y,-s*Normal.x+c*Normal.y);
    vec2 tangent=vec2(-normal.y,normal.x);
    float halfLength=dot(abs(normal),Card.zw);
    float halfSpan=dot(abs(tangent),Card.zw);
    float along=dot(p,normal),across=dot(p,tangent);
    float scale=max(.25,min(Card.z,Card.w)/40.0);
    // The rounded card boundary provides one narrow light band, including the corners.
    float distance=cardShapeDistance(p+Card.zw,Card.zw*2.0,Mark.x);
    // Full facing edge and the nearest third of both adjacent edges.
    float fade=clamp((along-halfLength/3.0)/(halfLength*2.0/3.0),0.0,1.0);
    float side=pow(fade*fade*(3.0-2.0*fade),1.2);
    float centre=.72+.28*(1.0-smoothstep(.25,1.0,abs(across)/max(halfSpan,1.0)));
    float inward=1.0-smoothstep(scale*1.2,scale*3.0,-distance);
    float core=exp(-pow(distance/max(scale*.75,.45),2.0));
    float halo=exp(-pow(distance/max(scale*4.5,.8),2.0))*inward;
    float activity=.83+.07*sin(EffectTime*2.4)+Mark.y*.05;
    float light=(core*.55+halo*.34)*centre*activity*(1.0+Mark.z*1.2);
    float backing=exp(-pow(distance/max(scale*2.3,.7),2.0))*.18;
    float alpha=max(light,backing)*side*inward*Opacity;
    if(alpha<.008)discard;
    vec3 lightColor=mix(Tint,vec3(1.0),Mark.z*.45);
    vec3 color=mix(vec3(.035,.045,.055),lightColor,clamp(light/max(backing,.001),0.0,1.0));
    fragColor=vec4(color,min(alpha,1.0))*vertexColor*ColorModulator;
}
