import type { StageEntry, LayoutEngine, ScrollProgressInfo } from './types';
import { removeChapterStyles } from './parser';
import { PagedLayout } from './paged-layout';
import { ScrollLayout } from './scroll-layout';
import { ChapterCache } from './cache';
import { Bridge } from '../bridge';
import { readerStore, getMetadata, isPaged, getScrollOverlapPx } from '../store';
import { ensureImagesLoaded, ensureActiveStage } from '../utils';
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
        requestId?: number,
        targetImagePath?: string
    ): Promise<void>;
    restoreProgress(progress: number, blockIndex?: number, requestId?: number, chapterIndex?: number, targetImagePath?: string): Promise<void>;
    checkScrollState(): void;
    reportProgress(current: number, max: number, blockIndex?: number, section?: HTMLElement | null, chapterIndex?: number, immediate?: boolean): void;
    getCurrentChapterIndex(): number;
    turnNextPage(fromX?: number): void;
    turnPrevPage(fromX?: number): void;
    dragFollow(dx: number): void;
    cancelDrag(): void;
    springBack(fromX: number): void;
    scrollToEnd(): void;
    stopScroll(): void;
    notifyUserInteraction?(): void;
    isAnimating(): boolean;
    setAnimating(val: boolean): void;
    destroy(): void;
}

/**
 * StageManager - 统一舞台控制器与策略路由器
 *
 * 核心职责：
 * 1. 章节生命周期与全局单一信任源 (currentChapterIndex)；
 * 2. 调度 ChapterCache 预加载与非当前章节缓存淘汰；
 * 3. 动态委派排版策略至 LayoutEngine (PagedLayout / ScrollLayout)；
 * 4. 管理 NavigationAck (RequestId) 防倒流闭环。
 */
export class StageManager implements StageEngine {
    readonly cache = new ChapterCache();
    private isInitialized = false;
    private currentChapterIndex = -1;
    private lastAckRequestId = 0;
    private activeNavigationEpoch = 0;
    private userInteractionEpoch = 0;
    private scrollRafId = 0;

    isStageInitialized(): boolean {
        return this.isInitialized;
    }

    readonly pagedLayout = new PagedLayout();
    readonly scrollLayout = new ScrollLayout();

    constructor() {
        if (typeof window !== 'undefined') {
            window.addEventListener('scroll', this.onScrollOrResize, { passive: true });
            window.addEventListener('resize', this.onScrollOrResize, { passive: true });
            window.addEventListener('touchstart', this.onUserInteraction, { passive: true });
            window.addEventListener('wheel', this.onUserInteraction, { passive: true });
            window.addEventListener('keydown', this.onUserInteraction, { passive: true });
        }
        const callbacks = {
            onProgress: (info: ScrollProgressInfo, immediate?: boolean) => {
                Bridge.onProgressUpdate(
                    info.percent,
                    info.blockIndex,
                    info.chapterIndex,
                    info.currentPage,
                    info.totalPages,
                    immediate,
                    this.activeNavigationEpoch
                );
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
        this.scrollLayout.setCallbacks(callbacks);
    }

    notifyUserInteraction(): void {
        this.userInteractionEpoch = this.activeNavigationEpoch;
    }

    private onUserInteraction = (): void => {
        this.userInteractionEpoch = this.activeNavigationEpoch;
    };

    private onScrollOrResize = (): void => {
        if (this.scrollRafId) cancelAnimationFrame(this.scrollRafId);
        this.scrollRafId = requestAnimationFrame(() => {
            this.checkScrollState();
        });
    };

    private notifyNavigationComplete(requestId?: number, chapterIndex?: number, success = true, error?: string): void {
        if (!requestId || requestId <= 0 || requestId <= this.lastAckRequestId) return;
        this.lastAckRequestId = requestId;
        const targetChapter = chapterIndex ?? this.currentChapterIndex;
        Bridge.notifyNavAck(requestId, targetChapter, success, error);
    }

    private getActiveLayoutEngine(): LayoutEngine {
        return isPaged() ? this.pagedLayout : this.scrollLayout;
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

        const activeStage = ensureActiveStage();
        const first = activeStage.querySelector<HTMLElement>('section.mr-chapter');
        if (first) {
            const parsed = parseInt(first.getAttribute('data-chapter-index') || '', 10);
            if (!isNaN(parsed) && parsed >= minIdx) {
                this.currentChapterIndex = parsed;
                return parsed;
            }
        }
        return minIdx;
    }

    // ==========================================
    // 统一数据加载与预加载流水线
    // ==========================================

    scheduleWindowPreload(centerIndex: number): void {
        this.cache.scheduleWindowPreload(centerIndex);
    }

    // ==========================================
    // 章节生命周期与淘汰 (单章/邻章缓存维护)
    // ==========================================

    private safeCleanupStages(centerIndex: number): void {
        for (const [idx, entry] of this.cache.entries()) {
            if (Math.abs(idx - centerIndex) > 1) {
                entry.section.remove();
                removeChapterStyles(idx);
                this.cache.delete(idx);
            }
        }
    }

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
        const activeStage = ensureActiveStage();

        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${chapterIndex}"]`)
            || document.getElementById(`chapter-${chapterIndex}`)
            || document.querySelector<HTMLElement>('section.mr-chapter');
        if (!currentSection) {
            throw new Error(`[StageManager] Missing terminal stage section for chapter ${chapterIndex}`);
        }

        const initialStyles = Array.from(document.head.querySelectorAll<HTMLStyleElement | HTMLLinkElement>(
            'style:not(#mr-initial-theme), link[rel="stylesheet"]:not([href*="__aperire"])'
        ));
        for (const el of initialStyles) {
            if (!el.hasAttribute('data-chapter-index')) {
                el.setAttribute('data-chapter-index', chapterIndex.toString());
            }
        }

        const entry: StageEntry = {
            chapterIndex,
            section: currentSection,
            newBodyClasses: Array.from(document.body.classList).filter(
                (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode'
            ),
            url: window.location.href,
            styleElements: initialStyles
        };
        this.cache.set(chapterIndex, entry);
        this.getActiveLayoutEngine().mount(entry);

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

        this.cache.scheduleWindowPreload(chapterIndex);
        this.isInitialized = true;
    }

    loadChapterSpa(
        url: string,
        chapterIndex: number,
        direction: 'next' | 'prev' | 'jump',
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        requestId?: number,
        targetImagePath?: string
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

        return this.cache.loadChapterEntry(chapterIndex, url).then((entry) => {
            if (this.activeNavigationEpoch !== epoch) return;
            if (!entry) {
                console.warn(`[StageManager] Failed to load chapter entry for index: ${chapterIndex}`);
                if (requestId && requestId > 0) {
                    this.notifyNavigationComplete(requestId, chapterIndex, false, 'Chapter entry load failed');
                }
                return;
            }

            const engine = this.getActiveLayoutEngine();
            engine.mount(entry);
            this.currentChapterIndex = chapterIndex;
            engine.scrollToChapter(entry.section, toEnd, initialProgress, initialBlockIndex, targetImagePath);
            animateChapterTransition(entry.section, direction);

            return ensureImagesLoaded(entry.section).then(() => {
                if (this.activeNavigationEpoch !== epoch || this.currentChapterIndex !== chapterIndex) return;
                // 若用户在导航开始后已产生触摸滑动交互，绝不能强行重置滚回初始定位锚点，消除橡皮筋抽动
                if (this.userInteractionEpoch !== epoch) {
                    engine.scrollToChapter(entry.section, toEnd, initialProgress, initialBlockIndex, targetImagePath);
                }
                requestAnimationFrame(() => {
                    if (this.activeNavigationEpoch !== epoch) return;
                    this.notifyNavigationComplete(requestId, chapterIndex, true);
                });
                this.cache.scheduleWindowPreload(chapterIndex);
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
        chapterIndex?: number,
        targetImagePath?: string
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
                engine.restoreProgress(progress, blockIndex, this.currentChapterIndex, targetImagePath);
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

        this.getActiveLayoutEngine().checkScrollState(this.currentChapterIndex);
    }

    reportProgress(
        current: number,
        max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number,
        immediate?: boolean
    ): void {
        const targetChapter = (typeof chapterIndex === 'number' && chapterIndex >= 0)
            ? chapterIndex
            : (this.currentChapterIndex >= 0 ? this.currentChapterIndex : undefined);
        this.getActiveLayoutEngine().reportProgress(current, max, blockIndex ?? 0, section, targetChapter, immediate);
    }

    // ==========================================
    // 翻页操作
    // ==========================================

    turnNextPage(fromX: number = 0): void {
        this.notifyUserInteraction();
        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().turnNextPage({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            totalChapters,
            scrollOverlapPx: getScrollOverlapPx(),
            fromX,
        });
    }

    turnPrevPage(fromX: number = 0): void {
        this.notifyUserInteraction();
        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().turnPrevPage({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            totalChapters,
            scrollOverlapPx: getScrollOverlapPx(),
            fromX,
        });
    }

    dragFollow(dx: number): void {
        this.notifyUserInteraction();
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
                this.scrollLayout.scrollToEnd();
            });
        }
    }

    stopScroll(): void {
        this.getActiveLayoutEngine().stopScroll?.();
    }

    // ==========================================
    // 模式切换
    // ==========================================

    onPageModeChanged(wasPaged?: boolean): void {
        const currentIdx = this.getCurrentChapterIndex();
        const activeStage = ensureActiveStage();

        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${currentIdx}"]`);
        let currentBlockIndex = 0;
        if (currentSection) {
            const isPrevPaged = wasPaged ?? !isPaged();
            currentBlockIndex = (isPrevPaged ? this.pagedLayout : this.scrollLayout).getVisibleBlockIndex(currentSection);
        }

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
            engine.mount(entry);
            engine.restoreProgress(0, currentBlockIndex, currentIdx);
            this.safeCleanupStages(currentIdx);
        } else {
            this.isInitialized = false;
            this.initFirstChapter(currentIdx);
        }
    }

    destroy(): void {
        if (typeof window !== 'undefined') {
            window.removeEventListener('scroll', this.onScrollOrResize);
            window.removeEventListener('resize', this.onScrollOrResize);
            window.removeEventListener('touchstart', this.onUserInteraction);
            window.removeEventListener('wheel', this.onUserInteraction);
            window.removeEventListener('keydown', this.onUserInteraction);
        }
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
        this.activeNavigationEpoch = 0;
        this.userInteractionEpoch = 0;
    }
}

export const stageManager = new StageManager();

readerStore.subscribeKey('layout', (curr, prev) => {
    if (!stageManager.isStageInitialized()) return;
    if ((curr.mode === 'paged') !== (prev.mode === 'paged')) {
        stageManager.onPageModeChanged(prev.mode === 'paged');
    } else if (curr.scrollOverlapPx !== prev.scrollOverlapPx) {
        stageManager.checkScrollState();
    }
});

readerStore.subscribeKey('typography', () => {
    if (!stageManager.isStageInitialized()) return;
    requestAnimationFrame(() => {
        if (!stageManager.isStageInitialized()) return;
        stageManager.checkScrollState();
    });
});
