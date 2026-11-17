package com.dollchestra.aperire.ui.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfModalStateTest {

    private fun testBook(id: Long, title: String = "Book $id") = Book(
        id = id,
        title = title,
        fileUri = "/sandbox/book_$id.txt",
        fileSize = 1024L,
        charset = "UTF-8",
        totalChapters = 3
    )

    @Test
    fun modalSnapshot_nonEmptyInvariantsEnforced() {
        assertThrows(IllegalArgumentException::class.java) {
            BookshelfModal.CategoryAssignment(emptySet())
        }
        assertThrows(IllegalArgumentException::class.java) {
            BookshelfModal.DeleteConfirm(emptySet())
        }
        assertThrows(IllegalArgumentException::class.java) {
            BookshelfModal.AddCategoryDialog(emptySet())
        }
    }

    @Test
    fun categoryAssignmentAndDeleteConfirm_snapshotIdsAndNeverResurrectAfterClearAndReselect() {
        val validIds = setOf(1L, 2L, 3L, 4L)
        var state = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleBookSelection(2L)
            .openCategoryAssignment(validIds)

        assertEquals(BookshelfModal.CategoryAssignment(setOf(1L, 2L)), state.activeModal)

        state = state.clearSelection()
        assertFalse(state.isInSelectionMode)
        assertEquals(BookshelfModal.None, state.activeModal)

        state = state.toggleBookSelection(3L)
        assertEquals(setOf(3L), state.selectedBookIds)
        assertEquals(BookshelfModal.None, state.activeModal)

        state = state.openDeleteConfirm(validIds)
        assertEquals(BookshelfModal.DeleteConfirm(setOf(3L)), state.activeModal)

        state = state.toggleBookSelection(3L)
        assertTrue(state.selectedBookIds.isEmpty())
        assertEquals(BookshelfModal.None, state.activeModal)

        state = state.toggleBookSelection(4L)
        assertEquals(setOf(4L), state.selectedBookIds)
        assertEquals(BookshelfModal.None, state.activeModal)
    }

    @Test
    fun completeModalAction_clearsSelectionAndModalAtomically() {
        val state = BookshelfInteractionState()
            .toggleBookSelection(10L)
            .openDeleteConfirm(setOf(10L, 20L))
            .completeModalAction()

        assertEquals(emptySet<Long>(), state.selectedBookIds)
        assertEquals(BookshelfModal.None, state.activeModal)
    }

    @Test
    fun viewOptionsBottomSheetAndAddCategoryDialog_areMutuallyExclusive() {
        var state = BookshelfInteractionState().openViewOptionsBottomSheet()
        assertEquals(BookshelfModal.ViewOptionsBottomSheet, state.activeModal)

        state = state.openAddCategoryDialog()
        assertEquals(BookshelfModal.AddCategoryDialog(returnToSelectionIds = null), state.activeModal)

        state = state.openViewOptionsBottomSheet()
        assertEquals(BookshelfModal.ViewOptionsBottomSheet, state.activeModal)

        state = state.toggleBookSelection(1L)
        assertEquals(setOf(1L), state.selectedBookIds)
        assertEquals(BookshelfModal.None, state.activeModal)

        val blockedSort = state.openViewOptionsBottomSheet()
        assertEquals(BookshelfModal.None, blockedSort.activeModal)
    }

    @Test
    fun addCategoryFromAssignment_restoresCategoryAssignmentOnlyWhenValid() {
        val validIds = setOf(1L, 2L, 3L)
        val openedFromAssignment = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleBookSelection(2L)
            .openCategoryAssignment(validIds)
            .openAddCategoryFromAssignment()

        assertEquals(
            BookshelfModal.AddCategoryDialog(returnToSelectionIds = setOf(1L, 2L)),
            openedFromAssignment.activeModal
        )

        val restoredAll = openedFromAssignment.dismissModal(validIds)
        assertEquals(BookshelfModal.CategoryAssignment(setOf(1L, 2L)), restoredAll.activeModal)

        val partiallyPruned = openedFromAssignment.reconcile(setOf(2L, 3L))
        assertEquals(setOf(2L), partiallyPruned.selectedBookIds)
        assertEquals(
            BookshelfModal.AddCategoryDialog(returnToSelectionIds = setOf(2L)),
            partiallyPruned.activeModal
        )
        assertEquals(
            BookshelfModal.CategoryAssignment(setOf(2L)),
            partiallyPruned.dismissModal(setOf(2L, 3L)).activeModal
        )

        val allInvalid = openedFromAssignment.reconcile(setOf(99L))
        assertTrue(allInvalid.selectedBookIds.isEmpty())
        assertEquals(BookshelfModal.None, allInvalid.activeModal)
    }

    @Test
    fun externalBookDeletionOrFilterChange_prunesSelectionAndDismissesStaleModals() {
        val initial = BookshelfInteractionState()
            .toggleBookSelection(1L)
            .toggleBookSelection(2L)
            .openDeleteConfirm(setOf(1L, 2L, 3L))

        val afterSingleBookRemoved = initial.reconcile(setOf(2L, 3L))
        assertEquals(setOf(2L), afterSingleBookRemoved.selectedBookIds)
        assertEquals(BookshelfModal.DeleteConfirm(setOf(2L)), afterSingleBookRemoved.activeModal)

        val afterAllSelectedRemoved = afterSingleBookRemoved.reconcile(setOf(3L))
        assertTrue(afterAllSelectedRemoved.selectedBookIds.isEmpty())
        assertEquals(BookshelfModal.None, afterAllSelectedRemoved.activeModal)

        val afterReselect = afterAllSelectedRemoved.toggleBookSelection(3L)
        assertEquals(setOf(3L), afterReselect.selectedBookIds)
        assertEquals(BookshelfModal.None, afterReselect.activeModal)
    }

    @Test
    fun reconcile_preservesDockAddCategoryAndSortSheetWhenBooksChange() {
        val sortState = BookshelfInteractionState().openViewOptionsBottomSheet()
        assertEquals(BookshelfModal.ViewOptionsBottomSheet, sortState.reconcile(emptySet()).activeModal)

        val addCategoryState = BookshelfInteractionState().openAddCategoryDialog()
        assertEquals(
            BookshelfModal.AddCategoryDialog(returnToSelectionIds = null),
            addCategoryState.reconcile(emptySet()).activeModal
        )
    }

    @Test
    fun groupSelectionAndSelectAll_reconcileCleanlyWithActiveGroupChanges() {
        val groupBooks = listOf(testBook(1L), testBook(2L))
        val group = BookGroup(type = BookshelfGroupBy.Author, name = "Author A", books = groupBooks)

        var state = BookshelfInteractionState().toggleGroupSelection(group)
        assertEquals(setOf(1L, 2L), state.selectedBookIds)

        state = state.toggleGroupSelection(group)
        assertTrue(state.selectedBookIds.isEmpty())

        state = state.toggleSelectAll(groupBooks)
        assertEquals(setOf(1L, 2L), state.selectedBookIds)

        state = state.toggleSelectAll(groupBooks)
        assertTrue(state.selectedBookIds.isEmpty())

        val prunedAfterGroupExit = BookshelfInteractionState()
            .toggleSelectAll(groupBooks)
            .reconcile(validBookIds = setOf(2L, 3L))
        assertEquals(setOf(2L), prunedAfterGroupExit.selectedBookIds)
    }

    @Test
    fun categoryCoordinator_clearsPendingOnConfirmation() = runBlocking {
        val storedFlow = MutableStateFlow<BookshelfCategory>(BookshelfCategory.All)
        val coordinator = CategorySelectionCoordinator(
            scope = this,
            storedCategoryFlow = storedFlow,
            persistCategory = { category -> storedFlow.value = category },
            confirmTimeoutMs = 1500L
        )

        val job = coordinator.select(BookshelfCategory.Custom("Novel"))
        job.join()

        assertNull(coordinator.pendingSelection.value)
        assertEquals(BookshelfCategory.Custom("Novel"), coordinator.selectedCategory.first())
    }

    @Test
    fun categoryCoordinator_timeoutClearsPendingWhenStoredCategoryNeverMatches() = runBlocking {
        val storedFlow = MutableStateFlow<BookshelfCategory>(BookshelfCategory.All)
        val coordinator = CategorySelectionCoordinator(
            scope = this,
            storedCategoryFlow = storedFlow,
            persistCategory = { },
            confirmTimeoutMs = 40L
        )

        val job = coordinator.select(BookshelfCategory.Custom("Delayed"))
        assertEquals(
            PendingCategorySelection(BookshelfCategory.Custom("Delayed"), 1L),
            coordinator.pendingSelection.value
        )
        assertEquals(BookshelfCategory.Custom("Delayed"), coordinator.selectedCategory.first())

        job.join()

        assertNull(coordinator.pendingSelection.value)
        assertEquals(BookshelfCategory.All, coordinator.selectedCategory.first())
    }

    @Test
    fun categoryCoordinator_supersedingEpochDoesNotClearNewerPendingSelectionInFinally() = runBlocking {
        val storedFlow = MutableStateFlow<BookshelfCategory>(BookshelfCategory.All)
        val firstPersistEntered = CompletableDeferred<Unit>()
        val releaseFirstPersist = CompletableDeferred<Unit>()
        val releaseSecondPersist = CompletableDeferred<Unit>()
        var callIndex = 0
        val coordinator = CategorySelectionCoordinator(
            scope = this,
            storedCategoryFlow = storedFlow,
            persistCategory = { category ->
                if (++callIndex == 1) {
                    firstPersistEntered.complete(Unit)
                    releaseFirstPersist.await()
                } else {
                    releaseSecondPersist.await()
                }
                storedFlow.value = category
            },
            confirmTimeoutMs = 1500L
        )

        val job1 = coordinator.select(BookshelfCategory.Custom("First"))
        firstPersistEntered.await()
        assertEquals(
            PendingCategorySelection(BookshelfCategory.Custom("First"), 1L),
            coordinator.pendingSelection.value
        )

        val job2 = coordinator.select(BookshelfCategory.Custom("Second"))
        job1.join()
        assertTrue(job1.isCancelled)
        assertEquals(
            PendingCategorySelection(BookshelfCategory.Custom("Second"), 2L),
            coordinator.pendingSelection.value
        )

        releaseSecondPersist.complete(Unit)
        job2.join()
        assertNull(coordinator.pendingSelection.value)
        assertEquals(BookshelfCategory.Custom("Second"), coordinator.selectedCategory.first())
    }

    @Test
    fun categoryCoordinator_addAndSelectUpdatesPendingToNormalizedCategoryBeforeConfirm() = runBlocking {
        val storedFlow = MutableStateFlow<BookshelfCategory>(BookshelfCategory.All)
        val enteredPersist = CompletableDeferred<Unit>()
        val releasePersist = CompletableDeferred<Unit>()
        var persistedCategory: BookshelfCategory? = null
        val coordinator = CategorySelectionCoordinator(
            scope = this,
            storedCategoryFlow = storedFlow,
            persistCategory = { category ->
                persistedCategory = category
                enteredPersist.complete(Unit)
                releasePersist.await()
                storedFlow.value = category
            },
            confirmTimeoutMs = 1500L
        )

        val job = coordinator.addAndSelect(
            initialCategory = BookshelfCategory.Custom("SciFi")
        ) {
            BookshelfCategory.Custom("sci-fi")
        }
        assertEquals(
            PendingCategorySelection(BookshelfCategory.Custom("SciFi"), 1L),
            coordinator.pendingSelection.value
        )

        enteredPersist.await()
        assertEquals(BookshelfCategory.Custom("sci-fi"), persistedCategory)
        assertEquals(
            PendingCategorySelection(BookshelfCategory.Custom("sci-fi"), 1L),
            coordinator.pendingSelection.value
        )

        releasePersist.complete(Unit)
        job.join()
        assertNull(coordinator.pendingSelection.value)
        assertEquals(BookshelfCategory.Custom("sci-fi"), coordinator.selectedCategory.first())
    }

    @Test
    fun categoryCoordinator_exceptionInPersistCleansUpPendingInFinally() = runBlocking {
        val storedFlow = MutableStateFlow<BookshelfCategory>(BookshelfCategory.All)
        val capturedError = CompletableDeferred<Throwable>()
        val scope = CoroutineScope(
            SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
                capturedError.complete(throwable)
            }
        )
        val coordinator = CategorySelectionCoordinator(
            scope = scope,
            storedCategoryFlow = storedFlow,
            persistCategory = { error("persist failed") },
            confirmTimeoutMs = 1500L
        )

        val job = coordinator.select(BookshelfCategory.Custom("Broken"))
        job.join()

        assertTrue(capturedError.await() is IllegalStateException)
        assertNull(coordinator.pendingSelection.value)
        assertEquals(BookshelfCategory.All, coordinator.selectedCategory.first())
        scope.cancel()
    }
}
