package io.github.aloft.scene

/**
 * One AGSL pass turns a daytime photo of the town into its weather right now: the sky is
 * re-painted (overcast, sunset, night with stars), lit windows come on at night, then fog,
 * clouds, rain on the glass, falling rain or snow and lightning are layered on top.
 */
object SceneShader {
    const val SOURCE = """
uniform float2 iResolution;
uniform float iTime;
uniform shader photo;
uniform float2 iPhoto;
uniform float iHasPhoto;
uniform float2 iParallax;
uniform float iRain;
uniform float iSnow;
uniform float iFog;
uniform float iCloud;
uniform float iFlash;
uniform float iNight;
uniform float iGolden;
uniform float iScrim;

// Multiplying lattice points by a small constant keeps fract() away from its wrap-around, where
// GPU rounding made neighbouring cells disagree and cut steps into hills and clouds.
float hash(float2 p) {
    float3 q = fract(float3(p.x, p.y, p.x) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), u.x),
               mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x), u.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p = p * 2.03 + 17.1;
        a *= 0.5;
    }
    return v;
}

float luma(float3 c) { return dot(c, float3(0.2126, 0.7152, 0.0722)); }

float3 synthetic(float2 uv) {
    float3 col = mix(float3(0.36, 0.52, 0.78), float3(0.80, 0.86, 0.92), smoothstep(0.0, 0.6, uv.y));
    float h1 = 0.60 + 0.07 * fbm(float2(uv.x * 2.5, 1.0));
    if (uv.y > h1) col = mix(float3(0.42, 0.48, 0.55), float3(0.24, 0.29, 0.32), smoothstep(h1, 1.0, uv.y));
    float h2 = 0.72 + 0.05 * fbm(float2(uv.x * 5.0 + 5.0, 2.0));
    if (uv.y > h2) col = mix(float3(0.22, 0.26, 0.25), float3(0.12, 0.14, 0.14), smoothstep(h2, 1.0, uv.y));
    return col;
}

float3 photoAt(float2 fc) {
    float scale = max(iResolution.x / iPhoto.x, iResolution.y / iPhoto.y) * (1.10 + 0.02 * sin(iTime * 0.04));
    float2 size = iPhoto * scale;
    float2 off = (iResolution - size) * 0.5 + iParallax * iResolution.x * 0.035;
    float2 p = clamp((fc - off) / scale, float2(0.5), iPhoto - 0.5);
    return photo.eval(p).rgb;
}

float3 skyColor(float2 fc, float2 uv) {
    float3 top = mix(float3(0.30, 0.50, 0.82), float3(0.50, 0.54, 0.60), iCloud);
    float3 hor = mix(float3(0.74, 0.84, 0.94), float3(0.74, 0.76, 0.78), iCloud);
    float g = iGolden * (1.0 - 0.6 * iCloud);
    top = mix(top, float3(0.32, 0.36, 0.60), g);
    hor = mix(hor, float3(1.00, 0.62, 0.36), g);
    // Clouds at night glow faintly with the light of the town below.
    top = mix(top, mix(float3(0.02, 0.035, 0.09), float3(0.06, 0.07, 0.11), iCloud), iNight);
    hor = mix(hor, mix(float3(0.10, 0.13, 0.24), float3(0.17, 0.16, 0.20), iCloud), iNight);
    float3 c = mix(top, hor, smoothstep(0.0, 0.55, uv.y));
    if (iNight > 0.01) {
        float2 cell = floor(fc / 3.0);
        float s = step(0.9975, hash(cell)) * (0.6 + 0.4 * sin(iTime * 2.0 + hash(cell + 3.0) * 30.0));
        c += s * iNight * (1.0 - iCloud) * (1.0 - smoothstep(0.1, 0.5, uv.y));
    }
    return c;
}

float2 glassDrops(float2 fc, inout float hl) {
    float2 disp = float2(0.0);
    for (int layer = 0; layer < 2; layer++) {
        float size = layer == 0 ? 110.0 : 64.0;
        float2 p = fc / size;
        float2 cell = floor(p);
        float h = hash(cell + float(layer) * 7.0);
        if (h >= 1.0 - 0.55 * iRain) {
            float slide = fract(iTime * (0.02 + 0.05 * hash(cell + 1.7)) + h);
            float2 c = float2(0.25 + 0.5 * hash(cell + 2.3), 0.2 + 0.6 * slide);
            float r = (0.10 + 0.14 * hash(cell + 4.1)) * (layer == 0 ? 1.0 : 0.8);
            float2 d = (p - cell - c) / float2(1.0, 1.25);
            float len = length(d);
            if (len < r) {
                float k = len / r;
                disp -= d / r * size * 0.55 * (1.0 - k * k);
                hl = max(hl, smoothstep(0.3, 0.0, length(d / r - float2(-0.35, -0.35))) * 0.5);
            }
        }
    }
    return disp;
}

float rainStreaks(float2 fc, float density, float speed, float len, float seed) {
    float2 p = fc / iResolution.x * density;
    p.x += p.y * 0.10;
    float colId = floor(p.x);
    float h = hash(float2(colId, seed));
    float y = p.y / len - iTime * speed * (0.75 + 0.5 * h) + h * 13.0;
    float seg = floor(y);
    float on = step(1.0 - iRain * 0.85, hash(float2(colId, seg + seed)));
    float t = fract(y);
    float w = abs(fract(p.x) - 0.5 - (hash(float2(seg, colId)) - 0.5) * 0.6);
    return on * smoothstep(0.035, 0.0, w) * smoothstep(0.0, 0.08, t) * smoothstep(0.55, 0.1, t);
}

float snowLayer(float2 fc, float size, float speed, float seed) {
    float2 p = fc / size;
    p.y -= iTime * speed;
    p.x += sin(iTime * 0.6 + p.y * 0.8 + seed) * 0.35;
    float2 cell = floor(p);
    float h = hash(cell + seed);
    if (h < 1.0 - 0.75 * iSnow) return 0.0;
    float2 f = fract(p) - 0.5 - (float2(hash(cell + 1.3), hash(cell + 2.9)) - 0.5) * 0.6;
    float r = 0.06 + 0.08 * hash(cell + 5.5);
    return smoothstep(r, r * 0.2, length(f));
}

half4 main(float2 fc) {
    float2 uv = fc / iResolution;
    float hl = 0.0;
    float2 sfc = fc;
    if (iRain > 0.2) sfc += glassDrops(fc, hl);
    float2 suv = sfc / iResolution;

    float3 base = iHasPhoto > 0.5 ? photoAt(sfc) : synthetic(suv);
    float l = luma(base);

    float sat = length(base - float3(l));
    float vert = 1.0 - smoothstep(0.30, 0.68, suv.y);
    float blueish = smoothstep(-0.04, 0.10, base.b - base.r);
    float grey = smoothstep(0.16, 0.04, sat) * smoothstep(0.62, 0.85, l);
    float mask = clamp(vert * smoothstep(0.42, 0.68, l) * max(blueish, grey), 0.0, 1.0);

    float3 col = base;
    col = mix(col, float3(l), 0.38 * iCloud);
    col = mix(float3(0.5), col, 1.0 - 0.18 * iCloud);
    col *= 1.0 - 0.16 * iCloud - 0.12 * iRain;
    col *= mix(float3(1.0), float3(1.12, 0.94, 0.76), iGolden * (1.0 - 0.5 * iCloud));

    if (iNight > 0.01) {
        // Day for night: moonlit blue with the photo's detail kept, street light warming pale walls.
        float3 night = mix(float3(l), col, 0.45) * float3(0.24, 0.30, 0.47);
        night += col * float3(0.34, 0.20, 0.08) * smoothstep(0.35, 0.95, l) * (1.0 - mask) * smoothstep(0.30, 0.75, uv.y);
        // By day windows are small dark spots on pale walls; at night those are what lights up.
        if (iHasPhoto > 0.5) {
            float r = iResolution.x * 0.009;
            // The darkest neighbour, not the average: a window has wall on every side, while the
            // edge of a roof or a ridge against the sky is bright on one side only.
            float around = min(min(luma(photoAt(sfc + float2(r, 0.0))), luma(photoAt(sfc - float2(r, 0.0)))),
                               min(luma(photoAt(sfc + float2(0.0, r))), luma(photoAt(sfc - float2(0.0, r)))));
            float window = smoothstep(0.02, 0.11, around - l) * smoothstep(0.24, 0.40, around) * (1.0 - mask);
            float lit = smoothstep(0.25, 0.50, noise((fc - iParallax * iResolution.x * 0.035) / (iResolution.x * 0.03)));
            night += window * lit * float3(1.0, 0.66, 0.28) * 0.95;
        }
        col = mix(col, night, iNight);
    }

    float replace = clamp(max(max(iCloud * 0.85, iNight), max(iGolden * 0.75, 0.25)), 0.0, 0.92);
    col = mix(col, skyColor(fc, uv), mask * replace);

    float2 cp = float2(uv.x * 2.2 + iTime * 0.006, uv.y * 4.0);
    float cloud = smoothstep(0.42, 0.82, fbm(cp + fbm(cp * 0.7 + iTime * 0.01)));
    float3 cloudCol = mix(mix(float3(0.92, 0.93, 0.95), float3(0.42, 0.44, 0.48), iCloud * iCloud), float3(0.15, 0.15, 0.19), iNight);
    cloudCol = mix(cloudCol, float3(1.0, 0.72, 0.52), iGolden * 0.5 * (1.0 - iNight));
    col = mix(col, cloudCol, cloud * (0.15 + 0.75 * iCloud) * max(mask, vert * 0.35));

    float fogN = 0.55 + 0.45 * fbm(uv * float2(2.0, 3.0) + float2(iTime * 0.015, 0.0));
    float fogA = clamp(iFog * fogN * (1.05 - 0.45 * uv.y), 0.0, 0.92);
    col = mix(col, mix(float3(0.80, 0.81, 0.83), float3(0.09, 0.10, 0.13), iNight), fogA);

    if (iRain > 0.0) {
        float r = rainStreaks(fc, 90.0, 1.6, 0.9, 1.0) * 0.20 + rainStreaks(fc, 150.0, 2.2, 0.7, 7.0) * 0.14
                + rainStreaks(fc, 260.0, 3.0, 0.5, 13.0) * 0.08;
        col += r * mix(float3(0.85, 0.88, 0.92), float3(0.35, 0.40, 0.50), iNight);
        col += hl * (1.0 - 0.6 * iNight);
    }
    if (iSnow > 0.0) {
        float s = snowLayer(fc, 26.0, 1.2, 1.0) * 0.55 + snowLayer(fc, 44.0, 0.9, 4.0) * 0.75
                + snowLayer(fc, 80.0, 0.6, 9.0) * 0.9;
        col = mix(col, float3(0.96, 0.97, 1.0), clamp(s, 0.0, 1.0) * (1.0 - 0.5 * iNight));
    }

    col += iFlash * (0.25 + 0.55 * max(mask, vert * 0.5)) * float3(0.85, 0.88, 1.0);

    col *= 1.0 - (0.60 - 0.30 * iNight) * smoothstep(0.42, 1.0, uv.y) - 0.18 * (1.0 - smoothstep(0.0, 0.14, uv.y));
    col *= 1.0 - iScrim;
    col += (hash(fc + fract(iTime)) - 0.5) / 255.0;
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""
}
