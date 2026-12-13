package com.personal.sotwidget

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.PowerManager
import android.view.HapticFeedbackConstants
import android.view.View

/** Original bundled one-shot audio. No background service or looping playback. */
class ChargingSounds(private val context: Context) {
    private val ready=mutableSetOf<Int>()
    private var closed=false
    private val pool=SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val classic: Map<ChargingEvent,Int>
    private val profiles: Map<ChargingStyle,Int>
    init {
        pool.setOnLoadCompleteListener { _, id, status -> if(!closed && status==0) ready.add(id) }
        val connect=pool.load(context,R.raw.charge_connect,1)
        val start=pool.load(context,R.raw.charge_start,1)
        val full=pool.load(context,R.raw.charge_full,1)
        classic=mapOf(ChargingEvent.CONNECTED to connect,ChargingEvent.STARTED to start,
            ChargingEvent.FULL to full,ChargingEvent.PREVIEW to start)
        profiles=ChargingStyle.values().associateWith { pool.load(context,profileResource(it),1) }
    }
    fun play(event: ChargingEvent, style: ChargingStyle = ChargingExperience.style(context)) {
        if(closed || !ChargingExperience.soundEnabled(context)) return
        val audio=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val notification=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val power=context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if(audio.ringerMode!=AudioManager.RINGER_MODE_NORMAL || power.isPowerSaveMode ||
            notification.currentInterruptionFilter!=NotificationManager.INTERRUPTION_FILTER_ALL) return
        val volume=ChargingExperience.soundVolume(context)/100f
        if(volume<=0f) return
        val styled=ChargingExperience.styleSounds(context)
        val id=(if(styled) profiles[style] else classic[event]) ?: return
        val rate=if(styled) eventRate(event) else 1f
        if(id in ready) runCatching { pool.play(id,volume,volume,1,0,rate) }
    }
    fun close() { if(!closed){closed=true; pool.release();ready.clear()} }

    companion object {
        internal fun profileResource(style: ChargingStyle): Int = when(style) {
            ChargingStyle.WIDGET_PULSE -> R.raw.profile_pulse
            ChargingStyle.SUPERCAR_HMI -> R.raw.profile_supercar
            ChargingStyle.LIQUID_ENERGY -> R.raw.profile_energy
            ChargingStyle.CRYSTAL_CHARGE -> R.raw.profile_crystal
            ChargingStyle.PRISM_FLOW -> R.raw.profile_prism
            ChargingStyle.LIQUID_CORE -> R.raw.profile_core
        }
        internal fun eventRate(event: ChargingEvent): Float = when(event) {
            ChargingEvent.CONNECTED -> .80f
            ChargingEvent.STARTED, ChargingEvent.PREVIEW -> 1f
            ChargingEvent.FULL -> 1.22f
        }
    }
}

/** Native haptics respect Android's touch-feedback setting; no vibration permission. */
object ChargingHaptics {
    internal fun feedback(event: ChargingEvent) = when(event) {
        ChargingEvent.CONNECTED -> HapticFeedbackConstants.CLOCK_TICK
        ChargingEvent.STARTED, ChargingEvent.PREVIEW -> HapticFeedbackConstants.VIRTUAL_KEY
        ChargingEvent.FULL -> HapticFeedbackConstants.CONFIRM
    }
    fun play(view: View, event: ChargingEvent) {
        val context=view.context
        if(!ChargingExperience.hapticsEnabled(context) || !view.isShown || !view.hasWindowFocus()) return
        val power=context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val notification=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if(power.isPowerSaveMode || notification.currentInterruptionFilter!=NotificationManager.INTERRUPTION_FILTER_ALL) return
        view.performHapticFeedback(feedback(event))
    }
}
