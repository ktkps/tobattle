float cardBurnEdge(float x,vec2 burn) {
    float p=burn.x,phase=burn.y;
    float noise=sin(x*.13+phase)*4.0+sin(x*.41-phase*2.0)*2.0+sin(x*.91+phase)*.8;
    return clamp(200.0*(1.0-p)+noise*sin(p*3.1415926536),0.0,200.0);
}
bool cardBurnCut(vec2 uv,vec2 burn) {
    if(burn.x<=0.0)return false;
    float x=clamp(uv.x*144.0,0.0,144.0),left=floor(x*.5)*2.0;
    float edge=mix(cardBurnEdge(left,burn),cardBurnEdge(min(144.0,left+2.0),burn),(x-left)*.5);
    return uv.y*200.0>edge;
}
