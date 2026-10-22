import type {
    StageEntry,
    LayoutEngine,
    LayoutMountOptions,
    TurnPageContext,
    ScrollStateContext,
    LayoutEngineCallbacks
} from './types';
import { JUMP_TO_END_SENTINEL } from '../types';
import { mountChapterStyles } from './parser';
import { getPageTurnAnimation } from '../store';
import { getScrollWidth, getScrollX, setScrollX, syncBodyClasses, findFirstVisibleBlock, findImageElementByPath, ensureContainers, BLOCK_SELECTOR, type VisibleBlock } from '../utils';
import { executePageTurnTransition, executeSpringBackTransition, resetAnimationLayers, applyDragFollow } from '../motion';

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
export function findPagedVisibleBlock(container: HTMLElement, _windowWidth: number): VisibleBlock | null {
    return findFirstVisibleBlock(container, (rect) => rect.right > 20);
}

/**
 * PagedLayout - 水平多栏分页排版引擎
 * 专注于单章独占 CSS 多栏布局、断列修复、水平翻页动画与段落级进度探查
 */
export class PagedLayout implements LayoutEngine {
    private isAnimating = false;
    private callbacks?: LayoutEngineCallbacks;

    setCallbacks(callbacks: LayoutEngineCallbacks): void {
        this.callbacks = callbacks;
    }

    setIsAnimating(val: boolean): void {
        this.isAnimating = val;
    }

    getIsAnimating(): boolean {
        return this.isAnimating;
    }

    mount(entry: StageEntry, _options?: LayoutMountOptions): void {
        const { activeStage, offlinePool } = ensureContainers();
        activeStage.innerHTML = '';
        offlinePool.innerHTML = '';

        // 水平分页为单章独占视图：卸载其它所有章节在 head 中的样式标签，杜绝跨章 CSS 样式污染
        const elements = document.head.querySelectorAll<HTMLStyleElement | HTMLLinkElement>(
            'style[data-chapter-index], link[data-chapter-index]'
        );
        elements.forEach((el) => {
            if (el.getAttribute('data-chapter-index') !== entry.chapterIndex.toString()) {
                el.remove();
            }
        });

        activeStage.appendChild(entry.section);
        mountChapterStyles(entry.chapterIndex, entry.styleElements);
        syncBodyClasses(entry.newBodyClasses, PAGED_PRESERVED_CLASSES);
        this.updateStageColumnBreaks();
    }

    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        targetImagePath?: string
    ): void {
        const step = window.innerWidth;
        const maxScroll = Math.max(0, getScrollWidth() - step);
        const chIdx = parseInt(section.getAttribute('data-chapter-index') || '-1', 10);
        const validChIdx = !isNaN(chIdx) && chIdx >= 0 ? chIdx : undefined;

        if (toEnd) {
            setScrollX(maxScroll, 'instant');
            this.reportProgress(maxScroll, maxScroll, undefined, section, validChIdx);
        } else if (
            (typeof targetImagePath === 'string' && targetImagePath.length > 0) ||
            initialProgress > 0 ||
            (typeof initialBlockIndex === 'number' && initialBlockIndex >= 0)
        ) {
            this.restoreProgress(initialProgress, initialBlockIndex, validChIdx, targetImagePath);
        } else {
            setScrollX(0, 'instant');
            this.reportProgress(0, Math.max(1, maxScroll), 0, section, validChIdx);
        }
    }

    restoreProgress(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string
    ): void {
        const step = window.innerWidth;
        const maxScrollX = Math.max(0, getScrollWidth() - step);
        const { activeStage } = ensureContainers();
        const currentSection = activeStage.querySelector<HTMLElement>('section.mr-chapter');

        // 跳转末尾哨兵 (Int.MAX_VALUE)
        if (blockIndex === JUMP_TO_END_SENTINEL) {
            setScrollX(maxScrollX, 'instant');
            this.reportProgress(maxScrollX, maxScrollX, blockIndex, currentSection, chapterIndex);
            return;
        }

        // 1. 若指定了目标插图路径，直接靶向定位该图片 DOM 节点所在的分页列
        if (currentSection && targetImagePath) {
            const targetImg = findImageElementByPath(currentSection, targetImagePath);
            if (targetImg) {
                const imgLeft = targetImg.getBoundingClientRect().left + getScrollX();
                const targetPage = Math.max(0, Math.floor((imgLeft + 2) / step));
                const targetX = Math.min(maxScrollX, targetPage * step);
                setScrollX(targetX, 'instant');
                this.reportProgress(targetX, maxScrollX, blockIndex ?? 0, currentSection, chapterIndex);
                return;
            }
        }

        if (currentSection && typeof blockIndex === 'number' && blockIndex > 0) {
            const blocks = Array.from(currentSection.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
            const targetBlock = blocks[blockIndex];
            if (targetBlock) {
                const blockLeft = targetBlock.getBoundingClientRect().left + getScrollX();
                const targetPage = Math.floor((blockLeft + 2) / step);
                const targetX = Math.min(maxScrollX, targetPage * step);
                setScrollX(targetX, 'instant');
                this.reportProgress(targetX, maxScrollX, blockIndex, currentSection, chapterIndex);
                return;
            }
        }

        const clamped = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const totalPages = Math.max(1, Math.ceil((getScrollWidth() - 2) / step));
        const targetPage = Math.min(totalPages - 1, Math.floor(clamped * totalPages));
        const targetX = Math.min(maxScrollX, targetPage * step);
        setScrollX(targetX, 'instant');
        this.reportProgress(targetX, maxScrollX, blockIndex, currentSection, chapterIndex);
    }

    checkScrollState(contextOrIdx: ScrollStateContext | number): void {
        const currentChapterIndex = typeof contextOrIdx === 'number' ? contextOrIdx : contextOrIdx.currentChapterIndex;
        const currentX = getScrollX();
        const windowWidth = window.innerWidth;
        const totalWidth = getScrollWidth();

        const { activeStage } = ensureContainers();
        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${currentChapterIndex}"]`);
        let blockIndex = 0;
        if (currentSection) {
            const topBlock = findPagedVisibleBlock(currentSection, windowWidth);
            if (topBlock) {
                blockIndex = topBlock.index;
            }
        }

        const { percent, currentPage, totalPages } = computePagedPagination(currentX, totalWidth, windowWidth);
        this.callbacks?.onProgress({
            percent,
            blockIndex,
            chapterIndex: currentChapterIndex,
            currentPage,
            totalPages
        }, true);
    }

    reportProgress(
        current: number,
        _max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number
    ): void {
        const targetSection = section || document.querySelector<HTMLElement>('#mr-active-stage > section.mr-chapter');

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
            const topBlock = findPagedVisibleBlock(targetSection, window.innerWidth);
            resolvedBlockIndex = topBlock ? topBlock.index : 0;
        }

        const { percent, currentPage, totalPages } = computePagedPagination(
            current,
            getScrollWidth(),
            window.innerWidth
        );

        this.callbacks?.onProgress({
            percent,
            blockIndex: resolvedBlockIndex ?? 0,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages
        }, true);
    }

    turnNextPage(contextOrIdx: TurnPageContext | number, maybeTotalChapters?: number): void {
        if (this.isAnimating) {
            const { activeStage } = ensureContainers();
            resetAnimationLayers(activeStage);
            this.isAnimating = false;
        }
        const currentChapterIndex = typeof contextOrIdx === 'number' ? contextOrIdx : contextOrIdx.currentChapterIndex;
        const totalChapters = typeof contextOrIdx === 'number' ? (maybeTotalChapters ?? 0) : contextOrIdx.totalChapters;
        const fromX = typeof contextOrIdx === 'object' && contextOrIdx.fromX !== undefined ? contextOrIdx.fromX : 0;
        const step = window.innerWidth;
        const currentX = getScrollX();
        const maxScroll = Math.max(0, getScrollWidth() - step);

        if (currentX >= maxScroll - 5) {
            if (totalChapters === 0 || currentChapterIndex < totalChapters - 1) {
                const { activeStage } = ensureContainers();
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
        const { activeStage } = ensureContainers();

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

    turnPrevPage(contextOrIdx: TurnPageContext | number): void {
        if (this.isAnimating) {
            const { activeStage } = ensureContainers();
            resetAnimationLayers(activeStage);
            this.isAnimating = false;
        }
        const currentChapterIndex = typeof contextOrIdx === 'number' ? contextOrIdx : contextOrIdx.currentChapterIndex;
        const minChapterIndex = typeof contextOrIdx === 'object' ? (contextOrIdx.minChapterIndex ?? 0) : 0;
        const fromX = typeof contextOrIdx === 'object' && contextOrIdx.fromX !== undefined ? contextOrIdx.fromX : 0;
        const step = window.innerWidth;
        const currentX = getScrollX();

        if (currentX <= 5) {
            if (currentChapterIndex > minChapterIndex) {
                const { activeStage } = ensureContainers();
                resetAnimationLayers(activeStage);
                this.callbacks?.onBoundary('prev');
            } else if (fromX !== 0) {
                this.springBack(fromX);
            }
            return;
        }

        this.callbacks?.onHaptic?.('turn');
        const prevX = Math.max(0, currentX - step);
        const maxScroll = Math.max(0, getScrollWidth() - step);
        const animType = getPageTurnAnimation();
        const { activeStage } = ensureContainers();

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
        const { activeStage } = ensureContainers();
        applyDragFollow(activeStage, dx, animType);
    }

    cancelDrag(): void {
        const { activeStage } = ensureContainers();
        resetAnimationLayers(activeStage);
    }

    springBack(fromX: number): void {
        const animType = getPageTurnAnimation();
        const { activeStage } = ensureContainers();
        executeSpringBackTransition(
            activeStage,
            fromX,
            animType,
            () => { this.isAnimating = true; },
            () => { this.isAnimating = false; }
        );
    }

    scrollToEnd(): void {
        const step = window.innerWidth;
        const maxScroll = Math.max(0, getScrollWidth() - step);
        setScrollX(maxScroll, 'instant');
    }

    clearStageColumnBreaks(container?: HTMLElement): void {
        const target = container || document.getElementById('mr-active-stage');
        if (!target) return;
        const patched = target.querySelectorAll<HTMLElement>('[data-col-break-patched]');
        for (let i = 0; i < patched.length; i++) {
            patched[i].style.paddingLeft = '';
            patched[i].removeAttribute('data-col-break-patched');
        }
    }

    updateStageColumnBreaks(): void {
        // 废除导致强制同步重排（Layout Thrashing）的循环 getComputedStyle / getBoundingClientRect 与 paddingLeft 注入
        // 多栏 CSS 断列直接依赖 CSS 规范标准规则（如 break-before: column / page）
        const { activeStage } = ensureContainers();
        this.clearStageColumnBreaks(activeStage);
    }
}
