import { describe, it, expect, beforeEach } from 'bun:test';
import { PagedLayout, computePagedPagination } from './paged-layout';
import type { StageEntry } from './types';

describe('PagedLayout Pagination Math Specifications', () => {
    describe('computePagedPagination', () => {
        it('should correctly clamp and calculate pages for horizontal layout', () => {
            const p1 = computePagedPagination(0, 1200, 400);
            expect(p1.totalPages).toBe(3);
            expect(p1.currentPage).toBe(1);
            expect(p1.percent).toBe(0);

            const p2 = computePagedPagination(400, 1200, 400);
            expect(p2.currentPage).toBe(2);
            expect(p2.percent).toBe(0.5);

            const p3 = computePagedPagination(800, 1200, 400);
            expect(p3.currentPage).toBe(3);
            expect(p3.percent).toBe(1.0);
        });
    });
});

describe('PagedLayout Isolation & Zero-Scroll Transform Engine', () => {
    let pagedLayout: PagedLayout;
    let headElements: { getAttribute: (attr: string) => string | null; remove: () => void }[] = [];

    beforeEach(() => {
        pagedLayout = new PagedLayout();
        headElements = [];

        (globalThis as any).document = {
            head: {
                querySelectorAll: (selector: string) => {
                    if (selector.includes('data-chapter-index')) {
                        return headElements;
                    }
                    return [];
                },
                appendChild: (el: any) => {
                    headElements.push(el);
                },
                contains: (_el: any) => false
            },
            getElementById: (id: string) => ({
                id,
                style: {},
                innerHTML: '',
                appendChild: () => {},
                querySelectorAll: () => [],
                getAnimations: () => []
            }),
            createElement: (_tag: string) => ({
                id: '',
                style: {},
                appendChild: () => {},
                querySelectorAll: () => [],
                getAnimations: () => []
            }),
            querySelector: () => null,
            documentElement: {
                scrollWidth: 1200
            },
            body: {
                style: {},
                scrollWidth: 1200,
                className: '',
                classList: {
                    value: '',
                    contains: () => false,
                    remove: () => {},
                    add: () => {},
                    [Symbol.iterator]: function* () {}
                },
                appendChild: () => {}
            }
        };

        (globalThis as any).window = {
            innerWidth: 400,
            innerHeight: 800,
            scrollTo: () => {}
        };
    });

    it('should strip head styles belonging to other chapters upon mount', () => {
        let removedCh1 = false;
        let removedCh2 = false;

        headElements = [
            {
                getAttribute: (attr: string) => attr === 'data-chapter-index' ? '1' : null,
                remove: () => { removedCh1 = true; }
            },
            {
                getAttribute: (attr: string) => attr === 'data-chapter-index' ? '2' : null,
                remove: () => { removedCh2 = true; }
            }
        ];

        const dummySection = {
            scrollWidth: 1200,
            querySelector: () => null,
            querySelectorAll: () => [],
            appendChild: () => {},
            setAttribute: () => {},
            getAttribute: () => '2',
            getAnimations: () => [],
            style: {}
        } as unknown as HTMLElement;

        const entryChapter2: StageEntry = {
            chapterIndex: 2,
            section: dummySection,
            newBodyClasses: [],
            url: 'https://test/ch2.xhtml'
        };

        pagedLayout.mount(entryChapter2);

        expect(removedCh1).toBe(true);
        expect(removedCh2).toBe(false);
        expect(dummySection.style.transform).toBe('translate3d(0px, 0, 0)');
    });

    it('should implement getVisibleBlockIndex returning 0 when no visible blocks found', () => {
        const dummySection = {
            querySelectorAll: () => []
        } as unknown as HTMLElement;

        expect(pagedLayout.getVisibleBlockIndex(dummySection)).toBe(0);
    });

    it('should advance currentOffsetX and persist negative stage transform after turnNextPage without snapping back', async () => {
        let animationResolver: (() => void) | null = null;
        const dummySection = {
            scrollWidth: 1200,
            querySelector: () => null,
            querySelectorAll: () => [],
            getAttribute: (attr: string) => attr === 'data-chapter-index' ? '1' : null,
            getAnimations: () => [],
            animate: () => ({
                finished: new Promise<void>((resolve) => {
                    animationResolver = resolve;
                }),
                cancel: () => {}
            }),
            style: { transform: '', opacity: '1' }
        } as unknown as HTMLElement;

        pagedLayout.mount({
            chapterIndex: 1,
            section: dummySection,
            newBodyClasses: []
        });

        let reportedPage = 1;
        pagedLayout.setCallbacks({
            onProgress: (info) => {
                reportedPage = info.currentPage;
            },
            onBoundary: () => {}
        });

        pagedLayout.turnNextPage({
            currentChapterIndex: 1,
            totalChapters: 5,
            scrollOverlapPx: 0,
            fromX: -120
        });

        expect(pagedLayout.getCurrentOffsetX()).toBe(400);
        expect(dummySection.style.transform).toBe('translate3d(-400px, 0, 0)');
        expect(reportedPage).toBe(2);

        animationResolver!();
        await Promise.resolve();
        await Promise.resolve();

        // 动画完成后舞台 transform 必须锁定在 -400px，绝不可被清空回跳到 0px
        expect(pagedLayout.getCurrentOffsetX()).toBe(400);
        expect(dummySection.style.transform).toBe('translate3d(-400px, 0, 0)');
    });

    it('should compute accurate block page index when stage already has a negative transform offset', () => {
        const blocks = [
            { getBoundingClientRect: () => ({ left: -400, right: 0 }) },
            { getBoundingClientRect: () => ({ left: 0, right: 400 }) },
            { getBoundingClientRect: () => ({ left: 400, right: 800 }) }
        ];
        const dummySection = {
            scrollWidth: 1200,
            querySelectorAll: () => blocks,
            getAttribute: (attr: string) => attr === 'data-chapter-index' ? '1' : null,
            getAnimations: () => [],
            style: { transform: '', opacity: '1' }
        } as unknown as HTMLElement;

        pagedLayout.mount({
            chapterIndex: 1,
            section: dummySection,
            newBodyClasses: []
        });

        // 处于第 2 页 (currentOffsetX = 400)，此时第 3 页段落相对于视口的 rect.left 为 400，绝对坐标为 400 + 400 = 800
        pagedLayout.scrollToBlock(1);
        expect(pagedLayout.getCurrentOffsetX()).toBe(0);

        // 模拟已翻到第 2 页 (offset = 400)
        (pagedLayout as any).applyStageOffset(400);
        expect(pagedLayout.getCurrentOffsetX()).toBe(400);

        // 跳转到 blockIndex = 2 (rect.left = 400 -> absoluteLeft = 800 -> targetPage = 2 -> targetX = 800)
        pagedLayout.scrollToBlock(2);
        expect(pagedLayout.getCurrentOffsetX()).toBe(800);
        expect(dummySection.style.transform).toBe('translate3d(-800px, 0, 0)');
    });
});
