import type {
    StageEntry,
    LayoutEngine,
    TurnPageContext,
    LayoutEngineCallbacks,
    LayoutMetrics
} from './types';
import type { SearchMatchAnchor } from '../search-highlight';
import { JUMP_TO_END_SENTINEL, LAYOUT_MANAGED_CLASSES } from '../types';
import { SpringPhysicsTokens, cancelActiveAnimations } from '../motion';
import {
    DEFAULT_SCROLL_STEP_FRACTION,
    MAX_SCROLL_STEP_FRACTION,
    MIN_SCROLL_STEP_FRACTION,
    isVerticalWriting
} from '../store';
import {
    syncBodyClasses,
    resolveChapterIndexFromSection,
    findFirstVisibleBlock,
    findImageElementByPath,
    extractBlockSnippet,
    getScrollY,
    getRtlScrollOffset,
    getViewportWidth,
    getViewportHeight,
    BLOCK_SELECTOR,
    type VisibleBlock
} from '../utils';
import { unwrapMultiImagePages } from './multi-image';

const SCROLL_GUIDE_ELEMENT_ID = 'mr-scroll-guide';
const SCROLL_GUIDE_DURATION_MS = 1300;
const SCROLL_GUIDE_REDUCED_DURATION_MS = 700;
const SCROLL_GUIDE_PEAK_OPACITY = 0.36;
const SCROLL_GUIDE_EDGE_MARGIN_PX = 4;
const LINE_BLOCK_SCAN_PADDING_PX = 36;
const MAX_LINE_SNAP_PX = 120;
const LINE_CUSHION_MAX_PX = 4;
const NON_TEXT_BLOCK_TAGS = new Set(['IMG', 'SVG', 'VIDEO', 'CANVAS', 'HR']);

export interface LineInterval {
    readonly start: number;
    readonly end: number;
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

export function alignOffsetWithLineIntervals(
    rawTarget: number,
    direction: 'next' | 'prev',
    baseOffset: number,
    rawStep: number,
    viewportExtent: number,
    intervals: readonly LineInterval[]
): number {
    if (intervals.length === 0) return rawTarget;

    const maxSnap = Math.min(MAX_LINE_SNAP_PX, Math.floor(viewportExtent * 0.25));
    const minProgress = Math.max(40, Math.round(rawStep * 0.5));
    const hitIndex = intervals.findIndex((item) => item.start < rawTarget && rawTarget < item.end);
    if (hitIndex < 0) return rawTarget;

    const hit = intervals[hitIndex];
    if (hit.end - hit.start > maxSnap) return rawTarget;

    if (direction === 'next') {
        const prevEnd = hitIndex > 0 ? intervals[hitIndex - 1].end : -Infinity;
        const cushion = hitIndex > 0
            ? Math.min(LINE_CUSHION_MAX_PX, Math.floor(Math.max(0, hit.start - prevEnd) / 2))
            : 2;
        const candidate = Math.max(0, Math.floor(hit.start) - cushion);
        if (
            candidate <= rawTarget &&
            rawTarget - candidate <= maxSnap &&
            candidate - baseOffset >= minProgress
        ) {
            return candidate;
        }
        return rawTarget;
    }

    const nextStart = hitIndex + 1 < intervals.length ? intervals[hitIndex + 1].start : Infinity;
    const cushion = hitIndex + 1 < intervals.length
        ? Math.min(LINE_CUSHION_MAX_PX, Math.floor(Math.max(0, nextStart - hit.end) / 2))
        : 2;
    const candidate = Math.ceil(hit.end) + cushion;
    if (
        candidate >= rawTarget &&
        candidate - rawTarget <= maxSnap &&
        baseOffset - candidate >= minProgress
    ) {
        return candidate;
    }
    return rawTarget;
}

export function alignGuideAnchorWithLineIntervals(
    rawAnchor: number,
    direction: 'next' | 'prev',
    viewportExtent: number,
    intervals: readonly LineInterval[]
): number {
    if (intervals.length === 0) return rawAnchor;

    const maxSnap = Math.min(MAX_LINE_SNAP_PX, Math.floor(viewportExtent * 0.25));
    const hitIndex = intervals.findIndex((item) => item.start < rawAnchor && rawAnchor < item.end);
    if (hitIndex < 0) return rawAnchor;

    const hit = intervals[hitIndex];
    if (hit.end - hit.start > maxSnap) return rawAnchor;

    if (direction === 'next') {
        const prevEnd = hitIndex > 0 ? intervals[hitIndex - 1].end : -Infinity;
        const cushion = hitIndex > 0
            ? Math.min(LINE_CUSHION_MAX_PX, Math.floor(Math.max(0, hit.start - prevEnd) / 2))
            : 2;
        return Math.max(0, Math.floor(hit.start) - cushion);
    }

    const nextStart = hitIndex + 1 < intervals.length ? intervals[hitIndex + 1].start : Infinity;
    const cushion = hitIndex + 1 < intervals.length
        ? Math.min(LINE_CUSHION_MAX_PX, Math.floor(Math.max(0, nextStart - hit.end) / 2))
        : 2;
    return Math.ceil(hit.end) + cushion;
}

function resolveLogicalSpanFromRect(
    rect: DOMRect,
    currentOffset: number,
    viewportWidth: number,
    vertical: boolean
): LineInterval {
    if (vertical) {
        return {
            start: currentOffset + (viewportWidth - rect.right),
            end: currentOffset + (viewportWidth - rect.left),
        };
    }
    return {
        start: rect.top + currentOffset,
        end: rect.bottom + currentOffset,
    };
}

function collectTextNodes(root: Node): Node[] {
    const result: Node[] = [];
    const stack: Node[] = [root];
    while (stack.length > 0) {
        const node = stack.pop()!;
        if (node.nodeType === 3) {
            if (node.nodeValue && node.nodeValue.trim().length > 0) {
                result.push(node);
            }
            continue;
        }
        const children = node.childNodes;
        if (children && children.length > 0) {
            for (let i = children.length - 1; i >= 0; i--) {
                stack.push(children[i]);
            }
        }
    }
    return result;
}

function collectLineIntervalsNearOffset(
    blocks: readonly HTMLElement[],
    fallbackSection: HTMLElement | null,
    targetLogical: number,
    currentOffset: number,
    viewportWidth: number,
    vertical: boolean
): LineInterval[] {
    if (typeof document === 'undefined' || typeof document.createRange !== 'function') {
        return [];
    }

    const sourceBlocks: readonly HTMLElement[] = blocks.length > 0
        ? blocks
        : (fallbackSection ? [fallbackSection] : []);
    if (sourceBlocks.length === 0) return [];

    const candidates: HTMLElement[] = [];
    for (let i = 0; i < sourceBlocks.length; i++) {
        const block = sourceBlocks[i];
        if (!block || typeof block.getBoundingClientRect !== 'function') continue;
        if (NON_TEXT_BLOCK_TAGS.has(block.tagName?.toUpperCase?.() ?? '')) continue;
        const rect = block.getBoundingClientRect();
        if (!rect || (rect.width <= 0 && rect.height <= 0)) continue;
        const span = resolveLogicalSpanFromRect(rect, currentOffset, viewportWidth, vertical);
        if (
            span.end >= targetLogical - LINE_BLOCK_SCAN_PADDING_PX &&
            span.start <= targetLogical + LINE_BLOCK_SCAN_PADDING_PX
        ) {
            candidates.push(block);
        }
    }
    if (candidates.length === 0) return [];

    const leafCandidates = candidates.filter((block, idx) => {
        if (typeof block.contains !== 'function') return true;
        for (let j = 0; j < candidates.length; j++) {
            if (j !== idx && block.contains(candidates[j])) return false;
        }
        return true;
    });

    const range = document.createRange();
    if (!range || typeof range.selectNodeContents !== 'function' || typeof range.getClientRects !== 'function') {
        return [];
    }

    const rawIntervals: LineInterval[] = [];
    for (let i = 0; i < leafCandidates.length; i++) {
        const textNodes = collectTextNodes(leafCandidates[i]);
        for (let j = 0; j < textNodes.length; j++) {
            range.selectNodeContents(textNodes[j]);
            const rects = range.getClientRects();
            if (!rects) continue;
            for (let k = 0; k < rects.length; k++) {
                const rect = rects[k];
                if (!rect || rect.width <= 0 || rect.height <= 0) continue;
                rawIntervals.push(resolveLogicalSpanFromRect(rect, currentOffset, viewportWidth, vertical));
            }
        }
    }
    return mergeLineIntervals(rawIntervals);
}

function prefersReducedMotion(): boolean {
    return typeof window !== 'undefined' &&
        typeof window.matchMedia === 'function' &&
        window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

function resolveScrollStepPx(viewportExtent: number, fraction: number): number {
    const safeFraction = Number.isFinite(fraction)
        ? Math.min(MAX_SCROLL_STEP_FRACTION, Math.max(MIN_SCROLL_STEP_FRACTION, fraction))
        : DEFAULT_SCROLL_STEP_FRACTION;
    return Math.max(150, Math.round(viewportExtent * safeFraction));
}

export function computeScrollPagination(
    currentOffset: number,
    totalExtent: number,
    viewportExtent: number
): { percent: number; currentPage: number; totalPages: number } {
    const safeViewport = Math.max(1, viewportExtent);
    const maxScroll = Math.max(0, totalExtent - safeViewport);
    const clamped = Math.min(maxScroll, Math.max(0, Number.isFinite(currentOffset) ? currentOffset : 0));
    const percent = maxScroll > 2 ? Math.min(1.0, Math.max(0.0, clamped / maxScroll)) : 0.0;

    const totalPages = Math.max(1, Math.ceil((totalExtent - 2) / safeViewport));
    const currentPage = totalPages <= 1
        ? 1
        : Math.min(totalPages, Math.max(1, Math.round(percent * (totalPages - 1)) + 1));

    return { percent, currentPage, totalPages };
}

export function findTopVisibleBlock(
    containerOrBlocks: HTMLElement | readonly HTMLElement[],
    vertical: boolean = isVerticalWriting(),
    viewportWidth: number = getViewportWidth()
): VisibleBlock | null {
    return findFirstVisibleBlock(
        containerOrBlocks,
        vertical ? (rect) => rect.left < viewportWidth - 120 : (rect) => rect.bottom > 120
    );
}

/**
 * ScrollLayout - 双轴单章连续滚动引擎
 * - 横排 (horizontal-tb)：沿 Y 轴上下滚动
 * - 竖排 (vertical-rl)：沿 X 轴 RTL 从右向左滚动（内部统一映射为非负逻辑位移 `[0, maxScroll]`）
 */
export class ScrollLayout implements LayoutEngine {
    private callbacks?: LayoutEngineCallbacks;
    private virtualTargetOffset: number | null = null;
    private currentVelocity = 0;
    private scrollRafId = 0;
    private cachedBlocks: HTMLElement[] = [];
    private currentSection: HTMLElement | null = null;
    private blocksSection: HTMLElement | null = null;
    private lastVisibleBlockIndex = 0;
    private cachedSnippetSection: HTMLElement | null = null;
    private cachedSnippetBlockIndex = -1;
    private cachedSnippet = '';
    private guideAnchorLogical: number | null = null;
    private guideVertical = false;
    private guideGeneration = 0;

    private isDirty = true;
    private metrics: LayoutMetrics = {
        viewportWidth: 1,
        viewportHeight: 1,
        totalExtent: 1,
        maxScroll: 0,
        totalPages: 1,
        step: 1
    };

    private readLogicalOffset(): number {
        return isVerticalWriting() ? getRtlScrollOffset() : getScrollY();
    }

    private scrollToLogicalOffsetInstant(offset: number): void {
        if (isVerticalWriting()) {
            window.scrollTo({ left: offset === 0 ? 0 : -offset, top: 0, behavior: 'instant' });
        } else {
            window.scrollTo({ top: offset, behavior: 'instant' });
        }
    }

    private scrollToLogicalOffsetFrame(offset: number): void {
        if (isVerticalWriting()) {
            window.scrollTo(offset === 0 ? 0 : -offset, 0);
        } else {
            window.scrollTo(0, offset);
        }
        this.positionScrollGuide(offset);
    }

    private getScrollGuideElement(createIfMissing: boolean): HTMLElement | null {
        if (typeof document === 'undefined' || typeof document.getElementById !== 'function') return null;
        let el = document.getElementById(SCROLL_GUIDE_ELEMENT_ID);
        if (!el && createIfMissing && typeof document.createElement === 'function' && document.body?.appendChild) {
            el = document.createElement('div');
            el.id = SCROLL_GUIDE_ELEMENT_ID;
            document.body.appendChild(el);
        }
        return el;
    }

    private positionScrollGuide(currentOffset: number): void {
        if (this.guideAnchorLogical === null) return;
        const el = this.getScrollGuideElement(false);
        if (!el || !el.style) return;
        if (this.guideVertical) {
            const vw = this.metrics.viewportWidth > 1 ? this.metrics.viewportWidth : getViewportWidth();
            const x = Math.round(vw - (this.guideAnchorLogical - currentOffset)) - 1;
            el.style.transform = `translate3d(${x}px, 0, 0)`;
        } else {
            const y = Math.round(this.guideAnchorLogical - currentOffset) - 1;
            el.style.transform = `translate3d(0, ${y}px, 0)`;
        }
    }

    private showScrollGuide(anchorLogical: number, currentOffset: number, vertical: boolean): void {
        const el = this.getScrollGuideElement(true);
        if (!el || !el.style) return;

        const gen = ++this.guideGeneration;
        this.guideAnchorLogical = anchorLogical;
        this.guideVertical = vertical;

        cancelActiveAnimations(el);
        el.setAttribute?.('data-orientation', vertical ? 'vertical' : 'horizontal');
        this.positionScrollGuide(currentOffset);

        if (typeof el.animate !== 'function') {
            el.style.opacity = String(SCROLL_GUIDE_PEAK_OPACITY);
            return;
        }

        const duration = prefersReducedMotion() ? SCROLL_GUIDE_REDUCED_DURATION_MS : SCROLL_GUIDE_DURATION_MS;
        const anim = el.animate(
            [
                { opacity: SCROLL_GUIDE_PEAK_OPACITY, offset: 0 },
                { opacity: SCROLL_GUIDE_PEAK_OPACITY, offset: 0.58 },
                { opacity: 0, offset: 1 }
            ],
            {
                duration,
                easing: 'cubic-bezier(0.2, 0.0, 0.0, 1.0)',
                fill: 'none',
            }
        );

        anim.finished
            .then(() => {
                if (this.guideGeneration !== gen) return;
                this.guideAnchorLogical = null;
                el.style.opacity = '0';
                el.style.transform = 'translate3d(-9999px, -9999px, 0)';
            })
            .catch(() => {
                // Aborted by clearScrollGuide or a subsequent turn
            });
    }

    clearScrollGuide(): void {
        this.guideGeneration += 1;
        this.guideAnchorLogical = null;
        const el = this.getScrollGuideElement(false);
        if (!el) return;
        cancelActiveAnimations(el);
        if (el.style) {
            el.style.opacity = '0';
            el.style.transform = 'translate3d(-9999px, -9999px, 0)';
        }
    }

    private resolveRectLogicalOffset(rect: DOMRect, currentOffset: number, viewportWidth: number): number {
        return isVerticalWriting()
            ? currentOffset + (viewportWidth - rect.right)
            : rect.top + currentOffset;
    }

    private resolveSnippet(section: HTMLElement | null, blockIndex: number): string {
        if (this.cachedSnippetSection === section && this.cachedSnippetBlockIndex === blockIndex) {
            return this.cachedSnippet;
        }
        const snippet = extractBlockSnippet(
            this.cachedBlocks.length > 0 ? this.cachedBlocks : section,
            blockIndex,
            72,
            section
        );
        this.cachedSnippetSection = section;
        this.cachedSnippetBlockIndex = blockIndex;
        this.cachedSnippet = snippet;
        return snippet;
    }

    stopScroll(): void {
        this.stopSmoothScroll();
        this.clearScrollGuide();
    }

    destroy(): void {
        this.stopSmoothScroll();
        this.clearScrollGuide();
        this.cachedBlocks = [];
        this.currentSection = null;
        this.blocksSection = null;
        this.cachedSnippetSection = null;
        this.cachedSnippetBlockIndex = -1;
        this.cachedSnippet = '';
    }

    isScrolling(): boolean {
        return this.scrollRafId !== 0;
    }

    private stopSmoothScroll(): void {
        if (this.scrollRafId) {
            cancelAnimationFrame(this.scrollRafId);
            this.scrollRafId = 0;
        }
        this.virtualTargetOffset = null;
        this.currentVelocity = 0;
    }

    private triggerSmoothScroll(targetOffset: number): void {
        const { maxScroll } = this.getMetrics();
        const clampedTarget = Math.max(0, Math.min(maxScroll, Math.round(targetOffset)));
        this.virtualTargetOffset = clampedTarget;

        if (this.scrollRafId) return;

        const nowInitial = this.readLogicalOffset();
        if (Math.abs(clampedTarget - nowInitial) < SpringPhysicsTokens.RestDistanceThreshold) {
            this.scrollToLogicalOffsetFrame(clampedTarget);
            this.stopSmoothScroll();
            return;
        }

        const getNow = () => (typeof performance !== 'undefined' && typeof performance.now === 'function')
            ? performance.now()
            : Date.now();
        let lastTime = getNow();
        let lastOffset = nowInitial;
        let stagnantFrames = 0;

        const tick = (now: number) => {
            if (this.virtualTargetOffset === null) {
                this.stopSmoothScroll();
                return;
            }

            const currentNow = typeof now === 'number' && Number.isFinite(now) ? now : getNow();
            const rawDt = (currentNow - lastTime) / 1000;
            const dt = Math.min(0.064, Math.max(0.001, Number.isFinite(rawDt) && rawDt > 0 ? rawDt : 0.016));
            lastTime = currentNow;

            const nowOffset = this.readLogicalOffset();
            const target = this.virtualTargetOffset;
            const dist = target - nowOffset;
            const absDist = Math.abs(dist);
            const absVel = Math.abs(this.currentVelocity);
            const { maxScroll: currentMaxScroll } = this.getMetrics();

            const isAtStartBoundary = nowOffset <= 0 && dist <= 0;
            const isAtEndBoundary = nowOffset >= currentMaxScroll && dist >= 0;
            if (isAtStartBoundary || isAtEndBoundary) {
                this.scrollToLogicalOffsetFrame(isAtStartBoundary ? 0 : currentMaxScroll);
                this.stopSmoothScroll();
                return;
            }

            if (
                (absDist < SpringPhysicsTokens.RestDistanceThreshold && absVel < SpringPhysicsTokens.RestVelocityThreshold) ||
                (absDist < 2.0 && absVel < 5.0)
            ) {
                this.scrollToLogicalOffsetFrame(target);
                this.stopSmoothScroll();
                return;
            }

            const delta = Math.abs(nowOffset - lastOffset);
            lastOffset = nowOffset;
            if (delta < 0.5) {
                stagnantFrames++;
                if (stagnantFrames >= 2 && (absDist < 5.0 || absVel < SpringPhysicsTokens.RestVelocityThreshold)) {
                    this.scrollToLogicalOffsetFrame(target);
                    this.stopSmoothScroll();
                    return;
                }
                if (stagnantFrames >= 4) {
                    this.stopSmoothScroll();
                    return;
                }
            } else {
                stagnantFrames = 0;
            }

            const force = SpringPhysicsTokens.Stiffness * dist - SpringPhysicsTokens.Damping * this.currentVelocity;
            this.currentVelocity = Math.max(
                -SpringPhysicsTokens.MaxVelocity,
                Math.min(SpringPhysicsTokens.MaxVelocity, this.currentVelocity + force * dt)
            );

            const newOffset = nowOffset + this.currentVelocity * dt;
            if ((target - nowOffset) * (target - newOffset) <= 0 && Math.abs(this.currentVelocity) < SpringPhysicsTokens.RestVelocityThreshold) {
                this.scrollToLogicalOffsetFrame(target);
                this.stopSmoothScroll();
                return;
            }

            this.scrollToLogicalOffsetFrame(newOffset);
            this.scrollRafId = requestAnimationFrame(tick);
        };

        this.scrollRafId = requestAnimationFrame(tick);
    }

    setCallbacks(callbacks: LayoutEngineCallbacks): void {
        this.callbacks = callbacks;
    }

    markDirty(): void {
        this.isDirty = true;
    }

    getMetrics(): LayoutMetrics {
        if (this.isDirty) {
            this.measureMetrics();
        }
        return this.metrics;
    }

    measureMetrics(section?: HTMLElement): LayoutMetrics {
        const sec = section || this.currentSection;
        if (sec) {
            this.currentSection = sec;
            if (this.blocksSection !== sec) {
                this.cachedBlocks = Array.from(sec.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
                this.blocksSection = sec;
            }
        }
        const vw = Math.max(1, getViewportWidth());
        const vh = Math.max(1, getViewportHeight());
        const vertical = isVerticalWriting();

        const viewportExtent = vertical ? vw : vh;
        const totalExtent = vertical
            ? (sec
                ? Math.max(sec.scrollWidth || 0, sec.offsetWidth || 0, document.documentElement?.scrollWidth || 0)
                : (document.documentElement?.scrollWidth || 0))
            : (sec
                ? Math.max(sec.offsetHeight, document.documentElement?.scrollHeight || 0)
                : (document.documentElement?.scrollHeight || 0));
        const safeTotalExtent = Math.max(viewportExtent, totalExtent);
        const maxScroll = Math.max(0, safeTotalExtent - viewportExtent);
        const totalPages = Math.max(1, Math.ceil((safeTotalExtent - 2) / viewportExtent));

        this.metrics = {
            viewportWidth: vw,
            viewportHeight: vh,
            totalExtent: safeTotalExtent,
            maxScroll,
            totalPages,
            step: viewportExtent
        };
        this.isDirty = false;
        return this.metrics;
    }

    updateMetrics(section?: HTMLElement): LayoutMetrics {
        return this.measureMetrics(section);
    }

    mount(entry: StageEntry): void {
        this.stopSmoothScroll();
        this.clearScrollGuide();
        this.currentSection = entry.section;
        unwrapMultiImagePages(entry.section);
        entry.section.style.transform = '';
        entry.section.style.opacity = '1';
        syncBodyClasses(entry.newBodyClasses, LAYOUT_MANAGED_CLASSES);
        this.cachedBlocks = Array.from(entry.section.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
        this.blocksSection = entry.section;
        this.lastVisibleBlockIndex = 0;
        this.cachedSnippetSection = null;
        this.cachedSnippetBlockIndex = -1;
        this.markDirty();
    }

    getVisibleBlockIndex(section?: HTMLElement): number {
        const sec = section || this.currentSection;
        if (!sec) return this.lastVisibleBlockIndex;
        const blocks = this.cachedBlocks.length > 0 ? this.cachedBlocks : sec;
        const vertical = isVerticalWriting();
        const vw = this.metrics.viewportWidth > 1 ? this.metrics.viewportWidth : getViewportWidth();
        const idx = findTopVisibleBlock(blocks, vertical, vw)?.index ?? 0;
        this.lastVisibleBlockIndex = idx;
        return idx;
    }

    scrollToBlock(blockIndex: number): void {
        this.stopSmoothScroll();
        this.clearScrollGuide();
        const { maxScroll, viewportWidth } = this.getMetrics();
        if (blockIndex < 0 || (this.cachedBlocks.length > 0 && blockIndex >= this.cachedBlocks.length)) {
            return;
        }

        if (blockIndex === 0 || this.cachedBlocks.length === 0) {
            this.scrollToLogicalOffsetInstant(0);
            this.lastVisibleBlockIndex = 0;
            this.reportProgress(0, maxScroll, 0, this.currentSection);
            return;
        }

        const currentOffset = this.readLogicalOffset();
        const blockPos = this.resolveRectLogicalOffset(this.cachedBlocks[blockIndex].getBoundingClientRect(), currentOffset, viewportWidth);
        const clamped = Math.min(maxScroll, Math.max(0, blockPos));
        this.scrollToLogicalOffsetInstant(clamped);
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(clamped, maxScroll, blockIndex);
    }

    ensureRectVisible(rect: DOMRect, blockIndex: number, chapterIndex: number): void {
        const { maxScroll, viewportWidth, viewportHeight } = this.getMetrics();
        const vertical = isVerticalWriting();
        const currentOffset = this.readLogicalOffset();
        const extent = vertical ? viewportWidth : viewportHeight;
        if (extent <= 0) return;

        const inSafeZone = vertical
            ? (rect.left >= extent * 0.15 && rect.right <= extent * 0.88)
            : (rect.top >= extent * 0.12 && rect.bottom <= extent * 0.85);
        if (inSafeZone) return;

        const targetOffset = Math.min(
            maxScroll,
            Math.max(0, this.resolveRectLogicalOffset(rect, currentOffset, viewportWidth) - extent * 0.3)
        );
        this.lastVisibleBlockIndex = blockIndex;
        this.triggerSmoothScroll(targetOffset);
        this.reportProgress(targetOffset, maxScroll, blockIndex, this.currentSection, chapterIndex);
    }

    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null
    ): void {
        this.stopSmoothScroll();
        this.clearScrollGuide();
        const { maxScroll } = this.measureMetrics(section);
        if (toEnd) {
            this.scrollToEnd();
        } else if (
            searchAnchor != null ||
            (typeof targetImagePath === 'string' && targetImagePath.length > 0) ||
            (typeof initialBlockIndex === 'number' && initialBlockIndex > 0)
        ) {
            const chIdx = resolveChapterIndexFromSection(section) ?? -1;
            this.restoreProgress(initialProgress, initialBlockIndex, chIdx, targetImagePath, searchAnchor);
        } else if (initialProgress > 0) {
            const clamped = Math.min(maxScroll, Math.max(0, Math.floor(maxScroll * initialProgress)));
            this.scrollToLogicalOffsetInstant(clamped);
            this.reportProgress(clamped, maxScroll, 0, section);
        } else {
            this.scrollToLogicalOffsetInstant(0);
            this.reportProgress(0, maxScroll, 0, section);
        }
    }

    restoreProgress(
        progress: number,
        blockIndex?: number,
        currentChapterIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null
    ): void {
        this.stopSmoothScroll();
        this.clearScrollGuide();
        const { maxScroll, viewportWidth, step } = this.getMetrics();
        const validChapterIndex = typeof currentChapterIndex === 'number' && currentChapterIndex >= 0
            ? currentChapterIndex
            : undefined;
        const currentSection = this.currentSection;
        const currentOffset = this.readLogicalOffset();

        const commitOffset = (offset: number, resolvedBlock?: number) => {
            const clamped = Math.min(maxScroll, Math.max(0, offset));
            this.scrollToLogicalOffsetInstant(clamped);
            if (resolvedBlock !== undefined) {
                this.lastVisibleBlockIndex = resolvedBlock;
            }
            this.reportProgress(clamped, maxScroll, resolvedBlock, currentSection, validChapterIndex);
        };

        if (blockIndex === JUMP_TO_END_SENTINEL) {
            commitOffset(maxScroll, 0);
            return;
        }

        if (searchAnchor) {
            const anchorRect = searchAnchor.getClientRect();
            if (anchorRect) {
                commitOffset(this.resolveRectLogicalOffset(anchorRect, currentOffset, viewportWidth) - step * 0.25, searchAnchor.blockIndex);
                return;
            }
        }

        if (currentSection && targetImagePath) {
            const targetImg = findImageElementByPath(currentSection, targetImagePath);
            if (targetImg) {
                commitOffset(this.resolveRectLogicalOffset(targetImg.getBoundingClientRect(), currentOffset, viewportWidth), blockIndex ?? 0);
                return;
            }
        }

        if (typeof blockIndex === 'number' && blockIndex > 0 && this.cachedBlocks[blockIndex]) {
            commitOffset(this.resolveRectLogicalOffset(this.cachedBlocks[blockIndex].getBoundingClientRect(), currentOffset, viewportWidth), blockIndex);
            return;
        }

        const clampedProgress = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const resolvedBlock = clampedProgress > 0 && (!blockIndex || blockIndex <= 0) ? undefined : blockIndex;
        commitOffset(Math.floor(maxScroll * clampedProgress), resolvedBlock);
    }

    checkScrollState(currentChapterIndex: number): void {
        const currentOffset = this.readLogicalOffset();
        const { step, totalExtent } = this.getMetrics();
        const { percent, currentPage, totalPages } = computeScrollPagination(currentOffset, totalExtent, step);
        const snippet = this.resolveSnippet(this.currentSection, this.lastVisibleBlockIndex);

        this.callbacks?.onProgress({
            percent,
            blockIndex: this.lastVisibleBlockIndex,
            chapterIndex: currentChapterIndex,
            currentPage,
            totalPages,
            ...(snippet ? { snippet } : {})
        });
    }

    reportProgress(
        current: number,
        max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number
    ): void {
        const targetSection = section || this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');
        const resolvedChapterIndex = resolveChapterIndexFromSection(targetSection, chapterIndex);
        if (resolvedChapterIndex === undefined) {
            console.warn('[ScrollLayout] reportProgress: missing valid chapterIndex, dropped');
            return;
        }

        let resolvedBlockIndex = blockIndex;
        if (resolvedBlockIndex === undefined && targetSection) {
            resolvedBlockIndex = this.getVisibleBlockIndex(targetSection);
        } else if (resolvedBlockIndex !== undefined) {
            this.lastVisibleBlockIndex = resolvedBlockIndex;
        }

        const { step, maxScroll } = this.getMetrics();
        const totalExtent = maxScroll > 0 ? maxScroll + step : step + Math.max(0, max);
        const { percent, currentPage, totalPages } = computeScrollPagination(current, totalExtent, step);
        const snippet = this.resolveSnippet(targetSection, resolvedBlockIndex ?? 0);

        this.callbacks?.onProgress({
            percent,
            blockIndex: resolvedBlockIndex ?? 0,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages,
            ...(snippet ? { snippet } : {})
        }, true);
    }

    private turnPage(direction: 'next' | 'prev', context: TurnPageContext): void {
        const { step, maxScroll, viewportWidth } = this.getMetrics();
        const scrollStep = resolveScrollStepPx(step, context.scrollStepFraction);
        const currentOffset = this.readLogicalOffset();
        const vertical = isVerticalWriting();

        const isRolling = this.virtualTargetOffset !== null && Math.abs(this.virtualTargetOffset - currentOffset) > 8;
        const baseOffset = isRolling ? (this.virtualTargetOffset as number) : currentOffset;

        const atBoundary = direction === 'next' ? baseOffset >= maxScroll - 5 : baseOffset <= 5;
        if (atBoundary) {
            this.stopSmoothScroll();
            this.clearScrollGuide();
            this.callbacks?.onBoundary(direction);
            return;
        }

        const rawTarget = direction === 'next'
            ? Math.min(maxScroll, baseOffset + scrollStep)
            : Math.max(0, baseOffset - scrollStep);

        const landsOnChapterEdge = direction === 'next' ? rawTarget >= maxScroll - 2 : rawTarget <= 2;
        let nextTarget = rawTarget;
        if (!landsOnChapterEdge) {
            const targetIntervals = collectLineIntervalsNearOffset(
                this.cachedBlocks,
                this.currentSection,
                rawTarget,
                currentOffset,
                viewportWidth,
                vertical
            );
            nextTarget = Math.max(
                0,
                Math.min(
                    maxScroll,
                    alignOffsetWithLineIntervals(rawTarget, direction, baseOffset, scrollStep, step, targetIntervals)
                )
            );
        }

        let guideAnchor: number | null = null;
        if (context.scrollGuideLine) {
            const rawAnchor = direction === 'next' ? baseOffset + step : baseOffset;
            const anchorIntervals = collectLineIntervalsNearOffset(
                this.cachedBlocks,
                this.currentSection,
                rawAnchor,
                currentOffset,
                viewportWidth,
                vertical
            );
            const alignedAnchor = alignGuideAnchorWithLineIntervals(rawAnchor, direction, step, anchorIntervals);
            const finalViewportPos = alignedAnchor - nextTarget;
            if (finalViewportPos >= SCROLL_GUIDE_EDGE_MARGIN_PX && finalViewportPos <= step - SCROLL_GUIDE_EDGE_MARGIN_PX) {
                guideAnchor = alignedAnchor;
            }
        }

        if (context.instant) {
            this.stopSmoothScroll();
            this.scrollToLogicalOffsetInstant(nextTarget);
            if (guideAnchor !== null) {
                this.showScrollGuide(guideAnchor, nextTarget, vertical);
            } else {
                this.clearScrollGuide();
            }
            this.checkScrollState(context.currentChapterIndex);
            return;
        }

        if (guideAnchor !== null) {
            this.showScrollGuide(guideAnchor, currentOffset, vertical);
        } else {
            this.clearScrollGuide();
        }
        this.triggerSmoothScroll(nextTarget);
    }

    turnNextPage(context: TurnPageContext): void {
        this.turnPage('next', context);
    }

    turnPrevPage(context: TurnPageContext): void {
        this.turnPage('prev', context);
    }

    scrollToEnd(): void {
        this.stopSmoothScroll();
        this.clearScrollGuide();
        this.scrollToLogicalOffsetInstant(this.getMetrics().maxScroll);
    }
}
