import { BLOCK_SELECTOR, getElementFirstRect } from './utils';
import {
    buildBlockTextModel,
    clearMarkElements,
    supportsCustomHighlightApi,
    wrapRangeWithMarkClass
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
    clearMarkElements(TTS_MARK_CLASS, root);
}

export function applyTtsHighlightToSection(
    section: HTMLElement | null | undefined,
    chapterIndex: number,
    target: TtsHighlightTarget | null | undefined
): TtsHighlightAnchor | null {
    clearTtsHighlight(section);

    if (
        !section ||
        !target ||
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
    const model = buildBlockTextModel(blocks[target.blockIndex], blockSet);
    if (!model || model.normalized.length === 0) return null;

    const start = Math.max(0, Math.min(target.startOffset, model.normalized.length - 1));
    const end = Math.max(start + 1, Math.min(target.endOffset, model.normalized.length));
    const range = model.locateRange(start, end);
    if (!range) return null;

    if (supportsCustomHighlightApi()) {
        CSS.highlights.set(TTS_HIGHLIGHT_NAME, new Highlight(range));
        return {
            blockIndex: target.blockIndex,
            getClientRect: () => getElementFirstRect(range)
        };
    }

    const mark = wrapRangeWithMarkClass(range, TTS_MARK_CLASS);
    if (!mark) return null;
    return {
        blockIndex: target.blockIndex,
        getClientRect: () => getElementFirstRect(mark)
    };
}
