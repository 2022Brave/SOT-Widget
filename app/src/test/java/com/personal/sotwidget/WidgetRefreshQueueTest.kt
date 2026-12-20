package com.personal.sotwidget

import java.util.concurrent.Executor
import org.junit.Assert.*
import org.junit.Test

class WidgetRefreshQueueTest {
    private class ManualExecutor : Executor {
        val tasks = mutableListOf<Runnable>()
        override fun execute(command: Runnable) { tasks.add(command) }
        fun run() = tasks.removeAt(0).run()
    }

    @Test fun burstSharesOnePassAndCompletesEveryRequester() {
        val executor = ManualExecutor()
        val events = mutableListOf<String>()
        val queue = WidgetRefreshQueue<Int>(executor, { events.add("render:$it") })
        queue.request(1) { events.add("done:1") }
        queue.request(2) { events.add("done:2") }
        queue.request(3)
        assertEquals(1, executor.tasks.size)
        assertTrue(events.isEmpty())
        executor.run()
        assertEquals(listOf("render:3", "done:1", "done:2"), events)
        queue.request(4)
        assertEquals(1, executor.tasks.size)
        executor.run()
        assertEquals("render:4", events.last())
    }

    @Test fun requestsDuringRenderingGetOneTrailingPass() {
        val executor = ManualExecutor()
        val events = mutableListOf<String>()
        lateinit var queue: WidgetRefreshQueue<Int>
        queue = WidgetRefreshQueue(executor, { n ->
            events.add("render:$n")
            if (n == 1) {
                queue.request(2) { events.add("done:2") }
                queue.request(3)
            }
        })
        queue.request(1) { events.add("done:1") }
        executor.run()
        assertEquals(listOf("render:1", "done:1", "render:3", "done:2"), events)
        assertTrue(executor.tasks.isEmpty())
    }

    @Test fun failedRenderReleasesReceiverAndAllowsLaterRefresh() {
        val executor = ManualExecutor()
        val events = mutableListOf<String>()
        val queue = WidgetRefreshQueue<Int>(executor, { n ->
            if (n == 1) throw IllegalStateException("failed")
            events.add("render:$n")
        }, { events.add("error") })
        queue.request(1) { events.add("done") }
        executor.run()
        queue.request(2)
        executor.run()
        assertEquals(listOf("error", "done", "render:2"), events)
    }

    @Test fun newerTargetedRenderWinsAndDeletedWidgetRejectsOldResults() {
        val revisions = WidgetRenderRevisions()
        val batch = revisions.begin(intArrayOf(4, 5))
        val resized = revisions.begin(intArrayOf(4))
        val values = mutableListOf<String>()
        assertFalse(revisions.publish(4, batch[4]) { values.add("stale") })
        assertTrue(revisions.publish(5, batch[5]) { values.add("independent") })
        assertTrue(revisions.publish(4, resized[4]) { values.add("new") })
        revisions.forget(4)
        assertFalse(revisions.publish(4, resized[4]) { values.add("deleted") })
        val rebound = revisions.begin(intArrayOf(4))
        assertFalse(revisions.publish(4, resized[4]) { values.add("old placement") })
        assertTrue(revisions.publish(4, rebound[4]) { values.add("rebound") })
        assertEquals(listOf("independent", "new", "rebound"), values)
    }
}
