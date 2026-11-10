import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import {
    animateFadeTransition,
    executePageTurnTransition,
    executeSpringBackTransition,
    resetAnimationLayers,
} from './motion';

interface MockWaapiHandle {
    animation: Animation;
    resolve: () => void;
    reject: (reason?: unknown) => void;
    cancelled: boolean;
}

interface MockElementWithWaapi {
    el: HTMLElement;
    animations: MockWaapiHandle[];
    animateCalls: Array<{ keyframes: Keyframe[]; options: KeyframeAnimationOptions }>;
    resolveAll: () => void;
}

function createMockElement(id = ''): MockElementWithWaapi {
    const active: MockWaapiHandle[] = [];
    const allHandles: MockWaapiHandle[] = [];
    const animateCalls: Array<{ keyframes: Keyframe[]; options: KeyframeAnimationOptions }> = [];

    const el = {
        id,
        style: { transform: '', opacity: '1' },
        getAnimations: () => active.map((h) => h.animation),
        animate: (keyframes: Keyframe[], options: KeyframeAnimationOptions) => {
            animateCalls.push({ keyframes, options });
            let resolveFn!: () => void;
            let rejectFn!: (reason?: unknown) => void;
            const finished = new Promise<void>((res, rej) => {
                resolveFn = res;
                rejectFn = rej;
            });

            const removeFromActive = () => {
                const idx = active.indexOf(handle);
                if (idx >= 0) {
                    active.splice(idx, 1);
                }
            };

            const anim = {
                finished,
                cancel: () => {
                    if (handle.cancelled) return;
                    handle.cancelled = true;
                    removeFromActive();
                    rejectFn(new DOMException('Animation cancelled', 'AbortError'));
                },
            } as unknown as Animation;

            const handle: MockWaapiHandle = {
                animation: anim,
                resolve: () => {
                    removeFromActive();
                    resolveFn();
                },
                reject: (err?: unknown) => {
                    removeFromActive();
                    rejectFn(err);
                },
                cancelled: false,
            };

            active.push(handle);
            allHandles.push(handle);
            return anim;
        },
    } as unknown as HTMLElement;

    return {
        el,
        animations: allHandles,
        animateCalls,
        resolveAll: () => {
            for (const h of [...active]) {
                h.resolve();
            }
        },
    };
}

async function flushMicrotasks(turns = 12): Promise<void> {
    for (let i = 0; i < turns; i++) {
        await Promise.resolve();
    }
}

describe('motion.ts WAAPI Generation Guard & Cancellation Specifications', () => {
    let origDocument: any;
    let origWindow: any;
    let shadowMock: MockElementWithWaapi;
    let scrimMock: MockElementWithWaapi;

    beforeEach(() => {
        origDocument = (globalThis as any).document;
        origWindow = (globalThis as any).window;
        shadowMock = createMockElement('mr-cover-shadow');
        scrimMock = createMockElement('mr-page-scrim');

        (globalThis as any).document = {
            getElementById: (id: string) => {
                if (id === 'mr-cover-shadow') return shadowMock.el;
                if (id === 'mr-page-scrim') return scrimMock.el;
                return null;
            },
            createElement: (tag: string) => createMockElement(tag).el,
            body: {
                appendChild: () => {},
            },
        };
        (globalThis as any).window = {
            innerWidth: 400,
            innerHeight: 800,
        };
    });

    afterEach(() => {
        (globalThis as any).document = origDocument;
        (globalThis as any).window = origWindow;
    });

    it('should abort animateFadeTransition mid-fadeOut without applying transform or starting fadeIn', async () => {
        const stageMock = createMockElement('stage');
        let midpointCalled = false;

        const promise = animateFadeTransition(
            stageMock.el,
            -416,
            () => { midpointCalled = true; },
            160
        );

        expect(stageMock.animateCalls.length).toBe(1);
        expect(midpointCalled).toBe(false);
        expect(stageMock.el.style.transform).toBe('');

        stageMock.animations[0].animation.cancel();
        await promise;
        await flushMicrotasks();

        expect(midpointCalled).toBe(false);
        expect(stageMock.el.style.transform).toBe('');
        expect(stageMock.animateCalls.length).toBe(1);
    });

    it('should skip animateFadeTransition midpoint and fadeIn when generation is invalidated before fadeOut resolves', async () => {
        const stageMock = createMockElement('stage');
        let generation = 1;
        let midpointCalled = false;

        const promise = animateFadeTransition(
            stageMock.el,
            -416,
            () => { midpointCalled = true; },
            160,
            () => generation === 1
        );

        generation = 2;
        stageMock.resolveAll();
        await promise;
        await flushMicrotasks();

        expect(midpointCalled).toBe(false);
        expect(stageMock.el.style.transform).toBe('');
        expect(stageMock.animateCalls.length).toBe(1);
    });

    it('should make stale executePageTurnTransition finally a strict no-op when superseded', async () => {
        const stageMock = createMockElement('stage');
        let generation = 1;
        let endedA = false;
        let endedB = false;

        const promiseA = executePageTurnTransition({
            stage: stageMock.el,
            dragDx: 0,
            fromOffsetX: 0,
            toOffsetX: 416,
            direction: 'next',
            animType: 'slide',
            step: 416,
            isCurrentGeneration: () => generation === 1,
            onEndAnimation: () => { endedA = true; },
        });

        expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(stageMock.animations.length).toBe(1);

        generation = 2;
        const promiseB = executePageTurnTransition({
            stage: stageMock.el,
            dragDx: 0,
            fromOffsetX: 416,
            toOffsetX: 832,
            direction: 'next',
            animType: 'slide',
            step: 416,
            isCurrentGeneration: () => generation === 2,
            onEndAnimation: () => { endedB = true; },
        });

        expect(stageMock.animations[0].cancelled).toBe(true);
        expect(stageMock.el.style.transform).toBe('translate3d(-832px, 0, 0)');

        await promiseA;
        await flushMicrotasks();

        // A 的过期 finally 不得将 transform 回滚到 -416px，不得取消 B，也不得触发 endedA
        expect(stageMock.el.style.transform).toBe('translate3d(-832px, 0, 0)');
        expect(stageMock.animations[1].cancelled).toBe(false);
        expect(endedA).toBe(false);
        expect(endedB).toBe(false);

        stageMock.resolveAll();
        await promiseB;
        expect(endedB).toBe(true);
    });

    it('should make stale executeSpringBackTransition finally a strict no-op when superseded', async () => {
        const stageMock = createMockElement('stage');
        shadowMock.el.style.opacity = '1';
        scrimMock.el.style.opacity = '0.2';
        let generation = 1;
        let endedSpringBack = false;

        const springPromise = executeSpringBackTransition({
            stage: stageMock.el,
            baseTranslateX: 0,
            dragDx: -80,
            animType: 'cover',
            isCurrentGeneration: () => generation === 1,
            onEndAnimation: () => { endedSpringBack = true; },
        });

        expect(stageMock.animations.length).toBe(1);
        expect(shadowMock.animations.length).toBe(1);
        expect(scrimMock.animations.length).toBe(1);

        generation = 2;
        resetAnimationLayers(stageMock.el, -416);

        await springPromise;
        await flushMicrotasks();

        expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(endedSpringBack).toBe(false);
    });

    it('should reset layers synchronously without WAAPI animation when executeSpringBackTransition uses animType none', async () => {
        const stageMock = createMockElement('stage');
        let started = false;
        let ended = false;

        await executeSpringBackTransition({
            stage: stageMock.el,
            baseTranslateX: -416,
            dragDx: -60,
            animType: 'none',
            onStartAnimation: () => { started = true; },
            onEndAnimation: () => { ended = true; },
        });

        expect(stageMock.animateCalls.length).toBe(0);
        expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(started).toBe(false);
        expect(ended).toBe(false);
    });

    it('should cancel running WAAPI animations across stage, shadow, and scrim in resetAnimationLayers', async () => {
        const stageMock = createMockElement('stage');
        const stageAnim = stageMock.el.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 100 });
        const shadowAnim = shadowMock.el.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 100 });
        const scrimAnim = scrimMock.el.animate([{ opacity: 0.2 }, { opacity: 0 }], { duration: 100 });

        resetAnimationLayers(stageMock.el, -416);

        expect(stageMock.animations[0].cancelled).toBe(true);
        expect(shadowMock.animations[0].cancelled).toBe(true);
        expect(scrimMock.animations[0].cancelled).toBe(true);
        expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(stageMock.el.style.opacity).toBe('1');
        expect(shadowMock.el.style.opacity).toBe('0');
        expect(scrimMock.el.style.opacity).toBe('0');
        await expect(stageAnim.finished).rejects.toThrow('Animation cancelled');
        await expect(shadowAnim.finished).rejects.toThrow('Animation cancelled');
        await expect(scrimAnim.finished).rejects.toThrow('Animation cancelled');
    });
});
