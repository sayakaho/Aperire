package com.dollchestra.aperire.ui.settings

import android.net.Uri
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.data.storage.LocalAutoBackupManager
import com.dollchestra.aperire.data.storage.StorageInspector
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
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
        coverBytes: Long = 2_000L,
        databaseBytes: Long = 3_000L,
        cacheBytes: Long = 4_000L
    ) = StorageBreakdown(
        bookBytes = bookBytes,
        coverBytes = coverBytes,
        databaseBytes = databaseBytes,
        cacheBytes = cacheBytes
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
        restoreSnapshot: suspend (String, DataScopeOptions) -> Unit = { _, _ -> },
        clearTemporaryCache: suspend () -> Long = { 0L },
        cleanOrphanCoversTask: suspend () -> Int = { 0 },
        exportBackupAction: suspend (Uri, DataScopeOptions) -> Unit = { _, _ -> },
        readSnapshotAction: suspend (Uri) -> Pair<String, BackupSnapshotSummary>? = { null },
        runBackupNowAction: suspend () -> Result<String> = { Result.success("test.json") }
    ): CoordinatorFixture {
        val app = RuntimeEnvironment.getApplication()
        val inspector = object : StorageInspector(app) {
            override suspend fun queryStorageBreakdown(): StorageBreakdown = queryStorageBreakdown()
            override suspend fun clearTemporaryCache(): Long = clearTemporaryCache()
            override suspend fun cleanOrphanCovers(): Int = cleanOrphanCoversTask()
        }
        val repo = object : CloudSyncRepository(
            googleAccountStore = AppDataRegistry.googleAccountStore(app),
            webDavConfigStore = AppDataRegistry.webDavConfigStore(app),
            syncCoordinator = AppDataRegistry.syncCoordinator(app),
            assetSynchronizer = AppDataRegistry.remoteAssetSynchronizer(app),
            googleAuthManager = AppDataRegistry.googleAuthManager(app),
            context = app
        ) {
            override suspend fun exportBackup(uri: Uri, scope: DataScopeOptions) {
                exportBackupAction(uri, scope)
            }
            override suspend fun readSnapshot(uri: Uri): Pair<String, BackupSnapshotSummary>? {
                return readSnapshotAction(uri)
            }
            override suspend fun restoreLocalSnapshot(content: String, scope: DataScopeOptions) {
                restoreSnapshot(content, scope)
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
        val expectedBreakdown = testBreakdown(bookBytes = 50_000L, cacheBytes = 12_000L)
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
    fun refreshStorage_nonCancellationException_resetsToIdleInFinally() = runBlocking {
        val capturedError = CompletableDeferred<Throwable>()
        val bgScope = CoroutineScope(
            SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
                capturedError.complete(throwable)
            }
        )
        try {
            val fixture = createCoordinatorFixture(
                scope = bgScope,
                queryStorageBreakdown = { error("disk read failed") }
            )

            val job = fixture.coordinator.refreshStorage()
            assertNotNull(job)
            job?.join()

            assertTrue(withTimeout(2_000L) { capturedError.await() } is IllegalStateException)
            assertEquals(StorageOperationState.Idle, fixture.coordinator.uiState.value.operation)
        } finally {
            bgScope.cancel()
        }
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
            cleanOrphanCoversTask = {
                coverCalls.incrementAndGet()
                coversEntered.complete(Unit)
                coversGate.await()
                0
            },
            exportBackupAction = { _, _ ->
                exportCalls.incrementAndGet()
                exportEntered.complete(Unit)
                exportGate.await()
            },
            readSnapshotAction = {
                prepCalls.incrementAndGet()
                prepEntered.complete(Unit)
                prepGate.await()
                "{}" to testSummary()
            }
        )
        val coordinator = fixture.coordinator

        fun assertAllIdleTransitionsRejected() {
            assertNull(coordinator.refreshStorage())
            assertNull(coordinator.exportBackup(testUri))
            assertNull(coordinator.prepareRestore(testUri))
            assertNull(coordinator.clearCache())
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
                0
            },
            exportBackupAction = { _, _ ->
                exportExecs.incrementAndGet()
                gate.await()
            },
            readSnapshotAction = {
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
        var readResult: Pair<String, BackupSnapshotSummary>? = null
        var throwEx: Throwable? = null
        val summary = testSummary(progressCount = 7, bookmarkCount = 9, categoryCount = 3)

        val fixture = createCoordinatorFixture(
            scope = this,
            readSnapshotAction = {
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
        readResult = "{\"v\":1}" to summary
        val validJob = coordinator.prepareRestore(testUri)!!
        validJob.join()
        assertEquals(
            StorageOperationState.AwaitingRestoreConfirmation(
                json = "{\"v\":1}",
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
            readSnapshotAction = { "{\"ok\":true}" to summary }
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
                json = "{\"ok\":true}",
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
        val refreshedBreakdown = testBreakdown(bookBytes = 88_000L, databaseBytes = 9_900L)

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                calcStarted.complete(Unit)
                calcGate.await()
                refreshedBreakdown
            },
            restoreSnapshot = { _, _ ->
                val attempt = restoreAttempts.incrementAndGet()
                if (attempt == 1) {
                    restoreStarted.complete(Unit)
                    restoreGate.await()
                }
                if (shouldFail) {
                    throw IllegalStateException("corrupted chunk")
                }
            },
            readSnapshotAction = { "{\"snapshot\":1}" to summary }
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
                json = "{\"snapshot\":1}",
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
                json = "{\"snapshot\":1}",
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
            restoreSnapshot = { _, _ -> throw CancellationException("cancelled") },
            readSnapshotAction = { "{\"k\":1}" to summary }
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
                json = "{\"k\":1}",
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
        val updatedBreakdown = testBreakdown(cacheBytes = 0L)

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                calcStarted.complete(Unit)
                calcGate.await()
                updatedBreakdown
            },
            clearTemporaryCache = { 3L * 1024L * 1024L }
        )
        val coordinator = fixture.coordinator

        val job = coordinator.clearCache()!!
        withTimeout(2_000L) { calcStarted.await() }

        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        val clearCacheEvent = fixture.pollEvent() as? StorageUiEvent.ShowSnackbar
        assertEquals(R.string.data_backup_cache_cleared, clearCacheEvent?.messageRes)
        assertEquals("3", clearCacheEvent?.arg)

        calcGate.complete(Unit)
        job.join()

        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(updatedBreakdown, coordinator.uiState.value.storageBreakdown)

        val capturedError = CompletableDeferred<Throwable>()
        val bgScope = CoroutineScope(
            SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
                capturedError.complete(throwable)
            }
        )
        try {
            val failingFixture = createCoordinatorFixture(
                scope = bgScope,
                clearTemporaryCache = { error("io error") }
            )
            failingFixture.coordinator.clearCache()!!.join()
            assertTrue(withTimeout(2_000L) { capturedError.await() } is IllegalStateException)
            assertEquals(StorageOperationState.Idle, failingFixture.coordinator.uiState.value.operation)
        } finally {
            bgScope.cancel()
        }
    }

    @Test
    fun cleanOrphanCovers_chainsCalculatingStorageForBothZeroAndNonZeroResults() = runBlocking {
        var deletedCount = 4
        val updatedBreakdown = testBreakdown(coverBytes = 1_024L)
        val calcGate = CompletableDeferred<Unit>()
        val calcStarted = CompletableDeferred<Unit>()

        val fixture = createCoordinatorFixture(
            scope = this,
            queryStorageBreakdown = {
                if (deletedCount > 0) {
                    calcStarted.complete(Unit)
                    calcGate.await()
                }
                updatedBreakdown
            },
            cleanOrphanCoversTask = { deletedCount }
        )
        val coordinator = fixture.coordinator

        val job1 = coordinator.cleanOrphanCovers()!!
        withTimeout(2_000L) { calcStarted.await() }
        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        val coverCleanEvent = fixture.pollEvent() as? StorageUiEvent.ShowPluralSnackbar
        assertEquals(R.plurals.data_backup_orphan_covers_cleaned, coverCleanEvent?.messageRes)
        assertEquals(4, coverCleanEvent?.quantity)
        calcGate.complete(Unit)
        job1.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(updatedBreakdown, coordinator.uiState.value.storageBreakdown)

        deletedCount = 0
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
            StorageOperationState.AwaitingRestoreConfirmation("{}", summary),
            StorageOperationState.Exporting,
            StorageOperationState.Restoring("{}", summary, DataScopeOptions.ALL),
            StorageOperationState.CleaningCache,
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
                resolveStorageSettingsModal(StorageSettingsModal.CleanCoversConfirm, state)
            )
        }

        assertEquals(
            StorageSettingsModal.CleanCoversConfirm,
            resolveStorageSettingsModal(StorageSettingsModal.CleanCoversConfirm, idle)
        )
    }
}
