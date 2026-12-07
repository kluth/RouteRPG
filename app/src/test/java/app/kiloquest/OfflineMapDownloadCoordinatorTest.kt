package app.kiloquest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapDownloadCoordinatorTest {
    private class Region : OfflineMapDownloadCoordinator.Region {
        val states = mutableListOf<Boolean>()
        var onObserve: () -> Unit = {}
        lateinit var status: (Long, Long, Boolean) -> Unit
        lateinit var error: () -> Unit

        override fun observe(status: (Long, Long, Boolean) -> Unit, error: () -> Unit) {
            this.status = status
            this.error = error
            onObserve()
        }

        override fun setActive(active: Boolean) { states += active }
        fun complete() { status(1, 1, true) }
    }

    private class Fixture {
        data class Call(
            val index: Int, val box: String,
            val created: (OfflineMapDownloadCoordinator.Region) -> Unit, val failed: () -> Unit,
        ) {
            fun create(region: Region = Region()): Region = region.also(created)
        }

        class Request {
            lateinit var cancel: () -> Unit
            val progress = mutableListOf<Double>()
            val finished = mutableListOf<Boolean>()
        }

        private val queue = ArrayDeque<() -> Unit>()
        var allowed = true
        var beforeCreate: () -> Unit = {}
        val calls = mutableListOf<Call>()
        private val coordinator = OfflineMapDownloadCoordinator<String>(
            post = { queue.addLast(it) }, networkAllowed = { allowed },
            create = { i, box, mayCreate, created, failed ->
                beforeCreate()
                if (mayCreate()) calls += Call(i, box, created, failed)
            },
        )

        fun run() {
            while (queue.isNotEmpty()) queue.removeFirst().invoke()
        }

        fun download(
            vararg boxes: String,
            beforeStart: (Request) -> Unit = {},
            onProgress: (Request) -> Unit = {},
        ): Request = Request().also { r ->
            coordinator.download(boxes.toList(), { r.progress += it; onProgress(r) }, { r.finished += it }) {
                r.cancel = it
                beforeStart(r)
            }
        }

        fun boxes() = calls.map { it.box }
    }

    @Test fun lateCreateAfterReplacementDoesNotActivateOrPublish() {
        val f = Fixture()
        val a = f.download("A0", "A1")
        f.run()
        val b = f.download("B0")
        f.run()

        val a0 = f.calls[0].create()
        f.calls[0].failed()
        val b0 = f.calls[1].create()
        f.run()
        b0.complete()
        f.run()

        assertEquals(listOf("A0", "B0"), f.boxes())
        assertTrue(a0.states.isEmpty())
        assertTrue(a.progress.isEmpty())
        assertEquals(listOf(false), a.finished)
        assertEquals(listOf(true), b.finished)
    }

    @Test fun cancellationWinsOverAlreadyQueuedStatusAndDeactivatesOnce() {
        val f = Fixture()
        val request = f.download("A0", "A1")
        f.run()
        val a0 = f.calls.single().create()
        f.run()

        a0.complete()
        a0.complete()
        request.cancel()
        f.run()

        assertEquals(listOf("A0"), f.boxes())
        assertEquals(listOf(true, false), a0.states)
        assertTrue(request.progress.isEmpty())
        assertTrue(request.finished.isEmpty())
    }

    @Test fun cancellationBeforeStartRequestsNoRegion() {
        val f = Fixture()
        val request = f.download("A", beforeStart = { it.cancel() })
        f.run()
        assertTrue(f.calls.isEmpty())
        assertTrue(request.finished.isEmpty())
    }

    @Test fun reentrantProgressCancellationPreventsNextBox() {
        val f = Fixture()
        val a = f.download("A0", "A1", onProgress = { it.cancel() })
        f.run()
        val a0 = f.calls.single().create()
        f.run()
        a0.complete()
        f.run()
        assertEquals(listOf("A0"), f.boxes())
        assertEquals(listOf(0.5), a.progress)
        assertTrue(a.finished.isEmpty())
        assertEquals(listOf(true, false), a0.states)
    }

    @Test fun reentrantObserverCancellationDoesNotActivateRegion() {
        val f = Fixture()
        val request = f.download("A0")
        f.run()
        val a0 = Region().also { it.onObserve = request.cancel }
        f.calls.single().create(a0)
        f.run()
        assertTrue(true !in a0.states)
        assertTrue(request.finished.isEmpty())
    }

    @Test fun cancellationDuringNativePreparationDoesNotIssueCreate() {
        val f = Fixture()
        val a = f.download("A0")
        f.beforeCreate = a.cancel
        f.run()
        assertTrue(f.calls.isEmpty())
        assertTrue(a.finished.isEmpty())
    }

    @Test fun blockedPolicyFinishesAtMostOnceWhileCreateIsPending() {
        val f = Fixture()
        val a = f.download("A0", "A1")
        f.run()
        f.allowed = false
        val a0 = f.calls.single().create()
        f.calls.single().failed()
        f.run()
        assertEquals(listOf(false), a.finished)
        assertTrue(a0.states.isEmpty())
        assertTrue(a.progress.isEmpty())
        assertEquals(listOf("A0"), f.boxes())
    }

    @Test fun duplicateFinalStatusAndErrorForPreviousRegionCannotFinishCurrentBox() {
        val f = Fixture()
        val a = f.download("A0", "A1")
        f.run()
        val a0 = f.calls.single().create()
        f.run()
        a0.complete()
        a0.complete()
        a0.error()
        f.run()
        val a1 = f.calls.last().create()
        f.run()
        a1.complete()
        a1.complete()
        f.run()
        assertEquals(listOf(0.5, 1.0), a.progress)
        assertEquals(listOf("A0", "A1"), f.boxes())
        assertEquals(listOf(0, 1), f.calls.map { it.index })
        assertEquals(listOf(true, false), a0.states)
        assertEquals(listOf(true, false), a1.states)
        assertEquals(listOf(true), a.finished)
    }

    @Test fun delayedCancellationFromOldRequestDoesNotTouchNewRegion() {
        val f = Fixture()
        val a = f.download("A")
        f.run()
        val old = f.calls.single().create()
        f.run()
        val b = f.download("B")
        f.run()
        val current = f.calls.last().create()
        f.run()
        a.cancel()
        f.run()
        assertEquals(listOf(true, false), old.states)
        assertEquals(listOf(true), current.states)
        current.complete()
        f.run()
        assertEquals(listOf(false), a.finished)
        assertEquals(listOf(true), b.finished)
    }
}
