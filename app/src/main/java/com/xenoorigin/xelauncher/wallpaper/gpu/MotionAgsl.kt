package com.xenoorigin.xelauncher.wallpaper.gpu

/** The moving parts of the wallpapers that run on the GPU (Android 13+). */
enum class MotionKind {
    /** A painted row of sea: swells roll along it and glints ride the crests. */
    SEA_WAVES,
    /** A bank of painted clouds sliding sideways, billowing a little. */
    CLOUD_DRIFT,
    /** The stars, inked and twinkling, each at its own pace. */
    STAR_TWINKLE,
    /** Clouds over a globe, turning slowly with it. */
    EARTH_CLOUDS,
}

/**
 * AGSL sources of the motion shaders. Every shader samples `layer`, a painted bitmap (painting + ASCII made once
 * on the CPU), so the house look stays and only the movement is new. Common uniforms: `iTime` (seconds),
 * `iResolution` (the bitmap's size in pixels) and `iRect` (where the bitmap is drawn: left, top, width, height in
 * the canvas's own units).
 */
object MotionAgsl {
    private const val COMMON = """
uniform shader layer;
uniform float iTime;
uniform float2 iResolution;
uniform float4 iRect;
"""

    private const val SEA_WAVES = COMMON + """
uniform float3 iWave;
uniform float iGlint;

float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }

half4 main(float2 p) {
    float2 q = (p - iRect.xy) / iRect.zw;
    float x = q.x * iRect.z;
    // two swells along the row, at different lengths and speeds
    float dy = iWave.x * (0.7 * sin(x / iWave.y * 6.2831 + iTime * iWave.z)
                        + 0.3 * sin(x / (iWave.y * 0.43) * 6.2831 - iTime * iWave.z * 1.37));
    float2 s = float2(q.x, q.y - dy / iRect.w);
    if (s.y < 0.0 || s.y > 1.0 || s.x < 0.0 || s.x > 1.0) return half4(0.0);
    float4 c = float4(layer.eval(s * iResolution));
    // glints: a few bright specks on the crest line, each twinkling on its own
    float above = float4(layer.eval((s - float2(0.0, 3.0 / iRect.w)) * iResolution)).a;
    float crest = clamp(c.a - above, 0.0, 1.0);
    float2 cell = floor(float2(x / 6.0, s.y * iRect.w / 4.0));
    float h = hash(cell);
    float tw = max(0.0, sin(iTime * (1.5 + 2.0 * h) + h * 40.0));
    float g = crest * step(0.86, h) * tw * tw * iGlint;
    return half4(min(c.rgb + float3(g, g, g * 0.95) * c.a, float3(c.a)), c.a);
}
"""

    private const val CLOUD_DRIFT = COMMON + """
uniform float2 iDrift;

half4 main(float2 p) {
    float2 q = (p - iRect.xy) / iRect.zw;
    // the bank is painted twice side by side: slide along it and loop
    float u = fract((q.x + iDrift.x) * 0.5);
    float v = q.y + iDrift.y * sin(q.x * 12.0 + iTime * 0.25) / iRect.w;
    if (v < 0.0 || v > 1.0) return half4(0.0);
    return layer.eval(float2(u, v) * iResolution);
}
"""

    private const val STAR_TWINKLE = COMMON + """
uniform float3 iInk;

half4 main(float2 p) {
    float2 q = (p - iRect.xy) / iRect.zw;
    float4 c = float4(layer.eval(q * iResolution));
    if (c.a < 0.004) return half4(0.0);
    // each star carries its phase in red and its pace in green
    float ph = c.r / c.a;
    float sp = c.g / c.a;
    float tw = 0.35 + 0.65 * abs(sin(iTime * (0.4 + 1.4 * sp) + ph * 40.0));
    float a = c.a * (0.25 + 0.75 * tw);
    return half4(iInk * a, a);
}
"""

    private const val EARTH_CLOUDS = COMMON + """
uniform float3 iGlobe;
uniform float iDrift;

half4 main(float2 p) {
    float2 d = (p - iGlobe.xy) / iGlobe.z;
    float r2 = dot(d, d);
    if (r2 >= 1.0) return half4(0.0);
    // turn the clouds about the globe's upright axis by iDrift radians
    float w = sqrt(max(1.0 - d.y * d.y, 0.0001));
    float lon = asin(clamp(d.x / w, -1.0, 1.0)) - iDrift;
    if (abs(lon) > 1.5707) return half4(0.0);
    float2 src = iGlobe.xy + float2(sin(lon) * w, d.y) * iGlobe.z;
    float2 q = (src - iRect.xy) / iRect.zw;
    float rim = smoothstep(1.0, 0.94, sqrt(r2));
    return half4(float4(layer.eval(q * iResolution)) * rim);
}
"""

    fun source(k: MotionKind): String = when (k) {
        MotionKind.SEA_WAVES -> SEA_WAVES
        MotionKind.CLOUD_DRIFT -> CLOUD_DRIFT
        MotionKind.STAR_TWINKLE -> STAR_TWINKLE
        MotionKind.EARTH_CLOUDS -> EARTH_CLOUDS
    }

    /** The float uniforms each shader declares (besides the `layer` input). */
    fun uniforms(k: MotionKind): List<String> = listOf("iTime", "iResolution", "iRect") + when (k) {
        MotionKind.SEA_WAVES -> listOf("iWave", "iGlint")
        MotionKind.CLOUD_DRIFT -> listOf("iDrift")
        MotionKind.STAR_TWINKLE -> listOf("iInk")
        MotionKind.EARTH_CLOUDS -> listOf("iGlobe", "iDrift")
    }
}
