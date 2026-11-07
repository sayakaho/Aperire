import type { StageEntry, LayoutEngine, ScrollProgressInfo } from './types';
import { removeChapterStyles, mountChapterDirect, applyChapterStyles } from './parser';
import { PagedLayout } from './paged-layout';
import { ScrollLayout } from './scroll-layout';
import { ChapterCache } from './cache';
import { Bridge } from '../bridge';
import { readerStore, getMetadata, isPaged, getScrollOverlapPx } from '../store';
import { ensureImagesLoaded, revealStageOnce, purgeInitialTheme, getViewportWidth } from '../utils';
import { animateChapterTransition } from '../motion';

export { ChapterCache } from './cache';

export interface NavigationOptions {
    requestId?: number;
    chapterIndex: number;
    url?: string;
    direction?: 'next' | 'prev' | 'jump';
    toEnd?: boolean;
    initialProgress?: number;
    initialCharOffset?: number;
    targetImagePath?: string;
}

export interface StageEngine {
    initFirstChapter(chapterIndex: number, initialProgress?: number, initialBlockIndex?: number, requestId?: number): void;
    navigate(options: NavigationOptions): Promise<void>;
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
    private resizeRafId = 0;
    private isNavigating = false;

    isStageInitialized(): boolean {
        return this.isInitialized;
    }

    readonly pagedLayout = new PagedLayout();
    readonly scrollLayout = new ScrollLayout();

    constructor() {
        if (typeof window !== 'undefined') {
            window.addEventListener('scroll', this.onScrollPassive, { passive: true });
            window.addEventListener('resize', this.onResizeDebounced, { passive: true });
            window.addEventListener('touchstart', this.onUserInteraction, { passive: true });
            window.addEventListener('wheel', this.onUserInteraction, { passive: true });
            window.addEventListener('keydown', this.onUserInteraction, { passive: true });
        }
        const callbacks = {
            onProgress: (info: ScrollProgressInfo, immediate?: boolean) => {
                if (this.isNavigating) {
                    return;
                }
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

    /**
     * 高频被动滚动监听器：零布局计算，纯内存只读状态广播
     */
    private onScrollPassive = (): void => {
        if (this.scrollRafId) return;
        this.scrollRafId = requestAnimationFrame(() => {
            this.scrollRafId = 0;
            this.checkScrollState();
        });
    };

    /**
     * 结构性尺寸形变监听器：先标记脏指标，在首个 rAF 帧内集中重测并广播
     */
    private onResizeDebounced = (): void => {
        if (this.resizeRafId) cancelAnimationFrame(this.resizeRafId);
        this.resizeRafId = requestAnimationFrame(() => {
            this.resizeRafId = 0;
            this.pagedLayout.markDirty();
            this.scrollLayout.markDirty();
            this.getActiveLayoutEngine().updateMetrics();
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

        const first = document.querySelector<HTMLElement>('section.mr-chapter');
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
        purgeInitialTheme();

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

        let currentSection = document.querySelector<HTMLElement>(`section.mr-chapter[data-chapter-index="${chapterIndex}"]`)
            || document.getElementById(`chapter-${chapterIndex}`)
            || document.querySelector<HTMLElement>('section.mr-chapter');

        if (!currentSection) {
            throw new Error(`[StageManager] Missing terminal stage section for chapter ${chapterIndex}`);
        }

        const allSections = document.body.querySelectorAll<HTMLElement>('section.mr-chapter');
        allSections.forEach((sec) => {
            if (sec !== currentSection) sec.remove();
        });

        const legacyStage = document.getElementById('mr-active-stage');
        if (legacyStage) {
            legacyStage.remove();
        }

        let chapterCss = '';
        const importRules: string[] = [];
        const legacyLinks = Array.from(document.head.querySelectorAll<HTMLLinkElement>(
            'link[rel="stylesheet"]:not([href*="__aperire"])'
        ));
        for (const link of legacyLinks) {
            const href = link.getAttribute('href');
            if (href) {
                importRules.push(`@import url("${href}");`);
            }
            link.remove();
        }

        const initialStyles = Array.from(document.head.querySelectorAll<HTMLStyleElement>(
            'style:not(#mr-initial-theme):not(#mr-chapter-style):not(#mr-custom-fonts):not(#mr-custom-css)'
        ));
        for (const el of initialStyles) {
            chapterCss += (el.textContent || '').replace(/@charset\s+["'][^"']*["'];?/gi, '') + '\n';
            el.remove();
        }
        const consolidatedCss = [...importRules, chapterCss.trim()].filter(Boolean).join('\n');
        if (consolidatedCss) {
            applyChapterStyles(consolidatedCss);
        }

        const entry: StageEntry = {
            chapterIndex,
            section: currentSection,
            newBodyClasses: Array.from(document.body.classList).filter(
                (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode' && cls !== 'dark-mode' && cls !== 'hide-scrollbar'
            ),
            url: window.location.href
        };
        const engine = this.getActiveLayoutEngine();
        engine.mount(entry);

        const hasInitialOffset = (typeof initialBlockIndex === 'number' && initialBlockIndex >= 0) ||
            (initialProgress > 0 && initialProgress <= 1);

        if (!hasInitialOffset) {
            this.reportProgress(0, 100, 0, currentSection, chapterIndex);
        }

        this.isNavigating = true;
        ensureImagesLoaded(currentSection).then(() => {
            requestAnimationFrame(() => {
                engine.updateMetrics(currentSection);
                if (hasInitialOffset) {
                    this.restoreProgress(initialProgress, initialBlockIndex, undefined, chapterIndex);
                }
                revealStageOnce();
                this.isNavigating = false;
                this.notifyNavigationComplete(requestId, chapterIndex);
            });
        });

        this.cache.scheduleWindowPreload(chapterIndex);
        this.isInitialized = true;
    }

    navigate(options: NavigationOptions): Promise<void> {
        const {
            requestId,
            chapterIndex,
            url,
            direction = 'jump',
            toEnd = false,
            initialProgress = 0,
            initialCharOffset,
            targetImagePath
        } = options;

        const meta = getMetadata();
        const minIdx = meta.minChapterIndex;
        let resolvedChapter = chapterIndex;
        if (resolvedChapter < minIdx) {
            resolvedChapter = minIdx;
        }

        if (requestId && requestId > 0) {
            this.activeRequestId = requestId;
        }
        const currentReqId = this.activeRequestId;
        this.isNavigating = true;

        const isSameChapter = this.isInitialized && this.currentChapterIndex === resolvedChapter;
        const validUrl = (resolvedChapter >= 0 && resolvedChapter < meta.chapterUrls.length) ? meta.chapterUrls[resolvedChapter] : null;
        const effectiveUrl = url || validUrl || window.location.href;

        if (isSameChapter && !toEnd && (effectiveUrl === window.location.href || !url)) {
            return this.restoreProgress(initialProgress, initialCharOffset, requestId, resolvedChapter, targetImagePath)
                .finally(() => {
                    if (this.activeRequestId === currentReqId) {
                        this.isNavigating = false;
                    }
                });
        }

        window.history.replaceState(null, '', effectiveUrl);
        this.isInitialized = true;

        return this.cache.loadChapterHtml(resolvedChapter, effectiveUrl).then((htmlText) => {
            if (this.activeRequestId !== currentReqId) return;
            if (!htmlText) {
                console.warn(`[StageManager] Failed to load chapter html for index: ${resolvedChapter}`);
                this.isNavigating = false;
                if (requestId && requestId > 0) {
                    this.notifyNavigationComplete(requestId, resolvedChapter, false, 'Chapter HTML load failed');
                }
                return;
            }

            const { section, bodyClasses } = mountChapterDirect(htmlText, resolvedChapter);

            const engine = this.getActiveLayoutEngine();
            const entry: StageEntry = {
                chapterIndex: resolvedChapter,
                section,
                newBodyClasses: bodyClasses,
                url: effectiveUrl
            };
            engine.mount(entry);
            this.currentChapterIndex = resolvedChapter;
            revealStageOnce();
            engine.scrollToChapter(section, toEnd, initialProgress, initialCharOffset, targetImagePath);
            animateChapterTransition(section, direction);

            return ensureImagesLoaded(section).then(() => {
                if (this.activeRequestId !== currentReqId || this.currentChapterIndex !== resolvedChapter) return;
                engine.updateMetrics(section);
                if (this.userInteractionEpoch !== currentReqId) {
                    engine.scrollToChapter(section, toEnd, initialProgress, initialCharOffset, targetImagePath);
                }
                revealStageOnce();
                requestAnimationFrame(() => {
                    if (this.activeRequestId !== currentReqId) return;
                    this.isNavigating = false;
                    this.notifyNavigationComplete(requestId, resolvedChapter, true);
                    this.checkScrollState();
                });
                this.cache.scheduleWindowPreload(resolvedChapter);
            });
        }).catch((err: any) => {
            if (this.activeRequestId !== currentReqId) return;
            this.isNavigating = false;
            const errMsg = err?.message || String(err);
            console.error(`[StageManager] navigate failed for index: ${resolvedChapter}`, err);
            if (requestId && requestId > 0) {
                this.notifyNavigationComplete(requestId, resolvedChapter, false, errMsg);
            }
            throw err;
        });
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
        return this.navigate({
            url,
            chapterIndex,
            direction,
            toEnd,
            initialProgress,
            initialCharOffset: initialBlockIndex,
            requestId,
            targetImagePath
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
        const currentSection = document.querySelector<HTMLElement>(`section.mr-chapter[data-chapter-index="${this.currentChapterIndex}"]`)
            || document.querySelector<HTMLElement>('section.mr-chapter');
        const imagesPromise = currentSection ? ensureImagesLoaded(currentSection) : Promise.resolve();

        return imagesPromise.then(() => {
            if (this.activeRequestId !== currentReqId) return;
            requestAnimationFrame(() => {
                if (this.activeRequestId !== currentReqId) return;
                engine.updateMetrics(currentSection ?? undefined);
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

    turnNextPage(fromX: number = 0, velocity: number = 0): void {
        this.notifyUserInteraction();
        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().turnNextPage({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            totalChapters,
            scrollOverlapPx: getScrollOverlapPx(),
            fromX,
            velocity,
        });
    }

    turnPrevPage(fromX: number = 0, velocity: number = 0): void {
        this.notifyUserInteraction();
        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().turnPrevPage({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            totalChapters,
            scrollOverlapPx: getScrollOverlapPx(),
            fromX,
            velocity,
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
        const step = isPaged() ? this.pagedLayout.getMetrics().step : getViewportWidth();
        const velocity = duration > 0 ? dx / duration : 0;
        const threshold = step * 0.20;

        const shouldTurnNext = (dx < -threshold || velocity < -0.40) && dx < 0;
        const shouldTurnPrev = (dx > threshold || velocity > 0.40) && dx > 0;

        if (shouldTurnNext) {
            this.turnNextPage(dx, Math.abs(velocity));
        } else if (shouldTurnPrev) {
            this.turnPrevPage(dx, Math.abs(velocity));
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
        const currentSection = document.querySelector<HTMLElement>(`section.mr-chapter[data-chapter-index="${currentIdx}"]`)
            || document.querySelector<HTMLElement>('section.mr-chapter');
        let currentBlockIndex = 0;
        if (currentSection) {
            const isPrevPaged = wasPaged ?? !isPaged();
            currentBlockIndex = (isPrevPaged ? this.pagedLayout : this.scrollLayout).getVisibleBlockIndex(currentSection);
            currentSection.style.transform = '';
        }

        window.scrollTo({ left: 0, top: 0, behavior: 'instant' });

        if (currentSection) {
            const engine = this.getActiveLayoutEngine();
            engine.markDirty();
            engine.mount({
                chapterIndex: currentIdx,
                section: currentSection,
                newBodyClasses: Array.from(currentSection.classList).filter(
                    (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode' && cls !== 'dark-mode' && cls !== 'hide-scrollbar'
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
            window.removeEventListener('scroll', this.onScrollPassive);
            window.removeEventListener('resize', this.onResizeDebounced);
            window.removeEventListener('touchstart', this.onUserInteraction);
            window.removeEventListener('wheel', this.onUserInteraction);
            window.removeEventListener('keydown', this.onUserInteraction);
        }
        if (this.scrollRafId) {
            cancelAnimationFrame(this.scrollRafId);
            this.scrollRafId = 0;
        }
        if (this.resizeRafId) {
            cancelAnimationFrame(this.resizeRafId);
            this.resizeRafId = 0;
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
    stageManager.pagedLayout.markDirty();
    stageManager.scrollLayout.markDirty();
    requestAnimationFrame(() => {
        if (!stageManager.isStageInitialized()) return;
        stageManager.getVisibleBlockIndex();
        stageManager.checkScrollState();
    });
});
