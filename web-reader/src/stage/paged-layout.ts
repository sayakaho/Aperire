import type {
    StageEntry,
    LayoutEngine,
    TurnPageContext,
    LayoutEngineCallbacks,
    LayoutMetrics
} from './types';
import { JUMP_TO_END_SENTINEL } from '../types';
import { getPageTurnAnimation } from '../store';
import {
    syncBodyClasses,
    findFirstVisibleBlock,
    findImageElementByPath,
    getViewportWidth,
    getViewportHeight,
    BLOCK_SELECTOR,
    type VisibleBlock
} from '../utils';
import {
    executePageTurnTransition,
    executeSpringBackTransition,
    resetAnimationLayers,
    applyDragFollow,
    computeTransitionDuration
} from '../motion';

const PAGED_PRESERVED_CLASSES = new Set(['mr-ready', 'mr-mode-paged', 'mr-mode-scroll', 'paged-mode', 'dark-mode', 'hide-scrollbar']);

const PAGED_COLUMN_GAP = 16;

/**
 * 水平多栏分页模式下的物理分页与归一化进度度量纯函数
 */
export function computePagedPagination(
    currentX: number,
    totalWidth: number,
    windowWidth: number
): { percent: number; currentPage: number; totalPages: number } {
    const step = Math.max(1, windowWidth);
    const maxScrollX = Math.max(0, totalWidth - step);
    const clampedX = Math.min(maxScrollX, Math.max(0, Number.isFinite(currentX) ? currentX : 0));
    const percent = maxScrollX > 2 ? Math.min(1.0, Math.max(0.0, clampedX / maxScrollX)) : 0.0;
    const totalPages = Math.max(1, Math.ceil((totalWidth - 2) / step));
    const currentPage = Math.min(totalPages, Math.max(1, Math.round(clampedX / step) + 1));

    return { percent, currentPage, totalPages };
}

/**
 * 在水平多栏排版下，以 O(log N) 二分探查当前可视列的第一个段落块
 */
export function findPagedVisibleBlock(containerOrBlocks: HTMLElement | readonly HTMLElement[], _windowWidth?: number): VisibleBlock | null {
    return findFirstVisibleBlock(containerOrBlocks, (rect) => rect.right > 20);
}

/**
 * PagedLayout - 纯变换无滚动水平多栏分页引擎
 * 以 currentOffsetX 与 section.style.transform 为唯一坐标事实来源 (SSOT)
 */
export class PagedLayout implements LayoutEngine {
    private isAnimating = false;
    private callbacks?: LayoutEngineCallbacks;
    private currentSection: HTMLElement | null = null;
    private cachedBlocks: HTMLElement[] = [];
    private lastVisibleBlockIndex = 0;
    private currentOffsetX = 0;

    private getStageElement(): HTMLElement {
        return this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter') || document.body;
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

    setCallbacks(callbacks: LayoutEngineCallbacks): void {
        this.callbacks = callbacks;
    }

    setIsAnimating(val: boolean): void {
        this.isAnimating = val;
    }

    getIsAnimating(): boolean {
        return this.isAnimating;
    }

    getCurrentOffsetX(): number {
        return this.currentOffsetX;
    }

    private applyStageOffset(offsetX: number): void {
        const clamped = Math.min(this.metrics.maxScroll, Math.max(0, Number.isFinite(offsetX) ? offsetX : 0));
        this.currentOffsetX = clamped;
        const stage = this.getStageElement();
        resetAnimationLayers(stage, -clamped);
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

    /**
     * 唯一的集中只读测量阶段：仅在生命周期边界（挂载就绪、Resize、排版重置）调用
     */
    measureMetrics(section?: HTMLElement): LayoutMetrics {
        const sec = section || this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');
        if (sec) {
            this.currentSection = sec;
            this.cachedBlocks = Array.from(sec.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
        }
        const vw = Math.max(1, getViewportWidth());
        const vh = Math.max(1, getViewportHeight());
        const rawScrollWidth = sec?.scrollWidth || document.documentElement?.scrollWidth || document.body?.scrollWidth || vw;
        const totalW = Math.max(vw, rawScrollWidth);
        const gap = PAGED_COLUMN_GAP;
        const step = vw + gap;
        const totalPages = Math.max(1, Math.ceil((totalW + gap - 2) / step));
        const maxScrollX = Math.max(0, (totalPages - 1) * step);

        this.metrics = {
            viewportWidth: vw,
            viewportHeight: vh,
            totalExtent: maxScrollX + step,
            maxScroll: maxScrollX,
            totalPages,
            step
        };
        this.isDirty = false;

        if (this.currentOffsetX > maxScrollX) {
            this.applyStageOffset(maxScrollX);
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
        this.currentSection = entry.section;
        this.currentOffsetX = 0;
        this.isAnimating = false;
        const elements = document.head.querySelectorAll<HTMLStyleElement | HTMLLinkElement>(
            'style[data-chapter-index], link[data-chapter-index]'
        );
        elements.forEach((el) => {
            if (el.getAttribute('data-chapter-index') !== entry.chapterIndex.toString()) {
                el.remove();
            }
        });
        syncBodyClasses(entry.newBodyClasses, PAGED_PRESERVED_CLASSES);
        resetAnimationLayers(entry.section, 0);
        this.cachedBlocks = Array.from(entry.section.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
        this.lastVisibleBlockIndex = 0;
        this.markDirty();
    }

    getVisibleBlockIndex(section?: HTMLElement): number {
        const sec = section || this.currentSection;
        if (!sec) return this.lastVisibleBlockIndex;
        const blocks = this.cachedBlocks.length > 0 ? this.cachedBlocks : sec;
        const visible = findPagedVisibleBlock(blocks, this.metrics.viewportWidth);
        const idx = visible?.index ?? 0;
        this.lastVisibleBlockIndex = idx;
        return idx;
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
        const absoluteLeft = targetBlock.getBoundingClientRect().left + this.currentOffsetX;
        const targetPage = Math.max(0, Math.floor((absoluteLeft + 2) / step));
        const targetX = Math.min(maxScroll, targetPage * step);

        this.applyStageOffset(targetX);
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(targetX, maxScroll, blockIndex, this.currentSection, undefined, true);
    }

    scrollToOffset(offsetX: number): void {
        const { step, maxScroll } = this.getMetrics();
        const targetPage = Math.max(0, Math.floor((offsetX + 2) / step));
        const targetX = Math.min(maxScroll, targetPage * step);
        this.applyStageOffset(targetX);
        const blockIdx = this.getVisibleBlockIndex();
        this.reportProgress(targetX, maxScroll, blockIdx, this.currentSection, undefined, true);
    }

    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        targetImagePath?: string
    ): void {
        const { maxScroll } = this.measureMetrics(section);
        const chIdx = parseInt(section.getAttribute('data-chapter-index') || '-1', 10);
        const validChIdx = !isNaN(chIdx) && chIdx >= 0 ? chIdx : undefined;

        if (toEnd) {
            this.applyStageOffset(maxScroll);
            this.reportProgress(maxScroll, maxScroll, undefined, section, validChIdx, true);
        } else if (
            (typeof targetImagePath === 'string' && targetImagePath.length > 0) ||
            initialProgress > 0 ||
            (typeof initialBlockIndex === 'number' && initialBlockIndex >= 0)
        ) {
            this.restoreProgressInternal(initialProgress, initialBlockIndex, validChIdx, targetImagePath);
        } else {
            this.applyStageOffset(0);
            this.reportProgress(0, Math.max(1, maxScroll), 0, section, validChIdx, true);
        }
    }

    restoreProgress(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string
    ): void {
        this.getMetrics();
        this.restoreProgressInternal(progress, blockIndex, chapterIndex, targetImagePath);
    }

    private restoreProgressInternal(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string
    ): void {
        const { step, maxScroll, totalPages } = this.metrics;
        const currentSection = this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');

        if (blockIndex === JUMP_TO_END_SENTINEL) {
            this.applyStageOffset(maxScroll);
            this.reportProgress(maxScroll, maxScroll, blockIndex, currentSection, chapterIndex, true);
            return;
        }

        if (currentSection && targetImagePath) {
            const targetImg = findImageElementByPath(currentSection, targetImagePath);
            if (targetImg) {
                const absoluteImgLeft = targetImg.getBoundingClientRect().left + this.currentOffsetX;
                const targetPage = Math.max(0, Math.floor((absoluteImgLeft + 2) / step));
                const targetX = Math.min(maxScroll, targetPage * step);
                this.applyStageOffset(targetX);
                this.reportProgress(targetX, maxScroll, blockIndex ?? 0, currentSection, chapterIndex, true);
                return;
            }
        }

        if (typeof blockIndex === 'number' && blockIndex > 0) {
            const targetBlock = this.cachedBlocks[blockIndex];
            if (targetBlock) {
                const absoluteBlockLeft = targetBlock.getBoundingClientRect().left + this.currentOffsetX;
                const targetPage = Math.max(0, Math.floor((absoluteBlockLeft + 2) / step));
                const targetX = Math.min(maxScroll, targetPage * step);
                this.applyStageOffset(targetX);
                this.lastVisibleBlockIndex = blockIndex;
                this.reportProgress(targetX, maxScroll, blockIndex, currentSection, chapterIndex, true);
                return;
            }
        }

        const clamped = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const targetPage = Math.min(totalPages - 1, Math.floor(clamped * totalPages));
        const targetX = Math.min(maxScroll, targetPage * step);
        this.applyStageOffset(targetX);
        this.reportProgress(targetX, maxScroll, blockIndex, currentSection, chapterIndex, true);
    }

    checkScrollState(currentChapterIndex: number): void {
        const { step, maxScroll, totalPages } = this.getMetrics();
        const clampedX = Math.min(maxScroll, Math.max(0, this.currentOffsetX));
        const percent = maxScroll > 2 ? Math.min(1.0, Math.max(0.0, clampedX / maxScroll)) : 0.0;
        const currentPage = Math.min(totalPages, Math.max(1, Math.round(clampedX / step) + 1));

        this.callbacks?.onProgress({
            percent,
            blockIndex: this.lastVisibleBlockIndex,
            chapterIndex: currentChapterIndex,
            currentPage,
            totalPages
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

        this.callbacks?.onProgress({
            percent,
            blockIndex: resolvedBlockIndex ?? 0,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages
        }, immediate);
    }

    turnNextPage(context: TurnPageContext): void {
        const stage = this.getStageElement();
        if (this.isAnimating) {
            resetAnimationLayers(stage, -this.currentOffsetX);
            this.isAnimating = false;
        }
        const currentChapterIndex = context.currentChapterIndex;
        const totalChapters = context.totalChapters;
        const dragDx = context.fromX !== undefined ? context.fromX : 0;
        const velocity = context.velocity ?? 0;
        const { step, maxScroll } = this.getMetrics();
        const fromOffsetX = this.currentOffsetX;

        if (fromOffsetX >= maxScroll - 5) {
            if (totalChapters === 0 || currentChapterIndex < totalChapters - 1) {
                resetAnimationLayers(stage, -fromOffsetX);
                this.callbacks?.onBoundary('next');
            } else if (dragDx !== 0) {
                this.springBack(dragDx);
            }
            return;
        }

        this.callbacks?.onHaptic?.('turn');
        const nextOffsetX = Math.min(maxScroll, fromOffsetX + step);
        this.currentOffsetX = nextOffsetX;
        const animType = getPageTurnAnimation();
        const remainingPx = Math.max(0, step - Math.abs(dragDx));
        const duration = computeTransitionDuration(remainingPx, velocity);

        executePageTurnTransition({
            stage,
            dragDx,
            fromOffsetX,
            toOffsetX: nextOffsetX,
            direction: 'next',
            animType,
            step,
            duration,
            onCommitTarget: (targetOffsetX) => {
                this.reportProgress(targetOffsetX, maxScroll);
            },
            onStartAnimation: () => {
                this.isAnimating = true;
            },
            onEndAnimation: () => {
                this.isAnimating = false;
            }
        });
    }

    turnPrevPage(context: TurnPageContext): void {
        const stage = this.getStageElement();
        if (this.isAnimating) {
            resetAnimationLayers(stage, -this.currentOffsetX);
            this.isAnimating = false;
        }
        const currentChapterIndex = context.currentChapterIndex;
        const minChapterIndex = context.minChapterIndex ?? 0;
        const dragDx = context.fromX !== undefined ? context.fromX : 0;
        const velocity = context.velocity ?? 0;
        const { step, maxScroll } = this.getMetrics();
        const fromOffsetX = this.currentOffsetX;

        if (fromOffsetX <= 5) {
            if (currentChapterIndex > 0) {
                resetAnimationLayers(stage, -fromOffsetX);
                this.callbacks?.onBoundary('prev');
            } else if (dragDx !== 0) {
                this.springBack(dragDx);
            }
            return;
        }

        this.callbacks?.onHaptic?.('turn');
        const prevOffsetX = Math.max(0, fromOffsetX - step);
        this.currentOffsetX = prevOffsetX;
        const animType = getPageTurnAnimation();
        const remainingPx = Math.max(0, step - Math.abs(dragDx));
        const duration = computeTransitionDuration(remainingPx, velocity);

        executePageTurnTransition({
            stage,
            dragDx,
            fromOffsetX,
            toOffsetX: prevOffsetX,
            direction: 'prev',
            animType,
            step,
            duration,
            onCommitTarget: (targetOffsetX) => {
                this.reportProgress(targetOffsetX, maxScroll);
            },
            onStartAnimation: () => {
                this.isAnimating = true;
            },
            onEndAnimation: () => {
                this.isAnimating = false;
            }
        });
    }

    dragFollow(dx: number): void {
        const stage = this.getStageElement();
        if (this.isAnimating) {
            resetAnimationLayers(stage, -this.currentOffsetX);
            this.isAnimating = false;
        }
        const animType = getPageTurnAnimation();
        applyDragFollow(stage, -this.currentOffsetX, dx, animType);
    }

    cancelDrag(): void {
        resetAnimationLayers(this.getStageElement(), -this.currentOffsetX);
        this.isAnimating = false;
    }

    springBack(fromX: number): void {
        const animType = getPageTurnAnimation();
        executeSpringBackTransition(
            this.getStageElement(),
            -this.currentOffsetX,
            fromX,
            animType,
            () => { this.isAnimating = true; },
            () => { this.isAnimating = false; }
        );
    }

    scrollToEnd(): void {
        const { maxScroll } = this.getMetrics();
        this.applyStageOffset(maxScroll);
    }
}
