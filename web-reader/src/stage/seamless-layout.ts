import type {
    StageEntry,
    LayoutEngine,
    LayoutMountOptions,
    TurnPageContext,
    ScrollStateContext,
    LayoutEngineCallbacks
} from './types';
import { JUMP_TO_END_SENTINEL } from '../types';
import { SpringPhysicsTokens } from '../motion/tokens';
import { mountChapterStyles } from './parser';
import { syncBodyClasses, findFirstVisibleBlock, findImageElementByPath, ensureContainers, BLOCK_SELECTOR, type VisibleBlock } from '../utils';

const SEAMLESS_PRESERVED_CLASSES = new Set(['mr-ready', 'mr-mode-paged', 'mr-mode-scroll', 'vertical-mode']);

function getPaddingTop(): number {
    const raw = getComputedStyle(document.documentElement).getPropertyValue('--reader-padding-top');
    return parseFloat(raw) || 0;
}

/**
 * 垂直连续滚动模式下的物理分页与归一化进度度量纯函数。
 *
 * 采用有效翻页步长 (windowHeight - scrollOverlapPx) 与视觉中线四舍五入映射，
 * 确保滚过半屏时切页、滚到底部 100% 抵达末页、按键翻页严格单调递增 1 页。
 */
export function computeSeamlessPagination(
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
export function findTopVisibleBlock(container: HTMLElement): VisibleBlock | null {
    return findFirstVisibleBlock(container, (rect) => rect.bottom > 120);
}

/**
 * SeamlessLayout - 垂直单章滚动引擎
 * 专注于单章渲染、平滑按屏滚动、段落级进度探查与边界触达
 */
export class SeamlessLayout implements LayoutEngine {
    private callbacks?: LayoutEngineCallbacks;
    private virtualTargetY: number | null = null;
    private currentVelocity = 0;
    private scrollRafId = 0;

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

    mount(entry: StageEntry, _options?: LayoutMountOptions | boolean): void {
        this.stopSmoothScroll();
        const { activeStage, offlinePool } = ensureContainers();

        activeStage.innerHTML = '';
        offlinePool.innerHTML = '';
        activeStage.appendChild(entry.section);
        mountChapterStyles(entry.chapterIndex, entry.styleElements);
        syncBodyClasses(entry.newBodyClasses, SEAMLESS_PRESERVED_CLASSES);
    }

    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        targetImagePath?: string
    ): void {
        if (toEnd) {
            this.scrollToEnd();
        } else if (
            (typeof targetImagePath === 'string' && targetImagePath.length > 0) ||
            (typeof initialBlockIndex === 'number' && initialBlockIndex > 0)
        ) {
            const chIdx = parseInt(section.getAttribute('data-chapter-index') || '-1', 10);
            this.restoreProgress(initialProgress, initialBlockIndex, chIdx, targetImagePath);
        } else if (initialProgress > 0) {
            const chapterMaxScroll = Math.max(1, section.offsetHeight - window.innerHeight);
            const targetY = section.offsetTop + Math.floor(chapterMaxScroll * initialProgress);
            window.scrollTo({ top: targetY, behavior: 'instant' });
            this.reportProgress(targetY, document.documentElement.scrollHeight - window.innerHeight, 0, section);
        } else {
            const targetY = section.offsetTop;
            window.scrollTo({ top: targetY, behavior: 'instant' });
            this.reportProgress(targetY, document.documentElement.scrollHeight - window.innerHeight, 0, section);
        }
    }

    restoreProgress(
        progress: number,
        blockIndex?: number,
        currentChapterIndex?: number,
        targetImagePath?: string
    ): void {
        const maxScrollY = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
        const { activeStage } = ensureContainers();
        const targetIdx = currentChapterIndex ?? -1;
        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${targetIdx}"]`)
            || activeStage.querySelector<HTMLElement>('section.mr-chapter');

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
                const topPadding = getPaddingTop();
                const targetY = Math.max(0, imgTop - topPadding);
                const clampedY = Math.min(maxScrollY, targetY);
                window.scrollTo({ top: clampedY, behavior: 'instant' });
                this.reportProgress(clampedY, maxScrollY, blockIndex ?? 0, currentSection, targetIdx >= 0 ? targetIdx : undefined);
                return;
            }
        }

        if (currentSection && typeof blockIndex === 'number' && blockIndex > 0) {
            const blocks = Array.from(currentSection.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
            const targetBlock = blocks[blockIndex];
            if (targetBlock) {
                const blockTop = targetBlock.getBoundingClientRect().top + window.scrollY;
                const topPadding = getPaddingTop();
                const targetY = Math.max(0, blockTop - topPadding);
                const clampedY = Math.min(maxScrollY, targetY);
                window.scrollTo({ top: clampedY, behavior: 'instant' });
                this.reportProgress(clampedY, maxScrollY, blockIndex, currentSection, targetIdx >= 0 ? targetIdx : undefined);
                return;
            }
        }

        const clamped = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const chapterHeight = currentSection ? currentSection.offsetHeight : document.documentElement.scrollHeight;
        const chapterTop = currentSection ? currentSection.offsetTop : 0;
        const chapterMaxScroll = Math.max(1, chapterHeight - window.innerHeight);
        const targetY = chapterTop + Math.floor(chapterMaxScroll * clamped);
        const clampedY = Math.min(maxScrollY, targetY);
        window.scrollTo({ top: clampedY, behavior: 'instant' });
        this.reportProgress(clampedY, maxScrollY, blockIndex, currentSection, targetIdx >= 0 ? targetIdx : undefined);
    }

    checkScrollState(contextOrIdx: ScrollStateContext | number): void {
        const isContext = typeof contextOrIdx === 'object';
        const currentChapterIndex = isContext ? contextOrIdx.currentChapterIndex : contextOrIdx;
        const currentY = window.scrollY || document.documentElement?.scrollTop || 0;
        const windowHeight = window.innerHeight;

        let blockIndex = 0;
        const { activeStage } = ensureContainers();
        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${currentChapterIndex}"]`);
        if (currentSection) {
            const topBlock = findTopVisibleBlock(currentSection);
            if (topBlock) blockIndex = topBlock.index;
        }

        const totalHeight = currentSection
            ? Math.max(currentSection.offsetHeight, document.documentElement.scrollHeight)
            : document.documentElement.scrollHeight;
        const { percent, currentPage, totalPages } = computeSeamlessPagination(
            currentY,
            totalHeight,
            windowHeight
        );

        this.callbacks?.onProgress({
            percent,
            blockIndex,
            chapterIndex: currentChapterIndex,
            currentPage,
            totalPages
        });
    }

    reportProgress(
        current: number,
        max: number,
        blockIndex: number = 0,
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
            console.warn('[SeamlessLayout] reportProgress: missing valid chapterIndex, dropped');
            return;
        }

        const windowHeight = window.innerHeight;
        const docScrollHeight = document.documentElement?.scrollHeight || 0;
        const rawTotalHeight = targetSection
            ? Math.max(targetSection.offsetHeight || 0, docScrollHeight)
            : docScrollHeight;
        const totalHeight = rawTotalHeight > 0 ? rawTotalHeight : windowHeight + Math.max(0, max);

        const { percent, currentPage, totalPages } = computeSeamlessPagination(
            current,
            totalHeight,
            windowHeight
        );

        this.callbacks?.onProgress({
            percent,
            blockIndex,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages
        }, true);
    }

    turnNextPage(contextOrOverlap: TurnPageContext | number): void {
        const isContext = typeof contextOrOverlap === 'object';
        const scrollOverlapPx = isContext ? contextOrOverlap.scrollOverlapPx : contextOrOverlap;
        const scrollStep = Math.max(150, window.innerHeight - scrollOverlapPx);
        const maxScrollY = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
        const currentY = window.scrollY || document.documentElement.scrollTop || 0;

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

    turnPrevPage(contextOrOverlap: TurnPageContext | number): void {
        const isContext = typeof contextOrOverlap === 'object';
        const scrollOverlapPx = isContext ? contextOrOverlap.scrollOverlapPx : contextOrOverlap;
        const scrollStep = Math.max(150, window.innerHeight - scrollOverlapPx);
        const currentY = window.scrollY || document.documentElement.scrollTop || 0;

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
        const maxScrollY = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
        window.scrollTo({ top: maxScrollY, behavior: 'instant' });
    }

    cleanupWindow(centerIndex: number, onRemoveStyles: (idx: number) => void): void {
        const { activeStage } = ensureContainers();
        const sections = Array.from(activeStage.querySelectorAll<HTMLElement>('section.mr-chapter'));
        for (const sec of sections) {
            const idxStr = sec.getAttribute('data-chapter-index');
            if (idxStr === null) continue;
            const idx = parseInt(idxStr, 10);
            if (isNaN(idx)) continue;
            if (idx !== centerIndex) {
                if (sec.parentNode) {
                    sec.parentNode.removeChild(sec);
                }
                onRemoveStyles(idx);
            }
        }
    }
}
