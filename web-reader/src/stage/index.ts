import type { StageEntry, LayoutEngine, ScrollProgressInfo } from './types';
import { removeChapterStyles, mountChapterDirect, applyChapterStyles } from './parser';
import { PagedLayout } from './paged-layout';
import { ScrollLayout } from './scroll-layout';
import { ChapterCache } from './cache';
import { Bridge } from '../bridge';
import { readerStore, getMetadata, isPaged, getScrollOverlapPx } from '../store';
import { ensureImagesLoaded, ensureActiveStage, revealStageOnce } from '../utils';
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
    getVisibleBlockIndex(): number;
    scrollToBlock(blockIndex: number): void;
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
 * 2. 调度 ChapterCache 纯 HTML 文本全书常驻与并发拉取去重；
 * 3. 动态委派排版策略至 LayoutEngine (PagedLayout / ScrollLayout)；
 * 4. 管理 NavigationAck (RequestId) 防倒流闭环。
 */
export class StageManager implements StageEngine {
    readonly cache = new ChapterCache();
    private isInitialized = false;
    private currentChapterIndex = -1;
    private lastAckRequestId = 0;
    private activeRequestId = 0;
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
                    this.activeRequestId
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
        this.userInteractionEpoch = this.activeRequestId;
    }

    private onUserInteraction = (): void => {
        this.userInteractionEpoch = this.activeRequestId;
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

    getVisibleBlockIndex(): number {
        return this.getActiveLayoutEngine().getVisibleBlockIndex();
    }

    scrollToBlock(blockIndex: number): void {
        this.getActiveLayoutEngine().scrollToBlock(blockIndex);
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

        if (requestId && requestId > 0) {
            this.activeRequestId = requestId;
        }

        if (this.isInitialized && this.currentChapterIndex === chapterIndex) {
            revealStageOnce();
            requestAnimationFrame(() => {
                this.notifyNavigationComplete(requestId, chapterIndex);
            });
            return;
        }

        this.currentChapterIndex = chapterIndex;
        const activeStage = ensureActiveStage();

        let currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${chapterIndex}"]`)
            || document.getElementById(`chapter-${chapterIndex}`)
            || activeStage.querySelector<HTMLElement>('section.mr-chapter');

        if (!currentSection) {
            currentSection = document.querySelector<HTMLElement>('section.mr-chapter');
            if (currentSection && !activeStage.contains(currentSection)) {
                activeStage.appendChild(currentSection);
            }
        }

        if (!currentSection) {
            throw new Error(`[StageManager] Missing terminal stage section for chapter ${chapterIndex}`);
        }

        let chapterCss = '';
        const initialStyles = Array.from(document.head.querySelectorAll<HTMLStyleElement>(
            'style:not(#mr-initial-theme):not(#mr-chapter-style)'
        ));
        for (const el of initialStyles) {
            chapterCss += (el.textContent || '') + '\n';
            el.remove();
        }
        if (chapterCss) {
            applyChapterStyles(chapterCss);
        }

        const entry: StageEntry = {
            chapterIndex,
            section: currentSection,
            newBodyClasses: Array.from(document.body.classList).filter(
                (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode'
            ),
            url: window.location.href
        };
        this.getActiveLayoutEngine().mount(entry);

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
                revealStageOnce();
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
        if (requestId && requestId > 0) {
            this.activeRequestId = requestId;
        }
        const currentReqId = this.activeRequestId;

        return this.cache.loadChapterHtml(chapterIndex, url).then((htmlText) => {
            if (this.activeRequestId !== currentReqId) return;
            if (!htmlText) {
                console.warn(`[StageManager] Failed to load chapter html for index: ${chapterIndex}`);
                if (requestId && requestId > 0) {
                    this.notifyNavigationComplete(requestId, chapterIndex, false, 'Chapter HTML load failed');
                }
                return;
            }

            const activeStage = ensureActiveStage();
            const { section, bodyClasses } = mountChapterDirect(activeStage, htmlText, chapterIndex);

            const engine = this.getActiveLayoutEngine();
            const entry: StageEntry = {
                chapterIndex,
                section,
                newBodyClasses: bodyClasses,
                url
            };
            engine.mount(entry);
            this.currentChapterIndex = chapterIndex;
            revealStageOnce();
            engine.scrollToChapter(section, toEnd, initialProgress, initialBlockIndex, targetImagePath);
            animateChapterTransition(section, direction);

            return ensureImagesLoaded(section).then(() => {
                if (this.activeRequestId !== currentReqId || this.currentChapterIndex !== chapterIndex) return;
                // 若用户在导航开始后已产生触摸滑动交互，绝不能强行重置滚回初始定位锚点，消除橡皮筋抽动
                if (this.userInteractionEpoch !== currentReqId) {
                    engine.scrollToChapter(section, toEnd, initialProgress, initialBlockIndex, targetImagePath);
                }
                revealStageOnce();
                requestAnimationFrame(() => {
                    if (this.activeRequestId !== currentReqId) return;
                    this.notifyNavigationComplete(requestId, chapterIndex, true);
                });
                this.cache.scheduleWindowPreload(chapterIndex);
            });
        }).catch((err: any) => {
            if (this.activeRequestId !== currentReqId) return;
            const errMsg = err?.message || String(err);
            console.error(`[StageManager] loadChapterSpa failed for index: ${chapterIndex}`, err);
            if (requestId && requestId > 0) {
                this.notifyNavigationComplete(requestId, chapterIndex, false, errMsg);
            }
            throw err;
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
        if (requestId && requestId > 0) {
            this.activeRequestId = requestId;
        }
        const currentReqId = this.activeRequestId;

        const engine = this.getActiveLayoutEngine();
        const activeStage = ensureActiveStage();
        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${this.currentChapterIndex}"]`)
            || activeStage.querySelector<HTMLElement>('section.mr-chapter');
        const imagesPromise = currentSection ? ensureImagesLoaded(currentSection) : Promise.resolve();

        return imagesPromise.then(() => {
            if (this.activeRequestId !== currentReqId) return;
            requestAnimationFrame(() => {
                if (this.activeRequestId !== currentReqId) return;
                engine.restoreProgress(progress, blockIndex, this.currentChapterIndex, targetImagePath);
                if (requestId && requestId > 0) {
                    this.notifyNavigationComplete(requestId, this.currentChapterIndex, true);
                }
            });
        }).catch((err: any) => {
            if (this.activeRequestId !== currentReqId) return;
            const errMsg = err?.message || String(err);
            console.error(`[StageManager] restoreProgress failed for index: ${this.currentChapterIndex}`, err);
            if (requestId && requestId > 0) {
                this.notifyNavigationComplete(requestId, this.currentChapterIndex, false, errMsg);
            }
            throw err;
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
        this.getActiveLayoutEngine().reportProgress(current, max, blockIndex, section, targetChapter, immediate);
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
            this.pagedLayout.dragFollow?.(dx);
        }
    }

    cancelDrag(): void {
        if (isPaged()) {
            this.pagedLayout.cancelDrag?.();
        }
    }

    springBack(fromX: number): void {
        if (isPaged()) {
            this.pagedLayout.springBack?.(fromX);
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

        const currentSection = activeStage.querySelector<HTMLElement>(`[data-chapter-index="${currentIdx}"]`)
            || activeStage.querySelector<HTMLElement>('section.mr-chapter');
        let currentBlockIndex = 0;
        if (currentSection) {
            const isPrevPaged = wasPaged ?? !isPaged();
            currentBlockIndex = (isPrevPaged ? this.pagedLayout : this.scrollLayout).getVisibleBlockIndex(currentSection);
        }

        activeStage.style.transform = '';
        window.scrollTo({ left: 0, top: 0, behavior: 'instant' });

        if (currentSection) {
            const engine = this.getActiveLayoutEngine();
            engine.mount({
                chapterIndex: currentIdx,
                section: currentSection,
                newBodyClasses: Array.from(currentSection.classList).filter(
                    (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode'
                )
            });
            engine.restoreProgress(0, currentBlockIndex, currentIdx);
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
        removeChapterStyles();
        this.cache.clear();
        this.isInitialized = false;
        this.currentChapterIndex = -1;
        this.lastAckRequestId = 0;
        this.activeRequestId = 0;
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
