import type {
    StageEntry,
    LayoutEngine,
    TurnPageContext,
    LayoutEngineCallbacks,
    LayoutMetrics
} from './types';
import { JUMP_TO_END_SENTINEL } from '../types';
import { SpringPhysicsTokens } from '../motion';
import {
    syncBodyClasses,
    findFirstVisibleBlock,
    findImageElementByPath,
    BLOCK_SELECTOR,
    type VisibleBlock
} from '../utils';

const SCROLL_PRESERVED_CLASSES = new Set(['mr-ready', 'mr-mode-paged', 'mr-mode-scroll', 'vertical-mode']);

/**
 * 垂直连续滚动模式下的物理分页与归一化进度度量纯函数
 */
export function computeScrollPagination(
    currentY: number,
    totalHeight: number,
    windowHeight: number
): { percent: number; currentPage: number; totalPages: number } {
    const safeWindowH = Math.max(1, windowHeight);
    const maxScrollY = Math.max(0, totalHeight - safeWindowH);
    const clampedY = Math.min(maxScrollY, Math.max(0, Number.isFinite(currentY) ? currentY : 0));
    const percent = maxScrollY > 2 ? Math.min(1.0, Math.max(0.0, clampedY / maxScrollY)) : 0.0;

    const totalPages = Math.max(1, Math.ceil((totalHeight - 2) / safeWindowH));
    const currentPage = totalPages <= 1
        ? 1
        : Math.min(totalPages, Math.max(1, Math.round(percent * (totalPages - 1)) + 1));

    return { percent, currentPage, totalPages };
}

/**
 * 垂直阅读模式下以 O(log N) 快速查找第一个穿过视口顶端阅读基线的段落块
 */
export function findTopVisibleBlock(containerOrBlocks: HTMLElement | readonly HTMLElement[]): VisibleBlock | null {
    return findFirstVisibleBlock(containerOrBlocks, (rect) => rect.bottom > 120);
}

/**
 * ScrollLayout - 垂直单章滚动引擎
 * 专注于单章渲染、平滑按屏滚动、段落级进度探查与边界触达
 */
export class ScrollLayout implements LayoutEngine {
    private callbacks?: LayoutEngineCallbacks;
    private virtualTargetY: number | null = null;
    private currentVelocity = 0;
    private scrollRafId = 0;
    private cachedBlocks: HTMLElement[] = [];
    private currentSection: HTMLElement | null = null;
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

    stopScroll(): void {
        this.stopSmoothScroll();
    }

    private stopSmoothScroll(): void {
        if (this.scrollRafId) {
            cancelAnimationFrame(this.scrollRafId);
            this.scrollRafId = 0;
        }
        this.virtualTargetY = null;
        this.currentVelocity = 0;
    }

    private triggerSmoothScroll(targetY: number): void {
        this.virtualTargetY = targetY;
        if (this.scrollRafId) {
            // 动力学循环运行中：保留现有瞬时速度 currentVelocity，自然累加冲刺！
            return;
        }

        let lastTime = performance.now();
        const tick = (now: number) => {
            const dt = Math.min(0.064, (now - lastTime) / 1000);
            lastTime = now;

            const nowY = window.scrollY || document.documentElement.scrollTop || 0;
            if (this.virtualTargetY === null) {
                this.scrollRafId = 0;
                this.currentVelocity = 0;
                return;
            }

            const dist = this.virtualTargetY - nowY;
            if (
                Math.abs(dist) < SpringPhysicsTokens.RestDistanceThreshold &&
                Math.abs(this.currentVelocity) < SpringPhysicsTokens.RestVelocityThreshold
            ) {
                window.scrollTo(0, this.virtualTargetY);
                this.virtualTargetY = null;
                this.currentVelocity = 0;
                this.scrollRafId = 0;
                return;
            }

            // 临界阻尼弹簧物理算法：保持速度矢量连续，连击无缝提速
            const force = SpringPhysicsTokens.Stiffness * dist - SpringPhysicsTokens.Damping * this.currentVelocity;
            this.currentVelocity += force * dt;

            const maxSpeed = SpringPhysicsTokens.MaxVelocity;
            this.currentVelocity = Math.max(-maxSpeed, Math.min(maxSpeed, this.currentVelocity));

            const newY = nowY + this.currentVelocity * dt;
            window.scrollTo(0, newY);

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

    /**
     * 唯一的集中只读测量阶段：仅在生命周期边界（挂载就绪、Resize、排版重置）调用
     */
    measureMetrics(section?: HTMLElement): LayoutMetrics {
        const sec = section || this.currentSection;
        if (sec) {
            this.currentSection = sec;
            this.cachedBlocks = Array.from(sec.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
        }
        const vw = Math.max(1, window.innerWidth || 1);
        const vh = Math.max(1, window.innerHeight || 1);
        const totalHeight = sec
            ? Math.max(sec.offsetHeight, document.documentElement?.scrollHeight || 0)
            : (document.documentElement?.scrollHeight || 0);
        const maxScrollY = Math.max(0, totalHeight - vh);
        const totalPages = Math.max(1, Math.ceil((totalHeight - 2) / vh));

        this.metrics = {
            viewportWidth: vw,
            viewportHeight: vh,
            totalExtent: totalHeight,
            maxScroll: maxScrollY,
            totalPages,
            step: vh
        };
        this.isDirty = false;
        return this.metrics;
    }

    updateMetrics(section?: HTMLElement): LayoutMetrics {
        return this.measureMetrics(section);
    }

    mount(entry: StageEntry): void {
        this.stopSmoothScroll();
        this.currentSection = entry.section;
        syncBodyClasses(entry.newBodyClasses, SCROLL_PRESERVED_CLASSES);
        this.cachedBlocks = Array.from(entry.section.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
        this.lastVisibleBlockIndex = 0;
        this.markDirty();
    }

    getVisibleBlockIndex(section?: HTMLElement): number {
        const sec = section || this.currentSection;
        if (!sec) return this.lastVisibleBlockIndex;
        const blocks = this.cachedBlocks.length > 0 ? this.cachedBlocks : sec;
        const visible = findTopVisibleBlock(blocks);
        const idx = visible?.index ?? 0;
        this.lastVisibleBlockIndex = idx;
        return idx;
    }

    scrollToBlock(blockIndex: number): void {
        const { maxScroll } = this.getMetrics();
        if (blockIndex < 0 || (this.cachedBlocks.length > 0 && blockIndex >= this.cachedBlocks.length)) {
            return;
        }

        if (blockIndex === 0 || this.cachedBlocks.length === 0) {
            window.scrollTo({ top: 0, behavior: 'instant' });
            this.lastVisibleBlockIndex = 0;
            this.reportProgress(0, maxScroll, 0, this.currentSection);
            return;
        }

        const targetBlock = this.cachedBlocks[blockIndex];
        const blockTop = targetBlock.getBoundingClientRect().top + window.scrollY;
        const clampedY = Math.min(maxScroll, Math.max(0, blockTop));
        window.scrollTo({ top: clampedY, behavior: 'instant' });
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(clampedY, maxScroll, blockIndex);
    }

    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        targetImagePath?: string
    ): void {
        const { maxScroll } = this.measureMetrics(section);
        if (toEnd) {
            this.scrollToEnd();
        } else if (
            (typeof targetImagePath === 'string' && targetImagePath.length > 0) ||
            (typeof initialBlockIndex === 'number' && initialBlockIndex > 0)
        ) {
            const chIdx = parseInt(section.getAttribute('data-chapter-index') || '-1', 10);
            this.restoreProgress(initialProgress, initialBlockIndex, chIdx, targetImagePath);
        } else if (initialProgress > 0) {
            const targetY = section.offsetTop + Math.floor(maxScroll * initialProgress);
            const clampedY = Math.min(maxScroll, Math.max(0, targetY));
            window.scrollTo({ top: clampedY, behavior: 'instant' });
            this.reportProgress(clampedY, maxScroll, 0, section);
        } else {
            const targetY = section.offsetTop;
            const clampedY = Math.min(maxScroll, Math.max(0, targetY));
            window.scrollTo({ top: clampedY, behavior: 'instant' });
            this.reportProgress(clampedY, maxScroll, 0, section);
        }
    }

    restoreProgress(
        progress: number,
        blockIndex?: number,
        currentChapterIndex?: number,
        targetImagePath?: string
    ): void {
        const { maxScroll } = this.getMetrics();
        const maxScrollY = maxScroll;
        const targetIdx = currentChapterIndex ?? -1;
        const currentSection = this.currentSection;

        // 跳转末尾哨兵
        if (blockIndex === JUMP_TO_END_SENTINEL) {
            window.scrollTo({ top: maxScrollY, behavior: 'instant' });
            this.reportProgress(maxScrollY, maxScrollY, 0, currentSection, targetIdx >= 0 ? targetIdx : undefined);
            return;
        }

        // 1. 若指定了目标插图路径，直接靶向定位该图片 DOM 节点所在的垂直位置
        if (currentSection && targetImagePath) {
            const targetImg = findImageElementByPath(currentSection, targetImagePath);
            if (targetImg) {
                const imgTop = targetImg.getBoundingClientRect().top + window.scrollY;
                const clampedY = Math.min(maxScrollY, Math.max(0, imgTop));
                window.scrollTo({ top: clampedY, behavior: 'instant' });
                this.reportProgress(clampedY, maxScrollY, blockIndex ?? 0, currentSection, targetIdx >= 0 ? targetIdx : undefined);
                return;
            }
        }

        if (typeof blockIndex === 'number' && blockIndex > 0) {
            const targetBlock = this.cachedBlocks[blockIndex];
            if (targetBlock) {
                const blockTop = targetBlock.getBoundingClientRect().top + window.scrollY;
                const clampedY = Math.min(maxScrollY, Math.max(0, blockTop));
                window.scrollTo({ top: clampedY, behavior: 'instant' });
                this.lastVisibleBlockIndex = blockIndex;
                this.reportProgress(clampedY, maxScrollY, blockIndex, currentSection, targetIdx >= 0 ? targetIdx : undefined);
                return;
            }
        }

        const clamped = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const chapterTop = currentSection ? currentSection.offsetTop : 0;
        const targetY = chapterTop + Math.floor(maxScrollY * clamped);
        const clampedY = Math.min(maxScrollY, targetY);
        window.scrollTo({ top: clampedY, behavior: 'instant' });
        this.reportProgress(clampedY, maxScrollY, blockIndex, currentSection, targetIdx >= 0 ? targetIdx : undefined);
    }

    checkScrollState(currentChapterIndex: number): void {
        const currentY = window.scrollY || document.documentElement?.scrollTop || 0;
        const { viewportHeight, totalExtent } = this.getMetrics();

        const { percent, currentPage, totalPages } = computeScrollPagination(
            currentY,
            totalExtent,
            viewportHeight
        );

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
        max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number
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
            console.warn('[ScrollLayout] reportProgress: missing valid chapterIndex, dropped');
            return;
        }

        let resolvedBlockIndex = blockIndex;
        if (resolvedBlockIndex === undefined && targetSection) {
            resolvedBlockIndex = this.getVisibleBlockIndex(targetSection);
        } else if (resolvedBlockIndex !== undefined) {
            this.lastVisibleBlockIndex = resolvedBlockIndex;
        }

        const { viewportHeight, maxScroll } = this.getMetrics();
        const totalHeight = maxScroll > 0 ? maxScroll + viewportHeight : viewportHeight + Math.max(0, max);

        const { percent, currentPage, totalPages } = computeScrollPagination(
            current,
            totalHeight,
            viewportHeight
        );

        this.callbacks?.onProgress({
            percent,
            blockIndex: resolvedBlockIndex ?? 0,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages
        }, true);
    }

    turnNextPage(context: TurnPageContext): void {
        const scrollOverlapPx = context.scrollOverlapPx;
        const { viewportHeight, maxScroll } = this.getMetrics();
        const scrollStep = Math.max(150, viewportHeight - scrollOverlapPx);
        const maxScrollY = maxScroll;
        const currentY = window.scrollY || document.documentElement?.scrollTop || 0;

        const isRolling = this.virtualTargetY !== null && Math.abs(this.virtualTargetY - currentY) > 8;
        const baseY = isRolling ? (this.virtualTargetY as number) : currentY;

        if (baseY >= maxScrollY - 5) {
            this.stopSmoothScroll();
            this.callbacks?.onBoundary('next');
            return;
        }

        const nextTarget = Math.min(maxScrollY, baseY + scrollStep);
        this.triggerSmoothScroll(nextTarget);
    }

    turnPrevPage(context: TurnPageContext): void {
        const scrollOverlapPx = context.scrollOverlapPx;
        const { viewportHeight } = this.getMetrics();
        const scrollStep = Math.max(150, viewportHeight - scrollOverlapPx);
        const currentY = window.scrollY || document.documentElement?.scrollTop || 0;

        const isRolling = this.virtualTargetY !== null && Math.abs(this.virtualTargetY - currentY) > 8;
        const baseY = isRolling ? (this.virtualTargetY as number) : currentY;

        if (baseY <= 5) {
            this.stopSmoothScroll();
            this.callbacks?.onBoundary('prev');
            return;
        }

        const nextTarget = Math.max(0, baseY - scrollStep);
        this.triggerSmoothScroll(nextTarget);
    }

    scrollToEnd(): void {
        this.stopSmoothScroll();
        const { maxScroll } = this.getMetrics();
        window.scrollTo({ top: maxScroll, behavior: 'instant' });
    }
}
