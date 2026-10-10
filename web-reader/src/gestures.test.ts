// 补齐 Bun 无头单测环境下对 DOM 全局对象的轻量 Mock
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
import { resolveTapAction } from './gestures';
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

        // Top-left
        expect(resolveTapAction(0.1, 0.1, config)).toBe('prev');
        // Center
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
        // Bottom-right
        expect(resolveTapAction(0.8, 0.8, config)).toBe('next');
        // Out-of-bounds coordinate clamping
        expect(resolveTapAction(-0.5, -0.5, config)).toBe('prev');
        expect(resolveTapAction(1.5, 1.5, config)).toBe('next');
    });
});
