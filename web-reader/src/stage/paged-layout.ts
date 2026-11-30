import type {
    StageEntry,
    LayoutEngine,
    TurnPageContext,
    LayoutEngineCallbacks,
    LayoutMetrics
} from './types';
import type { SearchMatchAnchor } from '../search-highlight';
import { JUMP_TO_END_SENTINEL, LAYOUT_MANAGED_CLASSES } from '../types';
import {
    getPageTurnAnimation,
    getPagedColumnMode,
    isVerticalWriting,
    isRtlProgression,
    resolvePagedColumnCount
} from '../store';
import {
    syncBodyClasses,
    findFirstVisibleBlock,
    findImageElementByPath,
    extractBlockSnippet,
    getViewportWidth,
    getViewportHeight,
    BLOCK_SELECTOR,
    type VisibleBlock
} from '../utils';
import {
    executePageTurnTransition,
    executeSpringBackTransition,
    resetAnimationLayers,
    cancelActiveAnimations,
    applyDragFollow,
    computeTransitionDuration
} from '../motion';
import { groupMultiImagePagesForViewport } from './multi-image';

export const PAGED_COLUMN_GAP = 16;
export const PAGED_DOUBLE_COLUMN_GAP = 32;

/**
 * 多栏分页模式下的物理分页与归一化进度度量纯函数（横排 X 轴与竖排 Y 轴共用）
 */
export function computePagedPagination(
    currentOffset: number,
    totalExtent: number,
    pageStep: number
): { percent: number; currentPage: number; totalPages: number } {
    const step = Math.max(1, pageStep);
    const maxScroll = Math.max(0, totalExtent - step);
    const clamped = Math.min(maxScroll, Math.max(0, Number.isFinite(currentOffset) ? currentOffset : 0));
    const percent = maxScroll > 2 ? Math.min(1.0, Math.max(0.0, clamped / maxScroll)) : 0.0;
    const totalPages = Math.max(1, Math.ceil((totalExtent - 2) / step));
    const currentPage = Math.min(totalPages, Math.max(1, Math.round(clamped / step) + 1));

    return { percent, currentPage, totalPages };
}

/**
 * 在多栏分页排版下，以 O(log N) 二分探查当前可视页的第一个段落块：
 * - 横排 (horizontal-tb)：分栏沿 +X 延伸，判 `rect.right > 20`
 * - 竖排 (vertical-rl)：分栏沿 +Y 延伸，判 `rect.bottom > 20`
 */
export function findPagedVisibleBlock(
    containerOrBlocks: HTMLElement | readonly HTMLElement[],
    _viewportSize?: number,
    vertical: boolean = isVerticalWriting()
): VisibleBlock | null {
    return findFirstVisibleBlock(
        containerOrBlocks,
        vertical ? (rect) => rect.bottom > 20 : (rect) => rect.right > 20
    );
}

export type AnimationPhase =
    | { readonly kind: 'idle'; readonly generation: number }
    | { readonly kind: 'animating'; readonly generation: number };

/**
 * PagedLayout - 纯变换无滚动水平多栏分页引擎
 * 以 currentOffsetX 与 section.style.transform 为唯一坐标事实来源 (SSOT)
 */
export class PagedLayout implements LayoutEngine {
    // 每次开始/打断动画或强制跳转舞台偏移时单调递增，作废所有已派发 WAAPI .finished 异步续体
    private animationGeneration = 0;
    private animationPhase: AnimationPhase = { kind: 'idle', generation: 0 };
    private callbacks?: LayoutEngineCallbacks;
    private currentSection: HTMLElement | null = null;
    private preparedSection: HTMLElement | null = null;
    private preparedColumnWidth = 0;
    private preparedViewportHeight = 0;
    private cachedBlocks: HTMLElement[] = [];
    private lastVisibleBlockIndex = 0;
    private currentOffsetX = 0;

    private getStageElement(): HTMLElement {
        if (this.currentSection) return this.currentSection;
        if (typeof document !== 'undefined' && typeof document.querySelector === 'function') {
            return document.querySelector<HTMLElement>('section.mr-chapter') || document.body || ({ style: {} } as HTMLElement);
        }
        return { style: {} } as HTMLElement;
    }

    private isDirty = true;
    private metrics: LayoutMetrics = {
        viewportWidth: 1,
        viewportHeight: 1,
        totalExtent: 1,
        maxScroll: 0,
        totalPages: 1,
        step: 1
    };

    private bumpAnimationGeneration(): number {
        this.animationGeneration += 1;
        this.animationPhase = { kind: 'idle', generation: this.animationGeneration };
        return this.animationGeneration;
    }

    private isCurrentGeneration(generation: number): boolean {
        return generation === this.animationGeneration;
    }

    private beginAnimating(generation: number): void {
        if (!this.isCurrentGeneration(generation)) {
            return;
        }
        this.animationPhase = { kind: 'animating', generation };
    }

    private endAnimating(generation: number): void {
        if (!this.isCurrentGeneration(generation)) {
            return;
        }
        this.animationPhase = { kind: 'idle', generation };
    }

    setCallbacks(callbacks: LayoutEngineCallbacks): void {
        this.callbacks = callbacks;
    }

    setIsAnimating(val: boolean): void {
        this.animationGeneration += 1;
        this.animationPhase = val
            ? { kind: 'animating', generation: this.animationGeneration }
            : { kind: 'idle', generation: this.animationGeneration };
    }

    getIsAnimating(): boolean {
        return this.animationPhase.kind === 'animating';
    }

    getAnimationGeneration(): number {
        return this.animationGeneration;
    }

    getAnimationPhase(): AnimationPhase {
        return this.animationPhase;
    }

    getCurrentOffsetX(): number {
        return this.currentOffsetX;
    }

    private getBaseTranslate(offset: number = this.currentOffsetX): { tx: number; ty: number } {
        return isVerticalWriting()
            ? { tx: 0, ty: -offset }
            : { tx: -offset, ty: 0 };
    }

    private applyStageOffset(offset: number): void {
        this.bumpAnimationGeneration();
        const clamped = Math.min(this.metrics.maxScroll, Math.max(0, Number.isFinite(offset) ? offset : 0));
        this.currentOffsetX = clamped;
        const stage = this.getStageElement();
        const { tx, ty } = this.getBaseTranslate(clamped);
        resetAnimationLayers(stage, tx, ty);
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

    private ensureSectionPrepared(sec: HTMLElement, columnWidth: number, vh: number): void {
        if (
            this.preparedSection === sec &&
            this.preparedColumnWidth === columnWidth &&
            this.preparedViewportHeight === vh
        ) {
            return;
        }
        groupMultiImagePagesForViewport(sec, columnWidth, vh);
        this.cachedBlocks = Array.from(sec.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
        this.preparedSection = sec;
        this.preparedColumnWidth = columnWidth;
        this.preparedViewportHeight = vh;
    }

    /**
     * 唯一的集中只读测量阶段：仅在生命周期边界（挂载就绪、Resize、排版重置）调用
     */
    measureMetrics(section?: HTMLElement): LayoutMetrics {
        const sec = section || this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');
        const vw = Math.max(1, getViewportWidth());
        const vh = Math.max(1, getViewportHeight());
        const vertical = isVerticalWriting();
        const columnCount = resolvePagedColumnCount(getPagedColumnMode(), vw, vertical);
        const gap = columnCount === 2 ? PAGED_DOUBLE_COLUMN_GAP : PAGED_COLUMN_GAP;
        const columnWidth = columnCount === 2 ? Math.max(1, (vw - gap) / 2) : vw;
        if (sec) {
            this.currentSection = sec;
            this.ensureSectionPrepared(sec, columnWidth, vh);
        }
        const primaryViewport = vertical ? vh : vw;
        const rawExtent = vertical
            ? (sec?.scrollHeight || document.documentElement?.scrollHeight || document.body?.scrollHeight || vh)
            : (sec?.scrollWidth || document.documentElement?.scrollWidth || document.body?.scrollWidth || vw);
        const totalExtentRaw = Math.max(primaryViewport, rawExtent);
        const step = primaryViewport + gap;
        const totalPages = Math.max(1, Math.ceil((totalExtentRaw + gap - 2) / step));
        const maxScroll = Math.max(0, (totalPages - 1) * step);

        this.metrics = {
            viewportWidth: vw,
            viewportHeight: vh,
            totalExtent: maxScroll + step,
            maxScroll,
            totalPages,
            step
        };
        this.isDirty = false;

        if (this.currentOffsetX > maxScroll) {
            this.applyStageOffset(maxScroll);
        } else if (this.currentOffsetX > 0 && step > 0) {
            const alignedPage = Math.min(totalPages - 1, Math.round(this.currentOffsetX / step));
            const alignedOffset = alignedPage * step;
            if (alignedOffset !== this.currentOffsetX) {
                this.applyStageOffset(alignedOffset);
            }
        }
        return this.metrics;
    }

    updateMetrics(section?: HTMLElement): LayoutMetrics {
        return this.measureMetrics(section);
    }

    mount(entry: StageEntry): void {
        const prevSection = this.currentSection;
        this.bumpAnimationGeneration();
        if (prevSection && prevSection !== entry.section) {
            cancelActiveAnimations(prevSection);
        }
        this.currentSection = entry.section;
        this.currentOffsetX = 0;
        const elements = document.head.querySelectorAll<HTMLStyleElement | HTMLLinkElement>(
            'style[data-chapter-index], link[data-chapter-index]'
        );
        elements.forEach((el) => {
            if (el.getAttribute('data-chapter-index') !== entry.chapterIndex.toString()) {
                el.remove();
            }
        });
        syncBodyClasses(entry.newBodyClasses, LAYOUT_MANAGED_CLASSES);
        const vw = Math.max(1, getViewportWidth());
        const vh = Math.max(1, getViewportHeight());
        const columnCount = resolvePagedColumnCount(getPagedColumnMode(), vw, isVerticalWriting());
        const gap = columnCount === 2 ? PAGED_DOUBLE_COLUMN_GAP : PAGED_COLUMN_GAP;
        const columnWidth = columnCount === 2 ? Math.max(1, (vw - gap) / 2) : vw;
        this.preparedSection = null;
        this.ensureSectionPrepared(entry.section, columnWidth, vh);
        resetAnimationLayers(entry.section, 0, 0);
        this.lastVisibleBlockIndex = 0;
        this.markDirty();
    }

    getVisibleBlockIndex(section?: HTMLElement): number {
        const sec = section || this.currentSection;
        if (!sec) return this.lastVisibleBlockIndex;
        const blocks = this.cachedBlocks.length > 0 ? this.cachedBlocks : sec;
        const vertical = isVerticalWriting();
        const visible = findPagedVisibleBlock(
            blocks,
            vertical ? this.metrics.viewportHeight : this.metrics.viewportWidth,
            vertical
        );
        const idx = visible?.index ?? 0;
        this.lastVisibleBlockIndex = idx;
        return idx;
    }

    private resolvePageOffsetForRect(rect: DOMRect, step: number, maxScroll: number): number {
        const axisStart = isVerticalWriting() ? rect.top : rect.left;
        const absolutePos = axisStart + this.currentOffsetX;
        const targetPage = Math.max(0, Math.floor((absolutePos + 2) / step));
        return Math.min(maxScroll, targetPage * step);
    }

    scrollToBlock(blockIndex: number): void {
        const { step, maxScroll } = this.getMetrics();
        if (blockIndex < 0 || (this.cachedBlocks.length > 0 && blockIndex >= this.cachedBlocks.length)) {
            return;
        }

        if (blockIndex === 0 || this.cachedBlocks.length === 0) {
            this.applyStageOffset(0);
            this.lastVisibleBlockIndex = 0;
            this.reportProgress(0, maxScroll, 0, this.currentSection, undefined, true);
            return;
        }

        const targetBlock = this.cachedBlocks[blockIndex];
        const targetOffset = this.resolvePageOffsetForRect(targetBlock.getBoundingClientRect(), step, maxScroll);

        this.applyStageOffset(targetOffset);
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(targetOffset, maxScroll, blockIndex, this.currentSection, undefined, true);
    }

    scrollToOffset(offset: number): void {
        const { step, maxScroll } = this.getMetrics();
        const targetPage = Math.max(0, Math.floor((offset + 2) / step));
        const targetOffset = Math.min(maxScroll, targetPage * step);
        this.applyStageOffset(targetOffset);
        const blockIdx = this.getVisibleBlockIndex();
        this.reportProgress(targetOffset, maxScroll, blockIdx, this.currentSection, undefined, true);
    }

    ensureRectVisible(rect: DOMRect, blockIndex: number, chapterIndex: number): void {
        const { step, maxScroll } = this.getMetrics();
        if (step <= 0) return;
        const targetOffset = this.resolvePageOffsetForRect(rect, step, maxScroll);
        if (Math.abs(targetOffset - this.currentOffsetX) < 1) {
            return;
        }
        this.applyStageOffset(targetOffset);
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(targetOffset, maxScroll, blockIndex, this.currentSection, chapterIndex, true);
    }

    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null
    ): void {
        this.bumpAnimationGeneration();
        const { maxScroll } = this.measureMetrics(section);
        const chIdx = parseInt(section.getAttribute('data-chapter-index') || '-1', 10);
        const validChIdx = !isNaN(chIdx) && chIdx >= 0 ? chIdx : undefined;

        if (toEnd) {
            this.applyStageOffset(maxScroll);
            this.reportProgress(maxScroll, maxScroll, undefined, section, validChIdx, true);
        } else if (
            searchAnchor != null ||
            (typeof targetImagePath === 'string' && targetImagePath.length > 0) ||
            initialProgress > 0 ||
            (typeof initialBlockIndex === 'number' && initialBlockIndex >= 0)
        ) {
            this.restoreProgressInternal(initialProgress, initialBlockIndex, validChIdx, targetImagePath, searchAnchor);
        } else {
            this.applyStageOffset(0);
            this.reportProgress(0, Math.max(1, maxScroll), 0, section, validChIdx, true);
        }
    }

    restoreProgress(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null
    ): void {
        this.bumpAnimationGeneration();
        this.getMetrics();
        this.restoreProgressInternal(progress, blockIndex, chapterIndex, targetImagePath, searchAnchor);
    }

    private restoreProgressInternal(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null
    ): void {
        const { step, maxScroll, totalPages } = this.metrics;
        const currentSection = this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');

        if (blockIndex === JUMP_TO_END_SENTINEL) {
            this.applyStageOffset(maxScroll);
            this.reportProgress(maxScroll, maxScroll, blockIndex, currentSection, chapterIndex, true);
            return;
        }

        if (searchAnchor) {
            const anchorRect = searchAnchor.getClientRect();
            if (anchorRect) {
                const targetOffset = this.resolvePageOffsetForRect(anchorRect, step, maxScroll);
                this.applyStageOffset(targetOffset);
                this.lastVisibleBlockIndex = searchAnchor.blockIndex;
                this.reportProgress(targetOffset, maxScroll, searchAnchor.blockIndex, currentSection, chapterIndex, true);
                return;
            }
        }

        if (currentSection && targetImagePath) {
            const targetImg = findImageElementByPath(currentSection, targetImagePath);
            if (targetImg) {
                const targetOffset = this.resolvePageOffsetForRect(targetImg.getBoundingClientRect(), step, maxScroll);
                this.applyStageOffset(targetOffset);
                this.reportProgress(targetOffset, maxScroll, blockIndex ?? 0, currentSection, chapterIndex, true);
                return;
            }
        }

        if (typeof blockIndex === 'number' && blockIndex > 0) {
            const targetBlock = this.cachedBlocks[blockIndex];
            if (targetBlock) {
                const targetOffset = this.resolvePageOffsetForRect(targetBlock.getBoundingClientRect(), step, maxScroll);
                this.applyStageOffset(targetOffset);
                this.lastVisibleBlockIndex = blockIndex;
                this.reportProgress(targetOffset, maxScroll, blockIndex, currentSection, chapterIndex, true);
                return;
            }
        }

        const clamped = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const targetPage = Math.min(totalPages - 1, Math.floor(clamped * totalPages));
        const targetX = Math.min(maxScroll, targetPage * step);
        this.applyStageOffset(targetX);
        const resolvedBlock = clamped > 0 && (!blockIndex || blockIndex <= 0) ? undefined : blockIndex;
        this.reportProgress(targetX, maxScroll, resolvedBlock, currentSection, chapterIndex, true);
    }

    checkScrollState(currentChapterIndex: number): void {
        const { step, maxScroll, totalPages } = this.getMetrics();
        const clampedX = Math.min(maxScroll, Math.max(0, this.currentOffsetX));
        const percent = maxScroll > 2 ? Math.min(1.0, Math.max(0.0, clampedX / maxScroll)) : 0.0;
        const currentPage = Math.min(totalPages, Math.max(1, Math.round(clampedX / step) + 1));
        const snippet = extractBlockSnippet(
            this.cachedBlocks.length > 0 ? this.cachedBlocks : this.currentSection,
            this.lastVisibleBlockIndex,
            72,
            this.currentSection
        );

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
        _max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number,
        immediate?: boolean
    ): void {
        const targetSection = section || this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');

        let resolvedChapterIndex: number | undefined = (typeof chapterIndex === 'number' && Number.isInteger(chapterIndex) && chapterIndex >= 0)
            ? chapterIndex
            : undefined;

        if (resolvedChapterIndex === undefined && targetSection) {
            const chapterIdxStr = targetSection.getAttribute('data-chapter-index');
            if (chapterIdxStr !== null) {
                const parsed = parseInt(chapterIdxStr, 10);
                if (!isNaN(parsed) && parsed >= 0) {
                    resolvedChapterIndex = parsed;
                }
            }
        }

        if (resolvedChapterIndex === undefined) {
            console.warn('[PagedLayout] reportProgress: missing valid chapterIndex, dropped');
            return;
        }

        let resolvedBlockIndex = blockIndex;
        if (resolvedBlockIndex === undefined && targetSection) {
            resolvedBlockIndex = this.getVisibleBlockIndex(targetSection);
        } else if (resolvedBlockIndex !== undefined) {
            this.lastVisibleBlockIndex = resolvedBlockIndex;
        }

        const { step, maxScroll } = this.getMetrics();
        const totalW = maxScroll + step;
        const { percent, currentPage, totalPages } = computePagedPagination(
            current,
            totalW,
            step
        );

        const snippet = extractBlockSnippet(
            this.cachedBlocks.length > 0 ? this.cachedBlocks : targetSection,
            resolvedBlockIndex ?? 0,
            72,
            targetSection
        );

        this.callbacks?.onProgress({
            percent,
            blockIndex: resolvedBlockIndex ?? 0,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages,
            ...(snippet ? { snippet } : {})
        }, immediate);
    }

    turnNextPage(context: TurnPageContext): void {
        const stage = this.getStageElement();
        const wasAnimating = this.animationPhase.kind === 'animating';
        this.bumpAnimationGeneration();
        if (wasAnimating) {
            const { tx, ty } = this.getBaseTranslate();
            resetAnimationLayers(stage, tx, ty);
        }
        const currentChapterIndex = context.currentChapterIndex;
        const totalChapters = context.totalChapters;
        const dragDx = context.fromX !== undefined ? context.fromX : 0;
        const velocity = context.velocity ?? 0;
        const { step, maxScroll, viewportWidth } = this.getMetrics();
        const fromOffsetX = this.currentOffsetX;
        const vertical = isVerticalWriting();
        const rtl = isRtlProgression();

        if (fromOffsetX >= maxScroll - 5) {
            if (totalChapters === 0 || currentChapterIndex < totalChapters - 1) {
                const { tx, ty } = this.getBaseTranslate(fromOffsetX);
                resetAnimationLayers(stage, tx, ty);
                this.callbacks?.onBoundary('next');
            } else if (dragDx !== 0) {
                this.springBack(dragDx);
            }
            return;
        }

        this.callbacks?.onHaptic?.('turn');
        const nextOffsetX = Math.min(maxScroll, fromOffsetX + step);
        this.currentOffsetX = nextOffsetX;
        const generation = this.bumpAnimationGeneration();
        const animType = context.instant ? 'none' : getPageTurnAnimation();
        const gestureSpan = vertical ? viewportWidth : step;
        const remainingPx = Math.max(0, gestureSpan - Math.abs(dragDx));
        const duration = computeTransitionDuration(remainingPx, velocity);

        executePageTurnTransition({
            stage,
            dragDx,
            fromOffsetX,
            toOffsetX: nextOffsetX,
            direction: 'next',
            animType,
            step,
            axis: vertical ? 'y' : 'x',
            isRtl: rtl,
            duration,
            isCurrentGeneration: () => this.isCurrentGeneration(generation),
            onCommitTarget: (targetOffsetX) => {
                const isBoundary = targetOffsetX <= 5 || targetOffsetX >= maxScroll - 5;
                this.reportProgress(targetOffsetX, maxScroll, undefined, this.currentSection, undefined, isBoundary);
            },
            onStartAnimation: () => {
                this.beginAnimating(generation);
            },
            onEndAnimation: () => {
                this.endAnimating(generation);
            }
        });
    }

    turnPrevPage(context: TurnPageContext): void {
        const stage = this.getStageElement();
        const wasAnimating = this.animationPhase.kind === 'animating';
        this.bumpAnimationGeneration();
        if (wasAnimating) {
            const { tx, ty } = this.getBaseTranslate();
            resetAnimationLayers(stage, tx, ty);
        }
        const currentChapterIndex = context.currentChapterIndex;
        const dragDx = context.fromX !== undefined ? context.fromX : 0;
        const velocity = context.velocity ?? 0;
        const { step, maxScroll, viewportWidth } = this.getMetrics();
        const fromOffsetX = this.currentOffsetX;
        const vertical = isVerticalWriting();
        const rtl = isRtlProgression();

        if (fromOffsetX <= 5) {
            // 与 gestures.ts 及 Native 契约对齐：正文第 1 章须允许向前回翻返回第 0 章封面，minChapterIndex 仅约束 Web 舞台不可直接渲染封面 HTML
            if (currentChapterIndex > 0) {
                const { tx, ty } = this.getBaseTranslate(fromOffsetX);
                resetAnimationLayers(stage, tx, ty);
                this.callbacks?.onBoundary('prev');
            } else if (dragDx !== 0) {
                this.springBack(dragDx);
            }
            return;
        }

        this.callbacks?.onHaptic?.('turn');
        const prevOffsetX = Math.max(0, fromOffsetX - step);
        this.currentOffsetX = prevOffsetX;
        const generation = this.bumpAnimationGeneration();
        const animType = context.instant ? 'none' : getPageTurnAnimation();
        const gestureSpan = vertical ? viewportWidth : step;
        const remainingPx = Math.max(0, gestureSpan - Math.abs(dragDx));
        const duration = computeTransitionDuration(remainingPx, velocity);

        executePageTurnTransition({
            stage,
            dragDx,
            fromOffsetX,
            toOffsetX: prevOffsetX,
            direction: 'prev',
            animType,
            step,
            axis: vertical ? 'y' : 'x',
            isRtl: rtl,
            duration,
            isCurrentGeneration: () => this.isCurrentGeneration(generation),
            onCommitTarget: (targetOffsetX) => {
                const isBoundary = targetOffsetX <= 5 || targetOffsetX >= maxScroll - 5;
                this.reportProgress(targetOffsetX, maxScroll, undefined, this.currentSection, undefined, isBoundary);
            },
            onStartAnimation: () => {
                this.beginAnimating(generation);
            },
            onEndAnimation: () => {
                this.endAnimating(generation);
            }
        });
    }

    dragFollow(dx: number): void {
        const stage = this.getStageElement();
        const wasAnimating = this.animationPhase.kind === 'animating';
        this.bumpAnimationGeneration();
        const { tx, ty } = this.getBaseTranslate();
        if (wasAnimating) {
            resetAnimationLayers(stage, tx, ty);
        }
        const animType = getPageTurnAnimation();
        applyDragFollow(stage, tx, dx, animType, ty);
    }

    cancelDrag(): void {
        this.bumpAnimationGeneration();
        const stage = this.getStageElement();
        if (stage) {
            const { tx, ty } = this.getBaseTranslate();
            resetAnimationLayers(stage, tx, ty);
        }
    }

    springBack(fromX: number): void {
        const stage = this.getStageElement();
        if (!stage) return;
        const wasAnimating = this.animationPhase.kind === 'animating';
        const generation = this.bumpAnimationGeneration();
        const { tx, ty } = this.getBaseTranslate();
        if (wasAnimating) {
            resetAnimationLayers(stage, tx, ty);
        }
        const animType = getPageTurnAnimation();
        executeSpringBackTransition({
            stage,
            baseTranslateX: tx,
            baseTranslateY: ty,
            dragDx: fromX,
            animType,
            isCurrentGeneration: () => this.isCurrentGeneration(generation),
            onStartAnimation: () => {
                this.beginAnimating(generation);
            },
            onEndAnimation: () => {
                this.endAnimating(generation);
            }
        });
    }

    scrollToEnd(): void {
        this.bumpAnimationGeneration();
        const { maxScroll } = this.getMetrics();
        this.applyStageOffset(maxScroll);
    }
}
