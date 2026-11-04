// 补齐 Bun 无头单测环境下对 DOM 全局对象的轻量 Mock
if (typeof (globalThis as any).Element === 'undefined') {
    (globalThis as any).Element = class Element {};
}
if (typeof (globalThis as any).HTMLImageElement === 'undefined') {
    (globalThis as any).HTMLImageElement = class HTMLImageElement extends (globalThis as any).Element {};
}
if (typeof (globalThis as any).SVGImageElement === 'undefined') {
    (globalThis as any).SVGImageElement = class SVGImageElement extends (globalThis as any).Element {};
}
if (typeof (globalThis as any).window === 'undefined') {
    (globalThis as any).window = {
        innerWidth: 360,
        innerHeight: 800,
        addEventListener: () => {},
        removeEventListener: () => {}
    };
}
if (typeof (globalThis as any).document === 'undefined') {
    (globalThis as any).document = {
        addEventListener: () => {},
        removeEventListener: () => {},
        elementFromPoint: () => null
    };
}

import { describe, it, expect } from 'bun:test';
import {
    resolveTapAction,
    findImageTargetAtPoint,
    DOUBLE_TAP_TIMEOUT_MS,
    DOUBLE_TAP_DISTANCE_THRESHOLD_PX,
    resetDoubleTapState
} from './gestures';
import type { TapConfig } from './types';

describe('WebReader Gestures resolveTapAction Golden Pair Tests', () => {
    it('should match Native LeftRight layout specification', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'left_right'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.85, 0.5, config)).toBe('next');
    });

    it('should match Native UpDown layout specification', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'up_down'
        };

        expect(resolveTapAction(0.5, 0.1, config)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.5, 0.85, config)).toBe('next');
    });

    it('should match Native EdgeOnly layout specification', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'edge_only'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('prev');
        expect(resolveTapAction(0.2, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.9, 0.5, config)).toBe('next');
    });

    it('should match Native OneHandedMode specification (forces nextPage for turning zones)', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: true,
            tapZoneLayout: 'left_right'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('next');
        expect(resolveTapAction(0.9, 0.5, config)).toBe('next');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
    });

    it('should match Native SwapTapZones specification', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: true,
            oneHandedMode: false,
            tapZoneLayout: 'left_right'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('next');
        expect(resolveTapAction(0.9, 0.5, config)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
    });

    it('should match Native DisabledTapSides specification (always toggle)', () => {
        const config: TapConfig = {
            tapSidesToTurn: false,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'left_right'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.9, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
    });

    it('should match Native Custom Grid specification and coordinate clamping', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'custom',
            customTapGridX1: 0.33,
            customTapGridX2: 0.67,
            customTapGridY1: 0.33,
            customTapGridY2: 0.67,
            customTapGridActions: [
                'prev', 'prev', 'next',
                'prev', 'toggle', 'next',
                'prev', 'next', 'next'
            ]
        };

        expect(resolveTapAction(0.1, 0.1, config)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.8, 0.8, config)).toBe('next');
        expect(resolveTapAction(-0.5, -0.5, config)).toBe('prev');
        expect(resolveTapAction(1.5, 1.5, config)).toBe('next');
    });

    it('should detect image target and filter small icons', () => {
        const dummyImg = Object.assign(new (globalThis as any).HTMLImageElement(), {
            currentSrc: 'https://book.epub.local/images/cover.jpg',
            src: 'https://book.epub.local/images/cover.jpg',
            alt: 'Cover Image',
            naturalWidth: 800,
            naturalHeight: 1200,
            getBoundingClientRect: () => ({ width: 400, height: 600 }),
            closest: (sel: string) => sel === 'img' ? dummyImg : null
        });

        const origElementFromPoint = (globalThis as any).document.elementFromPoint;
        (globalThis as any).document.elementFromPoint = (x: number, y: number) => {
            if (x === 100 && y === 100) return dummyImg;
            return null;
        };

        const target = findImageTargetAtPoint(100, 100);
        expect(target).not.toBeNull();
        expect(target?.url).toBe('https://book.epub.local/images/cover.jpg');
        expect(target?.alt).toBe('Cover Image');
        expect(target?.width).toBe(800);
        expect(target?.height).toBe(1200);

        expect(findImageTargetAtPoint(0, 0)).toBeNull();

        const smallIcon = Object.assign(new (globalThis as any).HTMLImageElement(), {
            currentSrc: 'https://book.epub.local/images/icon.png',
            src: 'https://book.epub.local/images/icon.png',
            alt: '',
            naturalWidth: 16,
            naturalHeight: 16,
            getBoundingClientRect: () => ({ width: 16, height: 16 }),
            closest: (sel: string) => sel === 'img' ? smallIcon : null
        });
        (globalThis as any).document.elementFromPoint = () => smallIcon;
        expect(findImageTargetAtPoint(50, 50)).toBeNull();

        (globalThis as any).document.elementFromPoint = origElementFromPoint;
    });

    it('should support doubleTapAction in TapConfig model', () => {
        const configNone: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'left_right',
            doubleTapAction: 'none'
        };
        expect(configNone.doubleTapAction).toBe('none');

        const configBookmark: TapConfig = {
            ...configNone,
            doubleTapAction: 'toggle_bookmark'
        };
        expect(configBookmark.doubleTapAction).toBe('toggle_bookmark');

        const configTheme: TapConfig = {
            ...configNone,
            doubleTapAction: 'toggle_theme'
        };
        expect(configTheme.doubleTapAction).toBe('toggle_theme');
    });

    it('should define robust double tap disambiguation threshold constants', () => {
        expect(DOUBLE_TAP_TIMEOUT_MS).toBe(280);
        expect(DOUBLE_TAP_DISTANCE_THRESHOLD_PX).toBe(36);
        expect(() => resetDoubleTapState()).not.toThrow();
    });
});
