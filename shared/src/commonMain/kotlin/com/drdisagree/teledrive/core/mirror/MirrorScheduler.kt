package com.drdisagree.teledrive.core.mirror

interface MirrorScheduler {
    fun schedule()
    fun cancel()
}

object NoopMirrorScheduler : MirrorScheduler {
    override fun schedule() = Unit
    override fun cancel() = Unit
}
