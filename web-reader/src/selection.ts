import { Bridge } from './bridge';
import { BLOCK_SELECTOR } from './utils';

let selectionActive = false;
let lastSelectedText = '';
let scrollDebounceTimer: ReturnType<typeof setTimeout> | null = null;
let isCurrentlyScrolling = false;

export function isSelectionActive(): boolean {
    return selectionActive;
}

export function clearSelection(): void {
    if (typeof window === 'undefined') return;
    const sel = window.getSelection();
    if (sel && !sel.isCollapsed) {
        sel.removeAllRanges();
    }
    if (selectionActive) {
        selectionActive = false;
        lastSelectedText = '';
        isCurrentlyScrolling = false;
        if (scrollDebounceTimer !== null) {
            clearTimeout(scrollDebounceTimer);
            scrollDebounceTimer = null;
        }
        Bridge.sendEvent('TEXT_SELECTION_CHANGED', { active: false });
    }
}

function findBlockIndex(node: Node | null): { blockIndex: number; blockElement: HTMLElement | null } {
    if (!node) return { blockIndex: 0, blockElement: null };
    const el = node instanceof Element ? node : node.parentElement;
    if (!el) return { blockIndex: 0, blockElement: null };

    const block = el.closest<HTMLElement>(BLOCK_SELECTOR);
    if (!block) return { blockIndex: 0, blockElement: null };

    const section = block.closest('section.mr-chapter') || document.body;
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
    if (typeof window === 'undefined') return;
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed || sel.rangeCount === 0) {
        if (selectionActive) {
            selectionActive = false;
            lastSelectedText = '';
            Bridge.sendEvent('TEXT_SELECTION_CHANGED', { active: false });
        }
        return;
    }

    const text = sel.toString().trim();
    if (!text) {
        if (selectionActive) {
            selectionActive = false;
            lastSelectedText = '';
            Bridge.sendEvent('TEXT_SELECTION_CHANGED', { active: false });
        }
        return;
    }

    selectionActive = true;
    lastSelectedText = text;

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
    const clientRects = range.getClientRects();
    const firstLine = clientRects.length > 0 ? clientRects[0] : rect;
    const lastLine = clientRects.length > 0 ? clientRects[clientRects.length - 1] : rect;
    const dpr = (typeof window !== 'undefined' && window.devicePixelRatio) ? window.devicePixelRatio : 1;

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

export function initSelection(): void {
    if (typeof document === 'undefined') return;

    document.addEventListener('selectionchange', () => {
        syncSelectionCoordinates(false);
    });

    // 垂直滚动监听：边滑动边选词时淡出菜单，滚动暂停后立即刷新吸附
    window.addEventListener('scroll', () => {
        if (!selectionActive) return;

        if (!isCurrentlyScrolling) {
            isCurrentlyScrolling = true;
            syncSelectionCoordinates(true);
        }

        if (scrollDebounceTimer !== null) {
            clearTimeout(scrollDebounceTimer);
        }

        scrollDebounceTimer = setTimeout(() => {
            isCurrentlyScrolling = false;
            syncSelectionCoordinates(false);
        }, 100);
    }, { passive: true });

    document.addEventListener('touchend', () => {
        if (selectionActive) {
            requestAnimationFrame(() => {
                syncSelectionCoordinates(false);
            });
        }
    }, { passive: true });
}
