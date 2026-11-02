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

        // 翻页步长 = 视口宽 400 + 列间隙 16 = 416
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);
        expect(dummySection.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(reportedPage).toBe(2);

        animationResolver!();
        await Promise.resolve();
        await Promise.resolve();

        // 动画完成后舞台 transform 必须锁定在 -416px，绝不可被清空回跳到 0px
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);
        expect(dummySection.style.transform).toBe('translate3d(-416px, 0, 0)');
    });

    it('should compute accurate block page index when stage already has a negative transform offset', () => {
        // 每页内容宽 400、列间隙 16，故单页步长 416；第 3 页的绝对左边界为 832
        const blocks = [
            { getBoundingClientRect: () => ({ left: -416, right: 0 }) },
            { getBoundingClientRect: () => ({ left: 0, right: 400 }) },
            // 该 rect 对应舞台已平移 -416px 时的测量结果：832 - 416 = 416
            { getBoundingClientRect: () => ({ left: 416, right: 832 }) }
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

        // 未平移时 blockIndex = 1 的 rect.left 为 0，绝对坐标 0，归属第 1 页
        pagedLayout.scrollToBlock(1);
        expect(pagedLayout.getCurrentOffsetX()).toBe(0);

        // 模拟已翻到第 2 页 (offset = 416)
        (pagedLayout as any).applyStageOffset(416);
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);

        // 跳转 blockIndex = 2：rect.left = 416 -> 绝对坐标 416 + 416 = 832
        // targetPage = floor((832 + 2) / 416) = 2 -> targetX = 832
        pagedLayout.scrollToBlock(2);
        expect(pagedLayout.getCurrentOffsetX()).toBe(832);
        expect(dummySection.style.transform).toBe('translate3d(-832px, 0, 0)');
    });
});
