package com.personal.sotwidget

import java.util.concurrent.Executor

/** Only one full render runs at a time; requests arriving during it share the next pass. */
internal class WidgetRefreshQueue<T : Any>(
    private val executor: Executor,
    private val refresh: (T) -> Unit,
    private val failure: (Exception) -> Unit = {}
) {
    private val lock = Any()
    private var running = false
    private var pending: T? = null
    private val completions = mutableListOf<() -> Unit>()

    fun request(value: T, complete: (() -> Unit)? = null) {
        val start = synchronized(lock) {
            pending = value
            if (complete != null) completions.add(complete)
            if (running) false else { running = true; true }
        }
        if (start) executor.execute { drain() }
    }

    private fun drain() {
        while (true) {
            val batch = synchronized(lock) {
                val value = pending
                if (value == null) {
                    running = false
                    return
                }
                pending = null
                value to completions.toList().also { completions.clear() }
            }
            try {
                refresh(batch.first)
            } catch (error: Exception) {
                failure(error)
            } finally {
                batch.second.forEach { complete ->
                    try { complete() } catch (error: Exception) { failure(error) }
                }
            }
        }
    }
}

/** Prevent a slow batch from overwriting a newer resize, filter change or placement. */
internal class WidgetRenderRevisions {
    private var serial = 0L
    private val newest = mutableMapOf<Int, Long>()

    @Synchronized fun begin(ids: IntArray): Map<Int, Long> = ids.associateWith {
        (++serial).also { revision -> newest[it] = revision }
    }

    @Synchronized fun publish(id: Int, revision: Long?, action: () -> Unit): Boolean {
        if (revision == null || newest[id] != revision) return false
        action()
        return true
    }

    @Synchronized fun forget(id: Int) { newest.remove(id) }
}
