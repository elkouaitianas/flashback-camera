package dev.rullino.filmengine

/** GLSL ES 3.00 sources of the film pipeline (P4.1: viewfinder from an OES camera texture). */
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

    const val FRAGMENT_OES = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
precision highp int;

uniform samplerExternalOES uTex;
uniform mat3 uImageToBuffer;   // upright image -> buffer, before SurfaceTexture matrix
uniform mat4 uStMatrix;        // SurfaceTexture.getTransformMatrix
uniform float uImageAspect;    // upright width / height

uniform int uEffect;           // 0 = bypass (original), 1 = film
uniform float uExposure;       // linear multiplier (2^EV)
uniform vec3 uWbGain;
uniform float uContrast;
uniform vec3 uPivot;
uniform vec3 uLift;
uniform float uWhite;
uniform float uSaturation;
uniform float uVignetteK;
uniform float uGrainAmount;
uniform float uGrainCells;
uniform uint uSeed;

in vec2 vImage;
out vec4 fragColor;

const float MID_GREY = 0.18;
const float STOPS_LO = -8.0;
const float STOPS_HI = 2.473931; // log2(1 / 0.18)

vec3 srgbToLinear(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}
vec3 linearToSrgb(vec3 c) {
    c = max(c, 0.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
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

// Smooth value noise, roughly gaussian (sum of two uniforms), zero mean, unit-ish range.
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

void main() {
    vec2 buf = (uImageToBuffer * vec3(vImage, 1.0)).xy;
    vec2 uv = (uStMatrix * vec4(buf, 0.0, 1.0)).xy;
    vec3 src = texture(uTex, uv).rgb;

    if (uEffect == 0) {
        fragColor = vec4(src, 1.0);
        return;
    }

    // 1. Linearize (camera output is sRGB-encoded).
    vec3 lin = srgbToLinear(src);

    // 2. Optics: vignette, distance in units of half image height.
    vec2 q = (vImage - 0.5) * vec2(uImageAspect, 1.0) * 2.0;
    float vig = 1.0 / pow(1.0 + uVignetteK * dot(q, q), 2.0);
    lin *= vig * uExposure;

    // 3. Emulsion: film cast, saturation, characteristic curve per channel.
    lin *= uWbGain;
    float luma = dot(lin, vec3(0.2126, 0.7152, 0.0722));
    lin = max(mix(vec3(luma), lin, uSaturation), 0.0);
    vec3 disp = vec3(
        filmCurve(lin.r, uPivot.r, uLift.r),
        filmCurve(lin.g, uPivot.g, uLift.g),
        filmCurve(lin.b, uPivot.b, uLift.b));

    // 4. Grain: size relative to image height, strongest in mid tones.
    vec2 gp = vImage * vec2(uImageAspect, 1.0) * uGrainCells;
    float g = grainNoise(gp, uSeed);
    float y = dot(disp, vec3(0.2126, 0.7152, 0.0722));
    disp += g * uGrainAmount * 4.0 * y * (1.0 - y);

    // 5. Output dither (±1 LSB triangular) against banding.
    uvec2 pix = uvec2(gl_FragCoord.xy);
    float d = rnd(uvec3(pix, uSeed + 7u)) - rnd(uvec3(pix, uSeed + 13u));
    fragColor = vec4(clamp(disp + d / 255.0, 0.0, 1.0), 1.0);
}
"""
}
