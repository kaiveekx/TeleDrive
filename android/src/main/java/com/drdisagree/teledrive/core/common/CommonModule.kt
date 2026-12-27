package com.drdisagree.teledrive.core.common

import com.drdisagree.teledrive.core.account.AccountSwitcher
import com.drdisagree.teledrive.core.account.AndroidAccountSwitcher
import com.drdisagree.teledrive.core.mirror.AndroidMirrorScheduler
import com.drdisagree.teledrive.core.mirror.MirrorScheduler
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val commonModule = module {
    singleOf(::AppNotifications)
    singleOf(::AndroidAccountSwitcher) bind AccountSwitcher::class
    singleOf(::AndroidMirrorScheduler) bind MirrorScheduler::class
}
