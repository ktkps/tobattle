const float TAU = 6.2831853;
// One continuous artistic spectrum for every copy. The last stop meets the first with
// zero slope, so a seeded phase shift cannot introduce a seam or a hard hue jump.
vec3 foilHue(float phase) {
    float segment = fract(phase) * 7.0;
    vec3 lavender = vec3(0.64, 0.43, 0.98);
    vec3 sky = vec3(0.32, 0.72, 1.00);
    vec3 turquoise = vec3(0.20, 0.88, 0.84);
    vec3 mint = vec3(0.48, 0.94, 0.65);
    vec3 gold = vec3(1.00, 0.80, 0.35);
    vec3 coral = vec3(1.00, 0.48, 0.48);
    vec3 pink = vec3(0.94, 0.40, 0.80);
    vec3 first, second;
    if (segment < 1.0) { first = lavender; second = sky; }
    else if (segment < 2.0) { first = sky; second = turquoise; }
    else if (segment < 3.0) { first = turquoise; second = mint; }
    else if (segment < 4.0) { first = mint; second = gold; }
    else if (segment < 5.0) { first = gold; second = coral; }
    else if (segment < 6.0) { first = coral; second = pink; }
    else { first = pink; second = lavender; }
    return mix(first, second, smoothstep(0.0, 1.0, fract(segment)));
}

vec3 wavelength(float nm) {
    return foilHue((nm - 380.0) / 370.0 * 0.86 + FoilColorSeed);
}

// An inexpensive directional-grating approximation. Color only exists inside the reflected spectrum.
vec2 diffraction(vec3 view, vec3 lamp, vec2 across, float pitch, float aperture) {
    vec2 halfDirection = view.xy + lamp.xy;
    float nm = abs(dot(halfDirection, across)) * pitch;
    float along = dot(halfDirection, vec2(-across.y, across.x));
    float visible = smoothstep(mix(380.0, 330.0, aperture), 410.0, nm)
                  * (1.0 - smoothstep(700.0, mix(750.0, 800.0, aperture), nm));
    float light = exp(-pow(along / mix(0.22, 0.40, aperture), 2.0)) * visible;
    return vec2(nm, light);
}

// Compress peak intensity with a smooth shoulder, scaling all channels equally.
// Saturated highlights keep their hue instead of clipping into a pale RGB plateau.
vec3 reflectionColor(vec3 hdr) {
    float peak = max(hdr.r, max(hdr.g, hdr.b));
    if (peak <= 0.80) return hdr;
    float mappedPeak = 0.80 + 0.20 * (1.0 - exp(-(peak - 0.80) / 0.20));
    return hdr * (mappedPeak / peak);
}

vec3 viewDirection(vec2 uv) {
    float c = cos(materialLight.z), s = sin(materialLight.z);
    mat2 rotation = mat2(c, -s, s, c);
    vec2 movement = rotation * vec2(materialLight.x * 0.95, -materialLight.y * 0.95);
    vec2 viewPlane = movement + (uv - 0.5) * vec2(0.65, -0.75);
    // Screen position is a virtual viewing angle. Compress it smoothly before normalization:
    // at the viewport corners, opposing reflections must not both leave the visible spectrum.
    viewPlane *= inversesqrt(1.0 + 4.0 * dot(viewPlane, viewPlane));
    return normalize(vec3(viewPlane, 1.4));
}

vec3 metal(vec2 uv, float direction, float detail, float pitch, vec3 baseColor, float reflectionTone, float environment) {
    float c = cos(materialLight.z), s = sin(materialLight.z);
    mat2 rotation = mat2(c, -s, s, c);
    vec3 view = viewDirection(uv);
    // Four azimuths cover opposite screen diagonals. The transverse pair is weaker fill light.
    vec3 lampA = normalize(vec3(rotation * vec2(0.60, -0.25), 1.0));
    vec3 lampB = normalize(vec3(rotation * vec2(-0.60, 0.25), 1.0));
    vec3 lampC = normalize(vec3(rotation * vec2(0.25, 0.60), 1.0));
    vec3 lampD = normalize(vec3(rotation * vec2(-0.25, -0.60), 1.0));
    float colorDirection = direction + (FoilColorSeed - 0.5) * 0.22;
    vec2 across = vec2(cos(colorDirection), sin(colorDirection));
    // The print remains visible outside the reflection. Grating maps affect reflection,
    // not a grey replacement image; the common normal keeps all pattern regions flat.
    vec3 normal = vec3(0.0, 0.0, 1.0);
    vec3 reflected = reflect(-view, normal);
    float soft = pow(max(dot(reflected, lampA), 0.0), 8.0)
               + pow(max(dot(reflected, lampB), 0.0), 10.0) * 0.55;
    pitch *= mix(0.97, 1.03, FoilColorSeed);
    // Background and inscriptions see broad lights; the subject retains its narrow response.
    float aperture = step(0.001, environment);
    vec2 first = diffraction(view, lampA, across, pitch, aperture);
    vec2 second = diffraction(view, lampB, across, pitch, aperture);
    vec2 third = diffraction(view, lampC, across, pitch, aperture);
    vec2 fourth = diffraction(view, lampD, across, pitch, aperture);
    vec4 weights = vec4(first.y, second.y * 0.70, third.y * 0.40, fourth.y * 0.40);
    float peak = max(max(weights.x, weights.y), max(weights.z, weights.w));
    float gate = smoothstep(mix(0.12, 0.08, aperture), mix(0.78, 0.62, aperture), peak * detail);
    // Only sources near the winner participate in the hue transition. We blend their
    // wavelengths before sampling the palette, rather than averaging unrelated RGB colors.
    vec4 colorWeights = smoothstep(vec4(peak * 0.40), vec4(max(peak, 0.000001)), weights);
    colorWeights *= colorWeights;
    float strength = dot(colorWeights, vec4(1.0));
    float nm = dot(vec4(first.x, second.x, third.x, fourth.x), colorWeights) / max(strength, 0.000001);
    // Other sources provide weak neutral illumination of the print, not extra color washes.
    float fill = min((dot(weights, vec4(1.0)) - peak) * 0.04, 0.03);
    vec3 base = baseColor * (0.90 + soft * 0.04 + fill);
    if (environment > 0.0) {
        // Broad environmental reflection has no angular dead zone. Its phase follows the
        // grating direction, pose and card coordinates, so pattern regions remain distinct.
        float phase = colorDirection * 2.0 + dot(view.xy, vec2(2.4, -1.8))
                    + dot(uv - 0.5, vec2(0.35, 0.25));
        float environmentNm = 550.0 + sin(phase) * 90.0;
        // Align with a visible main reflection to keep the existing highlight colors.
        environmentNm = mix(environmentNm, nm, smoothstep(0.02, 0.16, peak));
        vec3 ambientFoil = reflectionColor(wavelength(environmentNm) * 0.95) * reflectionTone;
        base = mix(base, ambientFoil, environment);
    }
    // Preserve source contrast after compressing the highlight, so even a fully reflected
    // subject retains its drawing instead of becoming a uniformly bright silhouette.
    vec3 brightFoil = reflectionColor(wavelength(nm) * 1.35) * reflectionTone;
    return mix(base, brightFoil, gate);
}

