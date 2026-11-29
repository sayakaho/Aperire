import type { ChapterBundlePayload } from '../types';
import { LAYOUT_MANAGED_CLASSES } from '../types';
import type { StageEntry, LayoutEngine, ScrollProgressInfo } from './types';
import { PagedLayout } from './paged-layout';
import { ScrollLayout } from './scroll-layout';
import { ChapterCache } from './cache';
import { annotateBlankLines, annotateLeadingSpaces } from './blank-lines';
import { Bridge } from '../bridge';
import { readerStore, getMetadata, isPaged, isVerticalWriting, isRtlProgression, getScrollStepFraction } from '../store';
import { ensureImagesLoaded, revealStageOnce, getViewportWidth } from '../utils';
import { animateChapterTransition } from '../motion';
import { clearSelection } from '../selection';
import {
    applySearchHighlightsToSection,
    clearSearchHighlights,
    type SearchHighlightTarget,
    type SearchMatchAnchor
} from '../search-highlight';
import {
    applyTtsHighlightToSection,
    clearTtsHighlight,
    type TtsHighlightAnchor,
    type TtsHighlightTarget
} from '../tts-highlight';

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

export type StagePhase =
    | { readonly kind: 'uninitialized' }
    | { readonly kind: 'transitioning'; readonly epoch: number; readonly hasMountedStage: boolean }
    | { readonly kind: 'settled'; readonly epoch: number };

export interface StageEngine {
    navigate(options: NavigationOptions): Promise<void>;
    restoreProgress(progress: number, blockIndex?: number, requestId?: number, chapterIndex?: number, targetImagePath?: string): Promise<void>;
    checkScrollState(): void;
    reportProgress(current: number, max: number, blockIndex?: number, section?: HTMLElement | null, chapterIndex?: number, immediate?: boolean): void;
    getCurrentChapterIndex(): number;
    getVisibleBlockIndex(): number;
    scrollToBlock(blockIndex: number): void;
    turnNextPage(fromX?: number, velocity?: number, instant?: boolean): void;
    turnPrevPage(fromX?: number, velocity?: number, instant?: boolean): void;
    dragFollow(dx: number): void;
    cancelDrag(): void;
    springBack(fromX: number): void;
    scrollToEnd(): void;
    stopScroll(): void;
    notifyUserInteraction?(): void;
    isAnimating(): boolean;
    setAnimating(val: boolean): void;
    reloadCurrentChapter(): Promise<void>;
    resetStage(preserveCache?: boolean): void;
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

function hasUnsizedMedia(section: HTMLElement): boolean {
    const imgs = section.querySelectorAll<HTMLImageElement>('img');
    for (let i = 0; i < imgs.length; i++) {
        const img = imgs[i];
        if (!img.getAttribute('width') || !img.getAttribute('height')) {
            return true;
        }
    }
    return section.querySelectorAll('image').length > 0;
}

function warmSizedImagesAsync(section: HTMLElement): void {
    const imgs = section.querySelectorAll<HTMLImageElement>('img');
    for (let i = 0; i < imgs.length; i++) {
        const img = imgs[i];
        if (typeof img.decode === 'function') {
            img.decode().catch(() => {});
        }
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
    private lastExternalCssKey = '';
    private lastInlineCss = '';
    private searchHighlightTarget: SearchHighlightTarget | null = null;
    private activeSearchAnchor: SearchMatchAnchor | null = null;
    private ttsHighlightTarget: TtsHighlightTarget | null = null;
    private activeTtsAnchor: TtsHighlightAnchor | null = null;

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
                const nearEnd = info.percent >= 0.72 ||
                    (typeof info.totalPages === 'number' && info.totalPages > 0 &&
                        typeof info.currentPage === 'number' && info.currentPage >= info.totalPages - 1);
                if (nearEnd && info.chapterIndex >= 0) {
                    this.cache.schedulePrepareNextChapter(info.chapterIndex + 1);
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

    setSearchHighlights(target: SearchHighlightTarget): void {
        this.searchHighlightTarget = target;
        if (!target.query.trim()) {
            clearSearchHighlights();
            this.activeSearchAnchor = null;
            return;
        }
        const chapterIdx = this.getCurrentChapterIndex();
        const currentSection = typeof document !== 'undefined' && typeof document.querySelector === 'function'
            ? (document.querySelector<HTMLElement>(`section.mr-chapter[data-chapter-index="${chapterIdx}"]`)
                || document.querySelector<HTMLElement>('section.mr-chapter'))
            : null;
        if (!currentSection) {
            clearSearchHighlights();
            this.activeSearchAnchor = null;
            return;
        }
        this.activeSearchAnchor = applySearchHighlightsToSection(
            currentSection,
            chapterIdx,
            target
        ).activeAnchor;
    }

    setTtsHighlight(target: TtsHighlightTarget): void {
        if (target.chapterIndex < 0 || target.blockIndex < 0 || target.endOffset <= target.startOffset) {
            this.ttsHighlightTarget = null;
            this.activeTtsAnchor = null;
            clearTtsHighlight();
            return;
        }
        this.ttsHighlightTarget = target;
        const chapterIdx = this.getCurrentChapterIndex();
        const currentSection = typeof document !== 'undefined' && typeof document.querySelector === 'function'
            ? (document.querySelector<HTMLElement>(`section.mr-chapter[data-chapter-index="${chapterIdx}"]`)
                || document.querySelector<HTMLElement>('section.mr-chapter'))
            : null;
        if (!currentSection || chapterIdx !== target.chapterIndex) {
            clearTtsHighlight(currentSection);
            this.activeTtsAnchor = null;
            return;
        }
        const anchor = applyTtsHighlightToSection(currentSection, chapterIdx, target);
        this.activeTtsAnchor = anchor;
        if (anchor && target.autoScroll && this.isStageSettled()) {
            const rect = anchor.getClientRect();
            if (rect) {
                this.getActiveLayoutEngine().ensureRectVisible?.(rect, anchor.blockIndex, chapterIdx);
            }
        }
    }

    private syncHighlightsForSection(section: HTMLElement | null | undefined, chapterIndex: number): SearchMatchAnchor | null {
        if (!section) {
            this.activeSearchAnchor = null;
            this.activeTtsAnchor = null;
            return null;
        }
        this.activeSearchAnchor = applySearchHighlightsToSection(
            section,
            chapterIndex,
            this.searchHighlightTarget
        ).activeAnchor;
        this.activeTtsAnchor = applyTtsHighlightToSection(
            section,
            chapterIndex,
            this.ttsHighlightTarget
        );
        return this.activeSearchAnchor;
    }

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

    scheduleWindowPreload(centerIndex: number): void {
        this.cache.scheduleWindowPreload(centerIndex);
    }

    prewarmChapter(chapterIndex: number, url?: string): void {
        this.cache.prewarmChapter(chapterIndex, url);
    }

    private applyChapterAssets(externalCssUrls: readonly string[], inlineCss: string): void {
        if (typeof document === 'undefined' || !document.head) return;

        const externalKey = externalCssUrls.join('\n');
        const chapterStyleEl = document.getElementById('mr-chapter-style') as HTMLStyleElement | null;

        if (externalKey !== this.lastExternalCssKey) {
            this.lastExternalCssKey = externalKey;
            const existingLinks = document.head.querySelectorAll<HTMLLinkElement>('link[data-mr-chapter-css="true"]');
            existingLinks.forEach((link) => link.remove());

            for (let i = 0; i < externalCssUrls.length; i++) {
                const href = externalCssUrls[i];
                if (!href) continue;
                const link = document.createElement('link');
                link.setAttribute('rel', 'stylesheet');
                link.setAttribute('href', href);
                link.setAttribute('data-mr-chapter-css', 'true');
                if (chapterStyleEl && chapterStyleEl.parentNode === document.head && typeof document.head.insertBefore === 'function') {
                    document.head.insertBefore(link, chapterStyleEl);
                } else {
                    document.head.appendChild(link);
                }
            }
        }

        if (inlineCss !== this.lastInlineCss) {
            this.lastInlineCss = inlineCss;
            let styleEl = chapterStyleEl;
            if (!styleEl) {
                styleEl = document.createElement('style');
                styleEl.id = 'mr-chapter-style';
                document.head.appendChild(styleEl);
            }
            styleEl.textContent = inlineCss;
        }
    }

    private clearChapterAssets(): void {
        this.lastExternalCssKey = '';
        this.lastInlineCss = '';
        if (typeof document === 'undefined' || !document.head) return;
        if (typeof document.head.querySelectorAll === 'function') {
            const existingLinks = document.head.querySelectorAll<HTMLLinkElement>('link[data-mr-chapter-css="true"]');
            existingLinks.forEach((link) => link.remove());
        }
        const styleEl = typeof document.getElementById === 'function'
            ? document.getElementById('mr-chapter-style')
            : null;
        if (styleEl) {
            styleEl.textContent = '';
        }
    }

    private mountChapterBundle(
        bundle: ChapterBundlePayload,
        chapterIndex: number
    ): { section: HTMLElement; bodyClasses: string[] } {
        this.applyChapterAssets(bundle.externalCssUrls, bundle.inlineCss);

        let newSection = this.cache.takePreparedSection(chapterIndex);
        const wasPrepared = newSection !== null;
        if (!newSection) {
            const temp = document.createElement('div');
            temp.innerHTML = bundle.sectionHtml;
            newSection = temp.firstElementChild as HTMLElement;
        }

        const existingSections = document.body.querySelectorAll<HTMLElement>('section.mr-chapter');
        if (existingSections.length > 0) {
            existingSections[0].replaceWith(newSection);
            for (let i = 1; i < existingSections.length; i++) {
                existingSections[i].remove();
            }
        } else {
            document.body.appendChild(newSection);
        }

        if (!wasPrepared) {
            if (newSection && !newSection.getAttribute('data-chapter-index')) {
                newSection.setAttribute('data-chapter-index', `${chapterIndex}`);
            }
            annotateBlankLines(newSection);
            annotateLeadingSpaces(newSection);
        }

        return {
            section: newSection,
            bodyClasses: bundle.bodyClasses
        };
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
            const bundle = await this.cache.loadChapter(resolvedChapter, effectiveUrl);
            if (epoch !== this.stageEpoch) {
                return;
            }
            if (!bundle) {
                console.warn(`[StageManager] Failed to load chapter bundle for index: ${resolvedChapter}`);
                this.abortTransition(epoch, hasMounted);
                if (requestId && requestId > 0) {
                    this.notifyNavigationComplete(requestId, resolvedChapter, false, 'Chapter bundle load failed');
                }
                return;
            }

            clearSelection();
            const { section, bodyClasses } = this.mountChapterBundle(bundle, resolvedChapter);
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
            if (typeof window !== 'undefined' && window.history?.replaceState && effectiveUrl) {
                window.history.replaceState(null, '', effectiveUrl);
            }
            revealStageOnce();

            const activeSearchAnchor = this.syncHighlightsForSection(section, resolvedChapter);
            const hasExplicitTarget = toEnd ||
                activeSearchAnchor != null ||
                initialProgress > 0 ||
                (typeof initialCharOffset === 'number' && initialCharOffset >= 0) ||
                (typeof targetImagePath === 'string' && targetImagePath.length > 0);

            engine.scrollToChapter(section, toEnd, initialProgress, initialCharOffset, targetImagePath, activeSearchAnchor);
            if (wasMounted) {
                animateChapterTransition(section, direction, { verticalWriting: isVerticalWriting() }).catch((animErr) => {
                    console.warn('[StageManager] chapter transition animation failed:', animErr);
                });
            }

            if (hasUnsizedMedia(section)) {
                await ensureImagesLoaded(section);
                if (epoch !== this.stageEpoch || this.currentChapterIndex !== resolvedChapter) {
                    return;
                }
                const activeEngine = this.getActiveLayoutEngine();
                activeEngine.updateMetrics(section);
                if (hasExplicitTarget || this.userInteractionEpoch !== epoch) {
                    activeEngine.scrollToChapter(section, toEnd, initialProgress, initialCharOffset, targetImagePath, this.activeSearchAnchor);
                }
            } else {
                warmSizedImagesAsync(section);
            }
            revealStageOnce();

            const frameActive = await this.waitForTransitionFrame(epoch);
            if (!frameActive || epoch !== this.stageEpoch) {
                return;
            }

            this.completeTransition(epoch, true);
            Bridge.notifyStageReady(resolvedChapter, meta.bookUuid);
            this.notifyNavigationComplete(requestId, resolvedChapter, true);
            this.cache.scheduleWindowPreload(resolvedChapter);
            if (this.activeTtsAnchor && this.ttsHighlightTarget?.autoScroll && this.ttsHighlightTarget.chapterIndex === resolvedChapter) {
                const ttsRect = this.activeTtsAnchor.getClientRect();
                if (ttsRect) {
                    this.getActiveLayoutEngine().ensureRectVisible?.(ttsRect, this.activeTtsAnchor.blockIndex, resolvedChapter);
                }
            }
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

    async reloadCurrentChapter(): Promise<void> {
        this.cache.clear();
        if (!this.hasMountedStage() || this.currentChapterIndex < 0) {
            return;
        }
        clearSelection();
        const targetChapter = this.currentChapterIndex;
        const anchorBlockIndex = Math.max(0, this.getVisibleBlockIndex());
        const meta = getMetadata();
        const effectiveUrl = (targetChapter >= 0 && targetChapter < meta.chapterUrls.length)
            ? (meta.chapterUrls[targetChapter] || undefined)
            : undefined;

        const epoch = this.beginTransition(undefined, true);
        try {
            const bundle = await this.cache.loadChapter(targetChapter, effectiveUrl);
            if (epoch !== this.stageEpoch) {
                return;
            }
            if (!bundle) {
                this.abortTransition(epoch, true);
                return;
            }

            const { section, bodyClasses } = this.mountChapterBundle(bundle, targetChapter);
            const engine = this.getActiveLayoutEngine();
            engine.mount({
                chapterIndex: targetChapter,
                section,
                newBodyClasses: bodyClasses,
                url: effectiveUrl || ''
            });
            this.markStageMounted(epoch);
            const activeSearchAnchor = this.syncHighlightsForSection(section, targetChapter);
            engine.scrollToChapter(section, false, 0, anchorBlockIndex, undefined, activeSearchAnchor);

            if (hasUnsizedMedia(section)) {
                await ensureImagesLoaded(section);
                if (epoch !== this.stageEpoch || this.currentChapterIndex !== targetChapter) {
                    return;
                }
            } else {
                warmSizedImagesAsync(section);
            }

            const activeEngine = this.getActiveLayoutEngine();
            activeEngine.updateMetrics(section);
            activeEngine.scrollToChapter(section, false, 0, anchorBlockIndex, undefined, this.activeSearchAnchor);

            const frameActive = await this.waitForTransitionFrame(epoch);
            if (!frameActive || epoch !== this.stageEpoch) {
                return;
            }

            this.completeTransition(epoch, true);
            this.cache.scheduleWindowPreload(targetChapter);
            this.checkScrollState();
        } catch (err) {
            if (epoch !== this.stageEpoch) {
                return;
            }
            this.abortTransition(epoch, true);
            console.warn(`[StageManager] reloadCurrentChapter failed for index: ${targetChapter}`, err);
        }
    }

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
            if (currentSection && hasUnsizedMedia(currentSection)) {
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
            const activeSearchAnchor = this.syncHighlightsForSection(currentSection, this.currentChapterIndex);
            this.completeTransition(epoch, wasMounted);
            activeEngine.restoreProgress(progress, blockIndex, this.currentChapterIndex, targetImagePath, activeSearchAnchor);
            Bridge.notifyStageReady(this.currentChapterIndex, meta.bookUuid);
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

    turnNextPage(fromX: number = 0, velocity: number = 0, instant: boolean = false): void {
        this.notifyUserInteraction();
        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().turnNextPage({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            totalChapters,
            scrollStepFraction: getScrollStepFraction(),
            fromX,
            velocity,
            instant,
        });
    }

    turnPrevPage(fromX: number = 0, velocity: number = 0, instant: boolean = false): void {
        this.notifyUserInteraction();
        const { totalChapters, minChapterIndex } = getMetadata();
        this.getActiveLayoutEngine().turnPrevPage({
            currentChapterIndex: this.currentChapterIndex,
            minChapterIndex,
            totalChapters,
            scrollStepFraction: getScrollStepFraction(),
            fromX,
            velocity,
            instant,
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
        const gestureSpan = isVerticalWriting()
            ? getViewportWidth()
            : (isPaged() ? this.pagedLayout.getMetrics().step : getViewportWidth());
        const velocity = duration > 0 ? dx / duration : 0;
        const threshold = gestureSpan * 0.20;
        const isRtl = isRtlProgression();

        const shouldTurnNext = isRtl
            ? ((dx > threshold || velocity > 0.40) && dx > 0)
            : ((dx < -threshold || velocity < -0.40) && dx < 0);
        const shouldTurnPrev = isRtl
            ? ((dx < -threshold || velocity < -0.40) && dx < 0)
            : ((dx > threshold || velocity > 0.40) && dx > 0);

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
                    (cls) => !cls.startsWith('mr-') && !LAYOUT_MANAGED_CLASSES.has(cls)
                )
            });
            engine.restoreProgress(0, currentBlockIndex, currentIdx);
        } else {
            this.cancelPendingRafs();
            this.stageEpoch += 1;
            this.phase = { kind: 'uninitialized' };
        }
    }

    resetStage(preserveCache: boolean = false): void {
        clearSelection();
        clearSearchHighlights();
        clearTtsHighlight();
        this.activeSearchAnchor = null;
        this.activeTtsAnchor = null;
        this.ttsHighlightTarget = null;
        this.stageEpoch += 1;
        this.cancelPendingRafs();
        this.scrollLayout.destroy();
        this.pagedLayout.cancelDrag?.();
        this.clearChapterAssets();
        if (preserveCache) {
            this.cache.cancelPendingWork();
        } else {
            this.cache.clear();
        }
        if (typeof document !== 'undefined' && document.body) {
            const sections = document.body.querySelectorAll<HTMLElement>('section.mr-chapter');
            if (preserveCache && this.currentChapterIndex >= 0 && sections.length > 0) {
                const activeSection = sections[0];
                activeSection.remove();
                this.cache.retainPreparedSection(this.currentChapterIndex, activeSection);
                for (let i = 1; i < sections.length; i++) {
                    sections[i].remove();
                }
            } else {
                sections.forEach((sec) => sec.remove());
            }
            document.body.classList?.remove?.('mr-ready');
        }
        if (typeof window !== 'undefined' && typeof window.scrollTo === 'function') {
            window.scrollTo({ left: 0, top: 0, behavior: 'instant' });
        }
        this.phase = { kind: 'uninitialized' };
        this.currentChapterIndex = -1;
        this.lastAckRequestId = 0;
        this.activeRequestId = 0;
        this.userInteractionEpoch = 0;
    }

    destroy(): void {
        clearSelection();
        if (typeof window !== 'undefined' && typeof window.removeEventListener === 'function') {
            window.removeEventListener('scroll', this.onScrollPassive);
            window.removeEventListener('resize', this.onResizeDebounced);
            window.removeEventListener('wheel', this.onUserInteraction);
            window.removeEventListener('keydown', this.onUserInteraction);
        }
        this.resetStage();
    }
}

export const stageManager = new StageManager();

readerStore.subscribeKey('layout', (curr, prev) => {
    if (!stageManager.hasMountedStage()) return;
    if (
        (curr.mode === 'paged') !== (prev.mode === 'paged') ||
        curr.writingMode !== prev.writingMode ||
        curr.progression !== prev.progression ||
        (curr.mode === 'paged' && curr.columnMode !== prev.columnMode)
    ) {
        stageManager.onPageModeChanged(prev.mode === 'paged');
    } else if (curr.scrollStepFraction !== prev.scrollStepFraction) {
        stageManager.checkScrollState();
    }
});

readerStore.subscribeKey('typography', () => {
    stageManager.onTypographyChanged();
});
