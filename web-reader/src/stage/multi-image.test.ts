import { describe, expect, it } from 'bun:test';
import {
    computeMultiImageGroups,
    groupMultiImagePagesForViewport,
    unwrapMultiImagePages,
    MULTI_IMAGE_GAP_PX
} from './multi-image';

describe('computeMultiImageGroups', () => {
    it('packs 3 short landscape images on a tall portrait phone viewport', () => {
        // 360x800 portrait phone: each 0.5-ratio image is 180px tall -> 3 * 180 + 2 * 10 = 560 <= 768
        const groups = computeMultiImageGroups([0.5, 0.5, 0.5], 360, 800, MULTI_IMAGE_GAP_PX);
        expect(groups).toEqual([[0, 1, 2]]);
    });

    it('packs 2 medium landscape images and leaves the 3rd separate when 3 exceed viewport height', () => {
        // 360x720 phone (limit = 691.2): each 0.7-ratio image is 252px tall
        // 2 images: 504 + 10 = 514 <= 691.2; 3 images: 756 + 20 = 776 > 691.2
        const groups = computeMultiImageGroups([0.7, 0.7, 0.7], 360, 720, MULTI_IMAGE_GAP_PX);
        expect(groups).toEqual([[0, 1], [2]]);
    });

    it('keeps tall portrait illustrations in separate single-image pages', () => {
        // 360x720 phone: 1.4-ratio portrait image is 504px tall -> 2 images = 1018 > 691.2
        const groups = computeMultiImageGroups([1.4, 1.4], 360, 720, MULTI_IMAGE_GAP_PX);
        expect(groups).toEqual([[0], [1]]);
    });

    it('adapts dynamically to landscape / tablet viewports where height is shorter than width', () => {
        // 800x400 landscape (limit = 384): 0.7-ratio image is 560px tall -> cannot stack
        const groups = computeMultiImageGroups([0.7, 0.7], 800, 400, MULTI_IMAGE_GAP_PX);
        expect(groups).toEqual([[0], [1]]);
    });

    it('groups 4 narrow banner illustrations when they all fit within one page', () => {
        // 400x800 viewport (limit = 768): 0.35-ratio banner = 140px -> 4 * 140 + 30 = 590 <= 768
        const groups = computeMultiImageGroups([0.35, 0.35, 0.35, 0.35], 400, 800, MULTI_IMAGE_GAP_PX);
        expect(groups).toEqual([[0, 1, 2, 3]]);
    });
});

describe('groupMultiImagePagesForViewport idempotency', () => {
    it('skips redundant DOM mutations when viewport and image ratios are unchanged, and regroups when image natural dimensions load', () => {
        const img1 = { naturalWidth: 0, naturalHeight: 0, getAttribute: () => null };
        const img2 = { naturalWidth: 0, naturalHeight: 0, getAttribute: () => null };

        const makeContainer = (img: typeof img1) => {
            const node: any = {
                classList: { contains: (c: string) => c === 'mr-image-container' },
                querySelector: () => img,
                parentNode: null,
                nextElementSibling: null
            };
            return node;
        };

        const c1 = makeContainer(img1);
        const c2 = makeContainer(img2);
        c1.nextElementSibling = c2;

        const section: any = {
            classList: { contains: () => false },
            querySelectorAll: (sel: string) => (sel === '.mr-image-container' ? [c1, c2] : [])
        };

        // First call: unknown ratios default to 1.0 -> 2 * 360 + 10 > 691.2, no wrapper created, signature cached
        expect(groupMultiImagePagesForViewport(section, 360, 720)).toBe(true);
        // Second call with identical viewport & ratios: strict no-op
        expect(groupMultiImagePagesForViewport(section, 360, 720)).toBe(false);

        // Simulate async image load updating natural dimensions -> signature changes, triggers regrouping
        img1.naturalWidth = 1000;
        img1.naturalHeight = 500;
        img2.naturalWidth = 1000;
        img2.naturalHeight = 500;
        expect(groupMultiImagePagesForViewport(section, 360, 720)).toBe(true);
        expect(groupMultiImagePagesForViewport(section, 360, 720)).toBe(false);

        // Unwrap clears cached signature
        unwrapMultiImagePages(section);
        expect(groupMultiImagePagesForViewport(section, 360, 720)).toBe(true);
    });
});
