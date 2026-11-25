#version 150
uniform sampler2D Sampler0;
uniform sampler2D DepthSampler;
uniform sampler2D SharpSampler;
uniform vec2 SharpUvScale;
uniform vec2 SharpUvOffset;
uniform vec2 PrintGrid;
uniform vec2 UvScale;
in vec2 texCoord;
out vec4 fragColor;
void main(){
    vec2 uv=texCoord*UvScale;
    vec4 color=texture(Sampler0,uv);
    if(color.a<0.01)discard;
    gl_FragDepth=texture(DepthSampler,uv).r;
    // Three print cells per shell cell, with the same object-relative origin.
    vec2 printCoord=texCoord;
    if(PrintGrid.x>0.0 && PrintGrid.y>0.0)
        printCoord=(floor(texCoord*PrintGrid)+0.5)/PrintGrid;
    vec4 sharp=texture(SharpSampler,printCoord*SharpUvScale+SharpUvOffset);
    float ink=clamp((sharp.a-0.5)*2.0,0.0,1.0);
    fragColor=vec4(mix(color.rgb,sharp.rgb,ink),1.0);
}
