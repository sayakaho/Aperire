import type { StageEntry } from './types';
import { parseChapterHtml } from './parser';
import { getMetadata } from '../store';

/**
 * ChapterCache - 章节内存缓存与并发获取去重队列
 *
 * 核心职责：
 * 1. 缓存已解析章节 DOM 条目 (StageEntry)
 * 2. 对同一章节并发 fetch 请求进行 Promise 级去重，消除重复网络请求
 * 3. 调度滑动窗口前向与后向章节预加载
 */
/**
 * ChapterCache - 章节双级内存缓存与并发获取去重队列
 *
 * 核心架构：
 * 1. L1 原始文本层 (rawHtmlCache): 纯 HTML 字符串全书常驻，轻量且零 DOM 渲染开销
 * 2. L2 舞台 DOM 层 (stages): 仅在活跃视口滑动窗口内维护 StageEntry，随窗口滑动淘汰
 * 3. 并发去重: 对同一章节并发 fetch 请求进行 Promise 级去重，消除重复网络请求
 */
export class ChapterCache {
    private rawHtmlCache = new Map<number, string>();
    private stages = new Map<number, StageEntry>();
    private loadingChapters = new Set<number>();
    private loadingPromises = new Map<number, Promise<void>>();

    get(chapterIndex: number): StageEntry | undefined {
        return this.stages.get(chapterIndex);
    }

    has(chapterIndex: number): boolean {
        return this.stages.has(chapterIndex);
    }

    hasRawHtml(chapterIndex: number): boolean {
        return this.rawHtmlCache.has(chapterIndex);
    }

    setRawHtml(chapterIndex: number, htmlText: string): void {
        this.rawHtmlCache.set(chapterIndex, htmlText);
    }

    set(chapterIndex: number, entry: StageEntry): void {
        this.stages.set(chapterIndex, entry);
    }

    /**
     * 仅从 L2 (DOM 层) 淘汰指定章节节点，保留 L1 rawHtmlCache，
     * 确保后续回翻时可通过微任务直接瞬时重建 DOM，彻底避免二次 fetch 穿透
     */
    delete(chapterIndex: number): boolean {
        return this.stages.delete(chapterIndex);
    }

    entries(): IterableIterator<[number, StageEntry]> {
        return this.stages.entries();
    }

    keys(): IterableIterator<number> {
        return this.stages.keys();
    }

    isLoading(chapterIndex: number): boolean {
        return this.loadingChapters.has(chapterIndex);
    }

    getLoadingPromise(chapterIndex: number): Promise<void> | undefined {
        return this.loadingPromises.get(chapterIndex);
    }

    async loadChapterEntry(
        chapterIndex: number,
        fallbackUrl?: string,
        onPreMount?: (entry: StageEntry) => Promise<void> | void
    ): Promise<StageEntry | null> {
        // 1. L2 DOM 命中：直接返回已有舞台节点
        if (this.stages.has(chapterIndex)) {
            return this.stages.get(chapterIndex)!;
        }

        // 2. 并发合并：若当前章节正在异步加载，等待统一结果
        if (this.loadingPromises.has(chapterIndex)) {
            await this.loadingPromises.get(chapterIndex);
            return this.stages.get(chapterIndex) || null;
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

        // 3. L1 文本命中：从内存直接解析，免走任何网络/IPC 拦截管线 (< 1ms)
        const cachedHtml = this.rawHtmlCache.get(chapterIndex);
        if (cachedHtml) {
            const parsed = parseChapterHtml(cachedHtml, url, chapterIndex);
            if (!parsed) {
                throw new Error(`Failed to parse cached chapter HTML for chapter ${chapterIndex}`);
            }

            const entry: StageEntry = {
                chapterIndex,
                section: parsed.section,
                newBodyClasses: Array.from(parsed.newBody.classList),
                url,
                styleElements: parsed.styleElements
            };
            this.stages.set(chapterIndex, entry);

            if (onPreMount) {
                await onPreMount(entry);
            }
            return entry;
        }

        // 4. L1/L2 均未命中：发起受去重保护的首次 fetch，获取后注入 L1
        this.loadingChapters.add(chapterIndex);
        const promise = fetch(url)
            .then((res) => {
                if (!res.ok) {
                    throw new Error(`Failed to load chapter ${chapterIndex} from ${url}: HTTP ${res.status}`);
                }
                return res.text();
            })
            .then(async (htmlText) => {
                this.rawHtmlCache.set(chapterIndex, htmlText);

                const parsed = parseChapterHtml(htmlText, url, chapterIndex);
                if (!parsed) {
                    throw new Error(`Failed to parse chapter HTML for chapter ${chapterIndex}`);
                }

                const entry: StageEntry = {
                    chapterIndex,
                    section: parsed.section,
                    newBodyClasses: Array.from(parsed.newBody.classList),
                    url,
                    styleElements: parsed.styleElements
                };
                this.stages.set(chapterIndex, entry);

                if (onPreMount) {
                    await onPreMount(entry);
                }
            })
            .finally(() => {
                this.loadingChapters.delete(chapterIndex);
                this.loadingPromises.delete(chapterIndex);
            });

        this.loadingPromises.set(chapterIndex, promise);
        await promise;
        return this.stages.get(chapterIndex) || null;
    }

    scheduleWindowPreload(
        centerIndex: number,
        onPreMount?: (entry: StageEntry) => Promise<void> | void
    ): void {
        const meta = getMetadata();
        const total = meta.totalChapters;
        const minIdx = meta.minChapterIndex;
        if (centerIndex + 1 < total && !this.stages.has(centerIndex + 1) && !this.loadingChapters.has(centerIndex + 1)) {
            this.loadChapterEntry(centerIndex + 1, undefined, onPreMount).catch(() => {});
        }
        if (centerIndex - 1 >= minIdx && !this.stages.has(centerIndex - 1) && !this.loadingChapters.has(centerIndex - 1)) {
            this.loadChapterEntry(centerIndex - 1, undefined, onPreMount).catch(() => {});
        }
    }

    clear(): void {
        this.rawHtmlCache.clear();
        this.stages.clear();
        this.loadingChapters.clear();
        this.loadingPromises.clear();
    }
}
