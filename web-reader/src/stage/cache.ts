import type { ChapterBundlePayload } from '../types';
import { getMetadata } from '../store';

const FIRST_IMG_SRC_REGEX = /<img\b[^>]*?\bsrc=["']([^"']+)["']/i;

/**
 * ChapterCache - 终态章节载荷内存常驻缓存、并发拉取去重与邻章资源预热。
 */
export class ChapterCache {
    private bundleCache = new Map<number, ChapterBundlePayload>();
    private loadingPromises = new Map<number, Promise<ChapterBundlePayload | null>>();
    private warmedResourceUrls = new Set<string>();

    has(chapterIndex: number): boolean {
        return this.bundleCache.has(chapterIndex);
    }

    get(chapterIndex: number): ChapterBundlePayload | undefined {
        return this.bundleCache.get(chapterIndex);
    }

    set(chapterIndex: number, bundle: ChapterBundlePayload): void {
        this.bundleCache.set(chapterIndex, bundle);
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

    scheduleWindowPreload(centerIndex: number): void {
        const meta = getMetadata();
        const total = meta.totalChapters;
        const minIdx = meta.minChapterIndex;

        const targets = [centerIndex + 1, centerIndex + 2, centerIndex - 1];
        for (let i = 0; i < targets.length; i++) {
            const idx = targets[i];
            if (idx < minIdx || idx >= total) continue;
            const cached = this.bundleCache.get(idx);
            if (cached) {
                if (idx === centerIndex + 1) {
                    this.prewarmBundleAssets(cached);
                }
                continue;
            }
            if (!this.isLoading(idx)) {
                this.loadChapter(idx).then((bundle) => {
                    if (bundle && idx === centerIndex + 1) {
                        this.prewarmBundleAssets(bundle);
                    }
                }).catch(() => {});
            }
        }
    }

    private prewarmBundleAssets(bundle: ChapterBundlePayload): void {
        if (typeof fetch !== 'function') return;
        for (let i = 0; i < bundle.externalCssUrls.length; i++) {
            const cssUrl = bundle.externalCssUrls[i];
            if (cssUrl && !this.warmedResourceUrls.has(cssUrl)) {
                this.warmedResourceUrls.add(cssUrl);
                fetch(cssUrl).catch(() => {});
            }
        }
        const imgMatch = FIRST_IMG_SRC_REGEX.exec(bundle.sectionHtml);
        const firstImgSrc = imgMatch?.[1];
        if (firstImgSrc && !firstImgSrc.startsWith('data:') && !this.warmedResourceUrls.has(firstImgSrc)) {
            this.warmedResourceUrls.add(firstImgSrc);
            if (typeof Image === 'function') {
                const img = new Image();
                img.src = firstImgSrc;
            } else {
                fetch(firstImgSrc).catch(() => {});
            }
        }
    }

    clear(): void {
        this.bundleCache.clear();
        this.loadingPromises.clear();
        this.warmedResourceUrls.clear();
    }
}
