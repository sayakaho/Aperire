import { describe, it, expect, beforeEach } from 'bun:test';
import { PagedLayout, computePagedPagination } from './paged-layout';
import { computeSeamlessPagination } from './seamless-layout';
import type { StageEntry } from './types';

describe('Pagination Math Specifications', () => {
    describe('computePagedPagination', () => {
        it('should correctly clamp and calculate pages for horizontal layout', () => {
            // 单页宽度 400，总宽度 1200 -> 3 页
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

    describe('computeSeamlessPagination', () => {
        it('should switch page at 50% midpoint and reach last page at scroll bottom', () => {
            // 视口高度 1000，总高度 3000 -> 3 页 (maxScrollY = 2000)
            const h = 1000;
            const totalH = 3000;

            const start = computeSeamlessPagination(0, totalH, h);
            expect(start.totalPages).toBe(3);
            expect(start.currentPage).toBe(1);
            expect(start.percent).toBe(0);

            // 当滚动到接近半屏中线 (percent 约 0.25 -> percent * 2 = 0.5)
            // maxScrollY = 2000，滚到 499px 时 percent = 499/2000 = 0.2495 -> round(0.499) = 0 -> page 1
            const beforeMid = computeSeamlessPagination(499, totalH, h);
            expect(beforeMid.currentPage).toBe(1);

            // 滚到 501px 时 percent = 501/2000 = 0.2505 -> round(0.501) = 1 -> page 2
            const afterMid = computeSeamlessPagination(501, totalH, h);
            expect(afterMid.currentPage).toBe(2);

            // 滚动到最底部 2000px 时，必须 100% 抵达第 3 页
            const bottom = computeSeamlessPagination(2000, totalH, h);
            expect(bottom.currentPage).toBe(3);
            expect(bottom.percent).toBe(1.0);
        });

        it('should maintain monotonic page increments when stepping by effectiveStep', () => {
            const h = 1000;
            const totalH = 4000; // 4 页 (maxScrollY = 3000)
            const effectiveStep = 950; // 带 50px overlap 翻页

            let y = 0;
            const pages: number[] = [];
            while (y <= totalH - h) {
                const res = computeSeamlessPagination(y, totalH, h);
                pages.push(res.currentPage);
                y += effectiveStep;
            }

            // 每次按键步进翻页必须单调递增，且不跳页
            for (let i = 1; i < pages.length; i++) {
                expect(pages[i]).toBeGreaterThanOrEqual(pages[i - 1]);
                expect(pages[i] - pages[i - 1]).toBeLessThanOrEqual(1);
            }
        });
    });
});

describe('PagedLayout Isolation & Style Cleaning', () => {
    let pagedLayout: PagedLayout;
    let headElements: { getAttribute: (attr: string) => string | null; remove: () => void }[] = [];

    beforeEach(() => {
        pagedLayout = new PagedLayout();
        headElements = [];

        // 模拟最小 DOM 环境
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
            getElementById: (id: string) => {
                return {
                    id,
                    innerHTML: '',
                    appendChild: () => {},
                    querySelectorAll: () => []
                };
            },
            documentElement: {
                scrollLeft: 0,
                scrollWidth: 1000
            },
            body: {
                className: '',
                classList: {
                    value: '',
                    contains: () => false,
                    remove: () => {},
                    add: () => {}
                }
            }
        };

        (globalThis as any).window = {
            innerWidth: 400,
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
            querySelector: () => null,
            querySelectorAll: () => [],
            appendChild: () => {},
            setAttribute: () => {},
            style: {}
        } as unknown as HTMLElement;

        const entryChapter2: StageEntry = {
            chapterIndex: 2,
            section: dummySection,
            newBodyClasses: [],
            url: 'https://test/ch2.xhtml',
            styleElements: []
        };

        pagedLayout.mount(entryChapter2);

        // 第 1 章样式必须被卸载，第 2 章样式必须被保留
        expect(removedCh1).toBe(true);
        expect(removedCh2).toBe(false);
    });
});
