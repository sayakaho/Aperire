import type { StageEntry, LayoutEngine, ScrollProgressInfo } from './types';
import { removeChapterStyles, mountChapterStyles } from './parser';
import { PagedLayout, findPagedVisibleBlock } from './paged-layout';
import { SeamlessLayout, findTopVisibleBlock } from './seamless-layout';
import { ChapterCache } from './cache';
import { Bridge } from '../bridge';
import { readerStore, getMetadata, isPaged, isIsolatedChapters, getScrollOverlapPx } from '../store';
import { ensureImagesLoaded, ensureContainers } from '../utils';
import { animateChapterTransition } from '../motion';

export { ChapterCache } from './cache';

export interface StageEngine {
    initFirstChapter(chapterIndex: number, initialProgress?: number, initialBlockIndex?: number, requestId?: number): void;
    loadChapterSpa(
        url: string,
        chapterIndex: number,
        direction: 'next' | 'prev' | 'jump',
        toEnd: boolean,
        initialProgress?: number,
        initialBlockIndex?: number,
        requestId?: number
    ): Promise<void>;
    restoreProgress(progress: number, blockIndex?: number, requestId?: number, chapterIndex?: number): Promise<void>;
    checkScrollState(): void;
    reportProgress(current: number, max: number, blockIndex?: number, section?: HTMLElement | null, chapterIndex?: number): void;
    getCurrentChapterIndex(): number;
    onIsolatedChaptersChanged?(isolated: boolean): void;
    turnNextPage?(fromX?: number): void;
    turnPrevPage?(fromX?: number): void;
    dragFollow?(dx: number): void;
    cancelDrag?(): void;
    springBack?(fromX: number): void;
    scrollToEnd?(): void;
    stopScroll?(): void;
    isAnimating?(): boolean;
    setAnimating?(val: boolean): void;
    destroy?(): void;
}

/**
 * StageManager - 统一舞台控制器与策略路由器
 * 
 * 核心职责：
 * 1. 章节生命周期与全局单一信任源 (currentChapterIndex)；
 * 2. 调度 ChapterCache 预加载与滑动窗口淘汰；
 * 3. 动态委派排版策略至 LayoutEngine (PagedLayout / SeamlessLayout)；
 * 4. 管理 NavigationAck (RequestId) 防倒流闭环。
 */
export class StageManager implements StageEngine {
    readonly cache = new ChapterCache();
    private isInitialized = false;
    private currentChapterIndex = -1;
    private lastAckRequestId = 0;
    private activeNavigationEpoch = 0;
    private scrollRafId = 0;

    isStageInitialized(): boolean {
        return this.isInitialized;
    }

    readonly pagedLayout = new PagedLayout();
    readonly seamlessLayout = new SeamlessLayout();

    constructor() {
        if (typeof window !== 'undefined') {
            window.addEventListener('resize', this.onResize, { passive: true });
            window.addEventListener('scroll', this.onScrollOrResize, { passive: true });
            window.addEventListener('resize', this.onScrollOrResize, { passive: true });
        }
        const callbacks = {
            onProgress: (info: ScrollProgressInfo, immediate?: boolean) => {
                Bridge.onProgressUpdate(info.percent, info.blockIndex, info.chapterIndex, info.currentPage, info.totalPages, immediate);
            },
            onBoundary: (direction: 'next' | 'prev') => {
                if (direction === 'next') {
                    Bridge.onNextChapter();
                } else {
                    Bridge.onPrevChapter();
                }
            },
            onHaptic: (type: 'boundary' | 'turn') => {
                Bridge.onHaptic(type);
            }
        };
        this.pagedLayout.setCallbacks(callbacks);
        this.seamlessLayout.setCallbacks(callbacks);
    }

    private onScrollOrResize = (): void => {
        if (this.scrollRafId) cancelAnimationFrame(this.scrollRafId);
        this.scrollRafId = requestAnimationFrame(() => {
            this.checkScrollState();
        });
    };

    private onResize = (): void => {
        if (!this.isInitialized) return;
        if (isPaged()) {
            this.pagedLayout.clearStageColumnBreaks();
            this.pagedLayout.updateStageColumnBreaks();
        }
    };

    private notifyNavigationComplete(requestId?: number, chapterIndex?: number, success = true, error?: string): void {
        if (!requestId || requestId <= 0 || requestId <= this.lastAckRequestId) return;
        this.lastAckRequestId = requestId;
        const targetChapter = chapterIndex ?? this.currentChapterIndex;
        Bridge.notifyNavAck(requestId, targetChapter, success, error);
    }

    private getActiveLayoutEngine(): LayoutEngine {
        return isPaged() ? this.pagedLayout : this.seamlessLayout;
    }

    isAnimating(): boolean {
        return this.pagedLayout.getIsAnimating();
    }

    setAnimating(val: boolean): void {
        this.pagedLayout.setIsAnimating(val);
    }

    // ==========================================
    // 基础状态与 SSOT 章节索引
    // ==========================================

    getCurrentChapterIndex(): number {
        const minIdx = getMetadata().minChapterIndex;
        if (this.currentChapterIndex >= minIdx) {
            return this.currentChapterIndex;
        }

        const { activeStage } = ensureContainers();
        const sections = Array.from(activeStage.querySelectorAll<HTMLElement>('section.mr-chapter'));
        if (sections.length === 0) return minIdx;

        if (isPaged() || sections.length === 1) {
            const first = sections[0];
            const parsed = parseInt(first.getAttribute('data-chapter-index') || '', 10);
            if (!isNaN(parsed) && parsed >= minIdx) {
                this.currentChapterIndex = parsed;
                return parsed;
            }
            return minIdx;
        }

        // 垂直多章无缝模式下：以视口中央偏上 (window.innerHeight / 3) 寻找相交 section
        const viewportCenter = window.innerHeight / 3;
        for (const sec of sections) {
            const r = sec.getBoundingClientRect();
            if (r.top <= viewportCenter && r.bottom > viewportCenter) {
                const parsed = parseInt(sec.getAttribute('data-chapter-index') || '', 10);
                if (!isNaN(parsed) && parsed >= minIdx) {
                    this.currentChapterIndex = parsed;
                    return parsed;
                }
            }
        }

        // 备选：距离视口基线最近的 section
        let minDistance = Infinity;
        let candidateIdx = minIdx;
        for (const sec of sections) {
            const r = sec.getBoundingClientRect();
            const dist = Math.abs(r.top - viewportCenter);
            if (dist < minDistance) {
                minDistance = dist;
                const parsed = parseInt(sec.getAttribute('data-chapter-index') || '', 10);
                if (!isNaN(parsed) && parsed >= minIdx) {
                    candidateIdx = parsed;
                }
            }
        }
        this.currentChapterIndex = candidateIdx;
        return candidateIdx;
    }

    // ==========================================
    // 统一数据加载与预加载流水线
    // ==========================================

    private handlePreMount = async (entry: StageEntry): Promise<void> => {
        // 垂直无缝滚动且非单章隔离时，预先解码图片后再插入活动舞台，消灭跳变
        if (!isPaged() && !isIsolatedChapters()) {
            const { offlinePool } = ensureContainers();
            offlinePool.appendChild(entry.section);

            await ensureImagesLoaded(entry.section);
            if (!isPaged() && !isIsolatedChapters()) {
                const highest = this.seamlessLayout.getHighestMountedChapterIndex();
                const lowest = this.seamlessLayout.getLowestMountedChapterIndex();
                if (
                    entry.chapterIndex === highest + 1 ||
                    entry.chapterIndex === lowest - 1 ||
                    Math.abs(entry.chapterIndex - this.currentChapterIndex) <= 1
                ) {
                    this.seamlessLayout.mountSectionInActiveStage(entry.chapterIndex, entry.section, entry.styleElements);
                } else {
                    if (entry.section && entry.section.parentNode === offlinePool) {
                        offlinePool.removeChild(entry.section);
                    }
                }
            } else {
                if (entry.section && entry.section.parentNode === offlinePool) {
                    offlinePool.removeChild(entry.section);
                }
            }
        }
    };

    private loadChapterEntry(chapterIndex: number, fallbackUrl?: string): Promise<StageEntry | null> {
        return this.cache.loadChapterEntry(chapterIndex, fallbackUrl, this.handlePreMount);
    }

    scheduleWindowPreload(centerIndex: number): void {
        this.cache.scheduleWindowPreload(centerIndex, this.handlePreMount);
    }

    // ==========================================
    // 章节生命周期与淘汰 (滑动窗口维护)
    // ==========================================

    private safeCleanupStages(centerIndex: number): void {
        const isolated = isIsolatedChapters();
        const maxDistance = isPaged() ? 1 : (isolated ? 0 : 2);
        if (!isPaged()) {
            this.seamlessLayout.cleanupWindow(centerIndex, isolated, (idx) => {
                removeChapterStyles(idx);
                this.cache.delete(idx);
            });
        }
        for (const [idx, entry] of this.cache.entries()) {
            if (Math.abs(idx - centerIndex) > maxDistance) {
                if (entry.section && entry.section.parentNode) {
                    entry.section.parentNode.removeChild(entry.section);
                }
                removeChapterStyles(idx);
                this.cache.delete(idx);
            }
        }
    }

    // ==========================================
    // 首屏初始化与 SPA 切章
    // ==========================================

    initFirstChapter(
        chapterIndex: number,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        requestId?: number
    ): void {
        const minIdx = getMetadata().minChapterIndex;
        if (chapterIndex < minIdx) {
            chapterIndex = minIdx;
        }

        if (this.isInitialized && this.currentChapterIndex === chapterIndex) {
            document.body.classList.add('mr-ready');
            requestAnimationFrame(() => {
                this.notifyNavigationComplete(requestId, chapterIndex);
            });
            return;
        }

        this.currentChapterIndex = chapterIndex;
        const { activeStage, offlinePool } = ensureContainers();

        const existing = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${chapterIndex}"]`)
            || document.getElementById(`chapter-${chapterIndex}`);

        let currentSection: HTMLElement;
        const allHeadStyles = Array.from(document.head.querySelectorAll<HTMLStyleElement | HTMLLinkElement>(
            'style:not(#mr-initial-theme), link[rel="stylesheet"]:not([href*="__aperire"])'
        ));
        for (const el of allHeadStyles) {
            if (!el.hasAttribute('data-chapter-index')) {
                el.setAttribute('data-chapter-index', chapterIndex.toString());
            }
        }
        const initialStyles = allHeadStyles;

        if (!existing) {
            let section = document.querySelector<HTMLElement>('section.mr-chapter');
            if (!section) {
                section = document.createElement('section');
                section.className = 'mr-chapter';
                section.id = `chapter-${chapterIndex}`;
                section.setAttribute('data-chapter-index', `${chapterIndex}`);
                const wrapper = document.createElement('div');
                wrapper.className = 'mr-content-wrapper';
                while (document.body.firstChild) {
                    const child = document.body.firstChild;
                    if (child === activeStage || child === offlinePool) break;
                    wrapper.appendChild(child);
                }
                section.appendChild(wrapper);
            }
            currentSection = section;
        } else {
            currentSection = existing;
        }

        const entry: StageEntry = {
            chapterIndex,
            section: currentSection,
            newBodyClasses: Array.from(document.body.classList).filter(
                (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode' && cls !== 'seamless-mode'
            ),
            url: window.location.href,
            styleElements: initialStyles
        };
        this.cache.set(chapterIndex, entry);
        if (!this.cache.hasRawHtml(chapterIndex)) {
            this.cache.setRawHtml(chapterIndex, document.documentElement.outerHTML);
        }
        this.getActiveLayoutEngine().mount(entry, { isolated: isIsolatedChapters() });

        const revealStage = () => {
            document.body.classList.add('mr-ready');
            const initialTheme = document.getElementById('mr-initial-theme');
            if (initialTheme) {
                initialTheme.remove();
            }
        };

        const hasInitialOffset = (typeof initialBlockIndex === 'number' && initialBlockIndex > 0) ||
            (initialProgress > 0 && initialProgress <= 1);

        if (!hasInitialOffset) {
            this.reportProgress(0, 100, 0, currentSection, chapterIndex);
        }

        ensureImagesLoaded(currentSection).then(() => {
            requestAnimationFrame(() => {
                if (hasInitialOffset) {
                    this.restoreProgress(initialProgress, initialBlockIndex, undefined, chapterIndex);
                }
                revealStage();
                this.notifyNavigationComplete(requestId, chapterIndex);
            });
        });

        this.scheduleWindowPreload(chapterIndex);
        this.isInitialized = true;
    }

    loadChapterSpa(
        url: string,
        chapterIndex: number,
        direction: 'next' | 'prev' | 'jump',
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        requestId?: number
    ): Promise<void> {
        const meta = getMetadata();
        const minIdx = meta.minChapterIndex;
        if (chapterIndex < minIdx) {
            chapterIndex = minIdx;
            const validUrl = (chapterIndex >= 0 && chapterIndex < meta.chapterUrls.length) ? meta.chapterUrls[chapterIndex] : null;
            if (validUrl) url = validUrl;
        }

        window.history.replaceState(null, '', url);
        this.isInitialized = true;
        const epoch = ++this.activeNavigationEpoch;

        // 1. 若内存缓存已命中
        if (this.cache.has(chapterIndex)) {
            const entry = this.cache.get(chapterIndex)!;
            const engine = this.getActiveLayoutEngine();

            engine.mount(entry, { isolated: isIsolatedChapters() });
            this.currentChapterIndex = chapterIndex;
            engine.scrollToChapter(entry.section, toEnd, initialProgress, initialBlockIndex);
            if (isPaged() || isIsolatedChapters()) {
                animateChapterTransition(entry.section, direction);
            }

            return ensureImagesLoaded(entry.section).then(() => {
                if (this.activeNavigationEpoch !== epoch || this.currentChapterIndex !== chapterIndex) return;
                engine.scrollToChapter(entry.section, toEnd, initialProgress, initialBlockIndex);
                requestAnimationFrame(() => {
                    if (this.activeNavigationEpoch !== epoch) return;
                    this.notifyNavigationComplete(requestId, chapterIndex, true);
                });
                this.scheduleWindowPreload(chapterIndex);
                this.safeCleanupStages(chapterIndex);
            });
        }

        // 2. 目标章节正在并发加载中
        const loadingPromise = this.cache.getLoadingPromise(chapterIndex);
        if (loadingPromise) {
            return loadingPromise.then(() => {
                if (this.activeNavigationEpoch !== epoch) return;
                return this.loadChapterSpa(url, chapterIndex, direction, toEnd, initialProgress, initialBlockIndex, requestId);
            });
        }

        // 3. 首次网络加载目标章节 (绝不盲目清空整个 stages 缓存池)
        return this.loadChapterEntry(chapterIndex, url).then((entry) => {
            if (this.activeNavigationEpoch !== epoch) return;
            if (!entry) {
                console.warn(`[StageManager] Failed to load chapter entry for index: ${chapterIndex}`);
                if (requestId && requestId > 0) {
                    this.notifyNavigationComplete(requestId, chapterIndex, false, 'Chapter entry load failed');
                }
                return;
            }

            const engine = this.getActiveLayoutEngine();
            engine.mount(entry, { isolated: isIsolatedChapters() });
            this.currentChapterIndex = chapterIndex;
            engine.scrollToChapter(entry.section, toEnd, initialProgress, initialBlockIndex);
            if (isPaged() || isIsolatedChapters()) {
                animateChapterTransition(entry.section, direction);
            }

            return ensureImagesLoaded(entry.section).then(() => {
                if (this.activeNavigationEpoch !== epoch || this.currentChapterIndex !== chapterIndex) return;
                engine.scrollToChapter(entry.section, toEnd, initialProgress, initialBlockIndex);
                requestAnimationFrame(() => {
                    if (this.activeNavigationEpoch !== epoch) return;
                    this.notifyNavigationComplete(requestId, chapterIndex, true);
                });
                this.scheduleWindowPreload(chapterIndex);
                this.safeCleanupStages(chapterIndex);
            });
        });
    }

    // ==========================================
    // 进度恢复与定位
    // ==========================================

    restoreProgress(
        progress: number,
        blockIndex?: number,
        requestId?: number,
        chapterIndex?: number
    ): Promise<void> {
        const meta = getMetadata();
        const minIdx = meta.minChapterIndex;
        let targetChapter = (typeof chapterIndex === 'number' && !isNaN(chapterIndex) && chapterIndex >= minIdx)
            ? chapterIndex
            : this.currentChapterIndex;
        if (targetChapter < minIdx) {
            targetChapter = minIdx;
        }
        this.currentChapterIndex = targetChapter;
        const epoch = ++this.activeNavigationEpoch;

        const engine = this.getActiveLayoutEngine();
        const entry = this.cache.get(this.currentChapterIndex);
        const imagesPromise = entry ? ensureImagesLoaded(entry.section) : Promise.resolve();

        return imagesPromise.then(() => {
            if (this.activeNavigationEpoch !== epoch) return;
            requestAnimationFrame(() => {
                if (this.activeNavigationEpoch !== epoch) return;
                engine.restoreProgress(progress, blockIndex, this.currentChapterIndex);
                if (requestId && requestId > 0) {
                    this.notifyNavigationComplete(requestId, this.currentChapterIndex, true);
                }
            });
        });
    }

    // ==========================================
    // 滚动状态感知与进度计算
    // ==========================================

    checkScrollState(): void {
        if (!this.isInitialized) return;

        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().checkScrollState({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            isolated: isIsolatedChapters(),
            onChapterChanged: (newIdx) => {
                this.currentChapterIndex = newIdx;
                const entry = this.cache.get(newIdx);
                if (entry) {
                    mountChapterStyles(newIdx, entry.styleElements);
                }
                Bridge.onChapterChanged(newIdx);
                this.scheduleWindowPreload(newIdx);
                this.safeCleanupStages(newIdx);
            },
            onPreload: (nextIdx, prevIdx) => {
                if (nextIdx !== undefined) {
                    if (nextIdx < totalChapters && !this.cache.has(nextIdx) && !this.cache.isLoading(nextIdx)) {
                        this.loadChapterEntry(nextIdx);
                    }
                }
                if (prevIdx !== undefined) {
                    if (prevIdx >= minChapterIndex && !this.cache.has(prevIdx) && !this.cache.isLoading(prevIdx)) {
                        this.loadChapterEntry(prevIdx);
                    }
                }
            }
        });
    }

    reportProgress(
        current: number,
        max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number
    ): void {
        const targetChapter = (typeof chapterIndex === 'number' && chapterIndex >= 0)
            ? chapterIndex
            : (this.currentChapterIndex >= 0 ? this.currentChapterIndex : undefined);
        this.getActiveLayoutEngine().reportProgress(current, max, blockIndex ?? 0, section, targetChapter);
    }

    // ==========================================
    // 翻页操作
    // ==========================================

    turnNextPage(fromX: number = 0): void {
        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().turnNextPage({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            totalChapters,
            scrollOverlapPx: getScrollOverlapPx(),
            isolated: isIsolatedChapters(),
            fromX,
        });
    }

    turnPrevPage(fromX: number = 0): void {
        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().turnPrevPage({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            totalChapters,
            scrollOverlapPx: getScrollOverlapPx(),
            isolated: isIsolatedChapters(),
            fromX,
        });
    }

    dragFollow(dx: number): void {
        if (isPaged()) {
            this.pagedLayout.dragFollow(dx);
        }
    }

    cancelDrag(): void {
        if (isPaged()) {
            this.pagedLayout.cancelDrag();
        }
    }

    springBack(fromX: number): void {
        if (isPaged()) {
            this.pagedLayout.springBack(fromX);
        }
    }

    handleDragEnd(dx: number, duration: number): void {
        const step = window.innerWidth;
        const velocity = duration > 0 ? dx / duration : 0;
        const threshold = step * 0.20;

        const shouldTurnNext = (dx < -threshold || velocity < -0.40) && dx < 0;
        const shouldTurnPrev = (dx > threshold || velocity > 0.40) && dx > 0;

        if (shouldTurnNext) {
            this.turnNextPage(dx);
        } else if (shouldTurnPrev) {
            this.turnPrevPage(dx);
        } else {
            this.springBack(dx);
        }
    }

    scrollToEnd(): void {
        if (isPaged()) {
            this.pagedLayout.scrollToEnd();
        } else {
            ensureImagesLoaded(document.body).then(() => {
                this.seamlessLayout.scrollToEnd();
            });
        }
    }

    stopScroll(): void {
        this.getActiveLayoutEngine().stopScroll?.();
    }

    // ==========================================
    // 模式切换与隔离变化
    // ==========================================

    onIsolatedChaptersChanged(isolated: boolean): void {
        if (isPaged()) {
            this.pagedLayout.updateStageColumnBreaks();
            return;
        }

        if (!isolated) {
            const nextEntry = this.cache.get(this.currentChapterIndex + 1);
            const prevEntry = this.cache.get(this.currentChapterIndex - 1);
            if (nextEntry && nextEntry.section) {
                this.seamlessLayout.mountSectionInActiveStage(this.currentChapterIndex + 1, nextEntry.section, nextEntry.styleElements);
            }
            if (prevEntry && prevEntry.section) {
                this.seamlessLayout.mountSectionInActiveStage(this.currentChapterIndex - 1, prevEntry.section, prevEntry.styleElements);
            }
            this.scheduleWindowPreload(this.currentChapterIndex);
        } else {
            this.safeCleanupStages(this.currentChapterIndex);
        }
    }

    onPageModeChanged(wasPaged?: boolean): void {
        const currentIdx = this.getCurrentChapterIndex();
        const { activeStage, offlinePool } = ensureContainers();

        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${currentIdx}"]`);
        let currentBlockIndex = 0;
        if (currentSection) {
            const isPrevPaged = wasPaged ?? !isPaged();
            const block = isPrevPaged
                ? findPagedVisibleBlock(currentSection, window.innerWidth)
                : findTopVisibleBlock(currentSection);
            if (block) {
                currentBlockIndex = block.index;
            }
        }

        this.pagedLayout.clearStageColumnBreaks(activeStage);
        offlinePool.innerHTML = '';
        activeStage.style.transform = '';
        window.scrollTo({ left: 0, top: 0, behavior: 'instant' });

        // 模式切换时：仅移除其它章节的样式并从 DOM 中分离，保留 cache.stages 内存条目，实现真正的零网络请求切换
        for (const [idx, cachedEntry] of this.cache.entries()) {
            if (idx !== currentIdx) {
                removeChapterStyles(idx);
                if (cachedEntry.section && cachedEntry.section.parentNode) {
                    cachedEntry.section.parentNode.removeChild(cachedEntry.section);
                }
            }
        }

        const entry = this.cache.get(currentIdx);
        if (entry) {
            const engine = this.getActiveLayoutEngine();
            engine.mount(entry, { isolated: isIsolatedChapters() });
            engine.restoreProgress(0, currentBlockIndex, currentIdx);
            this.safeCleanupStages(currentIdx);
            if (!isPaged() && !isIsolatedChapters()) {
                this.scheduleWindowPreload(currentIdx);
            }
        } else {
            this.isInitialized = false;
            this.initFirstChapter(currentIdx);
        }
    }

    destroy(): void {
        window.removeEventListener('resize', this.onResize);
        window.removeEventListener('scroll', this.onScrollOrResize);
        window.removeEventListener('resize', this.onScrollOrResize);
        if (this.scrollRafId) {
            cancelAnimationFrame(this.scrollRafId);
            this.scrollRafId = 0;
        }
        for (const idx of this.cache.keys()) {
            removeChapterStyles(idx);
        }
        this.cache.clear();
        this.isInitialized = false;
        this.currentChapterIndex = -1;
        this.lastAckRequestId = 0;
    }
}

export const stageManager = new StageManager();

readerStore.subscribeKey('layout', (curr, prev) => {
    if (!stageManager.isStageInitialized()) return;
    if (curr.isolated !== prev.isolated) {
        stageManager.onIsolatedChaptersChanged(curr.isolated);
    }
    if ((curr.mode === 'paged') !== (prev.mode === 'paged')) {
        stageManager.onPageModeChanged(prev.mode === 'paged');
    }
});
