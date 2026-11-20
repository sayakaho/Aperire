import { describe, it, expect, beforeEach } from 'bun:test';
import { ChapterCache } from './cache';
import type { ChapterBundlePayload } from '../types';

function makeBundle(chapterIndex: number, text = 'Hello'): ChapterBundlePayload {
    return {
        chapterIndex,
        externalCssUrls: [],
        inlineCss: '',
        bodyClasses: [],
        sectionHtml: `<section id="chapter-${chapterIndex}" class="mr-chapter" data-chapter-index="${chapterIndex}"><p>${text}</p></section>`
    };
}

describe('ChapterCache Architecture', () => {
    let cache: ChapterCache;

    beforeEach(() => {
        cache = new ChapterCache();
    });

    it('should store and retrieve ChapterBundlePayload', () => {
        const bundle = makeBundle(1);
        cache.set(1, bundle);

        expect(cache.has(1)).toBe(true);
        expect(cache.get(1)).toEqual(bundle);
        expect(cache.has(2)).toBe(false);
    });

    it('should retain bundles across chapter switches', () => {
        const bundle = makeBundle(5, 'Content');
        cache.set(5, bundle);

        expect(cache.has(5)).toBe(true);
        expect(cache.get(5)).toEqual(bundle);
    });

    it('should reflect loading state via isLoading', () => {
        expect(cache.isLoading(1)).toBe(false);
    });

    it('should clear bundleCache when clear() is invoked', () => {
        cache.set(1, makeBundle(1));
        cache.clear();

        expect(cache.has(1)).toBe(false);
        expect(cache.get(1)).toBeUndefined();
    });
});
