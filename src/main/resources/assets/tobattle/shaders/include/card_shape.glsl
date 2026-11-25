// Orthogonal 2/4/8 pixel corner steps, matching CardStockGeometry's 144x200 sheet.
float cardBoxDistance(vec2 p,vec2 halfSize){
    vec2 q=abs(p)-halfSize;
    return length(max(q,0.0))+min(max(q.x,q.y),0.0);
}
float cardShapeDistance(vec2 p,vec2 size,float radius){
    vec2 halfSize=size*.5;vec2 centre=p-halfSize;
    float r=clamp(radius,0.0,min(halfSize.x,halfSize.y));
    float a=cardBoxDistance(centre,halfSize-vec2(r,0));
    float b=cardBoxDistance(centre,halfSize-vec2(r*.5,r*.25));
    float c=cardBoxDistance(centre,halfSize-vec2(r*.25,r*.5));
    float d=cardBoxDistance(centre,halfSize-vec2(0,r));
    return min(min(a,b),min(c,d));
}
