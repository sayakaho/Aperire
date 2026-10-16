import { THEME_MANAGED_CLASSES } from './types';

/** 段落级内容块 CSS 选择器，用于二分进度探查与 blockIndex 定位 */
export const BLOCK_SELECTOR = 'p, h1, h2, h3, h4, h5, h6, blockquote, pre, div.paragraph, div.image-wrapper, div.center, div.illust, figure, img, svg:has(image)';

/** 统一段落块可见性探查结果 */
export interface VisibleBlock {
    index: number;
    element: HTMLElement;
}

// ==========================================
// 1. DOM 样式类同步工具
// ==========================================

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
 * 确保主舞台与离线测量池 DOM 存在
 */
export function ensureContainers(): { activeStage: HTMLElement; offlinePool: HTMLElement } {
    let activeStage = document.getElementById('mr-active-stage');
    if (!activeStage) {
        activeStage = document.createElement('div');
        activeStage.id = 'mr-active-stage';
        activeStage.style.transition = 'opacity 0.12s ease-out';
        document.body.appendChild(activeStage);
    }

    let offlinePool = document.getElementById('mr-offline-pool');
    if (!offlinePool) {
        offlinePool = document.createElement('div');
        offlinePool.id = 'mr-offline-pool';
        document.body.appendChild(offlinePool);
    }

    return { activeStage, offlinePool };
}

/**
 * 动态作用域隔离：为任意 SVG 自动为全部 id、url(#id)、href="#id"、xlink:href="#id" 增加隔离前缀，
 * 保证任意带 <defs>、<mask>、<filter>、<linearGradient> 的 SVG 在复杂 DOM 中绝不发生冲突。
 */
export function scopeSvgIds(svgString: string, prefix: string): string {
    const idRegex = /\bid=["']([^"']+)["']/g;
    const ids = new Set<string>();
    let match: RegExpExecArray | null;
    while ((match = idRegex.exec(svgString)) !== null) {
        ids.add(match[1]);
    }
    let res = svgString;
    for (const id of ids) {
        const newId = `${prefix}${id}`;
        const escapedId = id.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
        res = res.replaceAll(new RegExp(`\\bid=(["'])${escapedId}\\1`, 'g'), `id=$1${newId}$1`);
        res = res.replaceAll(new RegExp(`url\\(\\s*(["']?)#${escapedId}\\1\\s*\\)`, 'g'), `url($1#${newId}$1)`);
        res = res.replaceAll(new RegExp(`\\b(?:xlink:)?href=(["'])#${escapedId}\\1`, 'g'), `href=$1${newId}$1`);
    }
    return res;
}

// ==========================================
// 2. 跨模式滚动读写工具
// ==========================================

export function getScrollX(): number {
    return window.scrollX || document.documentElement?.scrollLeft || document.body?.scrollLeft || 0;
}

export function getScrollY(): number {
    return window.scrollY || document.documentElement?.scrollTop || document.body?.scrollTop || 0;
}

export function getScrollWidth(): number {
    return Math.max(
        document.documentElement?.scrollWidth || 0,
        document.body?.scrollWidth || 0,
        window.innerWidth
    );
}

export function getScrollHeight(): number {
    return Math.max(
        document.documentElement?.scrollHeight || 0,
        document.body?.scrollHeight || 0,
        window.innerHeight
    );
}

export function setScrollX(x: number, behavior: ScrollBehavior = 'smooth'): void {
    window.scrollTo({ left: x, behavior });
    if (document.documentElement && document.documentElement.scrollLeft !== x) {
        document.documentElement.scrollTo({ left: x, behavior });
    }
    if (document.body && document.body.scrollLeft !== x) {
        document.body.scrollTo({ left: x, behavior });
    }
}

export function setScrollY(y: number, behavior: ScrollBehavior = 'smooth'): void {
    window.scrollTo({ top: y, behavior });
    if (document.documentElement && document.documentElement.scrollTop !== y) {
        document.documentElement.scrollTo({ top: y, behavior });
    }
    if (document.body && document.body.scrollTop !== y) {
        document.body.scrollTo({ top: y, behavior });
    }
}

export function scrollByDelta(options: { left?: number; top?: number; behavior?: ScrollBehavior }): void {
    const { left, top, behavior = 'instant' } = options;
    if (left !== undefined) {
        window.scrollBy({ left, behavior });
        if (document.documentElement) document.documentElement.scrollBy({ left, behavior });
        if (document.body) document.body.scrollBy({ left, behavior });
    }
    if (top !== undefined) {
        window.scrollBy({ top, behavior });
        if (document.documentElement) document.documentElement.scrollBy({ top, behavior });
        if (document.body) document.body.scrollBy({ top, behavior });
    }
}

// ==========================================
// 3. 异步图片解码与看门狗
// ==========================================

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

// ==========================================
// 4. 段落二分探查与图片元素靶向定位工具
// ==========================================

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
 * - 垂直滚动 (SeamlessLayout): `predicate = (rect) => rect.bottom > 120`
 */
export function findFirstVisibleBlock(
    container: HTMLElement,
    predicate: (rect: DOMRect) => boolean
): VisibleBlock | null {
    const blocks = container.querySelectorAll<HTMLElement>(BLOCK_SELECTOR);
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
