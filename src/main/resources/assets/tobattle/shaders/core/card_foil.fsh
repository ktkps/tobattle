#version 150

uniform sampler2D SubjectSampler;
uniform sampler2D PrintSampler;
uniform sampler2D FoilMaskSampler;
uniform float PrintEnabled;
uniform float PrismaticPreview;
uniform float FoilSeed;
uniform float FoilColorSeed;
uniform int FoilPattern;
in vec3 materialLight;
in vec3 surfaceNormal;
uniform float SilverFoil;

in vec2 cardUV;
in vec4 vertexColor;
out vec4 fragColor;

const float TAU = 6.2831853;

// Captures are premultiplied framebuffer images, with the opposite vertical texture origin.
vec4 captured(sampler2D source, vec2 uv) {
    if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) return vec4(0.0);
    return texture(source, vec2(uv.x, 1.0 - uv.y));
}
float grey(vec4 pixel) {
    return clamp(dot(pixel.rgb, vec3(0.2126, 0.7152, 0.0722)) / max(pixel.a, 0.001), 0.0, 1.0);
}

// Only glyphs cast the small readability shadow; the grey cost disk is not an outline mask.
float glyphCoverage(vec2 uv) {
    vec4 print = captured(PrintSampler, uv);
    return print.a * smoothstep(0.56, 0.68, grey(print));
}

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

// Pixel coverage of a flat printed region. Only the edge is antialiased, not its interior.
float regionSign(float field) {
    float feather = max(fwidth(field) * 0.5, 0.0001);
    return smoothstep(-feather, feather, field) * 2.0 - 1.0;
}

float diamonds(vec2 p) {
    vec2 grid = vec2(p.x + p.y, p.x - p.y) * TAU / 100.0;
    return 0.5 + 0.5 * regionSign(cos(grid.x)) * regionSign(cos(grid.y));
}

float radialFan(vec2 p, float rotation) {
    float radius = length(p);
    float angle = radius > 0.001 ? atan(p.y, p.x) + rotation : rotation;
    // Flat sectors, with the same final-color edge coverage as the other discrete patterns.
    return 0.5 + 0.5 * regionSign(cos(angle * 18.0));
}

float waves(vec2 p, float rotation) {
    float bend = sin(p.x * TAU / 126.0 + rotation);
    float phase = p.y * TAU / 54.0 + bend * 1.15 + rotation;
    return 0.5 + 0.5 * regionSign(sin(phase));
}

float rings(vec2 p) {
    vec2 local = p - vec2(72.0, 76.0);
    float radius = length(local);
    return 0.5 + 0.5 * regionSign(cos(radius * TAU / 40.0));
}

float crystals(vec2 p, float rotation) {
    vec2 grid = p * TAU / 136.0;
    float a = grid.x - grid.y * 0.5773503 + rotation;
    float b = grid.y * 1.1547005 - rotation;
    // Three families of straight edges tile the print with flat triangular elements.
    return 0.5 + 0.5 * regionSign(sin(a)) * regionSign(sin(b)) * regionSign(sin(a + b));
}

float satin(vec2 p, float rotation) {
    vec2 diagonal = vec2(p.x + p.y * 0.65, p.y - p.x * 0.65);
    float phase = diagonal.x * TAU / 88.0
                + 0.75 * sin(diagonal.y * TAU / 152.0 + rotation) + rotation;
    float field = sin(phase) * 0.80 + sin(phase * 0.5 + rotation) * 0.20;
    return 0.5 + 0.5 * regionSign(field);
}

vec3 moire(vec2 p, float rotation) {
    // Crossing waves form broad interference patches; no cell edges or random grain.
    float first = dot(p, vec2(1.0, 0.22)) * TAU / 92.0 + rotation;
    float second = dot(p, vec2(0.82, -0.36)) * TAU / 104.0 - rotation;
    float field = (sin(first) + sin(second)) * 0.5;
    return vec3(rotation + 0.45 + field * 0.70, 0.80 + field * 0.08, 0.6675 + field * 0.006);
}

vec3 flow(vec2 p, float rotation) {
    // Broad warped ribbons, deliberately smooth; the metal normal remains flat.
    float bend = sin(p.y * TAU / 154.0 + rotation);
    float phase = p.x * TAU / 96.0 + bend * 1.25 + rotation;
    float field = sin(phase) * 0.70 + sin(p.y * TAU / 118.0 - phase * 0.4) * 0.30;
    return vec3(rotation + 0.95 + field * 0.80, 0.80 + field * 0.08, 0.6675 + field * 0.006);
}

// Direct artistic coating: stationary large facets are always colored. Pose moves only
// the hue and a broad accent, without spectral visibility gates or displaced artwork.
vec3 prismaticBackground(vec2 p) {
    float c = cos(materialLight.z), s = sin(materialLight.z);
    vec2 movement = vec2(c * materialLight.x + s * materialLight.y,
                       -s * materialLight.x + c * materialLight.y);
    movement *= inversesqrt(1.0 + dot(movement, movement));
    vec2 grid = vec2(p.x / 58.0 + p.y / 116.0, p.y / 64.0);
    vec2 cell = floor(grid), local = fract(grid);
    float coverage = 0.5 + 0.5 * regionSign(local.x + local.y - 1.0);
    float phase = FoilColorSeed + dot(cell, vec2(0.075, 0.049))
                + dot(movement, vec2(0.12, -0.09));
    vec3 first = foilHue(phase) * 0.88;
    vec3 second = foilHue(phase + 0.085) * 0.78;
    // Blend finished facet colors only at the edge; no contour highlight is generated.
    vec3 color = mix(first, second, coverage);
    float axis = dot(cardUV - 0.5, vec2(0.85, 0.53));
    float center = dot(movement, vec2(0.35, -0.22));
    float accent = exp(-pow((axis - center) / 0.22, 2.0));
    return reflectionColor(color * (0.85 + accent * 0.35));
}

vec3 backgroundColor(vec2 p, float textArea) {
    if (PrismaticPreview > 0.5) return prismaticBackground(p);
    // Pattern comes from the persisted copy finish; art seed only sets its fixed orientation.
    float rotation = FoilSeed * TAU;
    if (FoilPattern == 6 || FoilPattern == 7) {
        vec3 pattern = FoilPattern == 6 ? moire(p, rotation) : flow(p, rotation);
        pattern.z = mix(0.6675, pattern.z, 1.0 - textArea * 0.55);
        pattern.y = mix(0.72, pattern.y, 1.0 - textArea * 0.35);
        return metal(cardUV, pattern.x, pattern.y, 1050.0 + pattern.y * 50.0, vec3(pattern.z), 1.0, 0.42);
    }
    float coverage;
    if (FoilPattern == 0) coverage = diamonds(p);
    else if (FoilPattern == 1) coverage = radialFan(p - vec2(72.0, 76.0), rotation);
    else if (FoilPattern == 2) coverage = waves(p, rotation);
    else if (FoilPattern == 3) coverage = rings(p);
    else if (FoilPattern == 4) coverage = crystals(p, rotation);
    else coverage = satin(p, rotation);

    float direction = rotation + (FoilPattern == 5 ? 1.10 : (FoilPattern == 1 ? 0.35 : 0.55));
    float turn = FoilPattern == 4 ? 0.65 : 0.55;
    float silverA = mix(0.6675, 0.6555, 1.0 - textArea * 0.55);
    float silverB = mix(0.6675, 0.6795, 1.0 - textArea * 0.55);
    float strengthA = 0.72;
    float strengthB = mix(0.72, 0.84, 1.0 - textArea * 0.35);
    // Blend the finished reflections at the pixel edge. Interpolating grating angles here
    // would create extra spectral colors along the boundary, perceived as a contour line.
    if (coverage <= 0.0) return metal(cardUV, direction - turn, strengthA, 1050.0 + strengthA * 50.0, vec3(silverA), 1.0, 0.42);
    if (coverage >= 1.0) return metal(cardUV, direction + turn, strengthB, 1050.0 + strengthB * 50.0, vec3(silverB), 1.0, 0.42);
    return mix(metal(cardUV, direction - turn, strengthA, 1050.0 + strengthA * 50.0, vec3(silverA), 1.0, 0.42),
               metal(cardUV, direction + turn, strengthB, 1050.0 + strengthB * 50.0, vec3(silverB), 1.0, 0.42), coverage);
}

void main() {
    if (SilverFoil > 0.5) {
        // Low-poly silver: facet normals provide the shape, with broad restrained lighting.
        vec3 n = normalize(surfaceNormal);
        vec3 lightDirection = normalize(vec3(-0.45, 0.65, 0.85));
        float diffuse = max(0.0, dot(n, lightDirection));
        float highlight = pow(max(0.0, dot(n, normalize(lightDirection + vec3(0.0, 0.0, 1.0)))), 12.0);
        float silver = 0.43 + 0.26 * diffuse + 0.12 * highlight;
        // Simple coarse seal marks, without normal-map ripples or screen-space pixelation.
        float seal = step(0.45, abs(cardUV.y - 0.5));
        float groove = mod(floor(cardUV.x * 32.0), 2.0);
        silver -= seal * groove * 0.07;
        // Half-alpha is the explicit inner shell material tag, not transparency.
        bool interior = vertexColor.a < 0.75;
        vec3 wrapperPrint = interior ? vec3(1.0) : texture(SubjectSampler, vec2(cardUV.x, 1.0-cardUV.y)).rgb;
        vec3 printed = vec3(silver * 0.98, silver, silver * 1.02) * wrapperPrint;
        vec2 foilMasks = texture(FoilMaskSampler, vec2(cardUV.x, 1.0-cardUV.y)).rg;
        if (interior) foilMasks = vec2(0.0);
        float foilMask = foilMasks.r;
        if (foilMask > 0.001) {
            vec3 coating = metal(cardUV, 0.65, 0.8, 1100.0, wrapperPrint, 0.7, 0.2);
            printed = mix(printed, coating, foilMask * 0.65);
        }
        if (foilMasks.g > 0.001) {
            // Hidden ornament changes only the reflected spectrum, never the base print.
            vec2 spectrum = diffraction(viewDirection(cardUV), normalize(vec3(0.60,-0.25,1.0)), vec2(0.796,0.605), 1100.0, 0.8);
            float reflection = smoothstep(0.10,0.65,spectrum.y);
            printed = mix(printed, wavelength(spectrum.x), foilMasks.g * reflection * 0.70);
        }
        fragColor = vec4(printed * vertexColor.rgb, 1.0);
        return;
    }
    vec2 p = cardUV * vec2(144.0, 200.0);
    vec2 edge = abs(p - vec2(72.0, 100.0)) - vec2(64.0, 92.0);
    float distanceToEdge = length(max(edge, 0.0)) + min(max(edge.x, edge.y), 0.0) - 8.0;
    if (distanceToEdge >= 0.0) discard;
    float rounded = 1.0 - smoothstep(-0.65, 0.0, distanceToEdge);

    // Reduce pattern contrast, not background brightness, below the inscription block.
    float textArea = smoothstep(100.0, 116.0, p.y) * (1.0 - smoothstep(190.0, 198.0, p.y))
                  * smoothstep(4.0, 12.0, p.x) * (1.0 - smoothstep(132.0, 140.0, p.x));
    vec3 color = backgroundColor(p, textArea);

    vec4 subject = captured(SubjectSampler, cardUV);
    if (subject.a > 0.001) {
        float value = grey(subject);
        vec3 printedArt = clamp(subject.rgb / subject.a, 0.0, 1.0);
        // Source tone is a rotation/height map for the grating. Different details light up
        // at different poses, rather than tinting the whole silhouette in one uniform hue.
        float subjectDirection = FoilSeed * TAU + 0.40 + value * 1.80;
        float subjectPitch = mix(980.0, 1250.0, value);
        float reflectionTone = mix(0.35, 1.0, pow(value, 0.75));
        vec3 coatedArt = metal(cardUV, subjectDirection, 1.20, subjectPitch, printedArt, reflectionTone, 0.0);
        color = mix(color, coatedArt, subject.a);
    }

    if (PrintEnabled > 0.5) {
        vec4 print = captured(PrintSampler, cardUV);
        float inkCoverage = 0.0;
        if (print.a > 0.001) {
            // The grey cost disk and brighter glyphs are distinct materials in the same mask.
            float ink = smoothstep(0.56, 0.68, grey(print));
            float textDirection = FoilSeed * TAU + 2.25;
            // Glyphs and symbols are full foil again, with their own angle and stronger
            // diffraction. The palette keeps neighboring colors harmonious across the text.
            float printSilver = mix(0.80, 0.58, ink);
            float printStrength = mix(0.85, 1.25, ink);
            float printTone = mix(1.0, 0.94, ink);
            vec3 printed = metal(cardUV, textDirection, printStrength, 1050.0 + printStrength * 50.0, vec3(printSilver), printTone, 0.48);
            color = mix(color, printed, print.a);
            inkCoverage = ink * print.a;
        }
        // A subpixel diagonal shadow separates the existing glyph silhouette from busy art.
        // Composite after the disk so cost digits benefit too, without darkening the foil ink.
        vec2 cardSize = vec2(144.0, 200.0);
        float shadow = glyphCoverage(cardUV - vec2(0.55, 0.75) / cardSize) * 0.75
                     + glyphCoverage(cardUV - vec2(1.05, 1.25) / cardSize) * 0.25;
        color *= 1.0 - shadow * 0.24 * (1.0 - inkCoverage);
    }

    float alpha = rounded * vertexColor.a;
    fragColor = vec4(clamp(color, 0.0, 1.0) * vertexColor.rgb * alpha, alpha);
}
