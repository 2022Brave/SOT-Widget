package com.personal.sotwidget

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.PowerManager

/** Optional one-shot, original synthesized sounds; never play a loop. */
class ChargingSounds(private val context: Context) {
    private val ready=mutableSetOf<Int>()
    private var closed=false
    private val pool=SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val sounds: Map<ChargingEvent,Int>
    init {
        pool.setOnLoadCompleteListener { _, id, status -> if(!closed && status==0) ready.add(id) }
        val connect=pool.load(context,R.raw.charge_connect,1)
        val start=pool.load(context,R.raw.charge_start,1)
        val full=pool.load(context,R.raw.charge_full,1)
        sounds=mapOf(ChargingEvent.CONNECTED to connect,ChargingEvent.STARTED to start,
            ChargingEvent.FULL to full,ChargingEvent.PREVIEW to start)
    }
    fun play(event: ChargingEvent) {
        if(closed || !ChargingExperience.soundEnabled(context)) return
        val audio=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val notification=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val power=context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if(audio.ringerMode!=AudioManager.RINGER_MODE_NORMAL || power.isPowerSaveMode ||
            notification.currentInterruptionFilter!=NotificationManager.INTERRUPTION_FILTER_ALL) return
        val id=sounds[event] ?: return
        if(id in ready) runCatching { pool.play(id,.45f,.45f,1,0,1f) }
    }
    fun close() { if(!closed){closed=true; pool.release();ready.clear()} }
}
