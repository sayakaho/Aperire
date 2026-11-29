import type { ChapterBundlePayload } from '../types';
import { getMetadata } from '../store';
import { annotateBlankLines, annotateLeadingSpaces } from './blank-lines';

const IMG_SRC_GLOBAL_REGEX = /<img\b[^>]*?\bsrc=["']([^"']+)["']/gi;
const MAX_CACHED_CHAPTERS = 10;
const MAX_PREWARM_IMAGES_PER_CHAPTER = 3;
const MAX_PREPARED_IMAGES_PER_CHAPTER = 8;
const MAX_PREPARED_SECTIONS = 2;

interface IdleDeadlineLike {
    didTimeout: boolean;
    timeRemaining(): number;
}

type IdleScheduleFn = (cb: (deadline: IdleDeadlineLike) => void, opts?: { timeout: number }) => number;
type IdleCancelFn = (id: number) => void;

function scheduleIdleTask(cb: () => void): { id: number; isIdle: boolean } {
    const g = globalThis as unknown as {
        requestIdleCallback?: IdleScheduleFn;
    };
    if (typeof g.requestIdleCallback === 'function') {
        const id = g.requestIdleCallback(() => cb(), { timeout: 350 });
        return { id, isIdle: true };
    }
    const id = setTimeout(cb, 0) as unknown as number;
    return { id, isIdle: false };
}

function cancelIdleTask(handle: { id: number; isIdle: boolean } | null): void {
    if (!handle) return;
    const g = globalThis as unknown as {
        cancelIdleCallback?: IdleCancelFn;
    };
    if (handle.isIdle && typeof g.cancelIdleCallback === 'function') {
        g.cancelIdleCallback(handle.id);
    } else {
        clearTimeout(handle.id as unknown as ReturnType<typeof setTimeout>);
    }
}

/**
 * ChapterCache - 有界章节载荷内存缓存、并发拉取去重与错峰邻章资源预热。
 */
export class ChapterCache {
    private bundleCache = new Map<number, ChapterBundlePayload>();
    private loadingPromises = new Map<number, Promise<ChapterBundlePayload | null>>();
    private preparedSections = new Map<number, HTMLElement>();
    private warmedResourceUrls = new Set<string>();
    private lastAnchorIndex = 0;
    private preloadGeneration = 0;
    private pendingIdleHandle: { id: number; isIdle: boolean } | null = null;
    private pendingPrepareHandle: { id: number; isIdle: boolean } | null = null;

    has(chapterIndex: number): boolean {
        return this.bundleCache.has(chapterIndex);
    }

    get(chapterIndex: number): ChapterBundlePayload | undefined {
        return this.bundleCache.get(chapterIndex);
    }

    set(chapterIndex: number, bundle: ChapterBundlePayload): void {
        this.bundleCache.set(chapterIndex, bundle);
        this.evictFarthestIfNeeded(chapterIndex);
    }

    isLoading(chapterIndex: number): boolean {
        return this.loadingPromises.has(chapterIndex);
    }

    getLoadingPromise(chapterIndex: number): Promise<ChapterBundlePayload | null> | undefined {
        return this.loadingPromises.get(chapterIndex);
    }

    async loadChapter(
        chapterIndex: number,
        fallbackUrl?: string
    ): Promise<ChapterBundlePayload | null> {
        const cached = this.bundleCache.get(chapterIndex);
        if (cached !== undefined) {
            return cached;
        }

        const inFlight = this.loadingPromises.get(chapterIndex);
        if (inFlight) {
            return inFlight;
        }

        const meta = getMetadata();
        let url = (chapterIndex >= 0 && chapterIndex < meta.chapterUrls.length) ? meta.chapterUrls[chapterIndex] : null;
        if (!url && fallbackUrl) {
            url = fallbackUrl;
            if (meta.chapterUrls && chapterIndex >= 0) {
                meta.chapterUrls[chapterIndex] = fallbackUrl;
            }
        }
        if (!url) return null;

        let promise: Promise<ChapterBundlePayload | null>;
        try {
            promise = fetch(url)
                .then(async (res) => {
                    if (!res.ok) {
                        throw new Error(`Failed to load chapter ${chapterIndex} from ${url}: HTTP ${res.status}`);
                    }
                    const payload = typeof res.json === 'function'
                        ? await res.json() as ChapterBundlePayload
                        : JSON.parse(await res.text()) as ChapterBundlePayload;
                    this.bundleCache.set(chapterIndex, payload);
                    this.evictFarthestIfNeeded(chapterIndex);
                    return payload;
                })
                .catch((err) => {
                    this.loadingPromises.delete(chapterIndex);
                    throw err;
                })
                .finally(() => {
                    this.loadingPromises.delete(chapterIndex);
                });
            this.loadingPromises.set(chapterIndex, promise);
        } catch (err) {
            this.loadingPromises.delete(chapterIndex);
            return Promise.reject(err);
        }
        return promise;
    }

    prewarmChapter(chapterIndex: number, fallbackUrl?: string): void {
        this.lastAnchorIndex = chapterIndex;
        const cached = this.bundleCache.get(chapterIndex);
        if (cached) {
            this.buildPreparedSection(chapterIndex, cached);
            return;
        }
        if (this.isLoading(chapterIndex)) return;
        this.loadChapter(chapterIndex, fallbackUrl).then((bundle) => {
            if (bundle) {
                this.buildPreparedSection(chapterIndex, bundle);
            }
        }).catch(() => {});
    }

    retainPreparedSection(chapterIndex: number, section: HTMLElement): void {
        if (chapterIndex < 0) return;
        if (section.style) {
            section.style.transform = '';
            section.style.opacity = '';
        }
        this.preparedSections.delete(chapterIndex);
        this.preparedSections.set(chapterIndex, section);
        while (this.preparedSections.size > MAX_PREPARED_SECTIONS) {
            const oldestKey = this.preparedSections.keys().next().value;
            if (oldestKey === undefined || oldestKey === chapterIndex) break;
            this.preparedSections.delete(oldestKey);
        }
    }

    scheduleWindowPreload(centerIndex: number): void {
        this.lastAnchorIndex = centerIndex;
        this.evictFarthestIfNeeded(centerIndex);
        this.cancelScheduledPreload();

        const meta = getMetadata();
        const total = meta.totalChapters;
        const minIdx = meta.minChapterIndex;
        const queue = [centerIndex + 1, centerIndex - 1, centerIndex + 2]
            .filter((idx) => idx >= minIdx && idx < total);

        if (queue.length === 0) return;

        const generation = this.preloadGeneration;
        let cursor = 0;

        const runNext = () => {
            if (generation !== this.preloadGeneration || cursor >= queue.length) {
                this.pendingIdleHandle = null;
                return;
            }
            const idx = queue[cursor++];
            const shouldWarmAssets = idx === centerIndex + 1 || idx === centerIndex - 1;
            const cached = this.bundleCache.get(idx);

            const scheduleStep = () => {
                if (generation !== this.preloadGeneration || cursor >= queue.length) {
                    this.pendingIdleHandle = null;
                    return;
                }
                this.pendingIdleHandle = scheduleIdleTask(runNext);
            };

            if (cached) {
                if (shouldWarmAssets) {
                    this.prewarmBundleAssets(cached);
                }
                scheduleStep();
                return;
            }

            if (this.isLoading(idx)) {
                scheduleStep();
                return;
            }

            this.loadChapter(idx)
                .then((bundle) => {
                    if (generation !== this.preloadGeneration) return;
                    if (bundle && shouldWarmAssets) {
                        this.prewarmBundleAssets(bundle);
                    }
                })
                .catch(() => {})
                .finally(() => {
                    scheduleStep();
                });
        };

        this.pendingIdleHandle = scheduleIdleTask(runNext);
    }

    takePreparedSection(chapterIndex: number): HTMLElement | null {
        const section = this.preparedSections.get(chapterIndex) ?? null;
        if (section) {
            this.preparedSections.delete(chapterIndex);
        }
        return section;
    }

    schedulePrepareNextChapter(chapterIndex: number): void {
        if (this.preparedSections.has(chapterIndex)) return;
        const meta = getMetadata();
        if (chapterIndex < meta.minChapterIndex || chapterIndex >= meta.totalChapters) return;

        cancelIdleTask(this.pendingPrepareHandle);
        const generation = this.preloadGeneration;
        this.pendingPrepareHandle = scheduleIdleTask(() => {
            this.pendingPrepareHandle = null;
            if (generation !== this.preloadGeneration) return;
            const cached = this.bundleCache.get(chapterIndex);
            if (cached) {
                this.buildPreparedSection(chapterIndex, cached);
                return;
            }
            this.loadChapter(chapterIndex)
                .then((bundle) => {
                    if (!bundle || generation !== this.preloadGeneration) return;
                    this.buildPreparedSection(chapterIndex, bundle);
                })
                .catch(() => {});
        });
    }

    private buildPreparedSection(chapterIndex: number, bundle: ChapterBundlePayload): void {
        if (this.preparedSections.has(chapterIndex)) return;
        this.prewarmBundleAssets(bundle, MAX_PREPARED_IMAGES_PER_CHAPTER);
        if (typeof document === 'undefined' || typeof document.createElement !== 'function') return;

        let section: HTMLElement | null = null;
        const template = document.createElement('template') as HTMLTemplateElement;
        if (template && 'content' in template && template.content) {
            template.innerHTML = bundle.sectionHtml;
            section = template.content.firstElementChild as HTMLElement | null;
        } else {
            const temp = document.createElement('div');
            temp.innerHTML = bundle.sectionHtml;
            section = temp.firstElementChild as HTMLElement | null;
        }
        if (!section) return;

        if (!section.getAttribute('data-chapter-index')) {
            section.setAttribute('data-chapter-index', `${chapterIndex}`);
        }
        annotateBlankLines(section);
        annotateLeadingSpaces(section);
        this.preparedSections.set(chapterIndex, section);

        while (this.preparedSections.size > MAX_PREPARED_SECTIONS) {
            const oldestKey = this.preparedSections.keys().next().value;
            if (oldestKey === undefined || oldestKey === chapterIndex) break;
            this.preparedSections.delete(oldestKey);
        }
    }

    cancelPendingWork(): void {
        this.cancelScheduledPreload();
    }

    private cancelScheduledPreload(): void {
        this.preloadGeneration += 1;
        cancelIdleTask(this.pendingIdleHandle);
        this.pendingIdleHandle = null;
        cancelIdleTask(this.pendingPrepareHandle);
        this.pendingPrepareHandle = null;
    }

    private evictFarthestIfNeeded(protectedIndex: number): void {
        while (this.bundleCache.size > MAX_CACHED_CHAPTERS) {
            let victimKey: number | null = null;
            let maxDistance = -1;
            for (const key of this.bundleCache.keys()) {
                if (key === protectedIndex || key === this.lastAnchorIndex) continue;
                const dist = Math.abs(key - this.lastAnchorIndex);
                if (dist > maxDistance) {
                    maxDistance = dist;
                    victimKey = key;
                }
            }
            if (victimKey === null) break;
            this.bundleCache.delete(victimKey);
            this.preparedSections.delete(victimKey);
        }
    }

    private prewarmBundleAssets(
        bundle: ChapterBundlePayload,
        maxImages: number = MAX_PREWARM_IMAGES_PER_CHAPTER
    ): void {
        if (typeof fetch !== 'function') return;
        for (let i = 0; i < bundle.externalCssUrls.length; i++) {
            const cssUrl = bundle.externalCssUrls[i];
            if (cssUrl && !this.warmedResourceUrls.has(cssUrl)) {
                this.warmedResourceUrls.add(cssUrl);
                fetch(cssUrl)
                    .then((res) => {
                        if (!res.ok) this.warmedResourceUrls.delete(cssUrl);
                    })
                    .catch(() => {
                        this.warmedResourceUrls.delete(cssUrl);
                    });
            }
        }

        IMG_SRC_GLOBAL_REGEX.lastIndex = 0;
        let warmedImages = 0;
        let match: RegExpExecArray | null;
        while (warmedImages < maxImages && (match = IMG_SRC_GLOBAL_REGEX.exec(bundle.sectionHtml)) !== null) {
            const imgSrc = match[1];
            if (!imgSrc || imgSrc.startsWith('data:')) continue;
            warmedImages += 1;
            if (this.warmedResourceUrls.has(imgSrc)) continue;
            this.warmedResourceUrls.add(imgSrc);
            if (typeof Image === 'function') {
                const img = new Image();
                img.onerror = () => {
                    this.warmedResourceUrls.delete(imgSrc);
                };
                img.src = imgSrc;
                if (typeof img.decode === 'function') {
                    img.decode().catch(() => {
                        this.warmedResourceUrls.delete(imgSrc);
                    });
                }
            } else {
                fetch(imgSrc)
                    .then((res) => {
                        if (!res.ok) this.warmedResourceUrls.delete(imgSrc);
                    })
                    .catch(() => {
                        this.warmedResourceUrls.delete(imgSrc);
                    });
            }
        }
    }

    clear(): void {
        this.cancelScheduledPreload();
        this.bundleCache.clear();
        this.preparedSections.clear();
        this.loadingPromises.clear();
        this.warmedResourceUrls.clear();
    }
}
