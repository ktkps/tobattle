#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 FoilLight;

out vec2 cardUV;
out vec4 vertexColor;
out vec3 materialLight;
out vec3 surfaceNormal;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    cardUV = UV0;
    vertexColor = Color;
    materialLight = FoilLight;
    surfaceNormal = vec3(0.0, 0.0, 1.0);
}
