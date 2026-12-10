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
    getPagedColumnTurnStep,
    isVerticalWriting,
    isRtlProgression,
    resolvePagedColumnCount
} from '../store';
import {
    syncBodyClasses,
    resolveChapterIndexFromSection,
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

function resolveColumnLayout(vw: number, vertical: boolean): {
    columnCount: 1 | 2;
    gap: number;
    columnWidth: number;
    columnStride: number;
} {
    const columnCount = resolvePagedColumnCount(getPagedColumnMode(), vw, vertical);
    const gap = columnCount === 2 ? PAGED_DOUBLE_COLUMN_GAP : PAGED_COLUMN_GAP;
    const columnWidth = columnCount === 2 ? Math.max(1, (vw - gap) / 2) : vw;
    const columnStride = columnWidth + gap;
    return { columnCount, gap, columnWidth, columnStride };
}

/**
 * PagedLayout - 纯变换无滚动多栏分页引擎
 * 以 currentOffsetX 与 section.style.transform 为唯一坐标事实来源 (SSOT)
 */
export class PagedLayout implements LayoutEngine {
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
    private cachedSnippetSection: HTMLElement | null = null;
    private cachedSnippetBlockIndex = -1;
    private cachedSnippet = '';

    private isDirty = true;
    private metrics: LayoutMetrics = {
        viewportWidth: 1,
        viewportHeight: 1,
        totalExtent: 1,
        maxScroll: 0,
        totalPages: 1,
        step: 1
    };

    private getStageElement(): HTMLElement {
        if (this.currentSection) return this.currentSection;
        if (typeof document !== 'undefined' && typeof document.querySelector === 'function') {
            return document.querySelector<HTMLElement>('section.mr-chapter') || document.body || ({ style: {} } as HTMLElement);
        }
        return { style: {} } as HTMLElement;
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

    private bumpAnimationGeneration(): number {
        this.animationGeneration += 1;
        this.animationPhase = { kind: 'idle', generation: this.animationGeneration };
        return this.animationGeneration;
    }

    private isCurrentGeneration(generation: number): boolean {
        return generation === this.animationGeneration;
    }

    private beginAnimating(generation: number): void {
        if (this.isCurrentGeneration(generation)) {
            this.animationPhase = { kind: 'animating', generation };
        }
    }

    private endAnimating(generation: number): void {
        if (this.isCurrentGeneration(generation)) {
            this.animationPhase = { kind: 'idle', generation };
        }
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
        return isVerticalWriting() ? { tx: 0, ty: -offset } : { tx: -offset, ty: 0 };
    }

    private applyStageOffset(offset: number): void {
        this.bumpAnimationGeneration();
        const clamped = Math.min(this.metrics.maxScroll, Math.max(0, Number.isFinite(offset) ? offset : 0));
        this.currentOffsetX = clamped;
        const { tx, ty } = this.getBaseTranslate(clamped);
        resetAnimationLayers(this.getStageElement(), tx, ty);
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
        const mutated = groupMultiImagePagesForViewport(sec, columnWidth, vh);
        if (this.preparedSection !== sec || mutated) {
            this.cachedBlocks = Array.from(sec.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
        }
        this.preparedSection = sec;
        this.preparedColumnWidth = columnWidth;
        this.preparedViewportHeight = vh;
    }

    measureMetrics(section?: HTMLElement): LayoutMetrics {
        const sec = section || this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');
        const vw = Math.max(1, getViewportWidth());
        const vh = Math.max(1, getViewportHeight());
        const vertical = isVerticalWriting();
        const { columnCount, gap, columnWidth, columnStride } = resolveColumnLayout(vw, vertical);
        if (sec) {
            this.currentSection = sec;
            this.ensureSectionPrepared(sec, columnWidth, vh);
        }
        const primaryViewport = vertical ? vh : vw;
        const rawExtent = vertical
            ? (sec?.scrollHeight || document.documentElement?.scrollHeight || document.body?.scrollHeight || vh)
            : (sec?.scrollWidth || document.documentElement?.scrollWidth || document.body?.scrollWidth || vw);
        const totalExtentRaw = Math.max(primaryViewport, rawExtent);
        const isSingleColumnStep = !vertical && columnCount === 2 && getPagedColumnTurnStep() === 'column';
        const step = isSingleColumnStep ? columnStride : primaryViewport + gap;
        const totalPages = isSingleColumnStep
            ? Math.max(1, Math.ceil((totalExtentRaw + gap - 2) / columnStride) - 1)
            : Math.max(1, Math.ceil((totalExtentRaw + gap - 2) / step));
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
            const alignedOffset = Math.min(totalPages - 1, Math.round(this.currentOffsetX / step)) * step;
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
        syncBodyClasses(entry.newBodyClasses, LAYOUT_MANAGED_CLASSES);
        const vw = Math.max(1, getViewportWidth());
        const vh = Math.max(1, getViewportHeight());
        const { columnWidth } = resolveColumnLayout(vw, isVerticalWriting());
        this.preparedSection = null;
        this.ensureSectionPrepared(entry.section, columnWidth, vh);
        resetAnimationLayers(entry.section, 0, 0);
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
        const idx = findPagedVisibleBlock(
            blocks,
            vertical ? this.metrics.viewportHeight : this.metrics.viewportWidth,
            vertical
        )?.index ?? 0;
        this.lastVisibleBlockIndex = idx;
        return idx;
    }

    private resolvePageOffsetForRect(rect: DOMRect, step: number, maxScroll: number): number {
        const axisStart = isVerticalWriting() ? rect.top : rect.left;
        const targetPage = Math.max(0, Math.floor((axisStart + this.currentOffsetX + 2) / step));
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

        const targetOffset = this.resolvePageOffsetForRect(this.cachedBlocks[blockIndex].getBoundingClientRect(), step, maxScroll);
        this.applyStageOffset(targetOffset);
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(targetOffset, maxScroll, blockIndex, this.currentSection, undefined, true);
    }

    scrollToOffset(offset: number): void {
        const { step, maxScroll } = this.getMetrics();
        const targetOffset = Math.min(maxScroll, Math.max(0, Math.floor((offset + 2) / step)) * step);
        this.applyStageOffset(targetOffset);
        const blockIdx = this.getVisibleBlockIndex();
        this.reportProgress(targetOffset, maxScroll, blockIdx, this.currentSection, undefined, true);
    }

    seekInChapter(progress: number, page: number | undefined, report: boolean): void {
        this.bumpAnimationGeneration();
        const { step, maxScroll, totalPages } = this.getMetrics();
        const clampedProgress = Math.min(1, Math.max(0, Number.isFinite(progress) ? progress : 0));
        const targetOffset = typeof page === 'number' && Number.isFinite(page) && page >= 1
            ? Math.min(maxScroll, Math.max(0, (Math.min(totalPages, Math.round(page)) - 1) * step))
            : Math.min(maxScroll, Math.max(0, Math.round(clampedProgress * Math.max(0, totalPages - 1)) * step));
        this.applyStageOffset(targetOffset);
        if (report) {
            const blockIdx = this.getVisibleBlockIndex();
            this.lastVisibleBlockIndex = blockIdx;
            this.reportProgress(targetOffset, maxScroll, blockIdx, this.currentSection, undefined, true);
        }
    }

    ensureRectVisible(rect: DOMRect, blockIndex: number, chapterIndex: number): void {
        const { step, maxScroll } = this.getMetrics();
        if (step <= 0) return;
        const targetOffset = this.resolvePageOffsetForRect(rect, step, maxScroll);
        if (Math.abs(targetOffset - this.currentOffsetX) < 1) return;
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
        const validChIdx = resolveChapterIndexFromSection(section);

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

        const commitOffset = (offset: number, resolvedBlock?: number) => {
            this.applyStageOffset(offset);
            if (resolvedBlock !== undefined) {
                this.lastVisibleBlockIndex = resolvedBlock;
            }
            this.reportProgress(offset, maxScroll, resolvedBlock, currentSection, chapterIndex, true);
        };

        if (blockIndex === JUMP_TO_END_SENTINEL) {
            commitOffset(maxScroll, blockIndex);
            return;
        }

        if (searchAnchor) {
            const anchorRect = searchAnchor.getClientRect();
            if (anchorRect) {
                commitOffset(this.resolvePageOffsetForRect(anchorRect, step, maxScroll), searchAnchor.blockIndex);
                return;
            }
        }

        if (currentSection && targetImagePath) {
            const targetImg = findImageElementByPath(currentSection, targetImagePath);
            if (targetImg) {
                commitOffset(this.resolvePageOffsetForRect(targetImg.getBoundingClientRect(), step, maxScroll), blockIndex ?? 0);
                return;
            }
        }

        if (typeof blockIndex === 'number' && blockIndex > 0 && this.cachedBlocks[blockIndex]) {
            commitOffset(this.resolvePageOffsetForRect(this.cachedBlocks[blockIndex].getBoundingClientRect(), step, maxScroll), blockIndex);
            return;
        }

        const clamped = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const targetX = Math.min(maxScroll, Math.min(totalPages - 1, Math.floor(clamped * totalPages)) * step);
        const resolvedBlock = clamped > 0 && (!blockIndex || blockIndex <= 0) ? undefined : blockIndex;
        commitOffset(targetX, resolvedBlock);
    }

    checkScrollState(currentChapterIndex: number): void {
        const { step, maxScroll, totalPages } = this.getMetrics();
        const clampedX = Math.min(maxScroll, Math.max(0, this.currentOffsetX));
        const percent = maxScroll > 2 ? Math.min(1.0, Math.max(0.0, clampedX / maxScroll)) : 0.0;
        const currentPage = Math.min(totalPages, Math.max(1, Math.round(clampedX / step) + 1));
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
        _max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number,
        immediate?: boolean
    ): void {
        const targetSection = section || this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');
        const resolvedChapterIndex = resolveChapterIndexFromSection(targetSection, chapterIndex);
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
        const { percent, currentPage, totalPages } = computePagedPagination(current, maxScroll + step, step);
        const snippet = this.resolveSnippet(targetSection, resolvedBlockIndex ?? 0);

        this.callbacks?.onProgress({
            percent,
            blockIndex: resolvedBlockIndex ?? 0,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages,
            ...(snippet ? { snippet } : {})
        }, immediate);
    }

    private turnPage(direction: 'next' | 'prev', context: TurnPageContext): void {
        const stage = this.getStageElement();
        const wasAnimating = this.animationPhase.kind === 'animating';
        this.bumpAnimationGeneration();
        if (wasAnimating) {
            const { tx, ty } = this.getBaseTranslate();
            resetAnimationLayers(stage, tx, ty);
        }

        const dragDx = context.fromX ?? 0;
        const velocity = context.velocity ?? 0;
        const { step, maxScroll, viewportWidth } = this.getMetrics();
        const fromOffsetX = this.currentOffsetX;
        const vertical = isVerticalWriting();
        const rtl = isRtlProgression();

        const isNext = direction === 'next';
        const atBoundary = isNext ? fromOffsetX >= maxScroll - 5 : fromOffsetX <= 5;
        if (atBoundary) {
            // 正文第 1 章允许回翻至第 0 章原生封面，minChapterIndex 仅约束 Web 舞台不可直接渲染封面 HTML
            const canCrossChapter = isNext
                ? (context.totalChapters === 0 || context.currentChapterIndex < context.totalChapters - 1)
                : context.currentChapterIndex > 0;
            if (canCrossChapter) {
                const { tx, ty } = this.getBaseTranslate(fromOffsetX);
                resetAnimationLayers(stage, tx, ty);
                this.callbacks?.onBoundary(direction);
            } else if (dragDx !== 0) {
                this.springBack(dragDx);
            }
            return;
        }

        if (!context.silent) {
            this.callbacks?.onHaptic?.('turn');
        }
        const targetOffsetX = isNext
            ? Math.min(maxScroll, fromOffsetX + step)
            : Math.max(0, fromOffsetX - step);
        this.currentOffsetX = targetOffsetX;
        const generation = this.bumpAnimationGeneration();
        const animType = context.instant ? 'none' : getPageTurnAnimation();
        const gestureSpan = vertical ? viewportWidth : step;
        const duration = computeTransitionDuration(Math.max(0, gestureSpan - Math.abs(dragDx)), velocity);

        executePageTurnTransition({
            stage,
            dragDx,
            fromOffsetX,
            toOffsetX: targetOffsetX,
            direction,
            animType,
            step,
            axis: vertical ? 'y' : 'x',
            isRtl: rtl,
            duration,
            isCurrentGeneration: () => this.isCurrentGeneration(generation),
            onCommitTarget: (committedOffsetX) => {
                const isBoundary = committedOffsetX <= 5 || committedOffsetX >= maxScroll - 5;
                this.reportProgress(committedOffsetX, maxScroll, undefined, this.currentSection, undefined, isBoundary);
            },
            onStartAnimation: () => this.beginAnimating(generation),
            onEndAnimation: () => this.endAnimating(generation)
        });
    }

    turnNextPage(context: TurnPageContext): void {
        this.turnPage('next', context);
    }

    turnPrevPage(context: TurnPageContext): void {
        this.turnPage('prev', context);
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
        const effectiveAnim = animType === 'curl' ? 'slide' : animType;
        applyDragFollow(stage, tx, dx, effectiveAnim, ty);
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
            animType: animType === 'curl' ? 'slide' : animType,
            isCurrentGeneration: () => this.isCurrentGeneration(generation),
            onStartAnimation: () => this.beginAnimating(generation),
            onEndAnimation: () => this.endAnimating(generation)
        });
    }

    scrollToEnd(): void {
        this.bumpAnimationGeneration();
        this.applyStageOffset(this.getMetrics().maxScroll);
    }
}
