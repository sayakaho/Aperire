import { Bridge } from './bridge';
import { BLOCK_SELECTOR } from './utils';

const SCROLL_DEBOUNCE_MS = 120;

let selectionActive = false;
let scrollDebounceTimer: ReturnType<typeof setTimeout> | null = null;
let syncRafId: number | null = null;
let isCurrentlyScrolling = false;
let selectionEpoch = 0;
let activeCleanup: (() => void) | null = null;

function requestFrame(callback: FrameRequestCallback): number {
    if (typeof requestAnimationFrame === 'function') {
        return requestAnimationFrame(callback);
    }
    return setTimeout(() => callback(Date.now()), 0) as unknown as number;
}

function cancelFrame(id: number | null): void {
    if (id === null) return;
    if (typeof cancelAnimationFrame === 'function') {
        cancelAnimationFrame(id);
    } else {
        clearTimeout(id as unknown as ReturnType<typeof setTimeout>);
    }
}

function cancelPendingSync(): void {
    if (scrollDebounceTimer !== null) {
        clearTimeout(scrollDebounceTimer);
        scrollDebounceTimer = null;
    }
    if (syncRafId !== null) {
        cancelFrame(syncRafId);
        syncRafId = null;
    }
    isCurrentlyScrolling = false;
}

function deactivateSelection(notifyBridge: boolean): void {
    selectionEpoch += 1;
    selectionActive = false;
    cancelPendingSync();
    if (notifyBridge) {
        Bridge.sendEvent('TEXT_SELECTION_CHANGED', { active: false });
    }
}

export function isSelectionActive(): boolean {
    return selectionActive;
}

/**
 * 强清选区并作废所有待执行的防抖定时器与 rAF 回调。
 * 先推进 selectionEpoch 并复位内部状态再移除 DOM Range，防止同步 selectionchange 回调重入。
 */
export function clearSelection(): void {
    const shouldNotify = selectionActive
        || scrollDebounceTimer !== null
        || syncRafId !== null
        || isCurrentlyScrolling;

    deactivateSelection(false);

    if (typeof window !== 'undefined' && typeof window.getSelection === 'function') {
        window.getSelection()?.removeAllRanges();
    }

    if (shouldNotify) {
        Bridge.sendEvent('TEXT_SELECTION_CHANGED', { active: false });
    }
}

function findBlockIndex(node: Node | null): { blockIndex: number; blockElement: HTMLElement | null } {
    if (!node) return { blockIndex: 0, blockElement: null };
    const el = (typeof Element !== 'undefined' && node instanceof Element) ? node : node.parentElement;
    if (!el || typeof el.closest !== 'function') return { blockIndex: 0, blockElement: null };

    const block = el.closest<HTMLElement>(BLOCK_SELECTOR);
    if (!block) return { blockIndex: 0, blockElement: null };

    const section = block.closest('section.mr-chapter') || (typeof document !== 'undefined' ? document.body : null);
    if (!section || typeof section.querySelectorAll !== 'function') {
        return { blockIndex: 0, blockElement: block };
    }
    const blocks = Array.from(section.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
    const idx = blocks.indexOf(block);
    return { blockIndex: Math.max(0, idx), blockElement: block };
}

export interface QuoteAnchor {
    blockIndex: number;
    startOffset: number;
    endOffset: number;
    textPrefix?: string;
    textExact: string;
    textSuffix?: string;
}

function extractQuoteAnchor(range: Range, exactText: string): QuoteAnchor {
    const { blockIndex, blockElement } = findBlockIndex(range.startContainer);
    let startOffset = range.startOffset;
    let endOffset = range.endOffset;
    let textPrefix = '';
    let textSuffix = '';

    if (blockElement) {
        const fullBlockText = blockElement.textContent || '';
        const exactIndex = fullBlockText.indexOf(exactText);
        if (exactIndex >= 0) {
            startOffset = exactIndex;
            endOffset = exactIndex + exactText.length;
            textPrefix = fullBlockText.substring(Math.max(0, exactIndex - 16), exactIndex);
            textSuffix = fullBlockText.substring(endOffset, Math.min(fullBlockText.length, endOffset + 16));
        }
    }

    return {
        blockIndex,
        startOffset,
        endOffset,
        textPrefix: textPrefix || undefined,
        textExact: exactText,
        textSuffix: textSuffix || undefined,
    };
}

export function syncSelectionCoordinates(isScrolling = false): void {
    if (typeof window === 'undefined' || typeof window.getSelection !== 'function') return;
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed || sel.rangeCount === 0) {
        if (selectionActive || scrollDebounceTimer !== null || syncRafId !== null || isCurrentlyScrolling) {
            deactivateSelection(true);
        }
        return;
    }

    const text = sel.toString().trim();
    if (!text) {
        if (selectionActive || scrollDebounceTimer !== null || syncRafId !== null || isCurrentlyScrolling) {
            deactivateSelection(true);
        }
        return;
    }

    selectionActive = true;

    if (isScrolling) {
        Bridge.sendEvent('TEXT_SELECTION_CHANGED', {
            active: true,
            isScrolling: true,
            selectedText: text
        });
        return;
    }

    const range = sel.getRangeAt(0);
    const rect = range.getBoundingClientRect();
    const clientRects = typeof range.getClientRects === 'function' ? range.getClientRects() : [];
    const firstLine = clientRects.length > 0 ? clientRects[0] : rect;
    const lastLine = clientRects.length > 0 ? clientRects[clientRects.length - 1] : rect;
    const dpr = window.devicePixelRatio || 1;

    const anchor = extractQuoteAnchor(range, text);

    Bridge.sendEvent('TEXT_SELECTION_CHANGED', {
        active: true,
        isScrolling: false,
        selectedText: text,
        rect: {
            left: rect.left * dpr,
            top: rect.top * dpr,
            right: rect.right * dpr,
            bottom: rect.bottom * dpr,
            width: rect.width * dpr,
            height: rect.height * dpr,
            firstLineTop: firstLine.top * dpr,
            firstLineBottom: firstLine.bottom * dpr,
            lastLineTop: lastLine.top * dpr,
            lastLineBottom: lastLine.bottom * dpr,
        },
        anchor
    });
}

export function destroySelection(): void {
    if (activeCleanup) {
        activeCleanup();
    } else {
        clearSelection();
    }
}

export function initSelection(): () => void {
    destroySelection();
    if (typeof document === 'undefined') {
        return () => {};
    }

    const onSelectionChange = (): void => {
        if (isCurrentlyScrolling) {
            return;
        }
        syncSelectionCoordinates(false);
    };

    // 垂直滚动监听：边滑动边选词时淡出菜单，滚动暂停后立即刷新吸附
    const onScroll = (): void => {
        if (!selectionActive) return;

        if (!isCurrentlyScrolling) {
            isCurrentlyScrolling = true;
            syncSelectionCoordinates(true);
            if (!selectionActive) return;
        }

        if (scrollDebounceTimer !== null) {
            clearTimeout(scrollDebounceTimer);
            scrollDebounceTimer = null;
        }
        if (syncRafId !== null) {
            cancelFrame(syncRafId);
            syncRafId = null;
        }

        const epoch = selectionEpoch;
        scrollDebounceTimer = setTimeout(() => {
            scrollDebounceTimer = null;
            if (epoch !== selectionEpoch || !selectionActive) {
                isCurrentlyScrolling = false;
                return;
            }
            isCurrentlyScrolling = false;
            syncRafId = requestFrame(() => {
                syncRafId = null;
                if (epoch !== selectionEpoch || !selectionActive) return;
                syncSelectionCoordinates(false);
            });
        }, SCROLL_DEBOUNCE_MS);
    };

    const onTouchEnd = (): void => {
        if (!selectionActive || isCurrentlyScrolling) return;
        if (syncRafId !== null) {
            cancelFrame(syncRafId);
            syncRafId = null;
        }
        const epoch = selectionEpoch;
        syncRafId = requestFrame(() => {
            syncRafId = null;
            if (epoch !== selectionEpoch || !selectionActive || isCurrentlyScrolling) return;
            syncSelectionCoordinates(false);
        });
    };

    if (typeof document.addEventListener === 'function') {
        document.addEventListener('selectionchange', onSelectionChange);
        document.addEventListener('touchend', onTouchEnd, { passive: true });
    }
    if (typeof window !== 'undefined' && typeof window.addEventListener === 'function') {
        window.addEventListener('scroll', onScroll, { passive: true });
    }

    const cleanup = (): void => {
        if (activeCleanup !== cleanup) return;
        activeCleanup = null;
        if (typeof document !== 'undefined' && typeof document.removeEventListener === 'function') {
            document.removeEventListener('selectionchange', onSelectionChange);
            document.removeEventListener('touchend', onTouchEnd);
        }
        if (typeof window !== 'undefined' && typeof window.removeEventListener === 'function') {
            window.removeEventListener('scroll', onScroll);
        }
        clearSelection();
    };
    activeCleanup = cleanup;

    return cleanup;
}
