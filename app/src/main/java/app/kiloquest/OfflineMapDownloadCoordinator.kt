package app.kiloquest

import java.util.concurrent.atomic.AtomicBoolean

/**
 * One download owns one box at a time. [post] serializes SDK events and state changes
 * on the caller's owner queue; it must enqueue, not run events inline.
 */
internal class OfflineMapDownloadCoordinator<B>(
    private val post: (() -> Unit) -> Unit,
    private val networkAllowed: () -> Boolean,
    private val create: (Int, B, () -> Boolean, (Region) -> Unit, () -> Unit) -> Unit,
) {
    interface Region {
        fun observe(status: (completed: Long, required: Long, complete: Boolean) -> Unit, error: () -> Unit)
        fun setActive(active: Boolean)
    }

    private var active: Download? = null

    /** Installs this request's cancellation hook before any native work is queued. */
    fun download(
        boxes: List<B>,
        onProgress: (Double) -> Unit,
        onFinished: (Boolean) -> Unit,
        registerCancellation: (() -> Unit) -> Unit,
    ) {
        val request = Download(boxes, onProgress, onFinished)
        registerCancellation(request::cancel)
        post start@{
            if (request.cancelled.get()) return@start
            active?.finish(false)
            active = request
            request.next(0)
        }
    }

    private class Box {
        var region: Region? = null
    }

    private inner class Download(
        private val boxes: List<B>,
        private val onProgress: (Double) -> Unit,
        private val onFinished: (Boolean) -> Unit,
    ) {
        val cancelled = AtomicBoolean()
        private var currentBox: Box? = null

        fun cancel() {
            if (cancelled.compareAndSet(false, true)) post { finish(false) }
        }

        fun finish(ok: Boolean) {
            if (active !== this) return
            active = null
            retireBox()
            if (!cancelled.get()) onFinished(ok)
        }

        private fun retireBox() {
            val region = currentBox?.region
            currentBox = null
            region?.setActive(false)
        }

        private fun ready(box: Box? = null): Boolean {
            if (active !== this || (box != null && currentBox !== box)) return false
            if (cancelled.get() || !networkAllowed()) {
                finish(false)
                return false
            }
            return true
        }

        fun next(i: Int) {
            if (!ready()) return
            if (i >= boxes.size) { finish(true); return }
            val box = Box()
            currentBox = box
            if (!ready(box)) return
            create(i, boxes[i], { ready(box) }, { native ->
                post created@{
                    if (!ready(box) || box.region != null) return@created
                    box.region = native
                    native.observe(
                        status = { completed, required, complete ->
                            post statusEvent@{
                                if (!ready(box)) return@statusEvent
                                val frac = if (required > 0) completed.toDouble() / required else 0.0
                                onProgress((i + frac.coerceIn(0.0, 1.0)) / boxes.size)
                                if (complete && ready(box)) {
                                    retireBox()
                                    next(i + 1)
                                }
                            }
                        },
                        error = { post { if (ready(box)) finish(false) } },
                    )
                    if (ready(box)) native.setActive(true)
                }
            }, {
                // A spurious create error must not terminate an already-attached region.
                post { if (ready(box) && box.region == null) finish(false) }
            })
        }
    }
}
