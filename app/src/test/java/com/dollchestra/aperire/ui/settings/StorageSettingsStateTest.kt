package com.dollchestra.aperire.ui.settings

import android.net.Uri
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.data.storage.LocalAutoBackupManager
import com.dollchestra.aperire.data.storage.StorageInspector
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.OrphanCoverCleanupResult
import com.dollchestra.aperire.domain.system.RestoreSnapshotResult
import com.dollchestra.aperire.domain.system.StorageBreakdown
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class StorageSettingsStateTest {

    private val testUri = Uri.parse("content://com.dollchestra.aperire.test/backup.json")

    private fun testSummary(
        progressCount: Int = 3,
        bookmarkCount: Int = 5,
        categoryCount: Int = 2
    ) = BackupSnapshotSummary(
        version = 1,
        deviceName = "Pixel",
        exportTime = 1_700_000_000_000L,
        progressCount = progressCount,
        bookmarkCount = bookmarkCount,
        categoryCount = categoryCount,
        historyCount = 4,
        hasSettings = true
    )

    private fun testBreakdown(
        bookBytes: Long = 10_000L,
        onlineCacheBytes: Long = 5_000L,
        resourceBytes: Long = 2_000L,
        appDataBytes: Long = 3_000L,
        temporaryCacheBytes: Long = 4_000L
    ) = StorageBreakdown(
        bookBytes = bookBytes,
        onlineCacheBytes = onlineCacheBytes,
        resourceBytes = resourceBytes,
        appDataBytes = appDataBytes,
        temporaryCacheBytes = temporaryCacheBytes
    )

    private class CoordinatorFixture(
        val coordinator: StorageSettingsViewModel,
        private val events: MutableList<StorageUiEvent>
    ) {
        fun pollEvent(): StorageUiEvent? = if (events.isNotEmpty()) events.removeAt(0) else null
    }

    private fun createCoordinatorFixture(
        scope: CoroutineScope,
        queryStorageBreakdown: suspend () -> StorageBreakdown = { testBreakdown() },
        restoreLocalBackup: suspend (Uri, DataScopeOptions) -> RestoreSnapshotResult = { _, _ -> RestoreSnapshotResult() },
        clearTemporaryCache: suspend () -> Long = { 0L },
        clearOnlineReadingCache: suspend () -> Long = { 0L },
        cleanOrphanCoversTask: suspend () -> OrphanCoverCleanupResult = { OrphanCoverCleanupResult() },
        exportBackupAction: suspend (Uri, DataScopeOptions) -> Unit = { _, _ -> },
        readBackupSummaryAction: suspend (Uri) -> BackupSnapshotSummary? = { null },
        runBackupNowAction: suspend () -> Result<String> = { Result.success("test.aperire") }
    ): CoordinatorFixture {
        val app = RuntimeEnvironment.getApplication()
        val inspector = object : StorageInspector(app) {
            override suspend fun queryStorageBreakdown(): StorageBreakdown = queryStorageBreakdown()
            override suspend fun clearTemporaryCache(): Long = clearTemporaryCache()
            override suspend fun clearOnlineReadingCache(): Long = clearOnlineReadingCache()
            override suspend fun cleanOrphanCovers(): OrphanCoverCleanupResult = cleanOrphanCoversTask()
        }
        val repo = object : CloudSyncRepository(
            googleAccountStore = AppDataRegistry.googleAccountStore(app),
            webDavConfigStore = AppDataRegistry.webDavConfigStore(app),
            syncCoordinator = AppDataRegistry.syncCoordinator(app),
            googleAuthManager = AppDataRegistry.googleAuthManager(app),
            context = app
        ) {
            override suspend fun exportBackup(uri: Uri, scope: DataScopeOptions) {
                exportBackupAction(uri, scope)
            }
            override suspend fun readBackupSummary(uri: Uri): BackupSnapshotSummary? {
                return readBackupSummaryAction(uri)
            }
            override suspend fun restoreLocalBackup(
                uri: Uri,
                scope: DataScopeOptions
            ): RestoreSnapshotResult {
                return restoreLocalBackup(uri, scope)
            }
        }
        val autoBackupMgr = object : LocalAutoBackupManager(
            context = app,
            settingsStore = AppDataRegistry.localBackupSettingsStore(app),
            cloudSyncRepository = repo
        ) {
            override suspend fun runBackupNow(): Result<String> = runBackupNowAction()
        }
        val coordinator = StorageSettingsViewModel(
            application = app,
            storageInspector = inspector,
            cloudSyncRepository = repo,
            localAutoBackupManager = autoBackupMgr,
            coroutineScope = scope,
            autoRefresh = false
        )
        val capturedEvents = mutableListOf<StorageUiEvent>()
        val collectorJob = SupervisorJob()
        CoroutineScope(Dispatchers.Unconfined + collectorJob).launch {
            coordinator.events.collect { capturedEvents.add(it) }
        }
        return CoordinatorFixture(coordinator, capturedEvents)
    }

    @Test
    fun initialState_isIdleWithDefaultScope() = runBlocking {
        val fixture = createCoordinatorFixture(scope = this)
        val state = fixture.coordinator.uiState.value

        assertEquals(StorageOperationState.Idle, state.operation)
        assertTrue(state.isIdle)
        assertEquals(DataScopeOptions.ALL, state.exportScope)
        assertNull(fixture.pollEvent())
    }

    @Test
    fun refreshStorage_transitionsThroughCalculatingAndUpdatesBreakdown() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val expectedBreakdown = testBreakdown(bookBytes = 50_000L, temporaryCacheBytes = 12_000L)
        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                started.complete(Unit)
                gate.await()
                expectedBreakdown
            }
        )

        val job = fixture.coordinator.refreshStorage()
        assertNotNull(job)
        withTimeout(2_000L) { started.await() }

        assertEquals(StorageOperationState.CalculatingStorage, fixture.coordinator.uiState.value.operation)
        assertFalse(fixture.coordinator.uiState.value.isIdle)

        gate.complete(Unit)
        job?.join()

        val finalState = fixture.coordinator.uiState.value
        assertEquals(StorageOperationState.Idle, finalState.operation)
        assertTrue(finalState.isIdle)
        assertEquals(expectedBreakdown, finalState.storageBreakdown)
        assertEquals(50_000L, finalState.storageBreakdown.bookBytes)
    }

    @Test
    fun refreshStorage_nonCancellationException_emitsErrorAndResetsToIdle() = runBlocking {
        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = { error("disk read failed") }
        )

        val job = fixture.coordinator.refreshStorage()
        assertNotNull(job)
        job?.join()

        val errorEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_storage_operation_failed, errorEvent?.messageRes)
        assertEquals("disk read failed", errorEvent?.arg)
        assertEquals(StorageOperationState.Idle, fixture.coordinator.uiState.value.operation)
    }

    @Test
    fun refreshStorage_cancellationException_rethrowsAndResetsToIdle() = runBlocking {
        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = { throw CancellationException("cancelled") }
        )

        val job = fixture.coordinator.refreshStorage()
        assertNotNull(job)
        job?.join()

        assertTrue(job?.isCancelled == true)
        assertEquals(StorageOperationState.Idle, fixture.coordinator.uiState.value.operation)
    }

    @Test
    fun mutualExclusion_rejectsCompetingOperationsAcrossAllNonIdleStates() = runBlocking {
        val exportEntered = CompletableDeferred<Unit>()
        val exportGate = CompletableDeferred<Unit>()
        val cacheEntered = CompletableDeferred<Unit>()
        val cacheGate = CompletableDeferred<Unit>()
        val onlineCacheEntered = CompletableDeferred<Unit>()
        val onlineCacheGate = CompletableDeferred<Unit>()
        val coversEntered = CompletableDeferred<Unit>()
        val coversGate = CompletableDeferred<Unit>()
        val prepEntered = CompletableDeferred<Unit>()
        val prepGate = CompletableDeferred<Unit>()
        val calcEntered = CompletableDeferred<Unit>()
        val calcGate = CompletableDeferred<Unit>()

        val calcCalls = AtomicInteger(0)
        val exportCalls = AtomicInteger(0)
        val prepCalls = AtomicInteger(0)
        val cacheCalls = AtomicInteger(0)
        val onlineCacheCalls = AtomicInteger(0)
        val coverCalls = AtomicInteger(0)

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                if (calcCalls.incrementAndGet() == 1) {
                    calcEntered.complete(Unit)
                    calcGate.await()
                }
                testBreakdown()
            },
            clearTemporaryCache = {
                cacheCalls.incrementAndGet()
                cacheEntered.complete(Unit)
                cacheGate.await()
                0L
            },
            clearOnlineReadingCache = {
                onlineCacheCalls.incrementAndGet()
                onlineCacheEntered.complete(Unit)
                onlineCacheGate.await()
                0L
            },
            cleanOrphanCoversTask = {
                coverCalls.incrementAndGet()
                coversEntered.complete(Unit)
                coversGate.await()
                OrphanCoverCleanupResult()
            },
            exportBackupAction = { _, _ ->
                exportCalls.incrementAndGet()
                exportEntered.complete(Unit)
                exportGate.await()
            },
            readBackupSummaryAction = {
                prepCalls.incrementAndGet()
                prepEntered.complete(Unit)
                prepGate.await()
                testSummary()
            }
        )
        val coordinator = fixture.coordinator

        fun assertAllIdleTransitionsRejected() {
            assertNull(coordinator.refreshStorage())
            assertNull(coordinator.exportBackup(testUri))
            assertNull(coordinator.prepareRestore(testUri))
            assertNull(coordinator.clearCache())
            assertNull(coordinator.clearOnlineCache())
            assertNull(coordinator.cleanOrphanCovers())
            assertNull(coordinator.runAutoBackupNow())
        }

        // 1. CalculatingStorage 期间屏蔽所有并发操作
        val calcJob = coordinator.refreshStorage()!!
        withTimeout(2_000L) { calcEntered.await() }
        assertAllIdleTransitionsRejected()
        assertNull(coordinator.confirmRestore())
        calcGate.complete(Unit)
        calcJob.join()
        assertEquals(1, calcCalls.get())

        // 2. Exporting 期间屏蔽清缓存/清封面/导入/刷新及重复导出
        val exportJob = coordinator.exportBackup(testUri)!!
        withTimeout(2_000L) { exportEntered.await() }
        assertAllIdleTransitionsRejected()
        assertNull(coordinator.confirmRestore())
        exportGate.complete(Unit)
        exportJob.join()
        assertEquals(1, exportCalls.get())

        // 3. CleaningCache 期间屏蔽清封面/导出/导入/重复清缓存
        val cacheJob = coordinator.clearCache()!!
        withTimeout(2_000L) { cacheEntered.await() }
        assertAllIdleTransitionsRejected()
        cacheGate.complete(Unit)
        cacheJob.join()
        assertEquals(1, cacheCalls.get())

        // 3b. CleaningOnlineCache 期间屏蔽其他全部操作
        val onlineCacheJob = coordinator.clearOnlineCache()!!
        withTimeout(2_000L) { onlineCacheEntered.await() }
        assertAllIdleTransitionsRejected()
        onlineCacheGate.complete(Unit)
        onlineCacheJob.join()
        assertEquals(1, onlineCacheCalls.get())

        // 4. CleaningCovers 期间屏蔽其他全部操作
        val coverJob = coordinator.cleanOrphanCovers()!!
        withTimeout(2_000L) { coversEntered.await() }
        assertAllIdleTransitionsRejected()
        coversGate.complete(Unit)
        coverJob.join()
        assertEquals(1, coverCalls.get())

        // 5. PreparingRestore 期间屏蔽其他全部操作
        val prepJob = coordinator.prepareRestore(testUri)!!
        withTimeout(2_000L) { prepEntered.await() }
        assertAllIdleTransitionsRejected()
        assertNull(coordinator.confirmRestore())
        coordinator.cancelRestore()
        assertEquals(StorageOperationState.PreparingRestore, coordinator.uiState.value.operation)
        prepGate.complete(Unit)
        prepJob.join()
        assertEquals(1, prepCalls.get())

        // 6. AwaitingRestoreConfirmation 期间屏蔽其他 Idle 入口操作
        assertTrue(coordinator.uiState.value.operation is StorageOperationState.AwaitingRestoreConfirmation)
        assertAllIdleTransitionsRejected()
        coordinator.cancelRestore()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
    }

    @Test
    fun concurrentStartRequests_onlySingleWinnerPassesAtomicCas() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val nonNullJobCount = AtomicInteger(0)
        val refreshExecs = AtomicInteger(0)
        val cleanCacheExecs = AtomicInteger(0)
        val cleanCoversExecs = AtomicInteger(0)
        val exportExecs = AtomicInteger(0)
        val prepareExecs = AtomicInteger(0)

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                if (cleanCacheExecs.get() == 0 && cleanCoversExecs.get() == 0) {
                    refreshExecs.incrementAndGet()
                }
                gate.await()
                testBreakdown()
            },
            clearTemporaryCache = {
                cleanCacheExecs.incrementAndGet()
                gate.await()
                0L
            },
            cleanOrphanCoversTask = {
                cleanCoversExecs.incrementAndGet()
                gate.await()
                OrphanCoverCleanupResult()
            },
            exportBackupAction = { _, _ ->
                exportExecs.incrementAndGet()
                gate.await()
            },
            readBackupSummaryAction = {
                prepareExecs.incrementAndGet()
                gate.await()
                null
            }
        )
        val coordinator = fixture.coordinator

        val startLatch = CountDownLatch(1)
        val enteredLatch = CountDownLatch(5)
        val jobs = listOf(
            launch(Dispatchers.Default) {
                assertTrue(startLatch.await(2, TimeUnit.SECONDS))
                val opJob = coordinator.refreshStorage()
                if (opJob != null) nonNullJobCount.incrementAndGet()
                enteredLatch.countDown()
                opJob?.join()
            },
            launch(Dispatchers.Default) {
                assertTrue(startLatch.await(2, TimeUnit.SECONDS))
                val opJob = coordinator.clearCache()
                if (opJob != null) nonNullJobCount.incrementAndGet()
                enteredLatch.countDown()
                opJob?.join()
            },
            launch(Dispatchers.Default) {
                assertTrue(startLatch.await(2, TimeUnit.SECONDS))
                val opJob = coordinator.cleanOrphanCovers()
                if (opJob != null) nonNullJobCount.incrementAndGet()
                enteredLatch.countDown()
                opJob?.join()
            },
            launch(Dispatchers.Default) {
                assertTrue(startLatch.await(2, TimeUnit.SECONDS))
                val opJob = coordinator.exportBackup(testUri)
                if (opJob != null) nonNullJobCount.incrementAndGet()
                enteredLatch.countDown()
                opJob?.join()
            },
            launch(Dispatchers.Default) {
                assertTrue(startLatch.await(2, TimeUnit.SECONDS))
                val opJob = coordinator.prepareRestore(testUri)
                if (opJob != null) nonNullJobCount.incrementAndGet()
                enteredLatch.countDown()
                opJob?.join()
            }
        )

        startLatch.countDown()
        try {
            assertTrue(enteredLatch.await(2, TimeUnit.SECONDS))
        } finally {
            gate.complete(Unit)
        }
        jobs.forEach { it.join() }

        val totalPrimaryExecs = refreshExecs.get() +
            cleanCacheExecs.get() +
            cleanCoversExecs.get() +
            exportExecs.get() +
            prepareExecs.get()
        assertEquals(1, nonNullJobCount.get())
        assertEquals(1, totalPrimaryExecs)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
    }

    @Test
    fun exportBackup_capturesScopeAndHandlesSuccessFailureAndCancellation() = runBlocking {
        var shouldFail = false
        var shouldCancel = false
        var capturedScope: DataScopeOptions? = null
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()

        val fixture = createCoordinatorFixture(
            scope = this,
            exportBackupAction = { _, scope ->
                capturedScope = scope
                if (shouldCancel) {
                    throw CancellationException("abort export")
                }
                if (shouldFail) {
                    throw IllegalStateException()
                }
                started.complete(Unit)
                gate.await()
            }
        )
        val coordinator = fixture.coordinator
        val customScope = DataScopeOptions(
            readingProgress = true,
            annotations = false,
            categories = true,
            readingHistory = false,
            settings = false
        )
        coordinator.updateExportScope(customScope)

        val successJob = coordinator.exportBackup(testUri)!!
        withTimeout(2_000L) { started.await() }
        assertEquals(StorageOperationState.Exporting, coordinator.uiState.value.operation)

        // 进行中更新 exportScope 不应篡改已启动导出任务的快照
        coordinator.updateExportScope(DataScopeOptions.NONE)
        gate.complete(Unit)
        successJob.join()

        assertEquals(customScope, capturedScope)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        val exportSuccessEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_export_success, exportSuccessEvent?.messageRes)

        shouldFail = true
        val failureJob = coordinator.exportBackup(testUri)!!
        failureJob.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        val exportFailureEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_export_failed, exportFailureEvent?.messageRes)
        assertEquals("IllegalStateException", exportFailureEvent?.arg)

        shouldFail = false
        shouldCancel = true
        val cancelJob = coordinator.exportBackup(testUri)!!
        cancelJob.join()
        assertTrue(cancelJob.isCancelled)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertNull(fixture.pollEvent())
    }

    @Test
    fun prepareRestore_handlesValidInvalidExceptionAndCancellation() = runBlocking {
        var readResult: BackupSnapshotSummary? = null
        var throwEx: Throwable? = null
        val summary = testSummary(progressCount = 7, bookmarkCount = 9, categoryCount = 3)

        val fixture = createCoordinatorFixture(
            scope = this,
            readBackupSummaryAction = {
                throwEx?.let { throw it }
                readResult
            }
        )
        val coordinator = fixture.coordinator

        // 1. Snapshot 为 null
        readResult = null
        val nullJob = coordinator.prepareRestore(testUri)!!
        nullJob.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        val nullEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_invalid_file, nullEvent?.messageRes)

        // 2. 读取抛出异常
        throwEx = IllegalArgumentException("bad json")
        val exceptionJob = coordinator.prepareRestore(testUri)!!
        exceptionJob.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        val exEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_invalid_file, exEvent?.messageRes)

        // 3. 读取被取消
        throwEx = CancellationException("cancelled")
        val cancelJob = coordinator.prepareRestore(testUri)!!
        cancelJob.join()
        assertTrue(cancelJob.isCancelled)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertNull(fixture.pollEvent())

        // 4. 正常返回有效快照
        throwEx = null
        readResult = summary
        val validJob = coordinator.prepareRestore(testUri)!!
        validJob.join()
        assertEquals(
            StorageOperationState.AwaitingRestoreConfirmation(
                uri = testUri,
                summary = summary,
                scope = DataScopeOptions.ALL
            ),
            coordinator.uiState.value.operation
        )
    }

    @Test
    fun updateRestoreScope_onlyMutatesInAwaitingRestoreConfirmation() = runBlocking {
        val summary = testSummary()
        val fixture = createCoordinatorFixture(
            scope = this,
            readBackupSummaryAction = { summary }
        )
        val coordinator = fixture.coordinator
        val customScope = DataScopeOptions(
            readingProgress = true,
            annotations = true,
            categories = false,
            readingHistory = false,
            settings = false
        )

        coordinator.updateRestoreScope(customScope)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)

        coordinator.prepareRestore(testUri)!!.join()

        coordinator.updateRestoreScope(customScope)
        assertEquals(
            StorageOperationState.AwaitingRestoreConfirmation(
                uri = testUri,
                summary = summary,
                scope = customScope
            ),
            coordinator.uiState.value.operation
        )
    }

    @Test
    fun confirmRestore_preventsReentry_rollsBackOnFailureAndChainsCalculationOnSuccess() = runBlocking {
        val summary = testSummary()
        val restoreStarted = CompletableDeferred<Unit>()
        val restoreGate = CompletableDeferred<Unit>()
        val calcStarted = CompletableDeferred<Unit>()
        val calcGate = CompletableDeferred<Unit>()
        val restoreAttempts = AtomicInteger(0)
        var shouldFail = true
        val refreshedBreakdown = testBreakdown(bookBytes = 88_000L, appDataBytes = 9_900L)

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                calcStarted.complete(Unit)
                calcGate.await()
                refreshedBreakdown
            },
            restoreLocalBackup = { _, _ ->
                val attempt = restoreAttempts.incrementAndGet()
                if (attempt == 1) {
                    restoreStarted.complete(Unit)
                    restoreGate.await()
                }
                if (shouldFail) {
                    throw IllegalStateException("corrupted chunk")
                }
                RestoreSnapshotResult()
            },
            readBackupSummaryAction = { summary }
        )
        val coordinator = fixture.coordinator

        // 非待确认态禁止提交
        assertNull(coordinator.confirmRestore())

        coordinator.prepareRestore(testUri)!!.join()

        val selectedScope = DataScopeOptions(
            readingProgress = true,
            annotations = false,
            categories = true,
            readingHistory = false,
            settings = true
        )
        coordinator.updateRestoreScope(selectedScope)

        val failedRestoreJob = coordinator.confirmRestore()!!
        withTimeout(2_000L) { restoreStarted.await() }

        assertEquals(
            StorageOperationState.Restoring(
                uri = testUri,
                summary = summary,
                scope = selectedScope
            ),
            coordinator.uiState.value.operation
        )
        // Restoring 期间禁止连击重入、取消与修改 scope
        assertNull(coordinator.confirmRestore())
        coordinator.cancelRestore()
        coordinator.updateRestoreScope(DataScopeOptions.NONE)
        assertTrue(coordinator.uiState.value.operation is StorageOperationState.Restoring)

        restoreGate.complete(Unit)
        failedRestoreJob.join()

        assertEquals(1, restoreAttempts.get())
        assertEquals(
            StorageOperationState.AwaitingRestoreConfirmation(
                uri = testUri,
                summary = summary,
                scope = selectedScope
            ),
            coordinator.uiState.value.operation
        )
        val failEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_restore_failed, failEvent?.messageRes)
        assertEquals("corrupted chunk", failEvent?.arg)

        // 失败回退后保留草稿并允许用户重试成功
        shouldFail = false
        val retryJob = coordinator.confirmRestore()!!
        withTimeout(2_000L) { calcStarted.await() }

        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        val restoreSuccessEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_restore_success, restoreSuccessEvent?.messageRes)

        calcGate.complete(Unit)
        retryJob.join()

        assertEquals(2, restoreAttempts.get())
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(refreshedBreakdown, coordinator.uiState.value.storageBreakdown)
    }

    @Test
    fun confirmRestore_cancellationException_rollsBackToAwaitingConfirmation() = runBlocking {
        val summary = testSummary()
        val fixture = createCoordinatorFixture(
            scope = this,
            restoreLocalBackup = { _, _ -> throw CancellationException("cancelled") },
            readBackupSummaryAction = { summary }
        )
        val coordinator = fixture.coordinator
        val customScope = DataScopeOptions(
            readingProgress = false,
            annotations = true,
            categories = false,
            readingHistory = true,
            settings = false
        )

        coordinator.prepareRestore(testUri)!!.join()
        coordinator.updateRestoreScope(customScope)

        val job = coordinator.confirmRestore()!!
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(
            StorageOperationState.AwaitingRestoreConfirmation(
                uri = testUri,
                summary = summary,
                scope = customScope
            ),
            coordinator.uiState.value.operation
        )
        assertNull(fixture.pollEvent())
    }

    @Test
    fun clearCache_chainsCalculatingStorageAndRecoversOnException() = runBlocking {
        val calcStarted = CompletableDeferred<Unit>()
        val calcGate = CompletableDeferred<Unit>()
        val updatedBreakdown = testBreakdown(temporaryCacheBytes = 0L)
        val freedBytes = 3L * 1024L * 1024L
        var returnFreed = freedBytes

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                if (returnFreed > 0L) {
                    calcStarted.complete(Unit)
                    calcGate.await()
                }
                updatedBreakdown
            },
            clearTemporaryCache = { returnFreed }
        )
        val coordinator = fixture.coordinator

        val job = coordinator.clearCache()!!
        withTimeout(2_000L) { calcStarted.await() }

        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        val clearCacheEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_cache_cleared, clearCacheEvent?.messageRes)
        assertEquals(freedBytes.formatFileSize(), clearCacheEvent?.arg)

        calcGate.complete(Unit)
        job.join()

        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(updatedBreakdown, coordinator.uiState.value.storageBreakdown)

        returnFreed = 0L
        coordinator.clearCache()!!.join()
        val emptyEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_cache_already_empty, emptyEvent?.messageRes)

        val failingFixture = createCoordinatorFixture(
            scope = this,
            clearTemporaryCache = { error("io error") }
        )
        failingFixture.coordinator.clearCache()!!.join()
        val errorEvent = failingFixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_storage_operation_failed, errorEvent?.messageRes)
        assertEquals("io error", errorEvent?.arg)
        assertEquals(StorageOperationState.Idle, failingFixture.coordinator.uiState.value.operation)
    }

    @Test
    fun clearOnlineCache_chainsCalculatingStorageHandlesEmptyAndFailure() = runBlocking {
        val calcStarted = CompletableDeferred<Unit>()
        val calcGate = CompletableDeferred<Unit>()
        val updatedBreakdown = testBreakdown(onlineCacheBytes = 0L)
        val freedBytes = 512L * 1024L
        var returnFreed = freedBytes

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                if (returnFreed > 0L) {
                    calcStarted.complete(Unit)
                    calcGate.await()
                }
                updatedBreakdown
            },
            clearOnlineReadingCache = { returnFreed }
        )
        val coordinator = fixture.coordinator

        val job = coordinator.clearOnlineCache()!!
        withTimeout(2_000L) { calcStarted.await() }
        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        val clearedEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_online_cache_cleared, clearedEvent?.messageRes)
        assertEquals(freedBytes.formatFileSize(), clearedEvent?.arg)

        calcGate.complete(Unit)
        job.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(updatedBreakdown, coordinator.uiState.value.storageBreakdown)

        returnFreed = 0L
        coordinator.clearOnlineCache()!!.join()
        val emptyEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_online_cache_already_empty, emptyEvent?.messageRes)

        val failingFixture = createCoordinatorFixture(
            scope = this,
            clearOnlineReadingCache = { error("db locked") }
        )
        failingFixture.coordinator.clearOnlineCache()!!.join()
        val errorEvent = failingFixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_storage_operation_failed, errorEvent?.messageRes)
        assertEquals("db locked", errorEvent?.arg)
        assertEquals(StorageOperationState.Idle, failingFixture.coordinator.uiState.value.operation)
    }

    @Test
    fun cleanOrphanCovers_chainsCalculatingStorageForBothZeroAndNonZeroResults() = runBlocking {
        var cleanupResult = OrphanCoverCleanupResult(deletedCount = 4, freedBytes = 256L * 1024L)
        val updatedBreakdown = testBreakdown(resourceBytes = 1_024L)
        val calcGate = CompletableDeferred<Unit>()
        val calcStarted = CompletableDeferred<Unit>()

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                if (cleanupResult.deletedCount > 0) {
                    calcStarted.complete(Unit)
                    calcGate.await()
                }
                updatedBreakdown
            },
            cleanOrphanCoversTask = { cleanupResult }
        )
        val coordinator = fixture.coordinator

        val job1 = coordinator.cleanOrphanCovers()!!
        withTimeout(2_000L) { calcStarted.await() }
        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        val coverCleanEvent = fixture.pollEvent() as? StorageUiEvent.ShowPluralSnackbar
        assertEquals(R.plurals.data_backup_orphan_covers_cleaned, coverCleanEvent?.messageRes)
        assertEquals(4, coverCleanEvent?.quantity)
        assertEquals((256L * 1024L).formatFileSize(), coverCleanEvent?.arg)
        calcGate.complete(Unit)
        job1.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(updatedBreakdown, coordinator.uiState.value.storageBreakdown)

        cleanupResult = OrphanCoverCleanupResult()
        coordinator.cleanOrphanCovers()!!.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        val noCoversEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_no_orphan_covers, noCoversEvent?.messageRes)
    }

    @Test
    fun runAutoBackupNow_transitionsThroughAutoBackupRunningAndEnforcesMutualExclusion() = runBlocking {
        val backupStarted = CompletableDeferred<Unit>()
        val backupGate = CompletableDeferred<Unit>()

        val fixture = createCoordinatorFixture(
            scope = this,
            runBackupNowAction = {
                backupStarted.complete(Unit)
                backupGate.await()
                Result.success("Aperire_AutoBackup_2026.json")
            }
        )
        val coordinator = fixture.coordinator

        val job = coordinator.runAutoBackupNow()!!
        withTimeout(2_000L) { backupStarted.await() }

        assertEquals(StorageOperationState.AutoBackupRunning, coordinator.uiState.value.operation)
        assertTrue(coordinator.uiState.value.isAutoBackupRunning)
        assertFalse(coordinator.uiState.value.isIdle)

        // 自动备份运行期间，拒绝所有其他操作
        assertNull(coordinator.refreshStorage())
        assertNull(coordinator.clearCache())
        assertNull(coordinator.clearOnlineCache())
        assertNull(coordinator.cleanOrphanCovers())
        assertNull(coordinator.exportBackup(testUri))
        assertNull(coordinator.prepareRestore(testUri))
        assertNull(coordinator.confirmRestore())
        assertNull(coordinator.runAutoBackupNow())

        backupGate.complete(Unit)
        job.join()

        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertTrue(coordinator.uiState.value.isIdle)
        val successEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_auto_run_success, successEvent?.messageRes)
        assertEquals("Aperire_AutoBackup_2026.json", successEvent?.arg)
    }

    @Test
    fun storageSettingsModal_enforcesMutualExclusionAndClearsWhenNotIdle() {
        val idle = StorageOperationState.Idle
        val summary = testSummary()

        val exportModal = openStorageSettingsModal(
            current = StorageSettingsModal.None,
            target = StorageSettingsModal.ExportScope,
            operation = idle
        )
        assertEquals(StorageSettingsModal.ExportScope, exportModal)

        val blockedCacheModal = openStorageSettingsModal(
            current = exportModal,
            target = StorageSettingsModal.ClearCacheConfirm,
            operation = idle
        )
        assertEquals(StorageSettingsModal.ExportScope, blockedCacheModal)

        val nonIdleStates = listOf(
            StorageOperationState.CalculatingStorage,
            StorageOperationState.AutoBackupRunning,
            StorageOperationState.PreparingRestore,
            StorageOperationState.AwaitingRestoreConfirmation(testUri, summary),
            StorageOperationState.Exporting,
            StorageOperationState.Restoring(testUri, summary, DataScopeOptions.ALL),
            StorageOperationState.CleaningCache,
            StorageOperationState.CleaningOnlineCache,
            StorageOperationState.CleaningCovers
        )

        nonIdleStates.forEach { state ->
            assertEquals(
                StorageSettingsModal.None,
                openStorageSettingsModal(
                    current = StorageSettingsModal.None,
                    target = StorageSettingsModal.ClearCacheConfirm,
                    operation = state
                )
            )
            assertEquals(
                StorageSettingsModal.None,
                resolveStorageSettingsModal(StorageSettingsModal.ExportScope, state)
            )
            assertEquals(
                StorageSettingsModal.None,
                resolveStorageSettingsModal(StorageSettingsModal.ClearCacheConfirm, state)
            )
            assertEquals(
                StorageSettingsModal.None,
                resolveStorageSettingsModal(StorageSettingsModal.ClearOnlineCacheConfirm, state)
            )
            assertEquals(
                StorageSettingsModal.None,
                resolveStorageSettingsModal(StorageSettingsModal.CleanCoversConfirm, state)
            )
        }

        assertEquals(
            StorageSettingsModal.ClearOnlineCacheConfirm,
            resolveStorageSettingsModal(StorageSettingsModal.ClearOnlineCacheConfirm, idle)
        )
        assertEquals(
            StorageSettingsModal.CleanCoversConfirm,
            resolveStorageSettingsModal(StorageSettingsModal.CleanCoversConfirm, idle)
        )
    }
}
