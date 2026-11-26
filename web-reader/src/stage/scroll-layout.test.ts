import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import { ScrollLayout, computeScrollPagination } from './scroll-layout';
import { StageManager } from './index';
import { readerStore, setMetadata, DEFAULT_READER_STATE } from '../store';
import { SpringPhysicsTokens } from '../motion';

interface MockHarnessOptions {
    maxPhysicalScrollY?: number;
}

class MockScrollHarness {
    scrollY = 0;
    scrollX = 0;
    scrollHeight = 3000;
    innerHeight = 1000;
    innerWidth = 800;
    nextRafId = 1;
    rafQueue = new Map<number, FrameRequestCallback>();
    cancelledRafIds: number[] = [];
    now = 1000;
    maxPhysicalScrollY?: number;

    private cleanupFns: Array<() => void> = [];

    install(options?: MockHarnessOptions): void {
        this.maxPhysicalScrollY = options?.maxPhysicalScrollY;
        const origWindow = (globalThis as any).window;
        const origDocument = (globalThis as any).document;
        const origRaf = (globalThis as any).requestAnimationFrame;
        const origCancelRaf = (globalThis as any).cancelAnimationFrame;
        const origPerf = (globalThis as any).performance;

        (globalThis as any).requestAnimationFrame = (cb: FrameRequestCallback): number => {
            const id = this.nextRafId++;
            this.rafQueue.set(id, cb);
            return id;
        };

        (globalThis as any).cancelAnimationFrame = (id: number): void => {
            if (this.rafQueue.delete(id)) {
                this.cancelledRafIds.push(id);
            }
        };

        const harness = this;
        const docEl = {
            get scrollTop() { return harness.scrollY; },
            get scrollHeight() { return harness.scrollHeight; },
        };

        (globalThis as any).document = {
            head: {
                querySelectorAll: () => [],
            },
            body: {
                style: {},
                classList: {
                    contains: () => false,
                    add: () => {},
                    remove: () => {},
                    [Symbol.iterator]: function* () {},
                },
                querySelectorAll: () => [],
            },
            documentElement: docEl,
            querySelector: () => null,
            querySelectorAll: () => [],
            createElement: (tag: string) => ({
                tagName: tag.toUpperCase(),
                id: '',
                className: '',
                style: {},
                children: [],
                classList: {
                    add: () => {},
                    remove: () => {},
                    contains: () => false,
                },
                getAttribute: () => null,
                setAttribute: () => {},
                appendChild: (child: any) => child,
                remove: () => {},
                querySelectorAll: () => [],
                querySelector: () => null,
            }),
        };

        (globalThis as any).window = {
            get scrollY() { return harness.scrollY; },
            get scrollX() { return harness.scrollX; },
            get innerWidth() { return harness.innerWidth; },
            get innerHeight() { return harness.innerHeight; },
            scrollTo: (optsOrX: any, y?: number) => {
                let targetY = 0;
                if (typeof optsOrX === 'object' && optsOrX !== null) {
                    if (typeof optsOrX.top === 'number') targetY = optsOrX.top;
                    if (typeof optsOrX.left === 'number') harness.scrollX = optsOrX.left;
                } else {
                    harness.scrollX = Number(optsOrX) || 0;
                    targetY = Number(y) || 0;
                }
                if (typeof harness.maxPhysicalScrollY === 'number') {
                    harness.scrollY = Math.min(harness.maxPhysicalScrollY, targetY);
                } else {
                    harness.scrollY = targetY;
                }
            },
            addEventListener: () => {},
            removeEventListener: () => {},
            getSelection: () => ({
                isCollapsed: true,
                rangeCount: 0,
                toString: () => '',
                removeAllRanges: () => {},
            }),
            location: { href: 'https://book.epub.local/init.xhtml' },
            history: { replaceState: () => {} },
            ReaderBridge: { onNativeEvent: () => {} },
        };

        (globalThis as any).performance = {
            now: () => this.now,
        };

        this.cleanupFns.push(() => {
            (globalThis as any).window = origWindow;
            (globalThis as any).document = origDocument;
            (globalThis as any).requestAnimationFrame = origRaf;
            (globalThis as any).cancelAnimationFrame = origCancelRaf;
            (globalThis as any).performance = origPerf;
        });
    }

    advanceFrame(dtMs = 16): boolean {
        this.now += dtMs;
        const entries = Array.from(this.rafQueue.entries());
        if (entries.length === 0) return false;
        const [id, cb] = entries[0];
        this.rafQueue.delete(id);
        cb(this.now);
        return true;
    }

    advanceAllFrames(maxSteps = 60, dtMs = 16): number {
        let count = 0;
        while (count < maxSteps && this.rafQueue.size > 0) {
            this.advanceFrame(dtMs);
            count++;
        }
        return count;
    }

    restore(): void {
        while (this.cleanupFns.length > 0) {
            this.cleanupFns.pop()!();
        }
    }
}

describe('ScrollLayout Pagination Math Specifications', () => {
    describe('computeScrollPagination', () => {
        it('should switch page at 50% midpoint and reach last page at scroll bottom', () => {
            const h = 1000;
            const totalH = 3000;

            const start = computeScrollPagination(0, totalH, h);
            expect(start.totalPages).toBe(3);
            expect(start.currentPage).toBe(1);
            expect(start.percent).toBe(0);

            const beforeMid = computeScrollPagination(499, totalH, h);
            expect(beforeMid.currentPage).toBe(1);

            const afterMid = computeScrollPagination(501, totalH, h);
            expect(afterMid.currentPage).toBe(2);

            const bottom = computeScrollPagination(2000, totalH, h);
            expect(bottom.currentPage).toBe(3);
            expect(bottom.percent).toBe(1.0);
        });

        it('should maintain monotonic page increments when stepping by effectiveStep', () => {
            const h = 1000;
            const totalH = 4000;
            const effectiveStep = 950;

            let y = 0;
            const pages: number[] = [];
            while (y <= totalH - h) {
                const res = computeScrollPagination(y, totalH, h);
                pages.push(res.currentPage);
                y += effectiveStep;
            }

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

describe('ScrollLayout Spring Dynamics and Convergence Specifications', () => {
    let harness: MockScrollHarness;
    let scrollLayout: ScrollLayout;

    beforeEach(() => {
        harness = new MockScrollHarness();
        harness.install();
        scrollLayout = new ScrollLayout();
    });

    afterEach(() => {
        scrollLayout.destroy();
        harness.restore();
    });

    it('should immediately settle without scheduling rAF when already within RestDistanceThreshold of target', () => {
        harness.scrollY = 500;
        scrollLayout.measureMetrics();

        // 目标为 500.4，距当前 scrollY 仅 0.4px (< 1.0px)
        (scrollLayout as any).triggerSmoothScroll(500.4);

        // 已经触发，检查微位移是否立即对齐并取消 rAF
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
    });

    it('should converge and cancel rAF when approaching target with micro-displacement', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        // 触发翻页移动一段距离
        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(scrollLayout.isScrolling()).toBe(true);
        expect(harness.rafQueue.size).toBe(1);

        // 推进若干帧，模拟弹簧数值积分平稳收敛
        const framesRan = harness.advanceAllFrames(60);
        expect(framesRan).toBeGreaterThan(0);
        expect(framesRan).toBeLessThan(60);

        // 最终必须平稳收敛至静止状态，取消 rAF 帧循环
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
        expect(harness.scrollY).toBeGreaterThan(0);
    });

    it('should immediately stop at top boundary and trigger onBoundary prev', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        let boundaryFired: string | null = null;
        scrollLayout.setCallbacks({
            onProgress: () => {},
            onBoundary: (dir) => { boundaryFired = dir; },
        });

        scrollLayout.turnPrevPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(boundaryFired).toBe('prev');
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
    });

    it('should deterministically stop at bottom boundary even with physical clamping mismatch', () => {
        // maxScroll 为 2000，但物理容器在 1998 发生截断（模拟亚像素或 DOM 高度舍入偏差）
        harness.restore();
        harness = new MockScrollHarness();
        harness.install({ maxPhysicalScrollY: 1998 });
        scrollLayout = new ScrollLayout();
        harness.scrollY = 1900;
        scrollLayout.measureMetrics();

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(scrollLayout.isScrolling()).toBe(true);

        // 推进帧循环：由于在 1998 停滞，位移残差连续判定应在数帧内触发强制停机
        const framesRan = harness.advanceAllFrames(50);
        expect(framesRan).toBeLessThan(50);
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
    });

    it('should immediately halt smooth scroll and cancel pending rAF on explicit stopScroll()', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(scrollLayout.isScrolling()).toBe(true);
        expect(harness.rafQueue.size).toBe(1);

        scrollLayout.stopScroll();

        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
        expect(harness.cancelledRafIds.length).toBeGreaterThan(0);

        // 推进时间，不应再有任何 rAF 回调执行
        const ranAfterStop = harness.advanceAllFrames(10);
        expect(ranAfterStop).toBe(0);
    });

    it('should thoroughly clean up animation state and cached blocks on destroy()', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(scrollLayout.isScrolling()).toBe(true);

        scrollLayout.destroy();

        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);

        // destroy 之后调用 getVisibleBlockIndex 应对空段落优雅返回 0
        expect(scrollLayout.getVisibleBlockIndex()).toBe(0);
    });

    it('should advance by configured scrollStepFraction (half screen vs full screen)', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics(); // viewportHeight = 1000, maxScroll = 2000

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.5,
            instant: true,
        });
        expect(harness.scrollY).toBe(500);

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 1.0,
            instant: true,
        });
        expect(harness.scrollY).toBe(1500);

        scrollLayout.turnPrevPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.75,
            instant: true,
        });
        expect(harness.scrollY).toBe(750);
    });
});

describe('StageManager.destroy() Layout Engine Cleanup Integration Specifications', () => {
    let harness: MockScrollHarness;
    let manager: StageManager;

    beforeEach(() => {
        harness = new MockScrollHarness();
        harness.install();

        readerStore.update('layout', { mode: 'scroll', animation: 'none', scrollStepFraction: 0.9 });
        setMetadata({
            totalChapters: 3,
            minChapterIndex: 0,
            chapterUrls: [
                'https://book.epub.local/ch0.xhtml',
                'https://book.epub.local/ch1.xhtml',
                'https://book.epub.local/ch2.xhtml',
            ],
        });

        manager = new StageManager();
    });

    afterEach(() => {
        manager.destroy();
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        setMetadata({ ...DEFAULT_READER_STATE.metadata });
        harness.restore();
    });

    it('should deterministically cancel scrollLayout animation frames when StageManager.destroy() is called', () => {
        harness.scrollY = 0;
        manager.scrollLayout.measureMetrics();

        // 模拟滚动模式下的主动按屏翻页
        manager.turnNextPage();

        expect(manager.scrollLayout.isScrolling()).toBe(true);
        expect(harness.rafQueue.size).toBeGreaterThan(0);

        // 触发 StageManager 全局销毁
        manager.destroy();

        // 验证 scrollLayout 彻底停止，rAF 队列被完全清空
        expect(manager.scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);

        // 推进时间验证无任何孤儿帧回调被调度
        const ranAfterDestroy = harness.advanceAllFrames(10);
        expect(ranAfterDestroy).toBe(0);
    });
});
