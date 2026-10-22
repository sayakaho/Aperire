import { describe, it, expect, beforeEach } from 'bun:test';
import { ChapterCache } from './cache';

describe('ChapterCache Two-Tier Architecture', () => {
    let cache: ChapterCache;

    beforeEach(() => {
        cache = new ChapterCache();
    });

    it('should store and retrieve raw HTML in L1 cache', () => {
        const dummyHtml = '<html><body><section id="chapter-1">Hello</section></body></html>';
        cache.setRawHtml(1, dummyHtml);

        expect(cache.hasRawHtml(1)).toBe(true);
        expect(cache.hasRawHtml(2)).toBe(false);
    });

    it('should retain L1 rawHtmlCache when L2 stage is evicted via delete()', () => {
        const dummyHtml = '<html><body><section id="chapter-5">Content</section></body></html>';
        cache.setRawHtml(5, dummyHtml);

        const dummySection = {} as HTMLElement;
        cache.set(5, {
            chapterIndex: 5,
            section: dummySection,
            newBodyClasses: [],
            url: 'https://test/chapter5.xhtml',
            styleElements: []
        });

        expect(cache.has(5)).toBe(true);
        expect(cache.hasRawHtml(5)).toBe(true);

        // 模拟滑动窗口淘汰
        cache.delete(5);

        // L2 (DOM stage) 应该被剔除，但 L1 (文本) 必须依然存在
        expect(cache.has(5)).toBe(false);
        expect(cache.hasRawHtml(5)).toBe(true);
    });

    it('should reflect loading state via isLoading', () => {
        expect(cache.isLoading(1)).toBe(false);
    });

    it('should clear both L1 and L2 when clear() is invoked', () => {
        cache.setRawHtml(1, '<p>1</p>');
        const dummySection = {} as HTMLElement;
        cache.set(1, {
            chapterIndex: 1,
            section: dummySection,
            newBodyClasses: [],
            url: 'https://test/chapter1.xhtml',
            styleElements: []
        });

        cache.clear();

        expect(cache.has(1)).toBe(false);
        expect(cache.hasRawHtml(1)).toBe(false);
    });
});
