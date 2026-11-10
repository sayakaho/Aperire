package com.dollchestra.aperire.ui.settings

import com.dollchestra.aperire.R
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

class StorageSettingsStateTest {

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

    private fun createCoordinator(
        scope: CoroutineScope,
        queryStorageBreakdown: suspend () -> StorageBreakdown = { testBreakdown() },
        restoreSnapshot: suspend (String, DataScopeOptions) -> Unit = { _, _ -> },
        clearTemporaryCache: suspend () -> Long = { 0L },
        cleanOrphanCoversTask: suspend () -> Int = { 0 }
    ) = StorageSettingsCoordinator(
        scope = scope,
        queryStorageBreakdown = queryStorageBreakdown,
        restoreSnapshot = restoreSnapshot,
        clearTemporaryCache = clearTemporaryCache,
        cleanOrphanCoversTask = cleanOrphanCoversTask
    )

    @Test
    fun initialState_isIdleWithDefaultScope() {
        runBlocking {
            val coordinator = createCoordinator(scope = this)
            val state = coordinator.uiState.value

            assertEquals(StorageOperationState.Idle, state.operation)
            assertTrue(state.isIdle)
            assertEquals(DataScopeOptions.ALL, state.exportScope)
            assertNull(state.userMessage)
        }
    }

    @Test
    fun refreshStorage_transitionsThroughCalculatingAndUpdatesBreakdown() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val expectedBreakdown = testBreakdown(bookBytes = 50_000L, cacheBytes = 12_000L)
        val coordinator = createCoordinator(
            scope = this,
            queryStorageBreakdown = {
                started.complete(Unit)
                gate.await()
                expectedBreakdown
            }
        )

        val job = coordinator.refreshStorage()
        assertNotNull(job)
        withTimeout(2_000L) { started.await() }

        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        assertFalse(coordinator.uiState.value.isIdle)

        gate.complete(Unit)
        job?.join()

        val finalState = coordinator.uiState.value
        assertEquals(StorageOperationState.Idle, finalState.operation)
        assertTrue(finalState.isIdle)
        assertEquals(expectedBreakdown, finalState.storageBreakdown)
        assertEquals(50_000L, finalState.storageCategories.first { it.id == "books" }.bytes)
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
            val coordinator = createCoordinator(
                scope = bgScope,
                queryStorageBreakdown = { error("disk read failed") }
            )

            val job = coordinator.refreshStorage()
            assertNotNull(job)
            job?.join()

            assertTrue(withTimeout(2_000L) { capturedError.await() } is IllegalStateException)
            assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        } finally {
            bgScope.cancel()
        }
    }

    @Test
    fun refreshStorage_cancellationException_rethrowsAndResetsToIdle() = runBlocking {
        val coordinator = createCoordinator(
            scope = this,
            queryStorageBreakdown = { throw CancellationException("cancelled") }
        )

        val job = coordinator.refreshStorage()
        assertNotNull(job)
        job?.join()

        assertTrue(job?.isCancelled == true)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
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

        val coordinator = createCoordinator(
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
            }
        )

        fun assertAllIdleTransitionsRejected() {
            assertNull(coordinator.refreshStorage())
            assertNull(coordinator.exportBackup { exportCalls.incrementAndGet() })
            assertNull(coordinator.prepareRestore { prepCalls.incrementAndGet(); null })
            assertNull(coordinator.clearCache())
            assertNull(coordinator.cleanOrphanCovers())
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
        val exportJob = coordinator.exportBackup {
            exportCalls.incrementAndGet()
            exportEntered.complete(Unit)
            exportGate.await()
        }!!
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
        val prepJob = coordinator.prepareRestore {
            prepCalls.incrementAndGet()
            prepEntered.complete(Unit)
            prepGate.await()
            PreparedBackupSnapshot(json = "{}", summary = testSummary())
        }!!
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

        val coordinator = createCoordinator(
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
            }
        )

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
                val opJob = coordinator.exportBackup {
                    exportExecs.incrementAndGet()
                    gate.await()
                }
                if (opJob != null) nonNullJobCount.incrementAndGet()
                enteredLatch.countDown()
                opJob?.join()
            },
            launch(Dispatchers.Default) {
                assertTrue(startLatch.await(2, TimeUnit.SECONDS))
                val opJob = coordinator.prepareRestore {
                    prepareExecs.incrementAndGet()
                    gate.await()
                    null
                }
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
        val coordinator = createCoordinator(scope = this)
        val customScope = DataScopeOptions(
            readingProgress = true,
            annotations = false,
            categories = true,
            readingHistory = false,
            settings = false
        )
        coordinator.updateExportScope(customScope)

        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        var capturedScope: DataScopeOptions? = null

        val successJob = coordinator.exportBackup { scope ->
            capturedScope = scope
            started.complete(Unit)
            gate.await()
        }!!
        withTimeout(2_000L) { started.await() }
        assertEquals(StorageOperationState.Exporting, coordinator.uiState.value.operation)

        // 进行中更新 exportScope 不应篡改已启动导出任务的快照
        coordinator.updateExportScope(DataScopeOptions.NONE)
        gate.complete(Unit)
        successJob.join()

        assertEquals(customScope, capturedScope)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(R.string.data_backup_export_success, coordinator.uiState.value.userMessage?.resId)
        coordinator.clearUserMessage()

        val failureJob = coordinator.exportBackup {
            throw IllegalStateException()
        }!!
        failureJob.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(R.string.data_backup_export_failed, coordinator.uiState.value.userMessage?.resId)
        assertEquals("IllegalStateException", coordinator.uiState.value.userMessage?.arg)
        coordinator.clearUserMessage()

        val cancelJob = coordinator.exportBackup {
            throw CancellationException("abort export")
        }!!
        cancelJob.join()
        assertTrue(cancelJob.isCancelled)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertNull(coordinator.uiState.value.userMessage)
    }

    @Test
    fun prepareRestore_handlesValidInvalidExceptionAndCancellation() = runBlocking {
        val coordinator = createCoordinator(scope = this)
        val summary = testSummary(progressCount = 7, bookmarkCount = 9, categoryCount = 3)

        val nullJob = coordinator.prepareRestore { null }!!
        nullJob.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(R.string.data_backup_invalid_file, coordinator.uiState.value.userMessage?.resId)
        coordinator.clearUserMessage()

        val exceptionJob = coordinator.prepareRestore {
            throw IllegalArgumentException("bad json")
        }!!
        exceptionJob.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(R.string.data_backup_invalid_file, coordinator.uiState.value.userMessage?.resId)
        coordinator.clearUserMessage()

        val cancelJob = coordinator.prepareRestore {
            throw CancellationException("cancelled")
        }!!
        cancelJob.join()
        assertTrue(cancelJob.isCancelled)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertNull(coordinator.uiState.value.userMessage)

        val validJob = coordinator.prepareRestore {
            PreparedBackupSnapshot(json = "{\"v\":1}", summary = summary)
        }!!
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
        val coordinator = createCoordinator(scope = this)
        val customScope = DataScopeOptions(
            readingProgress = true,
            annotations = true,
            categories = false,
            readingHistory = false,
            settings = false
        )

        coordinator.updateRestoreScope(customScope)
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)

        coordinator.prepareRestore {
            PreparedBackupSnapshot(json = "{\"ok\":true}", summary = summary)
        }!!.join()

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

        val coordinator = createCoordinator(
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
            }
        )

        // 非待确认态禁止提交
        assertNull(coordinator.confirmRestore())

        coordinator.prepareRestore {
            PreparedBackupSnapshot(json = "{\"snapshot\":1}", summary = summary)
        }!!.join()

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
        assertEquals(R.string.data_backup_restore_failed, coordinator.uiState.value.userMessage?.resId)
        assertEquals("corrupted chunk", coordinator.uiState.value.userMessage?.arg)
        coordinator.clearUserMessage()

        // 失败回退后保留草稿并允许用户重试成功
        shouldFail = false
        val retryJob = coordinator.confirmRestore()!!
        withTimeout(2_000L) { calcStarted.await() }

        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        assertEquals(R.string.data_backup_restore_success, coordinator.uiState.value.userMessage?.resId)

        calcGate.complete(Unit)
        retryJob.join()

        assertEquals(2, restoreAttempts.get())
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(refreshedBreakdown, coordinator.uiState.value.storageBreakdown)
    }

    @Test
    fun confirmRestore_cancellationException_rollsBackToAwaitingConfirmation() = runBlocking {
        val summary = testSummary()
        val coordinator = createCoordinator(
            scope = this,
            restoreSnapshot = { _, _ -> throw CancellationException("cancelled") }
        )
        val customScope = DataScopeOptions(
            readingProgress = false,
            annotations = true,
            categories = false,
            readingHistory = true,
            settings = false
        )

        coordinator.prepareRestore {
            PreparedBackupSnapshot(json = "{\"k\":1}", summary = summary)
        }!!.join()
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
        assertNull(coordinator.uiState.value.userMessage)
    }

    @Test
    fun clearCache_chainsCalculatingStorageAndRecoversOnException() = runBlocking {
        val calcStarted = CompletableDeferred<Unit>()
        val calcGate = CompletableDeferred<Unit>()
        val updatedBreakdown = testBreakdown(cacheBytes = 0L)

        val coordinator = createCoordinator(
            scope = this,
            queryStorageBreakdown = {
                calcStarted.complete(Unit)
                calcGate.await()
                updatedBreakdown
            },
            clearTemporaryCache = { 3L * 1024L * 1024L }
        )

        val job = coordinator.clearCache()!!
        withTimeout(2_000L) { calcStarted.await() }

        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        assertEquals(R.string.data_backup_cache_cleared, coordinator.uiState.value.userMessage?.resId)
        assertEquals("3MB", coordinator.uiState.value.userMessage?.arg)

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
            val failingCoordinator = createCoordinator(
                scope = bgScope,
                clearTemporaryCache = { error("io error") }
            )
            failingCoordinator.clearCache()!!.join()
            assertTrue(withTimeout(2_000L) { capturedError.await() } is IllegalStateException)
            assertEquals(StorageOperationState.Idle, failingCoordinator.uiState.value.operation)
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

        val coordinator = createCoordinator(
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

        val job1 = coordinator.cleanOrphanCovers()!!
        withTimeout(2_000L) { calcStarted.await() }
        assertEquals(StorageOperationState.CalculatingStorage, coordinator.uiState.value.operation)
        assertEquals(R.string.data_backup_orphan_covers_cleaned, coordinator.uiState.value.userMessage?.resId)
        assertEquals("4", coordinator.uiState.value.userMessage?.arg)
        calcGate.complete(Unit)
        job1.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(updatedBreakdown, coordinator.uiState.value.storageBreakdown)

        coordinator.clearUserMessage()
        deletedCount = 0
        coordinator.cleanOrphanCovers()!!.join()
        assertEquals(StorageOperationState.Idle, coordinator.uiState.value.operation)
        assertEquals(R.string.data_backup_no_orphan_covers, coordinator.uiState.value.userMessage?.resId)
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
