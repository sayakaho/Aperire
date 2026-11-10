import { initGestures } from './gestures';
import { initSelection, clearSelection } from './selection';
import { stageManager, normalizeDocumentHeadStyles } from './stage';
import { initViewportVars, syncAllThemeToDom, applyCustomCssToDom } from './theme';
import {
    setupInboundBridge,
    markInboundReady,
    hasPendingNavigation,
    Bridge,
    type ReaderInboundCommand
} from './bridge';
import { readerStore, initReaderState } from './store';
import type { InitialReaderConfig } from './types';

function consumeInitialConfig(): InitialReaderConfig | null {
    if (typeof window === 'undefined') return null;
    const cfg = window.__INITIAL_CONFIG__;
    if (cfg) {
        delete window.__INITIAL_CONFIG__;
        return cfg;
    }
    return null;
}

let initialConfig: InitialReaderConfig | null = null;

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

/**
 * 统一重锚定调度状态机：
 * 以递增 reanchorToken 与 (chapterIndex, stageEpoch) 双重代际守卫拦截过期 fonts.ready / rAF 回调。
 */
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
            const nextMode = cmd.mode === 'paged' ? 'paged' : 'vertical';
            if (readerStore.getState().layout.mode !== nextMode) {
                cancelPendingReanchor();
            }
            readerStore.update('layout', {
                mode: nextMode,
                ...(cmd.animation ? { animation: cmd.animation } : {}),
                ...(typeof cmd.scrollOverlapPx === 'number' ? { scrollOverlapPx: cmd.scrollOverlapPx } : {})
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
        default: {
            const unknownCmd = cmd as { type?: string };
            throw new Error(`Unsupported ReaderInboundCommand type: ${unknownCmd?.type}`);
        }
    }
}

export function bootstrap(config: InitialReaderConfig | null = initialConfig): void {
    cancelPendingReanchor();
    syncAllThemeToDom();

    const hasPendingNav = hasPendingNavigation(config?.chapterIndex);
    normalizeDocumentHeadStyles(!hasPendingNav);

    if (config && !hasPendingNav) {
        stageManager.initFirstChapter(
            config.chapterIndex,
            config.initialProgress,
            config.initialCharOffset,
            config.requestId
        );
    }
    markInboundReady();
    Bridge.notifyInitReady();
}

if (typeof window !== 'undefined' && typeof document !== 'undefined' && document.head && document.documentElement) {
    initViewportVars();
    initGestures();
    initSelection();

    initialConfig = consumeInitialConfig();
    if (initialConfig) {
        initReaderState(initialConfig);
    }

    setupInboundBridge(handleReaderCommand);

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', () => bootstrap(), { once: true });
    } else {
        bootstrap();
    }
}
