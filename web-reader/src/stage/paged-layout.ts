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
    getScrollWidth,
    getScrollX,
    setScrollX,
    syncBodyClasses,
    findFirstVisibleBlock,
    findImageElementByPath,
    ensureActiveStage,
    BLOCK_SELECTOR,
    type VisibleBlock
} from '../utils';
import {
    executePageTurnTransition,
    executeSpringBackTransition,
    resetAnimationLayers,
    applyDragFollow
} from '../motion';

const PAGED_PRESERVED_CLASSES = new Set(['mr-ready', 'mr-mode-paged', 'mr-mode-scroll', 'paged-mode']);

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
 * PagedLayout - 水平多栏分页排版引擎
 * 专注于单章独占 CSS 多栏布局、断列修复、水平翻页动画与段落级进度探查
 */
export class PagedLayout implements LayoutEngine {
    private isAnimating = false;
    private callbacks?: LayoutEngineCallbacks;
    private currentSection: HTMLElement | null = null;
    private cachedBlocks: HTMLElement[] = [];
    private lastVisibleBlockIndex = 0;

    // 纯内存度量缓存与脏标记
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
     * 严禁在手势和滚动帧中频繁调用
     */
    measureMetrics(section?: HTMLElement): LayoutMetrics {
        const sec = section || this.currentSection;
        if (sec) {
            this.currentSection = sec;
            this.cachedBlocks = Array.from(sec.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
        }
        const vw = Math.max(1, window.innerWidth || 1);
        const vh = Math.max(1, window.innerHeight || 1);
        const totalW = getScrollWidth();
        const maxScrollX = Math.max(0, totalW - vw);
        const totalPages = Math.max(1, Math.ceil((totalW - 2) / vw));

        this.metrics = {
            viewportWidth: vw,
            viewportHeight: vh,
            totalExtent: totalW,
            maxScroll: maxScrollX,
            totalPages,
            step: vw
        };
        this.isDirty = false;
        return this.metrics;
    }

    updateMetrics(section?: HTMLElement): LayoutMetrics {
        return this.measureMetrics(section);
    }

    mount(entry: StageEntry): void {
        this.currentSection = entry.section;
        const elements = document.head.querySelectorAll<HTMLStyleElement | HTMLLinkElement>(
            'style[data-chapter-index], link[data-chapter-index]'
        );
        elements.forEach((el) => {
            if (el.getAttribute('data-chapter-index') !== entry.chapterIndex.toString()) {
                el.remove();
            }
        });
        syncBodyClasses(entry.newBodyClasses, PAGED_PRESERVED_CLASSES);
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
            setScrollX(0, 'instant');
            this.lastVisibleBlockIndex = 0;
            this.reportProgress(0, maxScroll, 0, this.currentSection, undefined, true);
            return;
        }

        const targetBlock = this.cachedBlocks[blockIndex];
        const blockLeft = targetBlock.getBoundingClientRect().left + getScrollX();
        const targetPage = Math.floor((blockLeft + 2) / step);
        const targetX = Math.min(maxScroll, targetPage * step);

        setScrollX(targetX, 'instant');
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(targetX, maxScroll, blockIndex, this.currentSection, undefined, true);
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
            setScrollX(maxScroll, 'instant');
            this.reportProgress(maxScroll, maxScroll, undefined, section, validChIdx, true);
        } else if (
            (typeof targetImagePath === 'string' && targetImagePath.length > 0) ||
            initialProgress > 0 ||
            (typeof initialBlockIndex === 'number' && initialBlockIndex >= 0)
        ) {
            this.restoreProgressInternal(initialProgress, initialBlockIndex, validChIdx, targetImagePath);
        } else {
            setScrollX(0, 'instant');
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
        const currentSection = this.currentSection || document.querySelector<HTMLElement>('#mr-active-stage > section.mr-chapter');

        // 跳转末尾哨兵 (Int.MAX_VALUE)
        if (blockIndex === JUMP_TO_END_SENTINEL) {
            setScrollX(maxScroll, 'instant');
            this.reportProgress(maxScroll, maxScroll, blockIndex, currentSection, chapterIndex, true);
            return;
        }

        // 1. 若指定了目标插图路径，直接靶向定位该图片 DOM 节点所在的分页列
        if (currentSection && targetImagePath) {
            const targetImg = findImageElementByPath(currentSection, targetImagePath);
            if (targetImg) {
                const imgLeft = targetImg.getBoundingClientRect().left + getScrollX();
                const targetPage = Math.max(0, Math.floor((imgLeft + 2) / step));
                const targetX = Math.min(maxScroll, targetPage * step);
                setScrollX(targetX, 'instant');
                this.reportProgress(targetX, maxScroll, blockIndex ?? 0, currentSection, chapterIndex, true);
                return;
            }
        }

        if (typeof blockIndex === 'number' && blockIndex > 0) {
            const targetBlock = this.cachedBlocks[blockIndex];
            if (targetBlock) {
                const blockLeft = targetBlock.getBoundingClientRect().left + getScrollX();
                const targetPage = Math.floor((blockLeft + 2) / step);
                const targetX = Math.min(maxScroll, targetPage * step);
                setScrollX(targetX, 'instant');
                this.lastVisibleBlockIndex = blockIndex;
                this.reportProgress(targetX, maxScroll, blockIndex, currentSection, chapterIndex, true);
                return;
            }
        }

        const clamped = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const targetPage = Math.min(totalPages - 1, Math.floor(clamped * totalPages));
        const targetX = Math.min(maxScroll, targetPage * step);
        setScrollX(targetX, 'instant');
        this.reportProgress(targetX, maxScroll, blockIndex, currentSection, chapterIndex, true);
    }

    checkScrollState(currentChapterIndex: number): void {
        const currentX = getScrollX();
        const { step, maxScroll, totalPages } = this.getMetrics();
        const clampedX = Math.min(maxScroll, Math.max(0, Number.isFinite(currentX) ? currentX : 0));
        const percent = maxScroll > 2 ? Math.min(1.0, Math.max(0.0, clampedX / maxScroll)) : 0.0;
        const currentPage = Math.min(totalPages, Math.max(1, Math.round(clampedX / step) + 1));

        // 读写分离：在滚动帧中禁止调用 getBoundingClientRect()，使用低频缓存的 lastVisibleBlockIndex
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
        const targetSection = section || this.currentSection || document.querySelector<HTMLElement>('#mr-active-stage > section.mr-chapter');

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
        if (this.isAnimating) {
            const activeStage = ensureActiveStage();
            resetAnimationLayers(activeStage);
            this.isAnimating = false;
        }
        const currentChapterIndex = context.currentChapterIndex;
        const totalChapters = context.totalChapters;
        const fromX = context.fromX !== undefined ? context.fromX : 0;
        const { step, maxScroll } = this.getMetrics();
        const currentX = getScrollX();

        if (currentX >= maxScroll - 5) {
            if (totalChapters === 0 || currentChapterIndex < totalChapters - 1) {
                const activeStage = ensureActiveStage();
                resetAnimationLayers(activeStage);
                this.callbacks?.onBoundary('next');
            } else if (fromX !== 0) {
                this.springBack(fromX);
            }
            return;
        }

        this.callbacks?.onHaptic?.('turn');
        const nextX = Math.min(maxScroll, currentX + step);
        const animType = getPageTurnAnimation();
        const activeStage = ensureActiveStage();

        executePageTurnTransition({
            stage: activeStage,
            fromX,
            currentX,
            toTargetX: nextX,
            direction: 'next',
            animType,
            step,
            onApplyScroll: (targetX) => {
                setScrollX(targetX, 'instant');
                this.reportProgress(targetX, maxScroll);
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
        if (this.isAnimating) {
            const activeStage = ensureActiveStage();
            resetAnimationLayers(activeStage);
            this.isAnimating = false;
        }
        const currentChapterIndex = context.currentChapterIndex;
        const minChapterIndex = context.minChapterIndex ?? 0;
        const fromX = context.fromX !== undefined ? context.fromX : 0;
        const { step, maxScroll } = this.getMetrics();
        const currentX = getScrollX();

        if (currentX <= 5) {
            if (currentChapterIndex > minChapterIndex) {
                const activeStage = ensureActiveStage();
                resetAnimationLayers(activeStage);
                this.callbacks?.onBoundary('prev');
            } else if (fromX !== 0) {
                this.springBack(fromX);
            }
            return;
        }

        this.callbacks?.onHaptic?.('turn');
        const prevX = Math.max(0, currentX - step);
        const animType = getPageTurnAnimation();
        const activeStage = ensureActiveStage();

        executePageTurnTransition({
            stage: activeStage,
            fromX,
            currentX,
            toTargetX: prevX,
            direction: 'prev',
            animType,
            step,
            onApplyScroll: (targetX) => {
                setScrollX(targetX, 'instant');
                this.reportProgress(targetX, maxScroll);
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
        const animType = getPageTurnAnimation();
        const activeStage = ensureActiveStage();
        applyDragFollow(activeStage, dx, animType);
    }

    cancelDrag(): void {
        const activeStage = ensureActiveStage();
        resetAnimationLayers(activeStage);
    }

    springBack(fromX: number): void {
        const animType = getPageTurnAnimation();
        const activeStage = ensureActiveStage();
        executeSpringBackTransition(
            activeStage,
            fromX,
            animType,
            () => { this.isAnimating = true; },
            () => { this.isAnimating = false; }
        );
    }

    scrollToEnd(): void {
        const { maxScroll } = this.getMetrics();
        setScrollX(maxScroll, 'instant');
    }
}
