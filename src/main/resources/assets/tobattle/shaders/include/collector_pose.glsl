// Shared pose mapping and reflection sweep for collector coating and crystal facets.
// materialLight is supplied by the existing card_foil vertex shader.
vec2 cf_movement(){
    float c=cos(materialLight.z),s=sin(materialLight.z);
    vec2 m=mat2(c,-s,s,c)*vec2(materialLight.x,-materialLight.y);
    return m*inversesqrt(1.0+dot(m,m));
}
float cf_reflectionAxis(vec2 uv,vec2 movement){
    return dot(uv-vec2(.5,.45),normalize(vec2(.82,.57)))-dot(movement,vec2(.34,-.28));
}
