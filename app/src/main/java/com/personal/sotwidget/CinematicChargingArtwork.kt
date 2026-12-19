package com.personal.sotwidget

import android.graphics.*
import android.os.Build
import androidx.annotation.RequiresApi

/** GPU-only procedural optical materials. Live text is ordinary Android text drawing,
 * independent of the shader. No video, downloaded assets or screen capture. */
internal class CinematicChargingArtwork(private val colors:SotTheme.Colors,private val accent:Int) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val box=RectF()
    // Cinematic artwork always uses a dark optical field, even in Light theme.
    // Text plates remain opaque and readable independently of the moving material.
    private val materialBase=if(androidx.core.graphics.ColorUtils.calculateLuminance(colors.panel)>.5)
        0xFF152231.toInt() else colors.panel
    private val labelColor=Color.WHITE
    private val secondaryLabel=0xFFCEDBE8.toInt()
    private val textPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        textAlign=Paint.Align.CENTER
    }
    private var backend:Backend?=null
    private var failed=false
    fun drawIfSupported(c:Canvas,w:Int,h:Int,style:ChargingStyle,reading:ChargingReading,
                        phase:Float,energy:Float,enabled:Boolean):Boolean {
        val mode=mode(style)
        if(failed || w<=0 || h<=0 || !supported(Build.VERSION.SDK_INT,c.isHardwareAccelerated,enabled,mode)) return false
        if(Build.VERSION.SDK_INT<33) return false
        val side=minOf(w,h).toFloat()
        val save=c.save()
        try {
            c.translate((w-side)/2f,(h-side)/2f)
            c.scale(side/220f,side/220f)
            val gpu=backend?:Backend().also { backend=it }
            val materialAccent=if(reading.state==ChargingState.FULL) 0xFF34D399.toInt() else accent
            val shader=gpu.update(mode,reading,phase,energy,materialAccent,materialBase)
            paint.shader=shader
            box.set(8f,8f,212f,212f)
            c.drawRoundRect(box,34f,34f,paint)
            paint.shader=null
            if(mode==1) {
                // Shader clipped by real battery glyphs; not just a text overlay.
                textPaint.textSize=66f
                val label=reading.levelText
                val measured=textPaint.measureText(label)
                if(measured>185f) textPaint.textSize*=185f/measured
                textPaint.shader=gpu.glyphShader(phase,energy)
                c.drawText(label,110f,127f,textPaint)
                textPaint.shader=null
                textPaint.style=Paint.Style.STROKE
                textPaint.strokeWidth=.65f
                textPaint.color=0xB9F1FCFF.toInt()
                c.drawText(label,110f,127f,textPaint)
                textPaint.style=Paint.Style.FILL
            } else {
                paint.color=materialBase
                box.set(51f,76f,169f,143f)
                c.drawRoundRect(box,20f,20f,paint)
                // Reserve the central reading plate; the style label occupies its own top row.
                paint.color=0xFF344957.toInt(); paint.style=Paint.Style.STROKE; paint.strokeWidth=1f
                c.drawRoundRect(box,20f,20f,paint); paint.style=Paint.Style.FILL
                label(c,reading.levelText,119f,39f,labelColor,106f)
            }
            fun plate(value:String,y:Float,size:Float,color:Int) {
                paint.color=materialBase
                box.set(19f,y-size-3f,201f,y+5f)
                c.drawRoundRect(box,8f,8f,paint)
                label(c,value,y,size,color,174f)
            }
            plate(reading.powerText,165f,13f,labelColor)
            plate(style.label.uppercase(java.util.Locale.ROOT),39f,10f,secondaryLabel)
            return true
        } catch(_:RuntimeException) {
            failed=true
            backend=null
            return false
        } finally {
            paint.shader=null
            paint.style=Paint.Style.FILL
            textPaint.shader=null
            textPaint.style=Paint.Style.FILL
            c.restoreToCount(save)
        }
    }
    private fun label(c:Canvas,value:String,y:Float,size:Float,color:Int,max:Float) {
        textPaint.shader=null; textPaint.color=color; textPaint.textSize=size
        val width=textPaint.measureText(value)
        if(width>max) textPaint.textSize*=max/width
        c.drawText(value,110f,y,textPaint)
    }

    @RequiresApi(33)
    private class Backend {
        private val surface=RuntimeShader(SURFACE)
        private val glyph=RuntimeShader(GLYPH)
        private var lastAccent:Int?=null
        private var lastBase:Int?=null
        fun update(mode:Int,reading:ChargingReading,phase:Float,energy:Float,accent:Int,base:Int):Shader {
            if(lastAccent!=accent) {
                surface.setFloatUniform("accent",Color.red(accent)/255f,Color.green(accent)/255f,Color.blue(accent)/255f)
                glyph.setFloatUniform("accent",Color.red(accent)/255f,Color.green(accent)/255f,Color.blue(accent)/255f)
                lastAccent=accent
            }
            if(lastBase!=base) {
                surface.setFloatUniform("base",Color.red(base)/255f,Color.green(base)/255f,Color.blue(base)/255f)
                lastBase=base
            }
            surface.setFloatUniform("mode",mode.toFloat())
            surface.setFloatUniform("phase",phase.coerceIn(0f,1f))
            surface.setFloatUniform("energy",energy.coerceIn(0f,1f))
            surface.setFloatUniform("level",if(reading.level in 0..100) reading.level/100f else -1f)
            return surface
        }
        fun glyphShader(phase:Float,energy:Float):Shader {
            glyph.setFloatUniform("phase",phase.coerceIn(0f,1f))
            glyph.setFloatUniform("energy",energy.coerceIn(0f,1f))
            return glyph
        }
    }

    companion object {
        internal fun mode(style:ChargingStyle):Int = when(style) {
            ChargingStyle.CRYSTAL_CHARGE -> 1
            ChargingStyle.PRISM_FLOW -> 2
            ChargingStyle.LIQUID_CORE -> 3
            else -> 0
        }
        internal fun supported(sdk:Int,hardware:Boolean,enabled:Boolean,mode:Int) =
            sdk>=33 && hardware && enabled && mode in 1..3

        // Bounded analytic lighting and surface normals. The wave is procedural,
        // not a physical fluid simulation; the chamber fill represents level by height.
        internal const val SURFACE = """
uniform float3 accent;
uniform float3 base;
uniform float phase;
uniform float energy;
uniform float mode;
uniform float level;
float3 spectrum(float x) {
    return 0.55 + 0.45*cos(6.2831853*(x + float3(0.0,0.33,0.67)));
}
float wave(float x,float y,float t) {
    return sin(x*8.0+t+sin(y*5.0-t)*0.5)*0.11 +
           sin(x*15.0-t*2.0)*0.025;
}
half4 main(float2 xy) {
    float2 p=(xy-float2(110.0))/102.0;
    float t=phase*6.2831853;
    float3 col=base*0.55 + accent*0.04;
    float vignette=exp(-2.2*dot(p,p));
    col+=accent*0.055*vignette;
    if(mode<1.5) {
        float line=abs(p.y-0.26*sin(p.x*3.0+t));
        float glint=exp(-32.0*line)*0.16;
        col+=spectrum(p.x*0.27+phase)*glint;
    } else if(mode<2.5) {
        float a=p.y-wave(p.x,p.y,t)-0.16*sin(p.x*3.0+t);
        float b=abs(a+0.23*cos(p.x*3.0-t));
        float thickness=0.17+0.045*energy;
        float mask=1.0-smoothstep(thickness-0.018,thickness+0.018,b);
        float ridge=exp(-45.0*abs(b-thickness*0.76));
        float bend=sin(p.x*5.0+a*13.0+t);
        float3 prism=spectrum(0.21*p.x+0.19*bend+0.14*sin(t));
        col=mix(col,prism*(0.38+0.45*ridge)+accent*0.16,mask);
        col+=ridge*mask*0.22;
    } else {
        float2 q=p/0.79;
        float rr=dot(q,q);
        float z=sqrt(max(0.0,1.0-rr));
        float mask=1.0-smoothstep(0.97,1.0,rr);
        float surface=1.0-2.0*clamp(level,0.0,1.0);
        float height=-q.y;
        float wobble=wave(q.x,q.y,t)*energy;
        float liquid=level>0.0 ? smoothstep(surface+wobble-0.025,surface+wobble+0.025,height*-1.0) : 0.0;
        // y increases downwards. Invert the height so fill grows from bottom.
        liquid=level>=1.0?1.0:liquid;
        float3 normal=float3(q,z);
        float light=max(0.0,dot(normal,normalize(float3(-0.5,-0.6,0.8))));
        float rim=pow(1.0-z,2.4);
        float3 chamber=mix(base*0.8,accent*(0.38+light*0.65),liquid);
        chamber+=spectrum(q.x*0.2+q.y*0.15+0.16*sin(t))*rim*0.52;
        chamber+=float3(pow(light,14.0)*0.85);
        col=mix(col,chamber,mask);
    }
    return half4(half3(clamp(col,0.0,1.0)),1.0);
}
"""
        internal const val GLYPH = """
uniform float3 accent;
uniform float phase;
uniform float energy;
half4 main(float2 xy) {
    float2 q=xy/220.0;
    float t=phase*6.2831853;
    float fold=sin(q.x*25.0+q.y*18.0+t*1.0+sin(q.y*22.0-t)*0.8);
    float band=pow(abs(fold),6.0);
    float3 prism=0.5+0.5*cos(6.2831853*(q.x*0.7+q.y*0.4+fold*0.12+float3(0.0,0.33,0.67)));
    float3 col=accent*0.32+prism*(0.30+0.12*energy)+float3(0.21+band*0.39);
    return half4(half3(clamp(col,0.0,1.0)),1.0);
}
"""
    }
}
