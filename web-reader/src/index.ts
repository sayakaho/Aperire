import { initGestures } from './gestures';
import { initSelection, clearSelection } from './selection';
import { stageManager } from './stage';
import { initViewportVars, syncAllThemeToDom, applyCustomCssToDom } from './theme';
import {
    setupInboundBridge,
    markInboundReady,
    Bridge,
    type ReaderInboundCommand
} from './bridge';
import { readerStore, getMetadata } from './store';

interface FrameHandle {
    readonly id: number;
    readonly viaTimeout: boolean;
}

function requestFrame(callback: FrameRequestCallback): FrameHandle {
    if (typeof requestAnimationFrame === 'function') {
        return {
            id: requestAnimationFrame(callback),
            viaTimeout: false,
        };
    }
    return {
        id: setTimeout(() => callback(Date.now()), 0) as unknown as number,
        viaTimeout: true,
    };
}

function cancelFrame(handle: FrameHandle | null): void {
    if (!handle) return;
    if (!handle.viaTimeout) {
        if (typeof cancelAnimationFrame === 'function') {
            cancelAnimationFrame(handle.id);
        }
    } else {
        clearTimeout(handle.id as unknown as ReturnType<typeof setTimeout>);
    }
}

let activeReanchorToken = 0;
let reanchorRafHandle: FrameHandle | null = null;
let cleanupInteractionListeners: (() => void) | null = null;

function detachReanchorInteractionListeners(): void {
    if (cleanupInteractionListeners) {
        cleanupInteractionListeners();
        cleanupInteractionListeners = null;
    }
}

export function cancelPendingReanchor(): void {
    activeReanchorToken += 1;
    cancelFrame(reanchorRafHandle);
    reanchorRafHandle = null;
    detachReanchorInteractionListeners();
}

function attachReanchorInteractionListeners(token: number): void {
    detachReanchorInteractionListeners();

    const targetWindow = typeof window !== 'undefined' && typeof window.addEventListener === 'function'
        ? window
        : null;
    const targetDocument = typeof document !== 'undefined' && typeof document.addEventListener === 'function'
        ? document
        : null;

    if (!targetWindow && !targetDocument) {
        return;
    }

    const onUserInteraction = () => {
        if (token === activeReanchorToken) {
            cancelPendingReanchor();
        }
    };

    if (targetWindow) {
        targetWindow.addEventListener('wheel', onUserInteraction, { passive: true });
        targetWindow.addEventListener('keydown', onUserInteraction, { passive: true });
        targetWindow.addEventListener('touchmove', onUserInteraction, { passive: true });
    }
    if (targetDocument) {
        targetDocument.addEventListener('touchmove', onUserInteraction, { passive: true });
    }

    cleanupInteractionListeners = () => {
        if (targetWindow && typeof targetWindow.removeEventListener === 'function') {
            targetWindow.removeEventListener('wheel', onUserInteraction);
            targetWindow.removeEventListener('keydown', onUserInteraction);
            targetWindow.removeEventListener('touchmove', onUserInteraction);
        }
        if (targetDocument && typeof targetDocument.removeEventListener === 'function') {
            targetDocument.removeEventListener('touchmove', onUserInteraction);
        }
    };
}

function isReanchorValid(
    token: number,
    capturedChapter: number,
    capturedEpoch: number
): boolean {
    return (
        token === activeReanchorToken &&
        stageManager.isStageSettled() &&
        stageManager.getCurrentChapterIndex() === capturedChapter &&
        stageManager.getStageEpoch() === capturedEpoch
    );
}

function scheduleReanchor(anchorBlockIndex: number, awaitFontsReady: boolean): void {
    cancelPendingReanchor();

    if (!stageManager.isStageSettled() || anchorBlockIndex < 0) {
        return;
    }

    const token = activeReanchorToken;
    const capturedChapter = stageManager.getCurrentChapterIndex();
    const capturedEpoch = stageManager.getStageEpoch();

    attachReanchorInteractionListeners(token);

    const scheduleFrameStep = () => {
        if (!isReanchorValid(token, capturedChapter, capturedEpoch)) {
            if (token === activeReanchorToken) {
                cancelPendingReanchor();
            }
            return;
        }

        reanchorRafHandle = requestFrame(() => {
            if (token === activeReanchorToken) {
                reanchorRafHandle = null;
                detachReanchorInteractionListeners();
            }
            if (!isReanchorValid(token, capturedChapter, capturedEpoch)) {
                return;
            }
            stageManager.scrollToBlock(anchorBlockIndex);
        });
    };

    const fontsReady =
        awaitFontsReady && typeof document !== 'undefined' ? document.fonts?.ready : undefined;
    if (fontsReady && typeof fontsReady.then === 'function') {
        fontsReady.then(scheduleFrameStep, scheduleFrameStep);
    } else {
        scheduleFrameStep();
    }
}

export function handleReaderCommand(cmd: ReaderInboundCommand): void {
    switch (cmd.type) {
        case 'CONFIGURE_BOOK': {
            const prevUuid = getMetadata().bookUuid;
            const isBookChanged = Boolean(prevUuid && prevUuid !== cmd.bookUuid);
            if (isBookChanged) {
                cancelPendingReanchor();
                stageManager.resetStage();
            }
            readerStore.update('metadata', {
                bookUuid: cmd.bookUuid,
                totalChapters: cmd.totalChapters,
                minChapterIndex: cmd.minChapterIndex,
                chapterUrls: cmd.chapterUrls,
                expandedPreloadWindow: Boolean(cmd.expandedPreloadWindow),
                ...(isBookChanged ? { canPullPrevBook: false, canPullNextBook: false } : {}),
            });
            break;
        }
        case 'SET_BOOK_BOUNDARIES': {
            readerStore.update('metadata', {
                canPullPrevBook: Boolean(cmd.canPullPrevBook),
                canPullNextBook: Boolean(cmd.canPullNextBook),
            });
            break;
        }
        case 'RESET_STAGE': {
            const preserveCache = Boolean(cmd.preserveCache);
            cancelPendingReanchor();
            stageManager.resetStage(preserveCache);
            if (!preserveCache) {
                readerStore.update('metadata', {
                    bookUuid: '',
                    totalChapters: 0,
                    minChapterIndex: 0,
                    chapterUrls: [],
                    canPullPrevBook: false,
                    canPullNextBook: false,
                });
            }
            break;
        }
        case 'APPLY_PALETTE':
            readerStore.update('palette', {
                bgHex: cmd.bgHex,
                fgHex: cmd.fgHex,
                imgBrightness: cmd.imgBrightness ?? 1.0,
                isDark: cmd.isDark ?? false,
            });
            break;
        case 'APPLY_TYPOGRAPHY': {
            const canReanchor = stageManager.isStageSettled();
            const anchorBlockIndex = canReanchor
                ? stageManager.getVisibleBlockIndex()
                : -1;
            readerStore.update('typography', {
                fontSizePx: cmd.fontSizePx,
                lineHeight: cmd.lineHeight,
                paraSpacingPx: cmd.paraSpacingPx,
                fontFamily: cmd.fontFamily,
                fontWeight: cmd.fontWeight,
                letterSpacingPx: cmd.letterSpacingPx,
                wordSpacingPx: cmd.wordSpacingPx,
                indentEm: cmd.indentEm,
                textAlign: cmd.textAlign,
                hyphens: cmd.hyphens,
                textAutospace: cmd.textAutospace,
                textSpacingTrim: cmd.textSpacingTrim,
                styleClasses: cmd.styleClasses,
                customFonts: cmd.customFonts,
            });
            if (canReanchor && anchorBlockIndex >= 0) {
                scheduleReanchor(anchorBlockIndex, true);
            } else {
                cancelPendingReanchor();
            }
            break;
        }
        case 'RELOAD_CHAPTER': {
            cancelPendingReanchor();
            stageManager.reloadCurrentChapter().catch((err: any) => {
                console.error('[WebReader] RELOAD_CHAPTER failed:', err);
                Bridge.reportError(err?.message || String(err), err?.stack);
            });
            break;
        }
        case 'APPLY_CUSTOM_CSS': {
            const canReanchor = stageManager.isStageSettled();
            const anchorBlockIndex = canReanchor
                ? stageManager.getVisibleBlockIndex()
                : -1;
            applyCustomCssToDom(cmd.cssText);
            if (canReanchor && anchorBlockIndex >= 0) {
                stageManager.pagedLayout.markDirty();
                stageManager.scrollLayout.markDirty();
                scheduleReanchor(anchorBlockIndex, false);
            } else {
                cancelPendingReanchor();
            }
            break;
        }
        case 'UPDATE_GESTURES':
            readerStore.update('gestures', cmd.tapConfig);
            break;
        case 'SET_PAGE_MODE': {
            const nextMode = cmd.mode === 'paged' ? 'paged' : 'scroll';
            const nextWritingMode = cmd.writingMode === 'vertical-rl' ? 'vertical-rl' : 'horizontal-tb';
            const nextProgression = cmd.progression === 'rtl' ? 'rtl' : 'ltr';
            const prevLayout = readerStore.getState().layout;
            const nextColumnMode = cmd.columnMode === 'auto' || cmd.columnMode === 'single' || cmd.columnMode === 'double'
                ? cmd.columnMode
                : prevLayout.columnMode;
            if (
                prevLayout.mode !== nextMode ||
                prevLayout.writingMode !== nextWritingMode ||
                prevLayout.progression !== nextProgression ||
                prevLayout.columnMode !== nextColumnMode
            ) {
                cancelPendingReanchor();
            }
            readerStore.update('layout', {
                mode: nextMode,
                writingMode: nextWritingMode,
                progression: nextProgression,
                columnMode: nextColumnMode,
                ...(cmd.animation ? { animation: cmd.animation } : {}),
                ...(typeof cmd.scrollStepFraction === 'number' && Number.isFinite(cmd.scrollStepFraction)
                    ? { scrollStepFraction: cmd.scrollStepFraction }
                    : {})
            });
            break;
        }
        case 'NAVIGATE':
            cancelPendingReanchor();
            stageManager.navigate({
                requestId: cmd.requestId,
                chapterIndex: cmd.chapterIndex,
                url: cmd.url,
                direction: cmd.direction,
                toEnd: cmd.toEnd,
                initialProgress: cmd.initialProgress,
                initialCharOffset: cmd.initialCharOffset,
                targetImagePath: cmd.targetImagePath
            }).catch((err: any) => {
                console.error('[WebReader] NAVIGATE failed:', err);
                Bridge.reportError(err?.message || String(err), err?.stack);
                if (cmd.requestId && cmd.requestId > 0) {
                    Bridge.notifyNavAck(cmd.requestId, cmd.chapterIndex, false, err?.message || String(err));
                }
            });
            break;
        case 'TURN_PAGE':
            cancelPendingReanchor();
            if (cmd.forward) {
                stageManager.turnNextPage();
            } else {
                stageManager.turnPrevPage();
            }
            break;
        case 'CLEAR_SELECTION':
            clearSelection();
            break;
        case 'SET_SEARCH_HIGHLIGHTS':
            stageManager.setSearchHighlights({
                query: cmd.query,
                activeChapterIndex: cmd.activeChapterIndex ?? -1,
                activeBlockIndex: cmd.activeBlockIndex ?? -1,
                activeOccurrenceInBlock: cmd.activeOccurrenceInBlock ?? 0,
                activeOccurrenceInChapter: cmd.activeOccurrenceInChapter ?? -1
            });
            break;
        case 'SET_TTS_HIGHLIGHT':
            stageManager.setTtsHighlight({
                chapterIndex: cmd.chapterIndex,
                blockIndex: cmd.blockIndex,
                startOffset: cmd.startOffset,
                endOffset: cmd.endOffset,
                autoScroll: cmd.autoScroll ?? true
            });
            break;
        default: {
            const unknownCmd = cmd as { type?: string };
            throw new Error(`Unsupported ReaderInboundCommand type: ${unknownCmd?.type}`);
        }
    }
}

export function bootstrap(): void {
    cancelPendingReanchor();
    syncAllThemeToDom();
    markInboundReady();
    Bridge.notifyInitReady();
}

if (typeof window !== 'undefined' && typeof document !== 'undefined' && document.head && document.documentElement) {
    initViewportVars();
    initGestures();
    initSelection();
    setupInboundBridge(handleReaderCommand);

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', () => bootstrap(), { once: true });
    } else {
        bootstrap();
    }
}
