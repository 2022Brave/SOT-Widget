package com.personal.sotwidget

import android.content.Context
import android.graphics.*
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.view.Choreographer
import kotlin.math.*

/** Shared renderer: live foreground view and a single static launcher bitmap. */
internal class ChargeArtwork(private val colors: SotTheme.Colors, private val accent: Int) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val clip = Path()
    private val rect = RectF()
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    // These materials are reusable across every frame and recreated only when the
    // theme/artist palette changes (one renderer per view or static widget artwork).
    private inner class Materials(val hue: Int, val complete: Boolean) {
        val glass by lazy { LinearGradient(18f,18f,202f,202f,intArrayOf(colors.panel,alpha(hue,.18f),colors.panel),null,Shader.TileMode.CLAMP) }
        val glow by lazy { RadialGradient(110f,115f,83f,intArrayOf(alpha(hue,.32f),Color.TRANSPARENT),null,Shader.TileMode.CLAMP) }
        val orbit by lazy { SweepGradient(110f,110f,if(complete) intArrayOf(hue,0xFFB8FFE1.toInt(),hue) else intArrayOf(hue,0xFF81A8FA.toInt(),0xFFA78BFA.toInt(),hue),null) }
        val fluid by lazy { LinearGradient(61f,20f,159f,198f,intArrayOf(alpha(hue,.91f),alpha(hue,.38f)),null,Shader.TileMode.CLAMP) }
        val crystal by lazy { LinearGradient(32f,65f,184f,140f,intArrayOf(0xFFE7F8FF.toInt(),hue,0xFF30465F.toInt(),0xFFB9B2F2.toInt(),0xFFF4FAFF.toInt()),floatArrayOf(0f,.24f,.5f,.75f,1f),Shader.TileMode.CLAMP) }
        val prism by lazy { LinearGradient(0f,40f,220f,180f,intArrayOf(0xFF7065C5.toInt(),hue,0xFFDAF8FF.toInt(),0xFFBA83E9.toInt(),0xFF4479D3.toInt()),null,Shader.TileMode.CLAMP) }
        val core by lazy { LinearGradient(24f,22f,196f,194f,intArrayOf(0xFFDAF6FF.toInt(),hue,0xFF334E97.toInt()),null,Shader.TileMode.CLAMP) }
        val coreRim by lazy { SweepGradient(110f,108f,intArrayOf(hue,0xFFE8FAFF.toInt(),0xFFAA88E9.toInt(),hue),null) }
    }
    private val normal by lazy { Materials(accent, false) }
    private val completed by lazy { Materials(0xFF34D399.toInt(), true) }
    private val crystalMatrix = Matrix()
    private fun stroke(color: Int, width: Float) {
        p.shader = null; p.color = color; p.style = Paint.Style.STROKE; p.strokeWidth = width; p.strokeCap = Paint.Cap.ROUND
    }
    private fun fill(color: Int) { p.shader = null; p.color = color; p.style = Paint.Style.FILL }
    private fun alpha(c: Int, a: Float) = (c and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
    private fun label(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, maxWidth: Float = 168f) {
        fill(color); p.typeface = medium; p.textSize = size; p.textAlign = Paint.Align.CENTER
        val measured = p.measureText(text)
        if (measured > maxWidth) p.textSize *= maxWidth / measured
        c.drawText(text, x, y, p)
    }
    private fun bolt(c: Canvas, x: Float, y: Float, size: Float, color: Int) {
        fill(color); path.reset()
        path.moveTo(x + size*.12f, y-size*.5f); path.lineTo(x-size*.34f, y+size*.06f)
        path.lineTo(x-size*.03f, y+size*.06f); path.lineTo(x-size*.12f, y+size*.5f)
        path.lineTo(x+size*.37f, y-size*.13f); path.lineTo(x+size*.06f, y-size*.13f); path.close()
        c.drawPath(path,p)
    }
    fun draw(c: Canvas, width: Float, height: Float, style: ChargingStyle, reading: ChargingReading, phase: Float, energy: Float) {
        if (width <= 0 || height <= 0) return
        val scale = min(width, height) / 220f
        c.save(); c.translate((width-220*scale)/2,(height-220*scale)/2); c.scale(scale,scale)
        val progress = if (reading.level in 0..100) reading.level / 100f else 0f
        val active = reading.state == ChargingState.CHARGING
        val full = reading.state == ChargingState.FULL
        val material = if (full) completed else normal
        val hue = material.hue
        val amount = if (active) energy else 0f
        when (style) {
            ChargingStyle.WIDGET_PULSE -> {
                // A restrained, softly illuminated widget-like card with a real level arc.
                fill(colors.panel); rect.set(18f,18f,202f,202f)
                p.shader = material.glass
                c.drawRoundRect(rect,42f,42f,p); p.shader=null
                stroke(colors.border,1.2f); c.drawRoundRect(rect,42f,42f,p)
                fill(Color.WHITE)
                p.shader=material.glow
                p.alpha=(128+amount*110).toInt()
                c.drawCircle(110f,110f,84f,p)
                stroke(colors.border,9f); rect.set(38f,38f,182f,182f); c.drawArc(rect,0f,360f,false,p)
                if (progress>0f) {
                    stroke(hue,9f)
                    p.shader=material.orbit
                    c.drawArc(rect,-90f,360f*progress,false,p)
                }
                if (active) {
                    stroke(alpha(hue,.35f+amount*.35f),2.8f); rect.set(27f,27f,193f,193f)
                    c.drawArc(rect,phase*360f-90f,38f,false,p)
                    if(amount>0f) {
                        val angle=(phase*2f*PI-PI/2).toFloat()
                        fill(alpha(hue,.55f+amount*.35f))
                        c.drawCircle(110f+83f*cos(angle),110f+83f*sin(angle),2.8f,p)
                    }
                }
                stroke(alpha(Color.WHITE,.25f),1.2f); rect.set(22f,22f,198f,198f); c.drawArc(rect,204f,57f,false,p)
                bolt(c,110f,73f,21f,hue)
                label(c,reading.levelText,110f,116f,39f,colors.primary,133f)
                label(c,reading.powerText,110f,139f,13f,colors.primary,129f)
            }
            ChargingStyle.SUPERCAR_HMI -> {
                // Segmented automotive instrument cluster. Segments measure battery level only.
                val performance = if (full) hue else 0xFFB7F34C.toInt()
                fill(colors.panel); rect.set(12f,17f,208f,203f); c.drawRoundRect(rect,22f,22f,p)
                stroke(colors.border,1.5f); c.drawRoundRect(rect,22f,22f,p)
                stroke(alpha(performance,.45f),1.2f); c.drawLine(66f,29f,154f,29f,p)
                rect.set(26f,26f,194f,194f)
                for (i in 0 until 30) {
                    val filled = progress*30f-i
                    stroke(colors.border,8f); c.drawArc(rect,135f+i*9f,6.4f,false,p)
                    if (filled>0f) { stroke(performance,8f); c.drawArc(rect,135f+i*9f,6.4f*filled.coerceAtMost(1f),false,p) }
                }
                if (active) {
                    rect.set(17f,17f,203f,203f)
                    stroke(alpha(performance,.3f+amount*.6f),2f)
                    c.drawArc(rect,135f+phase*245f,24f,false,p)
                }
                bolt(c,110f,65f,22f,performance)
                label(c,reading.levelText,110f,113f,39f,colors.primary)
                label(c,reading.powerText,110f,137f,14f,colors.primary,144f)
                label(c,if(full) "COMPLETE" else "BATTERY LEVEL",110f,169f,10f,colors.secondary)
            }
            ChargingStyle.LIQUID_ENERGY -> {
                rect.set(61f,20f,159f,198f)
                fill(colors.panel); c.drawRoundRect(rect,28f,28f,p)
                clip.reset(); clip.addRoundRect(rect,28f,28f,Path.Direction.CW)
                c.save(); c.clipPath(clip)
                val surface=198f-178f*progress
                if(progress>0f) {
                    path.reset(); path.moveTo(61f,198f)
                    val amp=if(active && progress<1f) 2.5f+energy*2f else 0f
                    for(i in 0..48) {
                        val x=61f+i*98f/48
                        val y=surface+sin(i/48f*2f*PI+phase*2*PI).toFloat()*amp
                        path.lineTo(x,y)
                    }
                    path.lineTo(159f,198f); path.close()
                    fill(Color.WHITE); p.shader=material.fluid
                    c.drawPath(path,p)
                    // Reflect the actual liquid boundary; no extra animated fill.
                    stroke(alpha(Color.WHITE,.7f),1.1f)
                    path.reset()
                    for(i in 0..48) {
                        val x=61f+i*98f/48
                        val y=surface+sin(i/48f*2f*PI+phase*2*PI).toFloat()*amp
                        if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
                    }
                    c.drawPath(path,p)
                    if(active && progress>.07f) for(i in 0..4) {
                        val frac=(phase+i*.19f)%1f
                        fill(alpha(Color.WHITE,sin(frac*PI).toFloat()*.35f))
                        c.drawCircle(72f+i*18f,198f-frac*(198f-surface),2f+i%2,p)
                    }
                }
                c.restore()
                stroke(alpha(hue,.8f),2f); c.drawRoundRect(rect,28f,28f,p)
                stroke(alpha(Color.WHITE,.35f),2.4f); c.drawLine(70f,40f,70f,70f,p)
                c.drawLine(150f,150f,150f,175f,p)
                fill(colors.secondary); c.drawRoundRect(92f,10f,128f,17f,3.5f,3.5f,p)
                // Dark backing keeps the real reading legible on the fill.
                fill(colors.panel); c.drawRoundRect(68f,77f,152f,137f,13f,13f,p)
                label(c,reading.levelText,110f,106f,29f,colors.primary,80f)
                label(c,reading.powerText,110f,125f,11f,colors.primary,78f)
            }
            ChargingStyle.CRYSTAL_CHARGE -> {
                // Faceted numeral shading; actual battery percentage, not prerecorded video.
                val sweep = if (active) sin(phase * 2 * PI).toFloat() else 0f
                fill(colors.panel); rect.set(10f,20f,210f,200f); c.drawRoundRect(rect,32f,32f,p)
                fill(hue)
                p.typeface=medium; p.textSize=68f; p.textAlign=Paint.Align.CENTER
                val numeral=reading.levelText
                val textWidth=p.measureText(numeral)
                if(textWidth>186f) p.textSize*=186f/textWidth
                crystalMatrix.setTranslate(0f,sweep*9f)
                material.crystal.setLocalMatrix(crystalMatrix)
                p.shader=material.crystal
                c.drawText(numeral,110f,132f,p)
                stroke(0xAAEAF8FF.toInt(),.8f); c.drawText(numeral,110f,132f,p)
                if(active) for(i in 0..5) {
                    val f=(phase+i*.167f)%1f
                    fill(alpha(hue,sin(f*PI).toFloat()*.6f))
                    c.drawCircle(32f+i*30f,62f-f*30f,1.8f+i%2,p)
                }
                label(c,reading.powerText,110f,160f,15f,colors.primary)
                stroke(alpha(hue,.38f),1.2f); c.drawLine(30f,53f,49f,35f,p); c.drawLine(171f,185f,190f,166f,p)
                label(c,"CRYSTAL",110f,43f,10f,colors.secondary)
            }
            ChargingStyle.PRISM_FLOW -> {
                // Layered decorative ribbons respond to charging state, not wattage.
                fill(colors.panel); rect.set(10f,12f,210f,208f); c.drawRoundRect(rect,34f,34f,p)
                clip.reset(); clip.addRoundRect(rect,34f,34f,Path.Direction.CW)
                c.save(); c.clipPath(clip)
                for(band in 0..3) {
                    path.reset()
                    for(i in 0..48) {
                        val x=-14f+i*248f/48f
                        val wave=sin(i/48f*PI*2 + phase*PI*2 + band*.54).toFloat()
                        val y=101f+band*12f+wave*(19f+amount*14f)+(.20f*(x-110f))
                        if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
                    }
                    stroke(hue,16f-band*2f)
                    p.shader=material.prism
                    c.drawPath(path,p)
                    stroke(0xBBD8F8FF.toInt(),.7f); c.drawPath(path,p)
                }
                c.restore()
                fill(colors.panel); c.drawRoundRect(47f,65f,173f,154f,22f,22f,p)
                stroke(alpha(hue,.48f),1.1f); c.drawRoundRect(47f,65f,173f,154f,22f,22f,p)
                label(c,reading.levelText,110f,111f,42f,colors.primary,116f)
                label(c,reading.powerText,110f,135f,13f,colors.primary,112f)
                label(c,"PRISM FLOW",110f,38f,10f,colors.secondary)
            }
            ChargingStyle.LIQUID_CORE -> {
                // Spherical chamber with bounded wave height and reflective rim.
                val radius=86f
                fill(colors.panel); c.drawCircle(110f,108f,radius,p)
                clip.reset(); clip.addCircle(110f,108f,radius,Path.Direction.CW)
                c.save(); c.clipPath(clip)
                if(progress>0f) {
                    val surface=194f-172f*progress
                    path.reset(); path.moveTo(24f,194f)
                    for(i in 0..64) {
                        val x=24f+i*172f/64f
                        val wave=if(active && progress<1f) sin(i/64f*PI*3+phase*PI*2).toFloat()*(3f+amount*7f) else 0f
                        path.lineTo(x,surface+wave)
                    }
                    path.lineTo(196f,194f); path.close()
                    fill(Color.WHITE); p.shader=material.core
                    c.drawPath(path,p)
                }
                c.restore()
                stroke(hue,2f)
                p.shader=material.coreRim
                c.drawCircle(110f,108f,radius,p)
                stroke(0xAAFFFFFF.toInt(),2f); rect.set(32f,30f,188f,186f); c.drawArc(rect,208f,55f,false,p)
                fill(colors.panel); c.drawRoundRect(53f,73f,167f,145f,19f,19f,p)
                stroke(alpha(hue,.5f),1f); c.drawRoundRect(53f,73f,167f,145f,19f,19f,p)
                label(c,reading.levelText,110f,111f,37f,colors.primary,104f)
                label(c,reading.powerText,110f,132f,12f,colors.primary,102f)
                label(c,"LIQUID CORE",110f,211f,10f,colors.secondary)
            }
        }
        c.restore()
    }
}
class ChargingVisual(context: Context, colors: SotTheme.Colors, accent: Int) : View(context) {
    private val artwork=ChargeArtwork(colors,accent)
    private val cinematic=CinematicChargingArtwork(colors,accent)
    private val power=context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private var style=ChargingStyle.WIDGET_PULSE
    private var reading=ChargingReading(-1,ChargingState.UNPLUGGED,null,"")
    private var foreground=false
    private var showcase=false
    private var diagnosticCounter: RenderDiagnostics.Counter?=null
    fun setShowcase(value: Boolean) {
        showcase=value
        diagnosticCounter=if(value && RenderDiagnostics.enabled(context)) RenderDiagnostics.Counter() else null
        lastRenderPolicyAt=-1L
        invalidate()
    }
    fun diagnosticResult()=diagnosticCounter?.result()
    private var completionStarted=-1L
    private var hasReading=false
    private val completionPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    private val completionRect=RectF()
    private var pulseUntil=0L
    private var animationStarted=0L
    private var wasAnimating=false
    private var framePending=false
    private var lastRenderPolicyAt=-1L
    private var cachedHz=0
    private var cachedRefresh=60f
    private var cachedGpuEligible=false
    private fun updateRenderPolicy(now: Long): Boolean {
        if(lastRenderPolicyAt>=0L && now-lastRenderPolicyAt<500L) return false
        lastRenderPolicyAt=now
        val oldHz=cachedHz
        val oldGpu=cachedGpuEligible
        val thermal=runCatching { power.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_MODERATE)
        cachedRefresh=display?.refreshRate ?: 60f
        cachedHz=ChargingFramePolicy.targetHz(showcase,ChargingFramePolicy.mode(context),cachedRefresh,
            thermal,power.isPowerSaveMode,MotionPolicy.enabled(context))
        cachedGpuEligible=showcase && cachedHz>0 && GlassAppearance.enhanced(context) &&
            thermal<PowerManager.THERMAL_STATUS_MODERATE
        return oldHz!=cachedHz || oldGpu!=cachedGpuEligible
    }
    private val visibleRect=Rect()
    private val cadence=ChargingFrameCadence()
    private val frameCallback = Choreographer.FrameCallback { frameTime ->
        framePending=false
        if (!canRender() || cachedHz<=0) {
            cadence.reset()
            wasAnimating=false
            diagnosticCounter?.pause()
        } else if (cadence.shouldDraw(frameTime,cachedHz)) {
            invalidate()
        } else {
            scheduleFrame()
        }
    }
    private fun canRender()=foreground && isAttachedToWindow && isShown &&
        windowVisibility==VISIBLE && hasWindowFocus() && getGlobalVisibleRect(visibleRect)
    private fun scheduleFrame() {
        if(framePending) return
        framePending=true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }
    private fun cancelFrame() {
        if(framePending) Choreographer.getInstance().removeFrameCallback(frameCallback)
        framePending=false
        cadence.reset()
    }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_YES }
    fun setStyle(value: ChargingStyle) { if(style==value) return; style=value; wasAnimating=false; updateDescription(); invalidate() }
    fun setReading(value: ChargingReading) {
        if (hasReading && reading==value) return
        val old=reading.state
        val previouslyObserved=hasReading
        reading=value; hasReading=true
        if(previouslyObserved && old!=value.state) {
            if(value.state==ChargingState.FULL && foreground) completionStarted=SystemClock.elapsedRealtime()
            else completionStarted=-1L
            pulse()
        }
        updateDescription(); invalidate()
    }
    private fun updateDescription() { contentDescription="${style.label}. Battery ${reading.levelText}. ${reading.stateText}. ${reading.powerText}" }
    fun setForeground(value: Boolean) {
        if(foreground==value) return
        foreground=value
        if(value) { lastRenderPolicyAt=-1L; invalidate() }
        else { pulseUntil=0L; completionStarted=-1L; wasAnimating=false; cancelFrame(); invalidate() }
    }
    fun pulse() { pulseUntil=SystemClock.elapsedRealtime()+700L; invalidate() }
    fun refreshRenderPolicy() {
        if(!canRender()) return
        val now=SystemClock.elapsedRealtime()
        val changed=updateRenderPolicy(now)
        if(changed || cachedHz>0 && !framePending &&
            (reading.state==ChargingState.CHARGING || now<pulseUntil || completionStarted>=0L && now-completionStarted<ChargingMotion.COMPLETION_MS)) invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now=SystemClock.elapsedRealtime()
        updateRenderPolicy(now)
        val hz=cachedHz
        val animate=canRender() && hz>0 &&
            (reading.state==ChargingState.CHARGING || now<pulseUntil || completionStarted>=0L && now-completionStarted<ChargingMotion.COMPLETION_MS)
        if(animate && !wasAnimating) animationStarted=now
        wasAnimating=animate
        val phase=if(animate) ChargingMotion.phase(style, now-animationStarted) else 0f
        val entrance=if(animate) SpringMotion.progress(((now-animationStarted)/500f).coerceIn(0f,1f),SpringMotion.soft).coerceIn(0f,1f) else 0f
        // The decorative rhythm has no relationship to current, power or simulated rate.
        val energy=ChargingMotion.intensity(reading.state,entrance,animate)
        val counter=diagnosticCounter
        val measure=counter!=null && animate
        val drawStart=if(measure) SystemClock.elapsedRealtimeNanos() else 0L
        val usedGpu=cinematic.drawIfSupported(canvas,width,height,style,reading,phase,energy,
            cachedGpuEligible)
        if(!usedGpu) artwork.draw(canvas,width.toFloat(),height.toFloat(),style,reading,phase,energy)
        if(animate && reading.state==ChargingState.FULL && completionStarted>=0L) {
            ChargingMotion.completion(now-completionStarted)?.let { progress ->
                val eased=1f-(1f-progress)*(1f-progress)
                val side=min(width,height).toFloat()
                val radius=side*(.43f+.05f*eased)
                completionRect.set(width/2f-radius,height/2f-radius,width/2f+radius,height/2f+radius)
                completionPaint.color=Color.argb(((1f-progress)*150f).toInt(),52,211,153)
                completionPaint.strokeWidth=(side/220f)*(2.4f-1.4f*progress)
                canvas.drawRoundRect(completionRect,side*.18f,side*.18f,completionPaint)
            }
        }
        if(measure) counter?.record(drawStart,SystemClock.elapsedRealtimeNanos(),usedGpu,hz) else counter?.pause()
        // One display-clock callback maximum. Skip ineligible vsyncs without
        // invalidating the artwork; telemetry changes still invalidate directly.
        if(animate) scheduleFrame() else cancelFrame()
    }
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if(!hasWindowFocus) { wasAnimating=false; cancelFrame(); diagnosticCounter?.pause() }
        lastRenderPolicyAt=-1L
        invalidate()
    }
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if(isVisible) invalidate() else { wasAnimating=false; cancelFrame(); diagnosticCounter?.pause() }
    }
    override fun onWindowVisibilityChanged(visibility:Int) {
        super.onWindowVisibilityChanged(visibility)
        if(visibility!=VISIBLE) { wasAnimating=false; cancelFrame(); diagnosticCounter?.pause() }
        else { lastRenderPolicyAt=-1L; invalidate() }
    }
    override fun onDetachedFromWindow() { foreground=false; pulseUntil=0L; completionStarted=-1L; cancelFrame(); diagnosticCounter?.pause(); super.onDetachedFromWindow() }
}
