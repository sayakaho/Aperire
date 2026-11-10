import type { StageEntry, LayoutEngine, ScrollProgressInfo } from './types';
import { removeChapterStyles, mountChapterDirect, applyChapterStyles } from './parser';
import { PagedLayout } from './paged-layout';
import { ScrollLayout } from './scroll-layout';
import { ChapterCache } from './cache';
import { Bridge } from '../bridge';
import { readerStore, getMetadata, isPaged, getScrollOverlapPx } from '../store';
import { ensureImagesLoaded, revealStageOnce, purgeInitialTheme, getViewportWidth } from '../utils';
import { animateChapterTransition } from '../motion';
import { clearSelection } from '../selection';

export { ChapterCache } from './cache';

const HEAD_LEGACY_LINK_SELECTOR = 'link[rel="stylesheet"]:not([href*="__aperire"])';
const HEAD_LEGACY_STYLE_SELECTOR = 'style:not(#mr-initial-theme):not(#mr-chapter-style):not(#mr-custom-fonts):not(#mr-custom-css)';
const CHARSET_DIRECTIVE_REGEX = /@charset\s+["'][^"']*["'];?/gi;

/**
 * 归一化文档初始 <head> 中的章节样式标签并保证幂等：
 * - preserveIntoChapterStyle = true：剥离非平台 <link>/<style> 并合并写入 #mr-chapter-style；若无新规则则绝不覆写清零现有 #mr-chapter-style
 * - preserveIntoChapterStyle = false：剥离标签并清空 #mr-chapter-style，阻断首章样式向后续切章泄漏
 */
export function normalizeDocumentHeadStyles(preserveIntoChapterStyle = true): void {
    if (typeof document === 'undefined' || !document.head) return;

    const importRules: string[] = [];
    const legacyLinks = Array.from(document.head.querySelectorAll<HTMLLinkElement>(HEAD_LEGACY_LINK_SELECTOR));
    for (const link of legacyLinks) {
        const href = link.getAttribute('href')?.trim();
        if (preserveIntoChapterStyle && href) {
            importRules.push(`@import url("${href}");`);
        }
        link.remove();
    }

    const styleRules: string[] = [];
    const initialStyles = Array.from(document.head.querySelectorAll<HTMLStyleElement>(HEAD_LEGACY_STYLE_SELECTOR));
    for (const el of initialStyles) {
        if (preserveIntoChapterStyle) {
            const cleaned = (el.textContent || '').replace(CHARSET_DIRECTIVE_REGEX, '').trim();
            if (cleaned) {
                styleRules.push(cleaned);
            }
        }
        el.remove();
    }

    if (!preserveIntoChapterStyle) {
        removeChapterStyles();
        return;
    }

    const consolidatedCss = [...importRules, ...styleRules].join('\n');
    if (consolidatedCss) {
        applyChapterStyles(consolidatedCss);
    }
}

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

export type StagePhase =
    | { readonly kind: 'uninitialized' }
    | { readonly kind: 'transitioning'; readonly epoch: number; readonly hasMountedStage: boolean }
    | { readonly kind: 'settled'; readonly epoch: number };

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

function requestFrame(callback: FrameRequestCallback): number {
    if (typeof requestAnimationFrame === 'function') {
        return requestAnimationFrame(callback);
    }
    return setTimeout(() => callback(Date.now()), 0) as unknown as number;
}

function cancelFrame(id: number): void {
    if (!id) return;
    if (typeof cancelAnimationFrame === 'function') {
        cancelAnimationFrame(id);
    } else {
        clearTimeout(id as unknown as ReturnType<typeof setTimeout>);
    }
}

/**
 * 统一舞台控制器与策略路由器。
 *
 * 状态不变量：
 * - `stageEpoch` 为 Web 微内核内部单调递增代际，每次生命周期跃迁自增并立即作废所有前序异步续体与 rAF。
 * - `activeRequestId` 仅承载 Native 宿主下发的 seek requestId，用于 `PROGRESS_CHANGED.epoch` 与 `NAV_ACK` 对齐。
 */
export class StageManager implements StageEngine {
    readonly cache = new ChapterCache();
    private stageEpoch = 0;
    private phase: StagePhase = { kind: 'uninitialized' };
    private currentChapterIndex = -1;
    private lastAckRequestId = 0;
    private activeRequestId = 0;
    private userInteractionEpoch = 0;
    private scrollRafId = 0;
    private resizeRafId = 0;
    private typographyRafId = 0;
    private pendingTransitionRafId = 0;
    private pendingTransitionRafResolve: ((executed: boolean) => void) | null = null;

    readonly pagedLayout = new PagedLayout();
    readonly scrollLayout = new ScrollLayout();

    constructor() {
        if (typeof window !== 'undefined' && typeof window.addEventListener === 'function') {
            window.addEventListener('scroll', this.onScrollPassive, { passive: true });
            window.addEventListener('resize', this.onResizeDebounced, { passive: true });
            window.addEventListener('wheel', this.onUserInteraction, { passive: true });
            window.addEventListener('keydown', this.onUserInteraction, { passive: true });
        }
        const callbacks = {
            onProgress: (info: ScrollProgressInfo, immediate?: boolean) => {
                if (!this.isStageSettled()) {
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

    isStageInitialized(): boolean {
        return this.phase.kind === 'settled';
    }

    isStageSettled(): boolean {
        return this.phase.kind === 'settled';
    }

    isTransitioning(): boolean {
        return this.phase.kind === 'transitioning';
    }

    hasMountedStage(): boolean {
        return this.phase.kind === 'settled'
            || (this.phase.kind === 'transitioning' && this.phase.hasMountedStage);
    }

    getStageEpoch(): number {
        return this.stageEpoch;
    }

    getStagePhase(): StagePhase {
        return this.phase;
    }

    private cancelPendingTransitionRaf(): void {
        if (this.pendingTransitionRafId) {
            cancelFrame(this.pendingTransitionRafId);
            this.pendingTransitionRafId = 0;
        }
        if (this.pendingTransitionRafResolve) {
            const resolve = this.pendingTransitionRafResolve;
            this.pendingTransitionRafResolve = null;
            resolve(false);
        }
    }

    private cancelPendingRafs(): void {
        this.cancelPendingTransitionRaf();
        if (this.scrollRafId) {
            cancelFrame(this.scrollRafId);
            this.scrollRafId = 0;
        }
        if (this.resizeRafId) {
            cancelFrame(this.resizeRafId);
            this.resizeRafId = 0;
        }
        if (this.typographyRafId) {
            cancelFrame(this.typographyRafId);
            this.typographyRafId = 0;
        }
        this.scrollLayout.stopScroll();
    }

    private beginTransition(requestId?: number, mounted?: boolean): number {
        this.cancelPendingRafs();
        this.stageEpoch += 1;
        const epoch = this.stageEpoch;
        if (typeof requestId === 'number' && requestId > 0) {
            this.activeRequestId = requestId;
        }
        const hasMountedStage = mounted ?? this.hasMountedStage();
        this.phase = { kind: 'transitioning', epoch, hasMountedStage };
        return epoch;
    }

    private markStageMounted(epoch: number): boolean {
        if (epoch !== this.stageEpoch) return false;
        if (this.phase.kind === 'transitioning') {
            this.phase = { kind: 'transitioning', epoch, hasMountedStage: true };
        }
        return true;
    }

    private completeTransition(epoch: number, hasMountedStage?: boolean): boolean {
        if (epoch !== this.stageEpoch) return false;
        const mounted = hasMountedStage ?? this.hasMountedStage();
        this.phase = mounted ? { kind: 'settled', epoch } : { kind: 'uninitialized' };
        return true;
    }

    private abortTransition(epoch: number, hasMountedStage: boolean): boolean {
        if (epoch !== this.stageEpoch) return false;
        this.phase = hasMountedStage ? { kind: 'settled', epoch } : { kind: 'uninitialized' };
        return true;
    }

    private waitForTransitionFrame(epoch: number): Promise<boolean> {
        if (epoch !== this.stageEpoch) {
            return Promise.resolve(false);
        }
        this.cancelPendingTransitionRaf();
        return new Promise<boolean>((resolve) => {
            this.pendingTransitionRafResolve = resolve;
            this.pendingTransitionRafId = requestFrame(() => {
                this.pendingTransitionRafId = 0;
                this.pendingTransitionRafResolve = null;
                resolve(epoch === this.stageEpoch);
            });
        });
    }

    notifyUserInteraction(): void {
        this.userInteractionEpoch = this.stageEpoch;
    }

    private onUserInteraction = (): void => {
        this.userInteractionEpoch = this.stageEpoch;
    };

    private onScrollPassive = (): void => {
        if (!this.isStageSettled()) return;
        if (this.scrollRafId) return;
        const epoch = this.stageEpoch;
        this.scrollRafId = requestFrame(() => {
            this.scrollRafId = 0;
            if (epoch !== this.stageEpoch || !this.isStageSettled()) return;
            this.checkScrollState();
        });
    };

    private onResizeDebounced = (): void => {
        if (this.resizeRafId) {
            cancelFrame(this.resizeRafId);
            this.resizeRafId = 0;
        }
        const epoch = this.stageEpoch;
        this.resizeRafId = requestFrame(() => {
            this.resizeRafId = 0;
            if (epoch !== this.stageEpoch || !this.hasMountedStage()) return;
            this.pagedLayout.markDirty();
            this.scrollLayout.markDirty();
            this.getActiveLayoutEngine().updateMetrics();
            this.checkScrollState();
        });
    };

    onTypographyChanged(): void {
        if (!this.hasMountedStage()) return;
        this.pagedLayout.markDirty();
        this.scrollLayout.markDirty();
        if (this.typographyRafId) {
            cancelFrame(this.typographyRafId);
            this.typographyRafId = 0;
        }
        const epoch = this.stageEpoch;
        this.typographyRafId = requestFrame(() => {
            this.typographyRafId = 0;
            if (epoch !== this.stageEpoch || !this.isStageSettled()) return;
            this.getVisibleBlockIndex();
            this.checkScrollState();
        });
    }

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
        clearSelection();
        purgeInitialTheme();

        const minIdx = getMetadata().minChapterIndex;
        if (chapterIndex < minIdx) {
            chapterIndex = minIdx;
        }

        if (this.phase.kind === 'settled' && this.currentChapterIndex === chapterIndex) {
            const epoch = this.beginTransition(requestId, true);
            revealStageOnce();
            this.waitForTransitionFrame(epoch).then((frameActive) => {
                if (!frameActive || epoch !== this.stageEpoch) return;
                this.completeTransition(epoch, true);
                this.notifyNavigationComplete(requestId, chapterIndex, true);
            });
            return;
        }

        const currentSection = document.querySelector<HTMLElement>(`section.mr-chapter[data-chapter-index="${chapterIndex}"]`)
            || document.getElementById(`chapter-${chapterIndex}`)
            || document.querySelector<HTMLElement>('section.mr-chapter');

        if (!currentSection) {
            this.cancelPendingRafs();
            this.stageEpoch += 1;
            this.phase = { kind: 'uninitialized' };
            throw new Error(`[StageManager] Missing terminal stage section for chapter ${chapterIndex}`);
        }

        const epoch = this.beginTransition(requestId, true);
        this.currentChapterIndex = chapterIndex;

        try {
            const allSections = document.body.querySelectorAll<HTMLElement>('section.mr-chapter');
            allSections.forEach((sec) => {
                if (sec !== currentSection) sec.remove();
            });

            const legacyStage = document.getElementById('mr-active-stage');
            if (legacyStage) {
                legacyStage.remove();
            }

            normalizeDocumentHeadStyles(true);

            const entry: StageEntry = {
                chapterIndex,
                section: currentSection,
                newBodyClasses: Array.from(document.body.classList).filter(
                    (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode' && cls !== 'dark-mode' && cls !== 'hide-scrollbar'
                ),
                url: typeof window !== 'undefined' ? (window.location?.href || '') : ''
            };
            this.getActiveLayoutEngine().mount(entry);
        } catch (err) {
            this.abortTransition(epoch, false);
            throw err;
        }

        const hasInitialOffset = (typeof initialBlockIndex === 'number' && initialBlockIndex >= 0) ||
            (initialProgress > 0 && initialProgress <= 1);

        this.cache.scheduleWindowPreload(chapterIndex);

        ensureImagesLoaded(currentSection).then(async () => {
            if (epoch !== this.stageEpoch) return;
            const frameActive = await this.waitForTransitionFrame(epoch);
            if (!frameActive || epoch !== this.stageEpoch) return;

            try {
                const activeEngine = this.getActiveLayoutEngine();
                activeEngine.updateMetrics(currentSection);
                revealStageOnce();
                this.completeTransition(epoch, true);
                if (hasInitialOffset) {
                    activeEngine.restoreProgress(initialProgress, initialBlockIndex, chapterIndex);
                }
                this.notifyNavigationComplete(requestId, chapterIndex, true);
                this.checkScrollState();
            } catch (err: any) {
                if (epoch !== this.stageEpoch) return;
                console.error('[StageManager] initFirstChapter layout failed:', err);
                revealStageOnce();
                this.abortTransition(epoch, true);
                this.notifyNavigationComplete(requestId, chapterIndex, false, err?.message || String(err));
            }
        }).catch((err: any) => {
            if (epoch !== this.stageEpoch) return;
            console.error('[StageManager] initFirstChapter ensureImagesLoaded failed:', err);
            revealStageOnce();
            this.abortTransition(epoch, true);
            this.notifyNavigationComplete(requestId, chapterIndex, false, err?.message || String(err));
        });
    }

    async navigate(options: NavigationOptions): Promise<void> {
        clearSelection();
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
        const resolvedChapter = Math.max(minIdx, chapterIndex);

        const currentHref = typeof window !== 'undefined' ? (window.location?.href || '') : '';
        const isSameChapter = this.hasMountedStage() && this.currentChapterIndex === resolvedChapter;
        const validUrl = (resolvedChapter >= 0 && resolvedChapter < meta.chapterUrls.length)
            ? meta.chapterUrls[resolvedChapter]
            : null;
        const effectiveUrl = url || validUrl || currentHref;

        if (isSameChapter && !toEnd && (effectiveUrl === currentHref || !url)) {
            return this.restoreProgress(initialProgress, initialCharOffset, requestId, resolvedChapter, targetImagePath);
        }

        const wasMounted = this.hasMountedStage();
        let hasMounted = wasMounted;
        const epoch = this.beginTransition(requestId, wasMounted);

        try {
            const htmlText = await this.cache.loadChapterHtml(resolvedChapter, effectiveUrl);
            if (epoch !== this.stageEpoch) {
                return;
            }
            if (!htmlText) {
                console.warn(`[StageManager] Failed to load chapter html for index: ${resolvedChapter}`);
                this.abortTransition(epoch, hasMounted);
                if (requestId && requestId > 0) {
                    this.notifyNavigationComplete(requestId, resolvedChapter, false, 'Chapter HTML load failed');
                }
                return;
            }

            clearSelection();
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
            hasMounted = true;
            this.markStageMounted(epoch);
            if (typeof window !== 'undefined' && window.history?.replaceState) {
                window.history.replaceState(null, '', effectiveUrl);
            }
            revealStageOnce();

            const hasExplicitTarget = toEnd ||
                initialProgress > 0 ||
                (typeof initialCharOffset === 'number' && initialCharOffset >= 0) ||
                (typeof targetImagePath === 'string' && targetImagePath.length > 0);

            engine.scrollToChapter(section, toEnd, initialProgress, initialCharOffset, targetImagePath);
            animateChapterTransition(section, direction).catch((animErr) => {
                console.warn('[StageManager] chapter transition animation failed:', animErr);
            });

            await ensureImagesLoaded(section);
            if (epoch !== this.stageEpoch || this.currentChapterIndex !== resolvedChapter) {
                return;
            }

            const activeEngine = this.getActiveLayoutEngine();
            activeEngine.updateMetrics(section);
            if (hasExplicitTarget || this.userInteractionEpoch !== epoch) {
                activeEngine.scrollToChapter(section, toEnd, initialProgress, initialCharOffset, targetImagePath);
            }
            revealStageOnce();
            this.cache.scheduleWindowPreload(resolvedChapter);

            const frameActive = await this.waitForTransitionFrame(epoch);
            if (!frameActive || epoch !== this.stageEpoch) {
                return;
            }

            this.completeTransition(epoch, true);
            this.notifyNavigationComplete(requestId, resolvedChapter, true);
            this.checkScrollState();
        } catch (err: any) {
            if (epoch !== this.stageEpoch) {
                return;
            }
            this.abortTransition(epoch, hasMounted);
            const errMsg = err?.message || String(err);
            console.error(`[StageManager] navigate failed for index: ${resolvedChapter}`, err);
            if (requestId && requestId > 0) {
                this.notifyNavigationComplete(requestId, resolvedChapter, false, errMsg);
            }
            throw err;
        }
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

    async restoreProgress(
        progress: number,
        blockIndex?: number,
        requestId?: number,
        chapterIndex?: number,
        targetImagePath?: string
    ): Promise<void> {
        clearSelection();
        const meta = getMetadata();
        const minIdx = meta.minChapterIndex;
        let targetChapter = (typeof chapterIndex === 'number' && !isNaN(chapterIndex) && chapterIndex >= minIdx)
            ? chapterIndex
            : this.currentChapterIndex;
        if (targetChapter < minIdx) {
            targetChapter = minIdx;
        }

        const wasMounted = this.hasMountedStage();
        const epoch = this.beginTransition(requestId, wasMounted);
        this.currentChapterIndex = targetChapter;

        const currentSection = document.querySelector<HTMLElement>(`section.mr-chapter[data-chapter-index="${targetChapter}"]`)
            || document.querySelector<HTMLElement>('section.mr-chapter');

        try {
            if (currentSection) {
                await ensureImagesLoaded(currentSection);
                if (epoch !== this.stageEpoch) {
                    return;
                }
            }

            const frameActive = await this.waitForTransitionFrame(epoch);
            if (!frameActive || epoch !== this.stageEpoch) {
                return;
            }

            const activeEngine = this.getActiveLayoutEngine();
            activeEngine.updateMetrics(currentSection ?? undefined);
            this.completeTransition(epoch, wasMounted);
            activeEngine.restoreProgress(progress, blockIndex, this.currentChapterIndex, targetImagePath);
            if (requestId && requestId > 0) {
                this.notifyNavigationComplete(requestId, this.currentChapterIndex, true);
            }
            this.checkScrollState();
        } catch (err: any) {
            if (epoch !== this.stageEpoch) {
                return;
            }
            this.abortTransition(epoch, wasMounted);
            const errMsg = err?.message || String(err);
            console.error(`[StageManager] restoreProgress failed for index: ${this.currentChapterIndex}`, err);
            if (requestId && requestId > 0) {
                this.notifyNavigationComplete(requestId, this.currentChapterIndex, false, errMsg);
            }
            throw err;
        }
    }

    // ==========================================
    // 滚动状态感知与进度计算
    // ==========================================

    checkScrollState(): void {
        if (!this.isStageSettled()) return;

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
            const epoch = this.stageEpoch;
            ensureImagesLoaded(document.body).then(() => {
                if (epoch !== this.stageEpoch || isPaged()) return;
                this.scrollLayout.scrollToEnd();
            }).catch(() => {});
        }
    }

    stopScroll(): void {
        this.scrollLayout.stopScroll();
        this.pagedLayout.cancelDrag?.();
    }

    // ==========================================
    // 模式切换
    // ==========================================

    onPageModeChanged(wasPaged?: boolean): void {
        clearSelection();
        const currentIdx = this.getCurrentChapterIndex();
        const currentSection = document.querySelector<HTMLElement>(`section.mr-chapter[data-chapter-index="${currentIdx}"]`)
            || document.querySelector<HTMLElement>('section.mr-chapter');
        let currentBlockIndex = 0;
        if (currentSection) {
            const isPrevPaged = wasPaged ?? !isPaged();
            currentBlockIndex = (isPrevPaged ? this.pagedLayout : this.scrollLayout).getVisibleBlockIndex(currentSection);
            currentSection.style.transform = '';
        }

        if (typeof window !== 'undefined' && typeof window.scrollTo === 'function') {
            window.scrollTo({ left: 0, top: 0, behavior: 'instant' });
        }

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
            this.cancelPendingRafs();
            this.stageEpoch += 1;
            this.phase = { kind: 'uninitialized' };
            this.initFirstChapter(currentIdx);
        }
    }

    destroy(): void {
        clearSelection();
        if (typeof window !== 'undefined' && typeof window.removeEventListener === 'function') {
            window.removeEventListener('scroll', this.onScrollPassive);
            window.removeEventListener('resize', this.onResizeDebounced);
            window.removeEventListener('wheel', this.onUserInteraction);
            window.removeEventListener('keydown', this.onUserInteraction);
        }
        this.stageEpoch += 1;
        this.cancelPendingRafs();
        this.scrollLayout.destroy();
        this.pagedLayout.cancelDrag?.();
        removeChapterStyles();
        this.cache.clear();
        this.phase = { kind: 'uninitialized' };
        this.currentChapterIndex = -1;
        this.lastAckRequestId = 0;
        this.activeRequestId = 0;
        this.userInteractionEpoch = 0;
    }
}

export const stageManager = new StageManager();

readerStore.subscribeKey('layout', (curr, prev) => {
    if (!stageManager.hasMountedStage()) return;
    if ((curr.mode === 'paged') !== (prev.mode === 'paged')) {
        stageManager.onPageModeChanged(prev.mode === 'paged');
    } else if (curr.scrollOverlapPx !== prev.scrollOverlapPx) {
        stageManager.checkScrollState();
    }
});

readerStore.subscribeKey('typography', () => {
    stageManager.onTypographyChanged();
});
