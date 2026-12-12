package com.personal.sotwidget

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi

object GlassAppearance {
    private fun prefs(c: Context) = c.getSharedPreferences("sot_glass", Context.MODE_PRIVATE)
    fun enhanced(c: Context) = prefs(c).getBoolean("enhanced", true)
    fun setEnhanced(c: Context, enabled: Boolean) { prefs(c).edit().putBoolean("enhanced", enabled).apply() }
    internal fun canUseShader(sdk: Int, hardware: Boolean, enabled: Boolean, saver: Boolean) =
        sdk >= 33 && hardware && enabled && !saver
    fun backdrop(colors: SotTheme.Colors, accent: Int): Drawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
            androidx.core.graphics.ColorUtils.blendARGB(colors.canvas, accent, .12f),
            colors.canvas,
            androidx.core.graphics.ColorUtils.blendARGB(colors.canvas, 0xFF5569A8.toInt(), .12f)))
}

/**
 * Native rounded optical surface. The shader displaces samples of a self-contained
 * procedural lighting field. It does not capture the window, other views or wallpaper.
 * No timer, bitmap allocation or frame loop; drawn only when Android invalidates its host.
 */
class GlassSurfaceDrawable(
    context: Context,
    private val colors: SotTheme.Colors,
    private val tint: Int,
    private val radius: Float,
    private val tinted: Boolean
) : Drawable() {
    private val app = context.applicationContext
    private val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val rect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var opacity = 255
    private var filter: ColorFilter? = null
    private var failed = false
    private var shaderBackend: OpticalBackend? = null
    private var fillGradient: Shader? = null
    private var edgeGradient: Shader? = null
    private var lastWidth = -1
    private var lastHeight = -1

    private fun blend(a: Int, b: Int, f: Float) = androidx.core.graphics.ColorUtils.blendARGB(a,b,f)
    private fun gradients(w: Int, h: Int) {
        if(w==lastWidth && h==lastHeight) return
        lastWidth=w; lastHeight=h
        val top=if(tinted) blend(tint,Color.WHITE,.29f) else blend(colors.panel,tint,.14f)
        val middle=if(tinted) tint else colors.panel
        val bottom=if(tinted) blend(tint,Color.BLACK,.09f) else blend(colors.canvas,colors.panel,.55f)
        fillGradient=LinearGradient(0f,0f,w.toFloat(),h.toFloat(),intArrayOf(top,middle,bottom),
            floatArrayOf(0f,.42f,1f),Shader.TileMode.CLAMP)
        edgeGradient=LinearGradient(0f,0f,w.toFloat(),h.toFloat(),
            intArrayOf(0xA8FFFFFF.toInt(),0x305CA2CF,0x88D5ECFF.toInt()),floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
    }
    override fun draw(canvas: Canvas) {
        val w=bounds.width(); val h=bounds.height()
        if(w<=0 || h<=0) return
        gradients(w,h)
        val r=radius.coerceAtMost(minOf(w,h)/2f)
        canvas.save(); canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
        rect.set(0f,0f,w.toFloat(),h.toFloat())
        paint.style=Paint.Style.FILL; paint.alpha=opacity; paint.colorFilter=filter
        paint.shader=fillGradient
        if(!failed && GlassAppearance.canUseShader(Build.VERSION.SDK_INT,canvas.isHardwareAccelerated,
                GlassAppearance.enhanced(app),power.isPowerSaveMode)) {
            try {
                if(Build.VERSION.SDK_INT>=33) {
                    val backend=shaderBackend ?: OpticalBackend().also { shaderBackend=it }
                    paint.shader=backend.shader(w,h,r,colors.panel,tint,tinted)
                    canvas.drawRoundRect(rect,r,r,paint)
                } else canvas.drawRoundRect(rect,r,r,paint)
            } catch (_: RuntimeException) {
                // Unsupported shader/driver: fail closed to the standard gradient.
                failed=true; shaderBackend=null; paint.shader=fillGradient
                canvas.drawRoundRect(rect,r,r,paint)
            }
        } else canvas.drawRoundRect(rect,r,r,paint)
        val stroke=app.resources.displayMetrics.density.coerceAtLeast(1f)
        if(w>stroke*2 && h>stroke*2) {
            rect.inset(stroke/2,stroke/2)
            paint.style=Paint.Style.STROKE; paint.strokeWidth=stroke
            paint.shader=edgeGradient
            canvas.drawRoundRect(rect,(r-stroke/2).coerceAtLeast(0f),(r-stroke/2).coerceAtLeast(0f),paint)
        }
        paint.shader=null
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) { opacity=alpha.coerceIn(0,255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { filter=colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT

    // Isolate API-33 types in a guarded backend. Android 12 loads only Canvas fallback.
    @RequiresApi(33)
    private class OpticalBackend {
        private val runtime=RuntimeShader(PROGRAM)
        private var width=-1
        private var height=-1
        private var corner=-1f
        private var previousPanel: Int? = null
        private var previousTint: Int? = null
        private var previousTinted: Boolean? = null
        fun shader(w: Int,h: Int,r: Float,panel: Int,tint: Int,tinted: Boolean): Shader {
            if(w!=width || h!=height || r!=corner) {
                width=w; height=h; corner=r
                runtime.setFloatUniform("size",w.toFloat(),h.toFloat())
                runtime.setFloatUniform("radius",r)
            }
            if(previousPanel!=panel) {
                runtime.setFloatUniform("base",Color.red(panel)/255f,Color.green(panel)/255f,Color.blue(panel)/255f)
                previousPanel=panel
            }
            if(previousTint!=tint) {
                runtime.setFloatUniform("accent",Color.red(tint)/255f,Color.green(tint)/255f,Color.blue(tint)/255f)
                previousTint=tint
            }
            if(previousTinted!=tinted) {
                runtime.setFloatUniform("tinted",if(tinted) 1f else 0f)
                previousTinted=tinted
            }
            return runtime
        }
    }
    companion object {
        // Rounded-rectangle signed distance, optical normal, bounded displacement
        // and three separate channel samples. No external texture or screen capture.
        internal const val PROGRAM = """
uniform float2 size;
uniform float radius;
uniform float3 base;
uniform float3 accent;
uniform float tinted;
float3 field(float2 q) {
    float2 uv = q / max(size, float2(1.0));
    float glow = exp(-5.0 * length(uv - float2(0.14, 0.08)));
    float band = exp(-22.0 * pow(abs(uv.y - 0.62 - 0.18 * uv.x), 2.0));
    float3 dark = base * (0.78 + 0.22 * (1.0 - uv.y));
    dark += accent * (0.11 * glow + 0.045 * band);
    float3 bright = accent * (0.90 + 0.10 * (1.0 - uv.y)) + float3(0.17 * glow + 0.035 * band);
    return clamp(mix(dark, bright, tinted), 0.0, 1.0);
}
half4 main(float2 xy) {
    float2 h = size * 0.5;
    float r = min(radius, min(h.x, h.y));
    float2 p = xy - h;
    float2 v = abs(p) - (h - float2(r));
    float dist = length(max(v, float2(0.0))) + min(max(v.x, v.y), 0.0) - r;
    float edge = 1.0 - smoothstep(0.0, max(1.0, min(r * 0.75, 18.0)), -dist);
    float2 direction = max(v, float2(0.0)) * sign(p);
    float2 n = direction / max(length(direction), 0.001);
    float2 shifted = xy - n * edge * min(10.0, r * 0.42);
    float separation = edge * min(2.5, r * 0.12);
    float3 col = float3(field(shifted + n * separation).r, field(shifted).g,
                        field(shifted - n * separation).b);
    float glint = edge * max(0.0, dot(n, float2(-0.65, -0.76)));
    float3 prism = float3(0.075, 0.12, 0.18) * edge * (1.0 - tinted);
    col = clamp(col + glint * 0.13 + prism, 0.0, 1.0);
    return half4(half3(col), 1.0);
}
"""
    }
}
