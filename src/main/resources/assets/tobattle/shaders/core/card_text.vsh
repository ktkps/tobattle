#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
flat out vec4 glyphBounds;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 CardInverse;
out vec2 glyphUV;
out vec2 cardUV;
out vec4 vertexColor;
void main(){
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.0);
    glyphUV=UV0;
    glyphBounds=vec4(vec2(UV1 & ivec2(65535)),vec2(UV2 & ivec2(65535)))/65535.0;
    cardUV=(CardInverse*vec4(Position,1.0)).xy/vec2(144.0,200.0);
    vertexColor=Color;
}
