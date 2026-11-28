package com.xenoorigin.xelauncher.design

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/**
 * Xenion's Liquid Glass (Apple "Clear" look), drawn on the GPU in one pass per panel.
 *
 * The wallpaper copy comes in as [img]; each glass pixel `p` (local px) reads it at `imgOrigin + p * imgStep`,
 * which is exactly the wallpaper behind it. The shape is a rounded rect, optionally melted into a circle (the
 * drawer's search bubble). Near the edge, inside a lens band, the surface curves like a quarter circle, so what
 * is behind is pulled inward with a slight colour split; the middle stays true. On top: a little more vivid,
 * darkened over bright wallpapers, a light white film, a thin specular rim lit from [light] (the far edge
 * catches a softer reflection) and a faint inner glow.
 */
object GlassAgsl {
    const val SOURCE = """
uniform shader img;
uniform float4 rect;
uniform float4 radii;
uniform float3 bubble;
uniform float melt;
uniform float3x3 toImg;
uniform float3 lens;
uniform float2 light;
uniform float3 tone;
uniform float dp;

float sdBox(float2 p) {
    float2 d = p - rect.xy;
    // Each corner keeps its own radius: top-left, top-right, bottom-right, bottom-left.
    float r = d.x > 0.0 ? (d.y > 0.0 ? radii.z : radii.y) : (d.y > 0.0 ? radii.w : radii.x);
    r = min(r, min(rect.z, rect.w));
    float2 q = abs(d) - rect.zw + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float sdf(float2 p) {
    float d = sdBox(p);
    if (bubble.z > 0.0) {
        float c = length(p - bubble.xy) - bubble.z;
        if (melt > 0.0) {
            float h = clamp(0.5 + 0.5 * (c - d) / max(melt, 0.0001), 0.0, 1.0);
            d = mix(c, d, h) - melt * h * (1.0 - h);
        } else {
            d = min(d, c);
        }
    }
    return d;
}

float3 fetch(float2 p) {
    float3 q = toImg * float3(p, 1.0);
    return float3(img.eval(q.xy / q.z).rgb);
}

half4 main(float2 p) {
    float d = sdf(p);
    float a = clamp(0.5 - d, 0.0, 1.0);
    if (a <= 0.0) return half4(0.0);
    float inside = max(-d, 0.0);
    float2 g = float2(sdf(p + float2(1.0, 0.0)) - sdf(p - float2(1.0, 0.0)),
                      sdf(p + float2(0.0, 1.0)) - sdf(p - float2(0.0, 1.0)));
    float2 n = g / max(length(g), 0.0001);
    // Where two shapes melt, the distance field has a saddle and the normal flips; fade bend and light there.
    float sure = smoothstep(0.15, 0.6, length(g) * 0.5);
    float t = clamp(inside / max(lens.x, 0.001), 0.0, 1.0);
    float u = 1.0 - t;
    float prof = (1.0 - sqrt(max(1.0 - u * u, 0.0))) * sure;
    float2 off = -n * lens.y * prof;
    float ch = lens.z * prof;
    float3 col = float3(fetch(p + off * (1.0 + ch)).r, fetch(p + off).g, fetch(p + off * (1.0 - ch)).b);
    float l = dot(col, float3(0.299, 0.587, 0.114));
    col = mix(float3(l), col, tone.z);
    col = col * (1.0 - tone.y);
    col = mix(col, float3(1.0), tone.x);
    float f = dot(n, light);
    // Light catches the edges facing it most (top-left corner), the far edge softly (bottom-right corner).
    float spec = (pow(max(f, 0.0), 3.0) + 0.5 * pow(max(-f, 0.0), 3.0)) * sure;
    float rim = (1.0 - smoothstep(0.0, 1.3 * dp, inside)) * (0.14 + 0.86 * spec);
    float bevel = (1.0 - smoothstep(0.0, 7.0 * dp, inside)) * 0.20 * spec;
    float glow = exp(-inside / (10.0 * dp)) * 0.05;
    col = clamp(col + rim * 0.9 + bevel + glow, 0.0, 1.0);
    return half4(half3(col * a), half(a));
}
"""
}

/** Uniform names, shared by the preview map and the per-frame setter so they can't drift apart. */
internal object GlassUniformNames {
    const val RECT = "rect"; const val RADII = "radii"; const val BUBBLE = "bubble"; const val MELT = "melt"
    const val TO_IMG = "toImg"; const val LENS = "lens"; const val LIGHT = "light"; const val TONE = "tone"; const val DP = "dp"
}

/**
 * Everything the shader needs for one panel, in its local px (see [GlassAgsl]); used for previews and tests.
 * Corners go clockwise from [corner] (top-left). [toImg] maps a local point to the wallpaper copy (column-major 3×3).
 */
data class GlassUniforms(
    val rect: Rect,
    val corner: Float,
    val tr: Float = corner,
    val br: Float = corner,
    val bl: Float = corner,
    val bubble: Offset = Offset.Zero,
    val bubbleR: Float = 0f,
    val melt: Float = 0f,
    val toImg: FloatArray,
    val band: Float,
    val strength: Float,
    val chroma: Float,
    val light: Offset,
    val film: Float,
    val dim: Float,
    val vibrancy: Float,
    val dp: Float,
) {
    fun toMap(): Map<String, FloatArray> = with(GlassUniformNames) {
        mapOf(
            RECT to floatArrayOf(rect.center.x, rect.center.y, rect.width / 2f, rect.height / 2f),
            RADII to floatArrayOf(corner, tr, br, bl),
            BUBBLE to floatArrayOf(bubble.x, bubble.y, bubbleR),
            MELT to floatArrayOf(melt),
            TO_IMG to toImg.copyOf(),
            LENS to floatArrayOf(band, strength, chroma),
            LIGHT to floatArrayOf(light.x, light.y),
            TONE to floatArrayOf(film, dim, vibrancy),
            DP to floatArrayOf(dp),
        )
    }
}

/** The column-major 3×3 for a plain shift-and-scale map: image = [origin] + p · [step]. */
fun glassAffine(origin: Offset, step: Float): FloatArray = floatArrayOf(step, 0f, 0f, 0f, step, 0f, origin.x, origin.y, 1f)

/** Lens band, bend strength (px) and colour split for a panel whose short side is [minSide] px. */
fun glassLens(dp: Float, minSide: Float): Triple<Float, Float, Float> =
    Triple(minOf(24f * dp, minSide * .3f), minOf(20f * dp, minSide * .22f), .10f)
