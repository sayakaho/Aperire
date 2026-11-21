import { BLOCK_SELECTOR } from './utils';
import {
    buildBlockTextModel,
    getClientRectFromRange,
    supportsCustomHighlightApi
} from './search-highlight';

export interface TtsHighlightTarget {
    chapterIndex: number;
    blockIndex: number;
    startOffset: number;
    endOffset: number;
    autoScroll: boolean;
}

export interface TtsHighlightAnchor {
    blockIndex: number;
    getClientRect: () => DOMRect | null;
}

const TTS_HIGHLIGHT_NAME = 'mr-tts-active';
const TTS_MARK_CLASS = 'mr-tts-active';

export function clearTtsHighlight(root?: ParentNode | null): void {
    if (supportsCustomHighlightApi()) {
        CSS.highlights.delete(TTS_HIGHLIGHT_NAME);
    }

    const scope = root ?? (typeof document !== 'undefined' ? document.body : null);
    if (!scope || typeof scope.querySelectorAll !== 'function') return;

    const marks = scope.querySelectorAll<HTMLElement>(`mark.${TTS_MARK_CLASS}`);
    if (marks.length === 0) return;

    const parentsToNormalize = new Set<Node>();
    for (let i = 0; i < marks.length; i++) {
        const mark = marks[i];
        const parent = mark.parentNode;
        if (!parent) continue;
        while (mark.firstChild) {
            parent.insertBefore(mark.firstChild, mark);
        }
        parent.removeChild(mark);
        parentsToNormalize.add(parent);
    }
    parentsToNormalize.forEach((parent) => {
        if (typeof (parent as Element).normalize === 'function') {
            parent.normalize();
        }
    });
}

function wrapRangeWithTtsMarks(range: Range): HTMLElement | null {
    if (typeof document === 'undefined' || typeof document.createTreeWalker !== 'function') return null;

    const slices: Array<{ node: Text; start: number; end: number }> = [];
    const root = range.commonAncestorContainer;

    if (root.nodeType === 3) {
        slices.push({
            node: root as Text,
            start: range.startOffset,
            end: range.endOffset
        });
    } else {
        const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
        let current = walker.nextNode() as Text | null;
        while (current) {
            const len = current.nodeValue?.length ?? 0;
            if (len > 0 && range.intersectsNode(current)) {
                const start = current === range.startContainer ? range.startOffset : 0;
                const end = current === range.endContainer ? range.endOffset : len;
                if (end > start) {
                    slices.push({ node: current, start, end });
                }
            }
            current = walker.nextNode() as Text | null;
        }
    }

    let firstMark: HTMLElement | null = null;
    for (let i = slices.length - 1; i >= 0; i--) {
        const slice = slices[i];
        const parent = slice.node.parentNode;
        if (!parent) continue;
        let targetNode = slice.node;
        if (slice.end < (targetNode.nodeValue?.length ?? 0)) {
            targetNode.splitText(slice.end);
        }
        if (slice.start > 0) {
            targetNode = targetNode.splitText(slice.start);
        }
        const mark = document.createElement('mark');
        mark.className = TTS_MARK_CLASS;
        parent.replaceChild(mark, targetNode);
        mark.appendChild(targetNode);
        firstMark = mark;
    }
    return firstMark;
}

export function applyTtsHighlightToSection(
    section: HTMLElement | null | undefined,
    chapterIndex: number,
    target: TtsHighlightTarget | null | undefined
): TtsHighlightAnchor | null {
    clearTtsHighlight(section);

    if (!section || !target) return null;
    if (
        target.chapterIndex !== chapterIndex ||
        target.blockIndex < 0 ||
        target.endOffset <= target.startOffset ||
        typeof section.querySelectorAll !== 'function'
    ) {
        return null;
    }

    const blocks = Array.from(section.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
    if (target.blockIndex >= blocks.length) return null;

    const blockSet = new Set(blocks);
    const block = blocks[target.blockIndex];
    const model = buildBlockTextModel(block, blockSet);
    if (!model || model.normalized.length === 0) return null;

    const start = Math.max(0, Math.min(target.startOffset, model.normalized.length - 1));
    const end = Math.max(start + 1, Math.min(target.endOffset, model.normalized.length));
    const range = model.locateRange(start, end);
    if (!range) return null;

    if (supportsCustomHighlightApi()) {
        CSS.highlights.set(TTS_HIGHLIGHT_NAME, new Highlight(range));
        return {
            blockIndex: target.blockIndex,
            getClientRect: () => getClientRectFromRange(range)
        };
    }

    const mark = wrapRangeWithTtsMarks(range);
    if (!mark) return null;
    return {
        blockIndex: target.blockIndex,
        getClientRect: () => {
            if (typeof mark.getClientRects === 'function') {
                const rects = mark.getClientRects();
                if (rects && rects.length > 0) return rects[0];
            }
            return mark.getBoundingClientRect();
        }
    };
}
