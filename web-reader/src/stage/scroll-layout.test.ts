import { describe, it, expect, beforeEach } from 'bun:test';
import { ScrollLayout, computeScrollPagination } from './scroll-layout';

describe('ScrollLayout Pagination Math Specifications', () => {
    describe('computeScrollPagination', () => {
        it('should switch page at 50% midpoint and reach last page at scroll bottom', () => {
            // 视口高度 1000，总高度 3000 -> 3 页 (maxScrollY = 2000)
            const h = 1000;
            const totalH = 3000;

            const start = computeScrollPagination(0, totalH, h);
            expect(start.totalPages).toBe(3);
            expect(start.currentPage).toBe(1);
            expect(start.percent).toBe(0);

            // 当滚动到接近半屏中线 (percent 约 0.25 -> percent * 2 = 0.5)
            // maxScrollY = 2000，滚到 499px 时 percent = 499/2000 = 0.2495 -> round(0.499) = 0 -> page 1
            const beforeMid = computeScrollPagination(499, totalH, h);
            expect(beforeMid.currentPage).toBe(1);

            // 滚到 501px 时 percent = 501/2000 = 0.2505 -> round(0.501) = 1 -> page 2
            const afterMid = computeScrollPagination(501, totalH, h);
            expect(afterMid.currentPage).toBe(2);

            // 滚动到最底部 2000px 时，必须 100% 抵达第 3 页
            const bottom = computeScrollPagination(2000, totalH, h);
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
                const res = computeScrollPagination(y, totalH, h);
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

    describe('ScrollLayout Methods', () => {
        let scrollLayout: ScrollLayout;

        beforeEach(() => {
            scrollLayout = new ScrollLayout();
        });

        it('should implement getVisibleBlockIndex returning 0 when no blocks', () => {
            const dummySection = {
                querySelectorAll: () => []
            } as unknown as HTMLElement;

            expect(scrollLayout.getVisibleBlockIndex(dummySection)).toBe(0);
        });
    });
});
