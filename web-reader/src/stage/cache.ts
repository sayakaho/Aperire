import { getMetadata } from '../store';

/**
 * ChapterCache - 章节原始 HTML 文本常驻缓存与并发拉取去重队列
 *
 * 核心架构：
 * 1. 原始文本层 (rawHtmlCache): 纯 HTML 字符串全书常驻，轻量且零 DOM 渲染开销
 * 2. 彻底废黜 L2 stages DOM 缓存，消除脱机 Document 树解析与频繁垃圾回收开销
 * 3. 并发去重: 对同一章节并发 fetch 请求进行 Promise 级去重，消除重复网络请求
 */
export class ChapterCache {
    private rawHtmlCache = new Map<number, string>();
    private loadingPromises = new Map<number, Promise<string | null>>();

    has(chapterIndex: number): boolean {
        return this.rawHtmlCache.has(chapterIndex);
    }

    hasRawHtml(chapterIndex: number): boolean {
        return this.rawHtmlCache.has(chapterIndex);
    }

    getRawHtml(chapterIndex: number): string | undefined {
        return this.rawHtmlCache.get(chapterIndex);
    }

    setRawHtml(chapterIndex: number, htmlText: string): void {
        this.rawHtmlCache.set(chapterIndex, htmlText);
    }

    isLoading(chapterIndex: number): boolean {
        return this.loadingPromises.has(chapterIndex);
    }

    getLoadingPromise(chapterIndex: number): Promise<string | null> | undefined {
        return this.loadingPromises.get(chapterIndex);
    }

    async loadChapterHtml(
        chapterIndex: number,
        fallbackUrl?: string
    ): Promise<string | null> {
        // 1. 纯文本缓存命中：直接从全书常驻内存返回 (< 1ms)，零 DOM 开销
        const cachedHtml = this.rawHtmlCache.get(chapterIndex);
        if (cachedHtml !== undefined) {
            return cachedHtml;
        }

        // 2. 并发合并：若当前章节正在异步加载，等待统一结果
        if (this.loadingPromises.has(chapterIndex)) {
            return this.loadingPromises.get(chapterIndex)!;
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

        // 3. 发起受去重保护的首次 fetch，获取后注入 rawHtmlCache
        let promise: Promise<string | null>;
        try {
            promise = fetch(url)
                .then((res) => {
                    if (!res.ok) {
                        throw new Error(`Failed to load chapter ${chapterIndex} from ${url}: HTTP ${res.status}`);
                    }
                    return res.text();
                })
                .then((htmlText) => {
                    this.rawHtmlCache.set(chapterIndex, htmlText);
                    return htmlText;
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
        if (centerIndex + 1 < total && !this.rawHtmlCache.has(centerIndex + 1) && !this.isLoading(centerIndex + 1)) {
            this.loadChapterHtml(centerIndex + 1).catch(() => {});
        }
        if (centerIndex - 1 >= minIdx && !this.rawHtmlCache.has(centerIndex - 1) && !this.isLoading(centerIndex - 1)) {
            this.loadChapterHtml(centerIndex - 1).catch(() => {});
        }
    }

    clear(): void {
        this.rawHtmlCache.clear();
        this.loadingPromises.clear();
    }
}
