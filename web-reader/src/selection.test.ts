import { describe, it, expect, beforeEach, afterEach, spyOn } from 'bun:test';
import {
    clearSelection,
    destroySelection,
    initSelection,
    isSelectionActive,
    syncSelectionCoordinates
} from './selection';
import { Bridge } from './bridge';

class MockDomElement {
    tagName = 'P';
    textContent = '';
    closestResult: Map<string, MockDomElement | null> = new Map();
    queryResults: Map<string, MockDomElement[]> = new Map();

    closest(selector: string): MockDomElement | null {
        return this.closestResult.get(selector) ?? null;
    }

    querySelectorAll(selector: string): MockDomElement[] {
        return this.queryResults.get(selector) ?? [];
    }
}

class SelectionTestHarness {
    readonly outboundEvents: Array<{ type: string; data: any }> = [];
    readonly docListeners = new Map<string, Set<() => void>>();
    readonly winListeners = new Map<string, Set<() => void>>();
    readonly pendingTimers = new Map<number, { cb: () => void; delay: number }>();
    readonly cancelledTimerIds: number[] = [];
    readonly rafQueue = new Map<number, FrameRequestCallback>();
    readonly cancelledRafIds: number[] = [];

    selectionText = '';
    selectionCollapsed = true;
    selectionRangeCount = 0;
    removeAllRangesCalls = 0;
    dispatchSelectionChangeOnRemove = false;

    private nextTimerId = 10000;
    private nextRafId = 1;
    private origSetTimeout = globalThis.setTimeout;
    private origClearTimeout = globalThis.clearTimeout;
    private blockEl!: MockDomElement;
    private sectionEl!: MockDomElement;

    install(): void {
        const self = this;

        this.sectionEl = new MockDomElement();
        this.sectionEl.tagName = 'SECTION';

        const block0 = new MockDomElement();
        block0.textContent = 'First block.';

        this.blockEl = new MockDomElement();
        this.blockEl.textContent = 'Prefix words Hello Aperire suffix words.';
        this.blockEl.closestResult.set('p, h1, h2, h3, h4, h5, h6, li, blockquote, pre, div:not([class^="mr-"])', this.blockEl);
        this.blockEl.closestResult.set('section.mr-chapter', this.sectionEl);

        this.sectionEl.queryResults.set(
            'p, h1, h2, h3, h4, h5, h6, li, blockquote, pre, div:not([class^="mr-"])',
            [block0, this.blockEl]
        );

        const textNode = { parentElement: this.blockEl };

        const mockSelection = {
            get isCollapsed() {
                return self.selectionCollapsed;
            },
            get rangeCount() {
                return self.selectionRangeCount;
            },
            toString: () => self.selectionText,
            getRangeAt: () => ({
                startContainer: textNode,
                startOffset: 13,
                endOffset: 13 + self.selectionText.length,
                getBoundingClientRect: () => ({
                    left: 10,
                    top: 20,
                    right: 110,
                    bottom: 40,
                    width: 100,
                    height: 20
                }),
                getClientRects: () => [
                    { left: 10, top: 20, right: 110, bottom: 40, width: 100, height: 20 }
                ]
            }),
            removeAllRanges: () => {
                self.removeAllRangesCalls += 1;
                self.selectionCollapsed = true;
                self.selectionRangeCount = 0;
                self.selectionText = '';
                if (self.dispatchSelectionChangeOnRemove) {
                    self.dispatchDocumentEvent('selectionchange');
                }
            }
        };

        (globalThis as any).Element = MockDomElement;

        (globalThis as any).document = {
            body: this.sectionEl,
            addEventListener: (type: string, cb: () => void) => {
                let set = self.docListeners.get(type);
                if (!set) {
                    set = new Set();
                    self.docListeners.set(type, set);
                }
                set.add(cb);
            },
            removeEventListener: (type: string, cb: () => void) => {
                self.docListeners.get(type)?.delete(cb);
            }
        };

        (globalThis as any).window = {
            devicePixelRatio: 2,
            getSelection: () => mockSelection,
            addEventListener: (type: string, cb: () => void) => {
                let set = self.winListeners.get(type);
                if (!set) {
                    set = new Set();
                    self.winListeners.set(type, set);
                }
                set.add(cb);
            },
            removeEventListener: (type: string, cb: () => void) => {
                self.winListeners.get(type)?.delete(cb);
            },
            ReaderBridge: {
                onNativeEvent: (type: string, payloadJson: string) => {
                    const data = payloadJson ? JSON.parse(payloadJson) : {};
                    self.outboundEvents.push({ type, data });
                }
            }
        };

        (globalThis as any).setTimeout = (cb: (...args: any[]) => void, delay = 0, ...args: any[]) => {
            if (delay <= 120) {
                const id = self.nextTimerId++;
                self.pendingTimers.set(id, { cb: () => cb(...args), delay });
                return id as unknown as ReturnType<typeof setTimeout>;
            }
            return self.origSetTimeout(cb, delay, ...args);
        };

        (globalThis as any).clearTimeout = (id: ReturnType<typeof setTimeout> | undefined) => {
            if (id === undefined || id === null) return;
            const numId = id as unknown as number;
            if (self.pendingTimers.delete(numId)) {
                self.cancelledTimerIds.push(numId);
                return;
            }
            self.origClearTimeout(id);
        };

        (globalThis as any).requestAnimationFrame = (cb: FrameRequestCallback): number => {
            const id = self.nextRafId++;
            self.rafQueue.set(id, cb);
            return id;
        };

        (globalThis as any).cancelAnimationFrame = (id: number): void => {
            if (self.rafQueue.delete(id)) {
                self.cancelledRafIds.push(id);
            }
        };
    }

    setActiveSelection(text = 'Hello Aperire'): void {
        this.selectionText = text;
        this.selectionCollapsed = false;
        this.selectionRangeCount = 1;
    }

    collapseSelection(): void {
        this.selectionText = '';
        this.selectionCollapsed = true;
        this.selectionRangeCount = 0;
    }

    dispatchDocumentEvent(type: string): void {
        const set = this.docListeners.get(type);
        if (!set) return;
        for (const cb of Array.from(set)) {
            cb();
        }
    }

    dispatchWindowEvent(type: string): void {
        const set = this.winListeners.get(type);
        if (!set) return;
        for (const cb of Array.from(set)) {
            cb();
        }
    }

    flushNextTimer(): boolean {
        const first = this.pendingTimers.entries().next();
        if (first.done) return false;
        const [id, entry] = first.value;
        this.pendingTimers.delete(id);
        entry.cb();
        return true;
    }

    flushAllTimers(): number {
        let count = 0;
        while (this.flushNextTimer()) {
            count += 1;
        }
        return count;
    }

    flushNextRaf(): boolean {
        const first = this.rafQueue.entries().next();
        if (first.done) return false;
        const [id, cb] = first.value;
        this.rafQueue.delete(id);
        cb(16);
        return true;
    }

    flushAllRafs(): number {
        let count = 0;
        while (this.flushNextRaf()) {
            count += 1;
        }
        return count;
    }
}

describe('selection lifecycle & clearSelection debounce safety', () => {
    let harness: SelectionTestHarness;
    let origWindow: any;
    let origDocument: any;
    let origElement: any;
    let origSetTimeout: any;
    let origClearTimeout: any;
    let origRaf: any;
    let origCancelRaf: any;

    beforeEach(() => {
        origWindow = (globalThis as any).window;
        origDocument = (globalThis as any).document;
        origElement = (globalThis as any).Element;
        origSetTimeout = globalThis.setTimeout;
        origClearTimeout = globalThis.clearTimeout;
        origRaf = (globalThis as any).requestAnimationFrame;
        origCancelRaf = (globalThis as any).cancelAnimationFrame;

        harness = new SelectionTestHarness();
        harness.install();
    });

    afterEach(() => {
        destroySelection();
        (globalThis as any).window = origWindow;
        (globalThis as any).document = origDocument;
        (globalThis as any).Element = origElement;
        globalThis.setTimeout = origSetTimeout;
        globalThis.clearTimeout = origClearTimeout;
        (globalThis as any).requestAnimationFrame = origRaf;
        (globalThis as any).cancelAnimationFrame = origCancelRaf;
    });

    it('should handle headless environments where window or document is undefined without throwing', () => {
        (globalThis as any).window = undefined;
        (globalThis as any).document = undefined;

        const dispose = initSelection();
        expect(() => syncSelectionCoordinates(false)).not.toThrow();
        expect(() => clearSelection()).not.toThrow();
        expect(() => destroySelection()).not.toThrow();
        expect(() => dispose()).not.toThrow();
        expect(isSelectionActive()).toBe(false);
        expect(harness.outboundEvents).toEqual([]);
    });

    it('should reset active selection cleanly even when window.getSelection is missing', () => {
        initSelection();
        harness.setActiveSelection('Hello Aperire');
        harness.dispatchDocumentEvent('selectionchange');
        expect(isSelectionActive()).toBe(true);

        harness.outboundEvents.length = 0;
        (globalThis as any).window.getSelection = undefined;

        expect(() => clearSelection()).not.toThrow();
        expect(isSelectionActive()).toBe(false);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);
    });

    it('should remove DOM ranges, reset selectionActive, notify native once, and stay idempotent on repeated clearSelection()', () => {
        initSelection();
        harness.setActiveSelection('Hello Aperire');
        harness.dispatchDocumentEvent('selectionchange');

        expect(isSelectionActive()).toBe(true);
        expect(harness.outboundEvents.length).toBe(1);
        expect(harness.outboundEvents[0].data.active).toBe(true);

        harness.outboundEvents.length = 0;
        harness.removeAllRangesCalls = 0;
        clearSelection();
        clearSelection();
        clearSelection();

        expect(isSelectionActive()).toBe(false);
        expect(harness.selectionCollapsed).toBe(true);
        expect(harness.selectionRangeCount).toBe(0);
        expect(harness.removeAllRangesCalls).toBe(3);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);
    });

    it('should not emit native deactivation when clearSelection() is called with no active selection or pending debounce', () => {
        const sendSpy = spyOn(Bridge, 'sendEvent');
        clearSelection();

        expect(isSelectionActive()).toBe(false);
        expect(harness.removeAllRangesCalls).toBe(1);
        expect(sendSpy).not.toHaveBeenCalled();
        sendSpy.mockRestore();
    });

    it('should prevent duplicate deactivation when removeAllRanges synchronously dispatches selectionchange', () => {
        harness.dispatchSelectionChangeOnRemove = true;
        initSelection();
        harness.setActiveSelection('Hello Aperire');
        harness.dispatchDocumentEvent('selectionchange');
        harness.outboundEvents.length = 0;

        clearSelection();

        expect(isSelectionActive()).toBe(false);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);
    });

    it('should cancel pending scroll debounce timer on clearSelection() so timer never backfires', () => {
        initSelection();
        harness.setActiveSelection('Hello Aperire');
        harness.dispatchDocumentEvent('selectionchange');
        harness.outboundEvents.length = 0;

        harness.dispatchWindowEvent('scroll');
        expect(harness.pendingTimers.size).toBe(1);
        expect(harness.outboundEvents).toEqual([
            {
                type: 'TEXT_SELECTION_CHANGED',
                data: { active: true, isScrolling: true, selectedText: 'Hello Aperire' }
            }
        ]);

        harness.outboundEvents.length = 0;
        const scheduledTimerId = Array.from(harness.pendingTimers.keys())[0];

        clearSelection();

        expect(isSelectionActive()).toBe(false);
        expect(harness.pendingTimers.size).toBe(0);
        expect(harness.cancelledTimerIds).toContain(scheduledTimerId);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);

        // Even if DOM selection re-appears and timers/rAFs flush, nothing re-emits
        harness.setActiveSelection('Stale ghost');
        harness.flushAllTimers();
        harness.flushAllRafs();
        expect(isSelectionActive()).toBe(false);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);
    });

    it('should cancel pending rAF scheduled by scroll debounce or touchend when clearSelection() runs first', () => {
        initSelection();
        harness.setActiveSelection('Hello Aperire');
        harness.dispatchDocumentEvent('selectionchange');
        harness.dispatchWindowEvent('scroll');
        expect(harness.flushNextTimer()).toBe(true);
        expect(harness.rafQueue.size).toBe(1);

        harness.outboundEvents.length = 0;
        const rafIdFromScroll = Array.from(harness.rafQueue.keys())[0];

        clearSelection();

        expect(isSelectionActive()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
        expect(harness.cancelledRafIds).toContain(rafIdFromScroll);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);

        // Also cover touchend queued rAF cancelled before frame executes
        harness.setActiveSelection('Touch text');
        harness.dispatchDocumentEvent('selectionchange');
        harness.dispatchDocumentEvent('touchend');
        expect(harness.rafQueue.size).toBe(1);
        const rafIdFromTouch = Array.from(harness.rafQueue.keys())[0];

        harness.outboundEvents.length = 0;
        clearSelection();

        expect(isSelectionActive()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
        expect(harness.cancelledRafIds).toContain(rafIdFromTouch);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);
    });

    it('should cancel scroll debounce timer immediately if selection collapses during scroll sync', () => {
        initSelection();
        harness.setActiveSelection('Hello Aperire');
        harness.dispatchDocumentEvent('selectionchange');
        harness.dispatchWindowEvent('scroll');
        expect(harness.pendingTimers.size).toBe(1);

        harness.outboundEvents.length = 0;
        harness.collapseSelection();
        syncSelectionCoordinates(true);

        expect(isSelectionActive()).toBe(false);
        expect(harness.pendingTimers.size).toBe(0);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);
    });

    it('should tear down previous listeners and pending debounce timers when initSelection() re-enters', () => {
        const disposeFirst = initSelection();
        expect(harness.docListeners.get('selectionchange')?.size).toBe(1);
        expect(harness.docListeners.get('touchend')?.size).toBe(1);
        expect(harness.winListeners.get('scroll')?.size).toBe(1);

        harness.setActiveSelection('Hello Aperire');
        harness.dispatchDocumentEvent('selectionchange');
        harness.dispatchWindowEvent('scroll');
        expect(harness.pendingTimers.size).toBe(1);
        harness.outboundEvents.length = 0;

        // Re-enter initSelection during active scroll debounce window
        const disposeSecond = initSelection();

        expect(isSelectionActive()).toBe(false);
        expect(harness.pendingTimers.size).toBe(0);
        expect(harness.docListeners.get('selectionchange')?.size).toBe(1);
        expect(harness.docListeners.get('touchend')?.size).toBe(1);
        expect(harness.winListeners.get('scroll')?.size).toBe(1);
        expect(harness.outboundEvents).toEqual([
            { type: 'TEXT_SELECTION_CHANGED', data: { active: false } }
        ]);

        // Stale disposer must not detach the newer lifecycle
        disposeFirst();
        expect(harness.docListeners.get('selectionchange')?.size).toBe(1);
        expect(harness.winListeners.get('scroll')?.size).toBe(1);

        // Active disposer cleanly tears down everything
        disposeSecond();
        expect(harness.docListeners.get('selectionchange')?.size).toBe(0);
        expect(harness.docListeners.get('touchend')?.size).toBe(0);
        expect(harness.winListeners.get('scroll')?.size).toBe(0);
    });
});
