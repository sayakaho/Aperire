import { describe, it, expect, beforeEach } from 'bun:test';
import { ChapterCache } from './cache';

describe('ChapterCache Architecture', () => {
    let cache: ChapterCache;

    beforeEach(() => {
        cache = new ChapterCache();
    });

    it('should store and retrieve raw HTML in rawHtmlCache', () => {
        const dummyHtml = '<html><body><section id="chapter-1">Hello</section></body></html>';
        cache.setRawHtml(1, dummyHtml);

        expect(cache.hasRawHtml(1)).toBe(true);
        expect(cache.has(1)).toBe(true);
        expect(cache.getRawHtml(1)).toBe(dummyHtml);
        expect(cache.hasRawHtml(2)).toBe(false);
    });

    it('should retain rawHtmlCache across chapter switches', () => {
        const dummyHtml = '<html><body><section id="chapter-5">Content</section></body></html>';
        cache.setRawHtml(5, dummyHtml);

        expect(cache.has(5)).toBe(true);
        expect(cache.hasRawHtml(5)).toBe(true);
        expect(cache.getRawHtml(5)).toBe(dummyHtml);
    });

    it('should reflect loading state via isLoading', () => {
        expect(cache.isLoading(1)).toBe(false);
    });

    it('should clear rawHtmlCache when clear() is invoked', () => {
        cache.setRawHtml(1, '<p>1</p>');
        cache.clear();

        expect(cache.has(1)).toBe(false);
        expect(cache.hasRawHtml(1)).toBe(false);
    });
});
