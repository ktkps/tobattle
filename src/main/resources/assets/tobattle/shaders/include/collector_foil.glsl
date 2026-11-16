// Collector foil: etched facets, a sweeping spectral reflection and sparse facet glints.
// Everything here is light drawn over the finished card, lettering included.
// Needs FoilColorSeed (float) and materialLight (vec3) declared before the import,
// and reflectionColor() from foil_material.glsl.

float cf_h21(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

// Rich jewel-tone spectrum: violet, azure, cyan, green, gold, rose. Cyclic, no seam.
vec3 cf_spectrum(float t) {
    float s = fract(t) * 6.0;
    float f = smoothstep(0.0, 1.0, fract(s));
    vec3 a, b;
    if (s < 1.0)      { a = vec3(0.55, 0.28, 1.00); b = vec3(0.18, 0.50, 1.00); }
    else if (s < 2.0) { a = vec3(0.18, 0.50, 1.00); b = vec3(0.10, 0.92, 0.92); }
    else if (s < 3.0) { a = vec3(0.10, 0.92, 0.92); b = vec3(0.30, 1.00, 0.55); }
    else if (s < 4.0) { a = vec3(0.30, 1.00, 0.55); b = vec3(1.00, 0.82, 0.25); }
    else if (s < 5.0) { a = vec3(1.00, 0.82, 0.25); b = vec3(1.00, 0.35, 0.55); }
    else              { a = vec3(1.00, 0.35, 0.55); b = vec3(0.55, 0.28, 1.00); }
    return mix(a, b, f);
}

// edge = signed distance to the card edge in logical pixels (negative inside).
// Returns premultiplied light: rgb adds to the card, a lerps the card toward the tint in rgb.
vec4 collectorFoil(vec2 uv, float edge) {
    vec2 p = uv * vec2(144.0, 200.0);
    vec2 m = cf_movement();

    // Etched facets: a 45 degree lattice of tiny mirrors plus a fine engraved hatch.
    vec2 cell = floor(vec2(p.x + p.y, p.x - p.y) / 2.0);
    float fa = cf_h21(cell + FoilColorSeed * 37.0);
    float fb = cf_h21(cell.yx + 19.7 + FoilColorSeed * 11.0);
    float hatch = 0.5 + 0.5 * sin((p.x - p.y) * 2.2);

    // One broad reflection plus a thin streak; facets ignite one by one as it passes.
    float axis = cf_reflectionAxis(uv,m);
    float band = 1.0 - smoothstep(0.03, 0.25, abs(axis));
    float su = (axis - 0.20) / 0.045;
    float streak = exp(-su * su);
    float ignite = smoothstep(fa * 0.45, fa * 0.45 + 0.35, band);
    float lit = band * (0.35 + 0.65 * ignite) + streak * (0.25 + 0.75 * fb);
    float phase = FoilColorSeed + axis * 1.5 + (fa - 0.5) * 0.14 + hatch * 0.03;
    vec3 hue = cf_spectrum(phase);
    vec3 acc = hue * (lit * 0.30 + 0.035 * (0.5 + 0.5 * hatch));

    // Sparse facet glints.
    float spark = step(0.94, fb) * smoothstep(0.20, 0.70, band) * (0.4 + 0.6 * fa);
    acc += mix(hue, vec3(1.0), 0.5) * spark * 0.22;

    // The white frame catches the spectrum: lerp toward the tint instead of adding to white.
    float rim = 1.0 - smoothstep(0.0, 3.2, -edge);
    float a = rim * (0.20 + 0.55 * band);
    vec3 tint = cf_spectrum(phase + 0.08);
    return vec4(reflectionColor(acc) + tint * a, a);
}
