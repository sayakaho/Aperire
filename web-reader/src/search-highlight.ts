import { BLOCK_SELECTOR } from './utils';

export interface SearchHighlightTarget {
    query: string;
    activeChapterIndex: number;
    activeBlockIndex: number;
    activeOccurrenceInBlock: number;
    activeOccurrenceInChapter: number;
}

export interface SearchMatchAnchor {
    blockIndex: number;
    getClientRect: () => DOMRect | null;
}

export interface SearchHighlightResult {
    totalMatches: number;
    activeAnchor: SearchMatchAnchor | null;
}

interface TextSegment {
    node: Text;
    text: string;
}

export interface BlockTextModel {
    normalized: string;
    locateRange: (start: number, end: number) => Range | null;
}

interface FoundMatch {
    blockIndex: number;
    occurrenceInBlock: number;
    occurrenceInChapter: number;
    range: Range;
}

const HIGHLIGHT_HIT_NAME = 'mr-search-hit';
const HIGHLIGHT_ACTIVE_NAME = 'mr-search-active';
const MARK_CLASS = 'mr-search-hit';
const MARK_ACTIVE_CLASS = 'mr-search-hit-active';
const SKIP_TAGS = new Set(['SCRIPT', 'STYLE', 'RT', 'RP']);

export function supportsCustomHighlightApi(): boolean {
    return (
        typeof Highlight !== 'undefined' &&
        typeof CSS !== 'undefined' &&
        'highlights' in CSS &&
        CSS.highlights != null
    );
}

export function clearSearchHighlights(root?: ParentNode | null): void {
    if (supportsCustomHighlightApi()) {
        CSS.highlights.delete(HIGHLIGHT_HIT_NAME);
        CSS.highlights.delete(HIGHLIGHT_ACTIVE_NAME);
    }

    const scope = root ?? (typeof document !== 'undefined' ? document.body : null);
    if (!scope || typeof scope.querySelectorAll !== 'function') return;

    const marks = scope.querySelectorAll<HTMLElement>(`mark.${MARK_CLASS}`);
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

function collectBlockSegments(
    node: Node,
    rootBlock: HTMLElement,
    blockSet: Set<HTMLElement>,
    segments: TextSegment[]
): void {
    const childNodes = node.childNodes;
    for (let i = 0; i < childNodes.length; i++) {
        const child = childNodes[i];
        if (child.nodeType === 3) {
            const text = child.nodeValue;
            if (text && text.length > 0) {
                segments.push({ node: child as Text, text });
            }
            continue;
        }
        if (child.nodeType === 1) {
            const el = child as HTMLElement;
            if (SKIP_TAGS.has(el.tagName)) continue;
            if (el !== rootBlock && blockSet.has(el)) continue;
            collectBlockSegments(el, rootBlock, blockSet, segments);
        }
    }
}

export function buildBlockTextModel(block: HTMLElement, blockSet: Set<HTMLElement>): BlockTextModel | null {
    if (typeof document === 'undefined' || typeof document.createRange !== 'function') {
        return null;
    }

    const segments: TextSegment[] = [];
    collectBlockSegments(block, block, blockSet, segments);
    if (segments.length === 0) return null;

    let rawTotal = '';
    for (let i = 0; i < segments.length; i++) {
        rawTotal += segments[i].text;
    }
    if (!rawTotal) return null;

    const needsNormalization = /^\s|\s$|[\r\n\t]|\s{2,}/.test(rawTotal);
    if (!needsNormalization) {
        const offsets: number[] = new Array(segments.length);
        let acc = 0;
        for (let i = 0; i < segments.length; i++) {
            offsets[i] = acc;
            acc += segments[i].text.length;
        }
        const findPos = (offset: number, isEnd: boolean): { node: Text; offset: number } | null => {
            for (let i = 0; i < segments.length; i++) {
                const start = offsets[i];
                const len = segments[i].text.length;
                const match = isEnd ? offset <= start + len : offset < start + len;
                if (match || i === segments.length - 1) {
                    return { node: segments[i].node, offset: Math.max(0, Math.min(len, offset - start)) };
                }
            }
            return null;
        };
        return {
            normalized: rawTotal,
            locateRange: (start: number, end: number): Range | null => {
                const s = findPos(start, false);
                const e = findPos(end, true);
                if (!s || !e) return null;
                const range = document.createRange();
                range.setStart(s.node, s.offset);
                range.setEnd(e.node, e.offset);
                return range;
            }
        };
    }

    const chars: string[] = [];
    const startSeg: number[] = [];
    const startOff: number[] = [];
    const endSeg: number[] = [];
    const endOff: number[] = [];

    let hasContent = false;
    let pendingSpace = false;
    let pendingSeg = 0;
    let pendingOff = 0;

    for (let sIdx = 0; sIdx < segments.length; sIdx++) {
        const text = segments[sIdx].text;
        for (let oIdx = 0; oIdx < text.length; oIdx++) {
            const ch = text[oIdx];
            if (/\s/.test(ch)) {
                if (hasContent && !pendingSpace) {
                    pendingSpace = true;
                    pendingSeg = sIdx;
                    pendingOff = oIdx;
                }
                continue;
            }
            if (pendingSpace) {
                chars.push(' ');
                startSeg.push(pendingSeg);
                startOff.push(pendingOff);
                endSeg.push(sIdx);
                endOff.push(oIdx);
                pendingSpace = false;
            }
            hasContent = true;
            chars.push(ch);
            startSeg.push(sIdx);
            startOff.push(oIdx);
            endSeg.push(sIdx);
            endOff.push(oIdx + 1);
        }
    }

    if (chars.length === 0) return null;
    const normalized = chars.join('');

    return {
        normalized,
        locateRange: (start: number, end: number): Range | null => {
            if (start < 0 || end <= start || end > chars.length) return null;
            const sSeg = segments[startSeg[start]];
            const eSeg = segments[endSeg[end - 1]];
            if (!sSeg || !eSeg) return null;
            const range = document.createRange();
            range.setStart(sSeg.node, startOff[start]);
            range.setEnd(eSeg.node, endOff[end - 1]);
            return range;
        }
    };
}

export function getClientRectFromRange(range: Range): DOMRect | null {
    if (typeof range.getClientRects === 'function') {
        const rects = range.getClientRects();
        if (rects && rects.length > 0) {
            return rects[0];
        }
    }
    if (typeof range.getBoundingClientRect === 'function') {
        const rect = range.getBoundingClientRect();
        if (rect && (rect.width > 0 || rect.height > 0)) {
            return rect;
        }
    }
    return null;
}

function wrapRangeWithMarks(range: Range, isActive: boolean): HTMLElement | null {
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
        mark.className = isActive ? `${MARK_CLASS} ${MARK_ACTIVE_CLASS}` : MARK_CLASS;
        parent.replaceChild(mark, targetNode);
        mark.appendChild(targetNode);
        firstMark = mark;
    }
    return firstMark;
}

function selectActiveMatch(
    matches: FoundMatch[],
    chapterIndex: number,
    target: SearchHighlightTarget
): FoundMatch | null {
    if (matches.length === 0 || target.activeChapterIndex !== chapterIndex) {
        return null;
    }

    const byBlockAndOcc = matches.find(
        (m) => m.blockIndex === target.activeBlockIndex && m.occurrenceInBlock === target.activeOccurrenceInBlock
    );
    if (byBlockAndOcc) return byBlockAndOcc;

    if (target.activeOccurrenceInChapter >= 0) {
        const byChapterOcc = matches.find(
            (m) => m.occurrenceInChapter === target.activeOccurrenceInChapter
        );
        if (byChapterOcc) return byChapterOcc;
    }

    return matches.find((m) => m.blockIndex === target.activeBlockIndex) ?? null;
}

export function applySearchHighlightsToSection(
    section: HTMLElement | null | undefined,
    chapterIndex: number,
    target: SearchHighlightTarget | null | undefined
): SearchHighlightResult {
    clearSearchHighlights(section);

    if (!section || !target) {
        return { totalMatches: 0, activeAnchor: null };
    }

    const query = target.query.trim();
    if (!query || typeof section.querySelectorAll !== 'function') {
        return { totalMatches: 0, activeAnchor: null };
    }

    const blocks = Array.from(section.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
    if (blocks.length === 0) {
        return { totalMatches: 0, activeAnchor: null };
    }

    const blockSet = new Set(blocks);
    const lowerQuery = query.toLowerCase();
    const matches: FoundMatch[] = [];
    let occurrenceInChapter = 0;

    for (let blockIndex = 0; blockIndex < blocks.length; blockIndex++) {
        const model = buildBlockTextModel(blocks[blockIndex], blockSet);
        if (!model) continue;

        const lowerText = model.normalized.toLowerCase();
        let searchFrom = 0;
        let occurrenceInBlock = 0;

        while (searchFrom <= lowerText.length - lowerQuery.length) {
            const found = lowerText.indexOf(lowerQuery, searchFrom);
            if (found < 0) break;
            const range = model.locateRange(found, found + lowerQuery.length);
            if (range) {
                matches.push({
                    blockIndex,
                    occurrenceInBlock: occurrenceInBlock++,
                    occurrenceInChapter: occurrenceInChapter++,
                    range
                });
            }
            searchFrom = found + lowerQuery.length;
        }
    }

    if (matches.length === 0) {
        return { totalMatches: 0, activeAnchor: null };
    }

    const activeMatch = selectActiveMatch(matches, chapterIndex, target);

    if (supportsCustomHighlightApi()) {
        const otherRanges: Range[] = [];
        for (const m of matches) {
            if (m !== activeMatch) {
                otherRanges.push(m.range);
            }
        }
        if (otherRanges.length > 0) {
            CSS.highlights.set(HIGHLIGHT_HIT_NAME, new Highlight(...otherRanges));
        }
        if (activeMatch) {
            CSS.highlights.set(HIGHLIGHT_ACTIVE_NAME, new Highlight(activeMatch.range));
        }
        return {
            totalMatches: matches.length,
            activeAnchor: activeMatch
                ? {
                    blockIndex: activeMatch.blockIndex,
                    getClientRect: () => getClientRectFromRange(activeMatch.range)
                }
                : null
        };
    }

    let activeMark: HTMLElement | null = null;
    for (let i = matches.length - 1; i >= 0; i--) {
        const m = matches[i];
        const isActive = m === activeMatch;
        const mark = wrapRangeWithMarks(m.range, isActive);
        if (isActive && mark) {
            activeMark = mark;
        }
    }

    return {
        totalMatches: matches.length,
        activeAnchor: activeMatch
            ? {
                blockIndex: activeMatch.blockIndex,
                getClientRect: () => {
                    if (!activeMark) return null;
                    if (typeof activeMark.getClientRects === 'function') {
                        const rects = activeMark.getClientRects();
                        if (rects && rects.length > 0) return rects[0];
                    }
                    return activeMark.getBoundingClientRect();
                }
            }
            : null
    };
}
