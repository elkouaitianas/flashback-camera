package dev.rullino.filmengine

/**
 * GLSL ES 3.00 sources of the film pipeline.
 *
 * One body ([FRAGMENT_BODY]) serves both paths, so viewfinder and photo run the same code:
 * - viewfinder: camera OES texture ([FRAGMENT_OES]);
 * - photo (P4.3): ordinary 2D texture ([FRAGMENT_2D]).
 *
 * Glow (P4.F1) is multi-pass, always at the same size relative to the image ([FilmGlow]):
 * 1. the body with `uEffect = 2` extracts the highlights;
 * 2. [KAWASE_DOWN] / [KAWASE_UP] blur them (dual-filter pyramid);
 * 3. the film pass (`uEffect = 1`) adds them back.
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

uniform int uEffect;           // 0 = bypass (original), 1 = film, 2 = glow highlight extraction
uniform mat3 uAnchor;          // chromatic anchoring, linear light (identity in the viewfinder)
// Optics
uniform float uDistortion;
uniform float uCa;
uniform float uSoftness;
uniform float uVignetteK;
uniform float uSharpen;        // digital oversharpening amount (0 = none)
uniform float uSharpenRadius;  // in image-height units
// Glow (halation + bloom), blurred highlights in linear light, sampled in image coordinates.
uniform int uGlow;
uniform float uGlowThreshold;
uniform sampler2D uHalation;
uniform sampler2D uBloom;
uniform vec3 uHalationTint;    // tint * amount
uniform float uBloomAmount;
// Disposable flash layer (F-008): 0 = none, 1 = real flash map, 2 = generic viewfinder preview.
uniform int uFlash;
uniform sampler2D uFlashMap;   // flash share 0..1, image coordinates
uniform vec3 uFlashAmbient;    // ambient tint * 2^-drop
uniform float uFlashSubject;   // 2^gain
uniform float uFlashHotspot;
uniform vec2 uFlashPreview;    // generic map: strength, spread
// Film LUT (F-011): the film model, display sRGB in -> display sRGB out.
uniform mediump sampler3D uLut;
uniform float uLutSize;
// Grain
uniform float uGrainAmount;
uniform float uGrainCells;
uniform float uGrainChroma;
uniform float uGrainShadow;    // 0 = film grain (mid tones), 1 = digital noise (shadows)
uniform uint uSeed;

in vec2 vImage;
out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

vec3 srgbToLinear(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}
vec3 linearToSrgb(vec3 c) {
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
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

// Barrel distortion, normalized so the frame corners stay in place.
vec2 distort(vec2 img) {
    if (uDistortion == 0.0) return img;
    vec2 q = (img - 0.5) * vec2(uImageAspect, 1.0) * 2.0;
    float corner2 = uImageAspect * uImageAspect + 1.0;
    return 0.5 + (img - 0.5) * (1.0 + uDistortion * dot(q, q)) / (1.0 + uDistortion * corner2);
}

// Light on the film plane: linear, anchored, vignetted and, on flash shots, the disposable flash layer (flash light up, ambient light down).
// img = point of the undistorted image (where the flash map was measured).
vec3 filmPlane(vec3 srgb, float r2, vec2 img) {
    vec3 lin = max(uAnchor * srgbToLinear(srgb), 0.0);
    lin *= 1.0 / pow(1.0 + uVignetteK * r2, 2.0);
    if (uFlash != 0) {
        float m = uFlash == 1 ? texture(uFlashMap, img).r : uFlashPreview.x * exp(-r2 / uFlashPreview.y);
        float subject = uFlashSubject * (1.0 + uFlashHotspot * exp(-r2 / 0.35));
        lin *= mix(uFlashAmbient, vec3(subject), m);
    }
    return lin;
}

// Highlights that glow: soft threshold on the brightest channel.
vec3 highlights(vec3 lin) {
    float m = max(lin.r, max(lin.g, lin.b));
    return lin * smoothstep(uGlowThreshold, 1.0, m);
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

    vec2 p = distort(vImage);

    if (uEffect == 2) {
        // Glow source at working size: 2×2 supersampled so small lights are not missed.
        vec2 t = vec2(dFdx(vImage.x), dFdy(vImage.y)) * 0.25;
        vec3 src = 0.25 * (fetch(p + vec2(-t.x, -t.y)) + fetch(p + vec2(t.x, -t.y))
                         + fetch(p + vec2(-t.x, t.y)) + fetch(p + vec2(t.x, t.y)));
        fragColor = vec4(highlights(filmPlane(src, r2, p)), 1.0);
        return;
    }

    // 1. Optics: distortion, CA and edge softness (hexagonal blur, radius in image-height units).
    vec3 src = fetchCa(p, r2);
    float radius = uSoftness * r2;
    if (radius > 0.0) {
        vec3 acc = src * 0.4;
        for (int k = 0; k < 6; k++) {
            float a = float(k) * 1.0471976;
            vec2 o = vec2(cos(a) / uImageAspect, sin(a)) * radius;
            acc += fetchCa(p + o, r2) * 0.1;
        }
        src = acc;
    }
    // Digital oversharpening (unsharp mask, F-011b): halos at a fixed size relative to the image.
    if (uSharpen > 0.0) {
        vec2 o = vec2(uSharpenRadius / uImageAspect, uSharpenRadius);
        vec3 blur = 0.25 * (fetch(p + vec2(o.x, 0.0)) + fetch(p - vec2(o.x, 0.0))
                          + fetch(p + vec2(0.0, o.y)) + fetch(p - vec2(0.0, o.y)));
        src = clamp(src + uSharpen * (src - blur), 0.0, 1.0);
    }

    // 2. Film plane: linearize (camera output is sRGB-encoded), anchor, vignette, flash.
    vec3 lin = filmPlane(src, r2, p);

    // 3. Glow: halation only around lights (never a uniform cast); bloom moves highlight energy.
    if (uGlow == 1) {
        vec3 h = highlights(lin);
        vec3 bloom = texture(uBloom, vImage).rgb;
        float halo = max(dot(texture(uHalation, vImage).rgb - h, LUMA), 0.0);
        lin = max(lin + uHalationTint * halo + uBloomAmount * (bloom - h), 0.0);
    }

    // 4. Film (F-011): the film model as a 3D LUT, from re-encoded camera values to the print.
    vec3 coord = linearToSrgb(clamp(lin, 0.0, 1.0)) * ((uLutSize - 1.0) / uLutSize) + 0.5 / uLutSize;
    vec3 disp = texture(uLut, coord).rgb;
    float y = clamp(dot(disp, LUMA), 0.0, 1.0);

    // 5. Grain (film: strongest in mid tones) or noise (digital: strongest in the shadows),
    //    size relative to image height.
    if (uGrainAmount > 0.0) {
        vec2 gp = vImage * vec2(uImageAspect, 1.0) * uGrainCells;
        vec3 g = vec3(grainNoise(gp, uSeed));
        if (uGrainChroma > 0.0) {
            vec3 c = vec3(grainNoise(gp, uSeed + 1u), grainNoise(gp, uSeed + 2u), grainNoise(gp, uSeed + 3u));
            g = mix(g, c, uGrainChroma);
        }
        float w = mix(4.0 * y * (1.0 - y), (1.0 - y) * (1.0 - y), uGrainShadow);
        disp += g * uGrainAmount * w;
    }

    // 6. Output dither (±1 LSB triangular) against banding.
    uvec2 pix = uvec2(gl_FragCoord.xy);
    float d = rnd(uvec3(pix, uSeed + 7u)) - rnd(uvec3(pix, uSeed + 13u));
    fragColor = vec4(clamp(disp + d / 255.0, 0.0, 1.0), 1.0);
}
"""

    /** Dual-filter blur, downsampling step (half resolution). Input/output: linear light. */
    const val KAWASE_DOWN = """#version 300 es
precision highp float;
uniform sampler2D uSrc;
uniform vec2 uTexel;     // source texel size
uniform float uOffset;
in vec2 vImage;
out vec4 fragColor;
void main() {
    vec2 o = uTexel * uOffset;
    vec3 c = texture(uSrc, vImage).rgb * 4.0
        + texture(uSrc, vImage + vec2(-o.x, -o.y)).rgb + texture(uSrc, vImage + vec2(o.x, -o.y)).rgb
        + texture(uSrc, vImage + vec2(-o.x, o.y)).rgb + texture(uSrc, vImage + vec2(o.x, o.y)).rgb;
    fragColor = vec4(c / 8.0, 1.0);
}
"""

    /** Dual-filter blur, upsampling step (double resolution). */
    const val KAWASE_UP = """#version 300 es
precision highp float;
uniform sampler2D uSrc;
uniform vec2 uTexel;     // source texel size
uniform float uOffset;
in vec2 vImage;
out vec4 fragColor;
void main() {
    vec2 o = uTexel * uOffset;
    vec2 h = o * 0.5;
    vec3 c = texture(uSrc, vImage + vec2(-o.x, 0.0)).rgb + texture(uSrc, vImage + vec2(o.x, 0.0)).rgb
        + texture(uSrc, vImage + vec2(0.0, -o.y)).rgb + texture(uSrc, vImage + vec2(0.0, o.y)).rgb
        + 2.0 * (texture(uSrc, vImage + vec2(-h.x, -h.y)).rgb + texture(uSrc, vImage + vec2(h.x, -h.y)).rgb
               + texture(uSrc, vImage + vec2(-h.x, h.y)).rgb + texture(uSrc, vImage + vec2(h.x, h.y)).rgb);
    fragColor = vec4(c / 12.0, 1.0);
}
"""

    const val FRAGMENT_OES = HEADER_OES + FRAGMENT_BODY
    const val FRAGMENT_2D = HEADER_2D + FRAGMENT_BODY
}
