#version 150
uniform float Tier;
uniform float CollectorFinish;
in vec3 materialLight;
uniform float Glint;
uniform vec2 Flow;
uniform vec2 Burn;
uniform float Opacity;
uniform float Brightness;
in vec2 cardUV;
out vec4 fragColor;
#moj_import <tobattle:card_burn_clip.glsl>
#moj_import <tobattle:collector_pose.glsl>

void main(){
    if(cardBurnCut(cardUV,Burn))discard;
    // Match the nameplate's whole-pixel chamfer exactly; each logical pixel has one colour.
    vec2 cell=floor(cardUV*vec2(144.0,200.0))-vec2(67.0,141.0);
    if(any(lessThan(cell,vec2(0.0)))||any(greaterThanEqual(cell,vec2(10.0,6.0))))discard;
    float cut=max(0.0,2.0-min(cell.y,5.0-cell.y));
    if(cell.x<cut||cell.x>=10.0-cut)discard;
    vec2 p=cell+vec2(.5)-vec2(5.0,3.0);
    float size=5.0;
    vec3 base=Tier<.5?vec3(.88,.88,.84):(Tier<1.5?vec3(.06,.65,.18):(Tier<2.5?vec3(.58,.10,.86):vec3(.88,.055,.025)));
    // A faceted crown: the bevel stays fixed while light moves within the raised table.
    bool upper=cell.y<1.0;
    bool lower=cell.y>=5.0;
    bool left=cell.x<=cut+1.0;
    bool right=cell.x>=8.0-cut;
    float facet=lower?.28:(right?.43:(left?.66:.93));
    // Continuous colour refraction across the entire gem, without fixed left/right colour zones.
    float hue=.5+.5*sin(Flow.x+Flow.y+cell.x*.55+cell.y*.38+.35*sin(cell.x*.7-Flow.x));
    vec3 warm=hue<.5?mix(vec3(1.0,.28,.18),vec3(1.0,.47,.18),smoothstep(0.0,.5,hue))
                       :mix(vec3(1.0,.47,.18),vec3(1.0,.66,.25),smoothstep(.5,1.0,hue));
    vec3 arcane=hue<.5?mix(vec3(.70,.35,.98),vec3(.84,.38,.97),smoothstep(0.0,.5,hue))
                         :mix(vec3(.84,.38,.97),vec3(.97,.46,.86),smoothstep(.5,1.0,hue));
    if(Tier>2.5)base=warm;
    else if(Tier>1.5)base=arcane;
    vec3 crystal=base*facet;
    vec3 reflection=Tier>2.5?vec3(1.0,.70,.20):vec3(.95,.98,1.0);
    if(upper)crystal=mix(base,reflection,.56);
    // An inset reflection on the table and a short top-left edge define depth at 10x6 pixels.
    if(cell.y==1.0&&cell.x>=3.0&&cell.x<=5.0)crystal=mix(base,reflection,.36);
    // Energy sloshes behind the fixed cut faces, evaluated once per logical pixel.
    float wave=2.7+.65*sin(cell.x*.75-Flow.x+Flow.y)+.30*sin(cell.x*.4+2.0*Flow.x+Flow.y);
    float depth=cell.y-wave;
    float crest=exp(-depth*depth*2.8);
    float current=.5+.5*sin(cell.x*.9-cell.y*1.1+Flow.x*2.0+Flow.y);
    float energy=floor(clamp(crest*.8+step(0.0,depth)*current*.35,0.0,1.0)*4.0)/4.0;
    vec3 glow=Tier<.5?vec3(1.0,.99,.94):(Tier<1.5?vec3(.38,.99,.39):(Tier<2.5?mix(arcane,vec3(.91,.70,1.0),.28):mix(warm,vec3(1.0,.94,.36),.20)));
    if(!upper&&!lower&&!left&&!right)crystal=mix(crystal*(Tier>1.5?.94:.78),glow,(Tier>1.5?.18+energy*.28:energy*(.30+Tier*.055)));
    float band=1.0-smoothstep(.04,.16,abs(p.x/size+.35*p.y/size-Glint));
    crystal=mix(crystal,vec3(1.0,.97,.85),band*.65);
    // A restrained neutral reflection shares the collector sweep, without coating the gem in foil.
    vec2 movement=cf_movement();
    vec2 pixelUV=(cell+vec2(67.5,141.5))/vec2(144.0,200.0);
    float axis=cf_reflectionAxis(pixelUV,movement);
    float sweep=1.0-smoothstep(.03,.25,abs(axis));
    vec3 facetNormal=normalize(vec3(p*vec2(.17,.20),1.0));
    vec3 halfLight=normalize(vec3(vec2(.60,-.25)-movement*.8,1.4));
    float collectorReflection=pow(max(0.0,dot(facetNormal,halfLight)),16.0)*sweep*CollectorFinish*.12;
    vec3 color=mix(crystal,vec3(.96,.98,1.0),collectorReflection);
    float alpha=Opacity;
    fragColor=vec4(clamp(color*Brightness,0.0,1.0)*alpha,alpha);
}
