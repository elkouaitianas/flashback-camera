package dev.rullino.filmengine

/**
 * GLSL ES 3.00 sources of the film pipeline.
 *
 * One body ([FRAGMENT_BODY]) serves both paths, so viewfinder and photo run the same code:
 * - viewfinder: camera OES texture ([FRAGMENT_OES]);
 * - photo (P4.3): ordinary 2D texture ([FRAGMENT_2D]).
 */
object FilmShaders {

    const val VERTEX = """#version 300 es
in vec2 aPos;
uniform mat3 uViewToImage;
out vec2 vImage;
void main() {
    vec2 view = aPos * 0.5 + 0.5;
    vImage = (uViewToImage * vec3(view, 1.0)).xy;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val HEADER_OES = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
precision highp int;
uniform samplerExternalOES uTex;
"""

    const val HEADER_2D = """#version 300 es
precision highp float;
precision highp int;
uniform sampler2D uTex;
"""

    const val FRAGMENT_BODY = """
uniform mat3 uImageToBuffer;   // upright image -> buffer, before the texture matrix
uniform mat4 uStMatrix;        // SurfaceTexture.getTransformMatrix (identity for 2D input)
uniform float uImageAspect;    // upright width / height

uniform int uEffect;           // 0 = bypass (original), 1 = film
uniform mat3 uAnchor;          // chromatic anchoring, linear light (identity in the viewfinder)
// Optics
uniform float uCa;
uniform float uSoftness;
uniform float uVignetteK;
// Emulsion
uniform float uExposure;       // linear multiplier (2^EV)
uniform vec3 uWbGain;
uniform float uSaturation;
uniform float uContrast;
uniform vec3 uPivot;
uniform vec3 uLift;
uniform float uWhite;
// LUT slot (D-003): identity texture and amount 0 until calibrated LUTs exist.
uniform mediump sampler3D uLut;
uniform float uLutSize;
uniform float uLutAmount;
// Lab
uniform vec3 uShadowTint;
uniform vec3 uHighlightTint;
// Grain
uniform float uGrainAmount;
uniform float uGrainCells;
uniform float uGrainChroma;
uniform uint uSeed;

in vec2 vImage;
out vec4 fragColor;

const float MID_GREY = 0.18;
const float STOPS_LO = -8.0;
const float STOPS_HI = 2.473931; // log2(1 / 0.18)
const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

vec3 srgbToLinear(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}
float sigmoid(float t) { return 1.0 / (1.0 + exp(-t)); }

// Same formula as ToneCurve.apply (CPU reference).
float filmCurve(float lin, float pivot, float lift) {
    float stops = clamp(log2(max(lin, 1e-6) / MID_GREY), STOPS_LO, STOPS_HI);
    float s0 = sigmoid(uContrast * (STOPS_LO - pivot));
    float s1 = sigmoid(uContrast * (STOPS_HI - pivot));
    float s = sigmoid(uContrast * (stops - pivot));
    return lift + (uWhite - lift) * (s - s0) / (s1 - s0);
}

uint hash(uvec3 v) {
    v = v * 1664525u + 1013904223u;
    v.x += v.y * v.z; v.y += v.z * v.x; v.z += v.x * v.y;
    v ^= v >> 16u;
    v.x += v.y * v.z; v.y += v.z * v.x; v.z += v.x * v.y;
    return v.x ^ v.y ^ v.z;
}
float rnd(uvec3 v) { return float(hash(v) & 0xFFFFFFu) / 16777215.0; }

// Smooth value noise, roughly gaussian (sum of two uniforms), zero mean.
float grainNoise(vec2 p, uint seed) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float n[4];
    for (int k = 0; k < 4; k++) {
        uvec2 c = uvec2(ivec2(i) + ivec2(k & 1, k >> 1) + 32768);
        n[k] = rnd(uvec3(c, seed)) + rnd(uvec3(c, seed ^ 0x9E3779B9u)) - 1.0;
    }
    return mix(mix(n[0], n[1], u.x), mix(n[2], n[3], u.x), u.y);
}

vec3 fetch(vec2 img) {
    vec2 buf = (uImageToBuffer * vec3(clamp(img, 0.0, 1.0), 1.0)).xy;
    return texture(uTex, (uStMatrix * vec4(buf, 0.0, 1.0)).xy).rgb;
}

// Lateral chromatic aberration: red and blue magnified differently, growing with r².
vec3 fetchCa(vec2 img, float r2) {
    if (uCa == 0.0) return fetch(img);
    vec2 d = img - 0.5;
    return vec3(
        fetch(0.5 + d * (1.0 + uCa * r2)).r,
        fetch(img).g,
        fetch(0.5 + d * (1.0 - uCa * r2)).b);
}

void main() {
    vec2 q = (vImage - 0.5) * vec2(uImageAspect, 1.0) * 2.0;   // half-height units
    float r2 = dot(q, q);

    if (uEffect == 0) {
        fragColor = vec4(fetch(vImage), 1.0);
        return;
    }

    // 1. Optics: CA and edge softness (hexagonal blur, radius in image-height units).
    vec3 src = fetchCa(vImage, r2);
    float radius = uSoftness * r2;
    if (radius > 0.0) {
        vec3 acc = src * 0.4;
        for (int k = 0; k < 6; k++) {
            float a = float(k) * 1.0471976;
            vec2 o = vec2(cos(a) / uImageAspect, sin(a)) * radius;
            acc += fetchCa(vImage + o, r2) * 0.1;
        }
        src = acc;
    }

    // 2. Linearize (camera output is sRGB-encoded), anchor to the viewfinder, vignette, exposure.
    vec3 lin = max(uAnchor * srgbToLinear(src), 0.0);
    lin *= uExposure / pow(1.0 + uVignetteK * r2, 2.0);

    // 3. Emulsion: film cast, saturation, characteristic curve per channel.
    lin *= uWbGain;
    lin = max(mix(vec3(dot(lin, LUMA)), lin, uSaturation), 0.0);
    vec3 disp = vec3(
        filmCurve(lin.r, uPivot.r, uLift.r),
        filmCurve(lin.g, uPivot.g, uLift.g),
        filmCurve(lin.b, uPivot.b, uLift.b));

    // 4. LUT slot (colour character, D-003).
    if (uLutAmount > 0.0) {
        vec3 coord = clamp(disp, 0.0, 1.0) * ((uLutSize - 1.0) / uLutSize) + 0.5 / uLutSize;
        disp = mix(disp, texture(uLut, coord).rgb, uLutAmount);
    }

    // 5. Lab / scan: split-tone.
    float y = clamp(dot(disp, LUMA), 0.0, 1.0);
    disp += uShadowTint * (1.0 - y) * (1.0 - y) + uHighlightTint * y * y;

    // 6. Grain: size relative to image height, strongest in mid tones.
    if (uGrainAmount > 0.0) {
        vec2 gp = vImage * vec2(uImageAspect, 1.0) * uGrainCells;
        vec3 g = vec3(grainNoise(gp, uSeed));
        if (uGrainChroma > 0.0) {
            vec3 c = vec3(grainNoise(gp, uSeed + 1u), grainNoise(gp, uSeed + 2u), grainNoise(gp, uSeed + 3u));
            g = mix(g, c, uGrainChroma);
        }
        disp += g * uGrainAmount * 4.0 * y * (1.0 - y);
    }

    // 7. Output dither (±1 LSB triangular) against banding.
    uvec2 pix = uvec2(gl_FragCoord.xy);
    float d = rnd(uvec3(pix, uSeed + 7u)) - rnd(uvec3(pix, uSeed + 13u));
    fragColor = vec4(clamp(disp + d / 255.0, 0.0, 1.0), 1.0);
}
"""

    const val FRAGMENT_OES = HEADER_OES + FRAGMENT_BODY
    const val FRAGMENT_2D = HEADER_2D + FRAGMENT_BODY
}
