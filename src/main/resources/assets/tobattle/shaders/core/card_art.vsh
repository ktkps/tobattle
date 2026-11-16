#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec2 printUV;
void main(){
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.0);
    // FBO bottom row stores v=0, matching the former top-first NativeImage data upload.
    printUV=vec2(UV0.x,1.0-UV0.y);
}
