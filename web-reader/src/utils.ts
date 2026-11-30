import { THEME_MANAGED_CLASSES } from './types';

/** 段落级内容块 CSS 选择器，用于二分进度探查与 blockIndex 定位 */
export const BLOCK_SELECTOR = 'p, h1, h2, h3, h4, h5, h6, blockquote, pre, div.paragraph, div.image-wrapper, div.center, div.illust, figure, img, svg:has(image)';

/** 统一段落块可见性探查结果 */
export interface VisibleBlock {
    index: number;
    element: HTMLElement;
}

/**
 * 统一 body CSS class 同步工具
 * 清除非保留类名后，重新应用章节来源的 body 类名
 */
export function syncBodyClasses(newClasses: string[], preserved: ReadonlySet<string>): void {
    const current = Array.from(document.body.classList);
    for (const cls of current) {
        if (!preserved.has(cls) && !THEME_MANAGED_CLASSES.has(cls) && !cls.startsWith('mr-')) {
            document.body.classList.remove(cls);
        }
    }
    for (const cls of newClasses) {
        if (cls && !preserved.has(cls) && !THEME_MANAGED_CLASSES.has(cls) && !cls.startsWith('mr-')) {
            document.body.classList.add(cls);
        }
    }
}

/**
 * 幂等且同步清除初始主题内联样式标签，彻底根除 #mr-initial-theme 残留导致的 !important 样式阻断
 */
export function purgeInitialTheme(): void {
    if (typeof document === 'undefined') return;
    const initialTheme = document.getElementById('mr-initial-theme');
    if (initialTheme) {
        initialTheme.remove();
    }
}

/**
 * 幂等展示主舞台并清理初始主题内联样式标签，解决 #mr-initial-theme 残留导致动态样式失效
 */
export function revealStageOnce(): void {
    if (typeof document === 'undefined') return;
    if (document.body && !document.body.classList.contains('mr-ready')) {
        document.body.classList.add('mr-ready');
    }
    purgeInitialTheme();
}

export function getScrollY(): number {
    return window.scrollY || document.documentElement?.scrollTop || document.body?.scrollTop || 0;
}

export function getScrollX(): number {
    return window.scrollX || document.documentElement?.scrollLeft || document.body?.scrollLeft || 0;
}

/**
 * 读取竖排 RTL 滚动模式下的非负逻辑阅读位移（原点在最右侧为 0，向左推进为正值）。
 * 现代 Chromium/Blink 在 `writing-mode: vertical-rl` 下 `scrollLeft` 为非正数 `[0, -maxScroll]`。
 */
export function getRtlScrollOffset(): number {
    const raw = getScrollX();
    return Number.isFinite(raw) ? Math.abs(raw) : 0;
}

export function getScrollHeight(): number {
    return Math.max(
        document.documentElement?.scrollHeight || 0,
        document.body?.scrollHeight || 0,
        getViewportHeight()
    );
}

export function getScrollWidth(): number {
    return Math.max(
        document.documentElement?.scrollWidth || 0,
        document.body?.scrollWidth || 0,
        getViewportWidth()
    );
}

/**
 * 获取高精度浮点视口宽度（CSS像素）。
 * 杜绝 window.innerWidth 将高分屏非整数视口宽度向下截断为整数导致的累计分页偏移（Subpixel Drift）。
 */
export function getViewportWidth(): number {
    if (typeof window === 'undefined') return 1;
    if (window.visualViewport && typeof window.visualViewport.width === 'number' && window.visualViewport.width > 0) {
        return window.visualViewport.width;
    }
    if (typeof document !== 'undefined' && document.documentElement && typeof document.documentElement.getBoundingClientRect === 'function') {
        const rectW = document.documentElement.getBoundingClientRect().width;
        if (rectW > 0) return rectW;
    }
    return window.innerWidth || 1;
}

/**
 * 获取高精度浮点视口高度（CSS像素）。
 */
export function getViewportHeight(): number {
    if (typeof window === 'undefined') return 1;
    if (window.visualViewport && typeof window.visualViewport.height === 'number' && window.visualViewport.height > 0) {
        return window.visualViewport.height;
    }
    if (typeof document !== 'undefined' && document.documentElement && typeof document.documentElement.getBoundingClientRect === 'function') {
        const rectH = document.documentElement.getBoundingClientRect().height;
        if (rectH > 0) return rectH;
    }
    return window.innerHeight || 1;
}

function waitForHtmlImage(img: HTMLImageElement): Promise<void> {
    if (!img.src) return Promise.resolve();
    if (img.complete && img.naturalHeight > 0) return Promise.resolve();

    return new Promise<void>((resolve) => {
        let settled = false;
        const done = () => {
            if (!settled) {
                settled = true;
                resolve();
            }
        };

        img.addEventListener('load', done, { once: true });
        img.addEventListener('error', done, { once: true });

        if (typeof img.decode === 'function') {
            img.decode().then(done).catch(done);
        }
    });
}

function waitForSvgImage(img: SVGImageElement): Promise<void> {
    const href = img.getAttribute('href') || img.getAttribute('xlink:href');
    if (!href) return Promise.resolve();

    return new Promise<void>((resolve) => {
        let settled = false;
        const done = () => {
            if (!settled) {
                settled = true;
                resolve();
            }
        };

        img.addEventListener('load', done, { once: true });
        img.addEventListener('error', done, { once: true });
    });
}

/**
 * 确保指定容器内的所有图片加载并由 GPU 完成位图解码
 * 杜绝异步图片未展开导致的高度与滚动位置计算偏差。
 * 采用原生 img.decode() 保证准确性，配有 1500ms 宽容熔断看门狗（与 Native 端 5000ms 看门狗留足预算），
 * 既防止大图解码被过早截断导致阅读跳变，又杜绝死图导致 Promise 永远卡住。
 */
export function ensureImagesLoaded(container?: HTMLElement | null, timeoutMs = 1500): Promise<void> {
    const target = container || document.body;
    const htmlImgs = Array.from(target.querySelectorAll<HTMLImageElement>('img'));
    const svgImgs = Array.from(target.querySelectorAll<SVGImageElement>('image'));

    const tasks: Promise<void>[] = [];
    for (const img of htmlImgs) {
        tasks.push(waitForHtmlImage(img));
    }
    for (const svgImg of svgImgs) {
        tasks.push(waitForSvgImage(svgImg));
    }

    if (tasks.length === 0) return Promise.resolve();

    let timer: ReturnType<typeof setTimeout> | null = null;
    const allImagesPromise = Promise.all(tasks).then(() => {});
    const watchdogPromise = new Promise<void>((resolve) => {
        timer = setTimeout(resolve, timeoutMs);
    });

    return Promise.race([allImagesPromise, watchdogPromise]).finally(() => {
        if (timer !== null) {
            clearTimeout(timer);
        }
    });
}

/**
 * 在章节容器内按规范化路径查找对应的 <img> 或 <image> 元素
 */
export function findImageElementByPath(
    container: HTMLElement | null | undefined,
    targetImagePath?: string | null
): Element | null {
    if (!container || !targetImagePath) return null;
    const cleanTarget = targetImagePath
        .split('?')[0]
        .split('#')[0]
        .replace(/^https?:\/\/[^/]+\//i, '')
        .replace(/^\/+/, '')
        .toLowerCase();
    if (!cleanTarget) return null;

    const candidates = container.querySelectorAll('img[src], image[href], image');
    for (let i = 0; i < candidates.length; i++) {
        const el = candidates[i];
        const rawSrc = el.getAttribute('src')
            || el.getAttribute('href')
            || el.getAttribute('xlink:href')
            || '';
        if (!rawSrc) continue;
        let decoded = rawSrc;
        try {
            decoded = decodeURIComponent(rawSrc);
        } catch {
            decoded = rawSrc;
        }
        const normSrc = decoded
            .split('?')[0]
            .split('#')[0]
            .replace(/^https?:\/\/[^/]+\//i, '')
            .replace(/^\/+/, '')
            .toLowerCase();
        if (normSrc === cleanTarget || normSrc.endsWith('/' + cleanTarget)) {
            return el;
        }
    }
    return null;
}

/**
 * 通用 O(log N) 二分查找：在容器内找到第一个满足可见性谓词的段落块
 *
 * - 水平多栏 (PagedLayout): `predicate = (rect) => rect.right > 20`
 * - 垂直滚动 (ScrollLayout): `predicate = (rect) => rect.bottom > 120`
 */
export function findFirstVisibleBlock(
    containerOrBlocks: HTMLElement | readonly HTMLElement[],
    predicate: (rect: DOMRect) => boolean
): VisibleBlock | null {
    const blocks: readonly HTMLElement[] = Array.isArray(containerOrBlocks)
        ? containerOrBlocks
        : Array.from((containerOrBlocks as HTMLElement).querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
    const count = blocks.length;
    if (count === 0) return null;

    let low = 0;
    let high = count - 1;
    let resultIndex = -1;

    while (low <= high) {
        const mid = (low + high) >>> 1;
        const rect = blocks[mid].getBoundingClientRect();
        if (predicate(rect)) {
            resultIndex = mid;
            high = mid - 1;
        } else {
            low = mid + 1;
        }
    }

    if (resultIndex === -1) {
        resultIndex = count - 1;
    }

    return { index: resultIndex, element: blocks[resultIndex] };
}

function readCleanBlockText(element: HTMLElement): string {
    if (typeof element.querySelector === 'function' && element.querySelector('rt, rp') !== null) {
        const parts: string[] = [];
        const walk = (node: Node): void => {
            if (node.nodeType === 3) {
                if (node.nodeValue) parts.push(node.nodeValue);
                return;
            }
            if (node.nodeType === 1) {
                const tag = (node as Element).tagName;
                if (tag === 'RT' || tag === 'RP') return;
                const children = node.childNodes;
                for (let i = 0; i < children.length; i++) {
                    walk(children[i]);
                }
            }
        };
        walk(element);
        return parts.join('');
    }
    return element.textContent ?? '';
}

/**
 * 从当前可见段落块起提取最多 `maxLength` 字符的纯文本摘录，用于阅读足迹菜单预览。
 */
export function extractBlockSnippet(
    containerOrBlocks: HTMLElement | readonly HTMLElement[] | null | undefined,
    startIndex: number,
    maxLength: number = 72,
    fallbackContainer?: HTMLElement | null
): string {
    if (maxLength <= 0) return '';
    const blocks: readonly HTMLElement[] = !containerOrBlocks
        ? []
        : Array.isArray(containerOrBlocks)
            ? containerOrBlocks
            : Array.from((containerOrBlocks as HTMLElement).querySelectorAll<HTMLElement>(BLOCK_SELECTOR));

    const count = blocks.length;
    if (count > 0) {
        const safeStart = Math.min(count - 1, Math.max(0, Math.round(startIndex)));
        const maxScan = Math.min(count, safeStart + 12);
        let collected = '';

        for (let i = safeStart; i < maxScan && collected.length < maxLength; i++) {
            const text = readCleanBlockText(blocks[i]).replace(/\s+/g, ' ').trim();
            if (!text) continue;
            collected = collected ? `${collected} ${text}` : text;
        }

        if (collected) {
            return collected.length > maxLength ? collected.slice(0, maxLength).trimEnd() : collected;
        }
    }

    const fallback = fallbackContainer ?? (
        containerOrBlocks && !Array.isArray(containerOrBlocks)
            ? (containerOrBlocks as HTMLElement)
            : null
    );
    if (!fallback) return '';
    const rawFallback = readCleanBlockText(fallback).replace(/\s+/g, ' ').trim();
    return rawFallback.length > maxLength ? rawFallback.slice(0, maxLength).trimEnd() : rawFallback;
}
