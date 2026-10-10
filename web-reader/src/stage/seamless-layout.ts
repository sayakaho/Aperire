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
import { attachChapterDivider } from './divider';
import { mountChapterStyles } from './parser';
import { syncBodyClasses, findFirstVisibleBlock, ensureContainers, scrollByDelta, BLOCK_SELECTOR, type VisibleBlock } from '../utils';

const SEAMLESS_PRESERVED_CLASSES = new Set(['mr-ready', 'mr-mode-paged', 'mr-mode-scroll', 'mr-mode-isolated', 'seamless-mode', 'vertical-mode']);

function getPaddingTop(): number {
    const raw = getComputedStyle(document.documentElement).getPropertyValue('--reader-padding-top');
    return parseFloat(raw) || 0;
}

/**
 * 垂直阅读模式下以 O(log N) 快速查找第一个穿过视口顶端阅读基线的段落块
 */
export function findTopVisibleBlock(container: HTMLElement): VisibleBlock | null {
    return findFirstVisibleBlock(container, (rect) => rect.bottom > 120);
}

/**
 * SeamlessLayout - 垂直连续无缝滚动引擎
 * 专注于 3~5 章对称滑动窗口管理、向前插入上一章时的像素级高度滚动补偿与段落追踪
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

    mount(entry: StageEntry, optionsOrIsolated?: LayoutMountOptions | boolean): void {
        this.stopSmoothScroll();
        const isolated = typeof optionsOrIsolated === 'boolean'
            ? optionsOrIsolated
            : (optionsOrIsolated?.isolated ?? true);
        const { activeStage, offlinePool } = ensureContainers();

        if (isolated) {
            activeStage.innerHTML = '';
            offlinePool.innerHTML = '';
            activeStage.appendChild(entry.section);
            attachChapterDivider(entry.section, entry.chapterIndex);
            mountChapterStyles(entry.chapterIndex, entry.styleElements);
            syncBodyClasses(entry.newBodyClasses, SEAMLESS_PRESERVED_CLASSES);
        } else {
            if (entry.section.parentNode !== activeStage) {
                this.mountSectionInActiveStage(entry.chapterIndex, entry.section, entry.styleElements);
            }
            syncBodyClasses(entry.newBodyClasses, SEAMLESS_PRESERVED_CLASSES);
        }
    }

    mountSectionInActiveStage(
        chapterIndex: number,
        section: HTMLElement,
        styleElements: (HTMLStyleElement | HTMLLinkElement)[]
    ): void {
        const { activeStage, offlinePool } = ensureContainers();
        if (section.parentNode === activeStage) return;

        mountChapterStyles(chapterIndex, styleElements);
        attachChapterDivider(section, chapterIndex);

        if (section.parentNode === offlinePool) {
            offlinePool.removeChild(section);
        }

        const sections = Array.from(activeStage.querySelectorAll<HTMLElement>('section.mr-chapter'));
        let insertBeforeNode: HTMLElement | null = null;
        for (const sec of sections) {
            const idxStr = sec.getAttribute('data-chapter-index');
            if (idxStr !== null && parseInt(idxStr, 10) > chapterIndex) {
                insertBeforeNode = sec;
                break;
            }
        }

        if (insertBeforeNode) {
            // 向前挂载旧章：记录锚点顶部坐标并执行零跳动瞬时滚动补偿
            // 临时禁用 overflowAnchor，防止 Chromium 原生滚动锚定与手动 scrollBy 双重补偿导致跳动
            const prevOverflowAnchor = activeStage.style.overflowAnchor;
            activeStage.style.overflowAnchor = 'none';

            const topBefore = insertBeforeNode.getBoundingClientRect().top;
            activeStage.insertBefore(section, insertBeforeNode);
            const deltaY = insertBeforeNode.getBoundingClientRect().top - topBefore;
            if (deltaY !== 0) {
                window.scrollBy({ top: deltaY, behavior: 'instant' });
            }

            activeStage.style.overflowAnchor = prevOverflowAnchor;
        } else {
            activeStage.appendChild(section);
        }
    }

    getHighestMountedChapterIndex(): number {
        const { activeStage } = ensureContainers();
        const sections = Array.from(activeStage.querySelectorAll<HTMLElement>('section.mr-chapter'));
        let maxIdx = -1;
        for (const sec of sections) {
            const idxStr = sec.getAttribute('data-chapter-index');
            if (idxStr !== null) {
                const idx = parseInt(idxStr, 10);
                if (idx > maxIdx) maxIdx = idx;
            }
        }
        return maxIdx;
    }

    getLowestMountedChapterIndex(): number {
        const { activeStage } = ensureContainers();
        const sections = Array.from(activeStage.querySelectorAll<HTMLElement>('section.mr-chapter'));
        let minIdx = 999999;
        for (const sec of sections) {
            const idxStr = sec.getAttribute('data-chapter-index');
            if (idxStr !== null) {
                const idx = parseInt(idxStr, 10);
                if (idx < minIdx) minIdx = idx;
            }
        }
        return minIdx === 999999 ? -1 : minIdx;
    }

    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number
    ): void {
        if (toEnd) {
            this.scrollToEnd();
        } else if (typeof initialBlockIndex === 'number' && initialBlockIndex > 0) {
            const chIdx = parseInt(section.getAttribute('data-chapter-index') || '-1', 10);
            this.restoreProgress(initialProgress, initialBlockIndex, chIdx);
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
        currentChapterIndex?: number
    ): void {
        const maxScrollY = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
        const { activeStage } = ensureContainers();
        const targetIdx = currentChapterIndex ?? -1;
        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${targetIdx}"]`);

        // 跳转末尾哨兵
        if (blockIndex === JUMP_TO_END_SENTINEL) {
            window.scrollTo({ top: maxScrollY, behavior: 'instant' });
            this.reportProgress(maxScrollY, maxScrollY, 0, currentSection, targetIdx >= 0 ? targetIdx : undefined);
            return;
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

    checkScrollState(
        contextOrIdx: ScrollStateContext | number,
        maybeIsolated?: boolean,
        maybeCallbacks?: {
            onChapterChanged: (newChapterIndex: number) => void;
            onPreload: (nextIdx?: number, prevIdx?: number) => void;
        }
    ): void {
        const isContext = typeof contextOrIdx === 'object';
        const currentChapterIndex = isContext ? contextOrIdx.currentChapterIndex : contextOrIdx;
        const isolated = isContext ? contextOrIdx.isolated : (maybeIsolated ?? true);
        const callbacks = isContext ? {
            onChapterChanged: contextOrIdx.onChapterChanged ?? (() => {}),
            onPreload: contextOrIdx.onPreload ?? (() => {})
        } : maybeCallbacks!;
        const currentY = window.scrollY;
        const totalHeight = document.documentElement.scrollHeight;
        const windowHeight = window.innerHeight;

        if (!isolated) {
            const { activeStage } = ensureContainers();
            const sections = Array.from(activeStage.querySelectorAll<HTMLElement>('section.mr-chapter'));

            let activeSection: HTMLElement | null = null;
            let activeIdx = currentChapterIndex;

            const viewportCenter = windowHeight / 3;
            for (const sec of sections) {
                const r = sec.getBoundingClientRect();
                if (r.top <= viewportCenter && r.bottom > viewportCenter) {
                    activeSection = sec;
                    const idxStr = sec.getAttribute('data-chapter-index');
                    if (idxStr !== null) {
                        activeIdx = parseInt(idxStr, 10);
                        break;
                    }
                }
            }

            if (!activeSection && sections.length > 0) {
                let minDistance = 999999;
                for (const sec of sections) {
                    const r = sec.getBoundingClientRect();
                    const dist = Math.abs(r.top);
                    if (dist < minDistance) {
                        minDistance = dist;
                        activeSection = sec;
                        const idxStr = sec.getAttribute('data-chapter-index');
                        if (idxStr !== null) activeIdx = parseInt(idxStr, 10);
                    }
                }
            }

            const minChapterIndex = isContext ? (contextOrIdx.minChapterIndex ?? 0) : 0;
            if (activeIdx !== currentChapterIndex && activeIdx >= minChapterIndex) {
                callbacks.onChapterChanged(activeIdx);
            }

            if (activeSection) {
                const chapterScrolled = Math.max(0, -activeSection.getBoundingClientRect().top);
                const chapterMaxScroll = activeSection.offsetHeight > windowHeight
                    ? (activeSection.offsetHeight - windowHeight)
                    : Math.max(1, activeSection.offsetHeight);
                const percent = Math.min(1.0, Math.max(0.0, chapterScrolled / chapterMaxScroll));

                let blockIndex = 0;
                const topBlock = findTopVisibleBlock(activeSection);
                if (topBlock) {
                    blockIndex = topBlock.index;
                }

                const step = windowHeight;
                const totalPages = Math.max(1, Math.ceil(activeSection.offsetHeight / step));
                const currentPage = Math.min(totalPages, Math.max(1, Math.floor(percent * totalPages) + 1));
                this.callbacks?.onProgress({
                    percent,
                    blockIndex,
                    chapterIndex: activeIdx,
                    currentPage,
                    totalPages
                });

                if (percent > 0.4) {
                    callbacks.onPreload(activeIdx + 1, undefined);
                } else if (percent < 0.25) {
                    callbacks.onPreload(undefined, activeIdx - 1);
                }
            }
        } else {
            // 垂直单章隔离
            const maxScrollY = Math.max(1, totalHeight - windowHeight);
            const percent = Math.min(1.0, Math.max(0.0, currentY / maxScrollY));

            let blockIndex = 0;
            const { activeStage } = ensureContainers();
            const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${currentChapterIndex}"]`);
            if (currentSection) {
                const topBlock = findTopVisibleBlock(currentSection);
                if (topBlock) blockIndex = topBlock.index;
            }

            const step = windowHeight;
            const totalPages = Math.max(1, Math.ceil(totalHeight / step));
            const currentPage = Math.min(totalPages, Math.max(1, Math.floor(currentY / step) + 1));
            this.callbacks?.onProgress({
                percent,
                blockIndex,
                chapterIndex: currentChapterIndex,
                currentPage,
                totalPages
            });
        }
    }

    reportProgress(
        current: number,
        max: number,
        blockIndex: number = 0,
        section?: HTMLElement | null,
        chapterIndex?: number
    ): void {
        const percent = max > 0 ? Math.min(1.0, Math.max(0.0, current / max)) : 0;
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

        const step = window.innerHeight;
        let totalPages: number;
        let currentPage: number;

        if (targetSection) {
            totalPages = Math.max(1, Math.ceil(targetSection.offsetHeight / step));
            currentPage = Math.min(totalPages, Math.max(1, Math.floor(percent * totalPages) + 1));
        } else {
            totalPages = Math.max(1, Math.ceil(document.documentElement.scrollHeight / step));
            currentPage = Math.min(totalPages, Math.max(1, Math.floor(current / step) + 1));
        }

        this.callbacks?.onProgress({
            percent,
            blockIndex,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages
        }, true);
    }

    turnNextPage(contextOrOverlap: TurnPageContext | number, maybeIsolated?: boolean): void {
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

    turnPrevPage(contextOrOverlap: TurnPageContext | number, maybeIsolated?: boolean): void {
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

    cleanupWindow(centerIndex: number, isolated: boolean, onRemoveStyles: (idx: number) => void): void {
        const { activeStage } = ensureContainers();
        const sections = Array.from(activeStage.querySelectorAll<HTMLElement>('section.mr-chapter'));

        if (isolated) {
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
            return;
        }

        const anchor = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${centerIndex}"]`);
        const topBefore = anchor ? anchor.getBoundingClientRect().top : 0;
        let needsScrollCompensation = false;

        // 卸载视口上方旧章时临时禁用 overflowAnchor，防止 Chromium 原生滚动锚定与手动 scrollByDelta 产生双重补偿跳动
        const prevOverflowAnchor = activeStage.style.overflowAnchor;
        activeStage.style.overflowAnchor = 'none';

        try {
            for (const sec of sections) {
                const idxStr = sec.getAttribute('data-chapter-index');
                if (idxStr === null) continue;
                const idx = parseInt(idxStr, 10);
                if (isNaN(idx)) continue;

                if (idx < centerIndex - 2) {
                    if (sec.parentNode) {
                        sec.parentNode.removeChild(sec);
                    }
                    onRemoveStyles(idx);
                    needsScrollCompensation = true;
                } else if (idx > centerIndex + 2) {
                    if (sec.parentNode) {
                        sec.parentNode.removeChild(sec);
                    }
                    onRemoveStyles(idx);
                }
            }

            if (anchor && needsScrollCompensation) {
                const deltaY = anchor.getBoundingClientRect().top - topBefore;
                if (deltaY !== 0) {
                    scrollByDelta({ top: deltaY, behavior: 'instant' });
                }
            }
        } finally {
            activeStage.style.overflowAnchor = prevOverflowAnchor;
        }
    }
}
