#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 FoilLight;
out vec2 cardUV;
out vec4 vertexColor;
out vec3 materialLight;
out vec3 surfaceNormal;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    // Wrapper artwork is a regular texture, while card captures are framebuffer textures.
    cardUV = vec2(UV0.x, 1.0 - UV0.y);
    vertexColor = Color;
    vec3 normal = normalize(mat3(ModelViewMat) * Normal);
    surfaceNormal = normal;
    materialLight = FoilLight + vec3(normal.xy * 1.2, 0.0);
}
