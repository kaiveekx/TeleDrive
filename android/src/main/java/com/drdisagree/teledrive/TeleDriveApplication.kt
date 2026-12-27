package com.drdisagree.teledrive

import android.app.Application
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.drdisagree.teledrive.core.common.AppNotifications
import com.drdisagree.teledrive.core.common.SafeLog
import com.drdisagree.teledrive.core.logging.DebugLogController
import com.drdisagree.teledrive.core.mirror.MirrorCoordinator
import com.drdisagree.teledrive.core.proxy.ProxyFailover
import com.drdisagree.teledrive.core.telegram.ForegroundReconnector
import com.drdisagree.teledrive.core.telegram.TelegramClient
import com.drdisagree.teledrive.core.publish.PublishScheduler
import com.drdisagree.teledrive.core.transfer.MaintenanceScheduler
import com.drdisagree.teledrive.core.transfer.MediaStoreWatcher
import com.drdisagree.teledrive.di.appModules
import com.drdisagree.teledrive.data.repository.FolderOwnershipRepair
import com.drdisagree.teledrive.domain.repository.FileRepository
import com.drdisagree.teledrive.domain.repository.SettingsRepository
import com.drdisagree.teledrive.domain.repository.TransferRepository
import com.drdisagree.teledrive.domain.repository.TrashRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

class TeleDriveApplication : Application(), SingletonImageLoader.Factory {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var sessionJob: Job? = null
    private val reloadMutex = Mutex()

    private val _sessionEpoch = MutableStateFlow(0)
    val sessionEpoch: StateFlow<Int> = _sessionEpoch.asStateFlow()

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        GlobalContext.get().get()

    override fun onCreate() {
        super.onCreate()
        SafeLog.verbose = BuildConfig.DEBUG

        startKoin {
            androidContext(this@TeleDriveApplication)
            if (!WorkManager.isInitialized()) {
                workManagerFactory()
            }
            modules(appModules)
        }

        ForegroundReconnector(
            scope = applicationScope,
            connectionState = { GlobalContext.get().get<TelegramClient>().connectionState.value },
            reconnect = { GlobalContext.get().get<TelegramClient>().reconnect() }
        ).register(this)

        startSession()
    }

    private fun startSession() {
        val koin = GlobalContext.get()
        SingletonImageLoader.setUnsafe(koin.get<ImageLoader>())
        val appNotifications = koin.get<AppNotifications>()
        val mediaStoreWatcher = koin.get<MediaStoreWatcher>()
        val proxyFailover = koin.get<ProxyFailover>()
        val debugLogController = koin.get<DebugLogController>()
        val transferRepository = koin.get<TransferRepository>()
        val fileRepository = koin.get<FileRepository>()
        val folderOwnershipRepair = koin.get<FolderOwnershipRepair>()
        val publishScheduler = koin.get<PublishScheduler>()
        val mirrorCoordinator = koin.get<MirrorCoordinator>()
        val trashRepository = koin.get<TrashRepository>()
        val settingsRepository = koin.get<SettingsRepository>()
        val maintenanceScheduler = koin.get<MaintenanceScheduler>()

        sessionJob?.cancel()
        val scope = CoroutineScope(SupervisorJob(applicationScope.coroutineContext[Job]) + Dispatchers.Default)
        sessionJob = scope.coroutineContext[Job]

        appNotifications.createChannels()
        mediaStoreWatcher.start()
        proxyFailover.start(scope)
        debugLogController.start(scope, alwaysVerbose = BuildConfig.DEBUG)

        scope.launch {
            transferRepository.recoverOrphanedTransfers()
            fileRepository.sweepImportOrphans()
            folderOwnershipRepair.runOnce()
            folderOwnershipRepair.refileStrayFiles()
            publishScheduler.kick()
            mirrorCoordinator.kick()
            trashRepository.repairTrashTree()

            val prefs = settingsRepository.preferences.first()
            maintenanceScheduler.scheduleAll(
                backupEnabled = prefs.autoBackupEnabled && prefs.backupIntervalHours > 0,
                backupIntervalHours = prefs.backupIntervalHours,
                wifiOnly = prefs.backupWifiOnly,
                chargingOnly = prefs.backupChargingOnly,
                instantBackup = prefs.instantBackupEnabled,
                updateChecks = prefs.updateCheckEnabled
            )
        }
    }

    suspend fun reloadAccountSession() {
        reloadMutex.withLock {
            withContext(Dispatchers.Main.immediate) {
                sessionJob?.cancel()
                sessionJob = null
                runCatching { GlobalContext.get().get<ImageLoader>().shutdown() }
                stopKoin()
                startKoin {
                    androidContext(this@TeleDriveApplication)
                    if (!WorkManager.isInitialized()) {
                        workManagerFactory()
                    }
                    modules(appModules)
                }
                startSession()
                _sessionEpoch.value = _sessionEpoch.value + 1
            }
        }
    }
}
