import { supportsCustomHighlightApi } from '../search-highlight';

const READ_ZONE_REGISTRY_KEY = 'mr-read-zone';
const BOUNDARY_SCAN_PADDING_PX = 48;
const LINE_EDGE_TOLERANCE_PX = 2;
const LINEAR_SCAN_NODE_LIMIT = 64;
const SKIP_ANCESTOR_TAGS = new Set(['SCRIPT', 'STYLE', 'NOSCRIPT', 'RP']);

export interface LineInterval {
    readonly start: number;
    readonly end: number;
}

export interface ReadZoneDimParams {
    readonly section: HTMLElement | null;
    readonly direction: 'next' | 'prev';
    readonly baseOffset: number;
    readonly nextTarget: number;
    readonly currentOffset: number;
    readonly viewportWidth: number;
    readonly viewportExtent: number;
    readonly vertical: boolean;
}

const sectionTextNodesCache = new WeakMap<HTMLElement, Text[]>();

export function invalidateSectionTextNodesCache(section?: HTMLElement | null): void {
    if (section) sectionTextNodesCache.delete(section);
}

export function resolveLogicalSpan(
    rect: DOMRect,
    currentOffset: number,
    viewportWidth: number,
    vertical: boolean
): LineInterval {
    return vertical
        ? { start: currentOffset + (viewportWidth - rect.right), end: currentOffset + (viewportWidth - rect.left) }
        : { start: rect.top + currentOffset, end: rect.bottom + currentOffset };
}

export function mergeLineIntervals(rawIntervals: readonly LineInterval[]): LineInterval[] {
    if (rawIntervals.length === 0) return [];
    const sorted = rawIntervals
        .filter((item) => Number.isFinite(item.start) && Number.isFinite(item.end) && item.end > item.start)
        .sort((a, b) => a.start - b.start);
    if (sorted.length === 0) return [];

    const merged: { start: number; end: number }[] = [{ start: sorted[0].start, end: sorted[0].end }];
    for (let i = 1; i < sorted.length; i++) {
        const cur = sorted[i];
        const last = merged[merged.length - 1];
        if (cur.start < last.end - 1) {
            if (cur.end > last.end) last.end = cur.end;
        } else {
            merged.push({ start: cur.start, end: cur.end });
        }
    }
    return merged;
}

function collectSectionTextNodes(section: HTMLElement): Text[] {
    const cached = sectionTextNodesCache.get(section);
    if (cached) return cached;

    const result: Text[] = [];
    const stack: Node[] = [section];
    while (stack.length > 0) {
        const node = stack.pop()!;
        if (node.nodeType === 3) {
            const text = node.nodeValue;
            if (text && text.trim().length > 0) {
                result.push(node as Text);
            }
            continue;
        }
        if (node.nodeType === 1 && SKIP_ANCESTOR_TAGS.has((node as Element).tagName?.toUpperCase?.() ?? '')) {
            continue;
        }
        const children = node.childNodes;
        if (children && children.length > 0) {
            for (let i = children.length - 1; i >= 0; i--) {
                stack.push(children[i]);
            }
        }
    }
    sectionTextNodesCache.set(section, result);
    return result;
}

export function resolveInterLineCut(
    direction: 'next' | 'prev',
    boundary: number,
    intervals: readonly LineInterval[]
): number {
    if (intervals.length === 0) return boundary;

    if (direction === 'next') {
        let lastReadIdx = -1;
        for (let i = 0; i < intervals.length; i++) {
            if (intervals[i].end <= boundary + LINE_EDGE_TOLERANCE_PX) {
                lastReadIdx = i;
            } else {
                break;
            }
        }
        if (lastReadIdx < 0) return intervals[0].start - 1;
        const lastRead = intervals[lastReadIdx];
        const firstUnread = lastReadIdx + 1 < intervals.length ? intervals[lastReadIdx + 1] : null;
        return firstUnread ? (lastRead.end + firstUnread.start) / 2 : lastRead.end + 1;
    }

    let firstReadIdx = -1;
    for (let i = 0; i < intervals.length; i++) {
        if (intervals[i].start >= boundary - LINE_EDGE_TOLERANCE_PX) {
            firstReadIdx = i;
            break;
        }
    }
    if (firstReadIdx < 0) return intervals[intervals.length - 1].end + 1;
    const firstRead = intervals[firstReadIdx];
    const lastUnread = firstReadIdx > 0 ? intervals[firstReadIdx - 1] : null;
    return lastUnread ? (lastUnread.end + firstRead.start) / 2 : firstRead.start - 1;
}

function codePointLengthAt(text: string, index: number): number {
    const code = text.charCodeAt(index);
    if (code >= 0xd800 && code <= 0xdbff && index + 1 < text.length) {
        const next = text.charCodeAt(index + 1);
        if (next >= 0xdc00 && next <= 0xdfff) return 2;
    }
    return 1;
}

function measureNodeSpan(
    probe: Range,
    node: Text,
    currentOffset: number,
    viewportWidth: number,
    vertical: boolean,
    collectRects?: LineInterval[],
    scanStart?: number,
    scanEnd?: number
): LineInterval | null {
    probe.selectNodeContents(node);
    const rects = probe.getClientRects();
    if (!rects || rects.length === 0) return null;

    let nodeStart = Infinity;
    let nodeEnd = -Infinity;
    for (let i = 0; i < rects.length; i++) {
        const rect = rects[i];
        if (!rect || (rect.width <= 0 && rect.height <= 0)) continue;
        const span = resolveLogicalSpan(rect, currentOffset, viewportWidth, vertical);
        if (span.start < nodeStart) nodeStart = span.start;
        if (span.end > nodeEnd) nodeEnd = span.end;
        if (
            collectRects &&
            scanStart !== undefined &&
            scanEnd !== undefined &&
            span.end >= scanStart &&
            span.start <= scanEnd
        ) {
            collectRects.push(span);
        }
    }
    return Number.isFinite(nodeStart) && Number.isFinite(nodeEnd)
        ? { start: nodeStart, end: nodeEnd }
        : null;
}

function findLineSplitOffset(
    probe: Range,
    node: Text,
    direction: 'next' | 'prev',
    cutLogical: number,
    currentOffset: number,
    viewportWidth: number,
    vertical: boolean
): number {
    const text = node.nodeValue ?? '';
    const len = text.length;
    if (len === 0) return 0;

    const starts: number[] = [];
    for (let i = 0; i < len; ) {
        starts.push(i);
        i += codePointLengthAt(text, i);
    }

    const isReadChar = (posIdx: number): boolean | null => {
        const start = starts[posIdx];
        probe.setStart(node, start);
        probe.setEnd(node, start + codePointLengthAt(text, start));
        const rects = probe.getClientRects();
        if (!rects) return null;
        for (let i = 0; i < rects.length; i++) {
            const rect = rects[i];
            if (rect && (rect.width > 0 || rect.height > 0)) {
                const span = resolveLogicalSpan(rect, currentOffset, viewportWidth, vertical);
                const center = (span.start + span.end) / 2;
                return direction === 'next' ? center < cutLogical : center > cutLogical;
            }
        }
        return null;
    };

    const resolveNearbyRead = (posIdx: number): boolean | null => {
        const direct = isReadChar(posIdx);
        if (direct !== null) return direct;
        for (let delta = 1; delta <= 6; delta++) {
            if (posIdx - delta >= 0) {
                const left = isReadChar(posIdx - delta);
                if (left !== null) return left;
            }
            if (posIdx + delta < starts.length) {
                const right = isReadChar(posIdx + delta);
                if (right !== null) return right;
            }
        }
        return null;
    };

    let lo = 0;
    let hi = starts.length;
    const isNext = direction === 'next';
    while (lo < hi) {
        const mid = (lo + hi) >>> 1;
        const read = resolveNearbyRead(mid);
        if (isNext ? read === true : read !== true) {
            lo = mid + 1;
        } else {
            hi = mid;
        }
    }
    return lo >= starts.length ? len : starts[lo];
}

function locateScanStartIndex(
    probe: Range,
    textNodes: readonly Text[],
    scanStart: number,
    currentOffset: number,
    viewportWidth: number,
    vertical: boolean
): number {
    if (textNodes.length <= LINEAR_SCAN_NODE_LIMIT) return 0;

    let lo = 0;
    let hi = textNodes.length;
    while (lo < hi) {
        const mid = (lo + hi) >>> 1;
        const span = measureNodeSpan(probe, textNodes[mid], currentOffset, viewportWidth, vertical);
        if (span && span.end < scanStart) {
            lo = mid + 1;
        } else {
            hi = mid;
        }
    }
    return Math.max(0, lo - 8);
}

/**
 * Applies a document-bound, line-atomic read-zone dim using a single monotonic Range
 * covering the entire read side of the chapter (`[start..cut]` on next, `[cut..end]` on prev).
 */
export class ReadZoneDimmer {
    private active = false;
    private lastOffset = 0;

    isActive(): boolean {
        return this.active;
    }

    getLastOffset(): number {
        return this.lastOffset;
    }

    syncOffset(offset: number): void {
        if (this.active) this.lastOffset = offset;
    }

    clear(): void {
        this.active = false;
        if (supportsCustomHighlightApi()) {
            CSS.highlights.delete(READ_ZONE_REGISTRY_KEY);
        }
    }

    apply(params: ReadZoneDimParams): boolean {
        const { section, direction, baseOffset, currentOffset, viewportWidth, viewportExtent, vertical } = params;

        if (
            !section ||
            !supportsCustomHighlightApi() ||
            typeof document === 'undefined' ||
            typeof document.createRange !== 'function'
        ) {
            this.clear();
            return false;
        }

        const textNodes = collectSectionTextNodes(section);
        if (textNodes.length === 0) {
            this.clear();
            return false;
        }

        const probe = document.createRange();
        if (!probe || typeof probe.selectNodeContents !== 'function' || typeof probe.getClientRects !== 'function') {
            this.clear();
            return false;
        }

        const boundary = direction === 'next' ? baseOffset + viewportExtent : baseOffset;
        const scanStart = boundary - BOUNDARY_SCAN_PADDING_PX;
        const scanEnd = boundary + BOUNDARY_SCAN_PADDING_PX;

        const startIdx = locateScanStartIndex(probe, textNodes, scanStart, currentOffset, viewportWidth, vertical);
        const nearNodes: Array<{ node: Text; span: LineInterval }> = [];
        const boundaryRects: LineInterval[] = [];
        let lastBeforeScanIdx = startIdx > 0 ? startIdx - 1 : -1;
        let firstAfterScanIdx = -1;
        let consecutivePastScanEnd = 0;

        for (let i = startIdx; i < textNodes.length; i++) {
            const node = textNodes[i];
            const span = measureNodeSpan(
                probe, node, currentOffset, viewportWidth, vertical, boundaryRects, scanStart, scanEnd
            );
            if (!span) continue;

            if (span.end < scanStart) {
                lastBeforeScanIdx = i;
                consecutivePastScanEnd = 0;
                continue;
            }
            if (span.start > scanEnd) {
                if (firstAfterScanIdx < 0) firstAfterScanIdx = i;
                if (++consecutivePastScanEnd >= 4) break;
                continue;
            }

            consecutivePastScanEnd = 0;
            nearNodes.push({ node, span });
        }

        const cutLogical = resolveInterLineCut(direction, boundary, mergeLineIntervals(boundaryRects));
        const range = document.createRange();

        if (direction === 'next') {
            let endNode: Text | null = null;
            let endOffset = 0;

            for (let i = 0; i < nearNodes.length; i++) {
                const { node, span } = nearNodes[i];
                const len = node.nodeValue?.length ?? 0;
                if (len === 0 || span.start >= cutLogical) continue;

                if (span.end <= cutLogical) {
                    endNode = node;
                    endOffset = len;
                } else {
                    const splitOffset = findLineSplitOffset(
                        probe, node, 'next', cutLogical, currentOffset, viewportWidth, vertical
                    );
                    if (splitOffset > 0) {
                        endNode = node;
                        endOffset = splitOffset;
                    }
                }
            }

            if (!endNode && lastBeforeScanIdx >= 0) {
                endNode = textNodes[lastBeforeScanIdx];
                endOffset = endNode.nodeValue?.length ?? 0;
            }
            if (!endNode || endOffset <= 0) {
                this.clear();
                return false;
            }
            range.setStart(textNodes[0], 0);
            range.setEnd(endNode, endOffset);
        } else {
            let startNode: Text | null = null;
            let startOffset = 0;

            for (let i = 0; i < nearNodes.length; i++) {
                const { node, span } = nearNodes[i];
                const len = node.nodeValue?.length ?? 0;
                if (len === 0 || span.end <= cutLogical) continue;

                if (span.start >= cutLogical) {
                    startNode = node;
                    startOffset = 0;
                    break;
                }
                const splitOffset = findLineSplitOffset(
                    probe, node, 'prev', cutLogical, currentOffset, viewportWidth, vertical
                );
                if (splitOffset < len) {
                    startNode = node;
                    startOffset = splitOffset;
                    break;
                }
            }

            if (!startNode && firstAfterScanIdx >= 0) {
                startNode = textNodes[firstAfterScanIdx];
                startOffset = 0;
            }
            const lastNode = textNodes[textNodes.length - 1];
            const lastLen = lastNode.nodeValue?.length ?? 0;
            if (!startNode || lastLen <= 0) {
                this.clear();
                return false;
            }
            range.setStart(startNode, startOffset);
            range.setEnd(lastNode, lastLen);
        }

        const layer = new Highlight(range);
        layer.priority = -1;
        CSS.highlights.set(READ_ZONE_REGISTRY_KEY, layer);
        this.active = true;
        this.lastOffset = currentOffset;
        return true;
    }
}
