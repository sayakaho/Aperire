import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import {
    validateInboundCommand,
    setupInboundBridge,
    markInboundReady,
    handleReaderCommand,
    hasPendingNavigation,
    _resetInboundBridgeForTesting,
    Bridge,
    type ReaderInboundCommand
} from './bridge';

describe('WebReader Bridge & Inbound Validation', () => {
    beforeEach(() => {
        _resetInboundBridgeForTesting();
    });
    describe('validateInboundCommand', () => {
        it('should validate legal NAVIGATE_TO command', () => {
            const cmd = {
                type: 'NAVIGATE_TO',
                requestId: 1,
                chapterIndex: 0,
                url: 'http://localhost/ch0.xhtml',
                direction: 'next',
                toEnd: false
            };
            expect(validateInboundCommand(cmd)).toBe(true);
        });

        it('should reject NAVIGATE_TO with negative chapterIndex', () => {
            const cmd = {
                type: 'NAVIGATE_TO',
                requestId: 1,
                chapterIndex: -1,
                url: 'http://localhost/ch0.xhtml'
            };
            expect(validateInboundCommand(cmd)).toBe(false);
        });

        it('should reject NAVIGATE_TO with missing url or requestId', () => {
            expect(validateInboundCommand({ type: 'NAVIGATE_TO', chapterIndex: 0 })).toBe(false);
            expect(validateInboundCommand({ type: 'NAVIGATE_TO', requestId: 1, chapterIndex: 0 })).toBe(false);
        });

        it('should validate legal RESTORE_PROGRESS command', () => {
            const cmd = {
                type: 'RESTORE_PROGRESS',
                chapterIndex: 2,
                initialProgress: 0.5
            };
            expect(validateInboundCommand(cmd)).toBe(true);
        });

        it('should reject RESTORE_PROGRESS with negative chapterIndex', () => {
            const cmd = {
                type: 'RESTORE_PROGRESS',
                chapterIndex: -1,
                initialProgress: 0.5
            };
            expect(validateInboundCommand(cmd)).toBe(false);
        });

        it('should validate styling and typography commands', () => {
            expect(validateInboundCommand({ type: 'APPLY_PALETTE', bgHex: '#fff', fgHex: '#000' })).toBe(true);
            expect(validateInboundCommand({ type: 'APPLY_PALETTE', bgHex: 123 })).toBe(false);

            expect(validateInboundCommand({ type: 'APPLY_TYPOGRAPHY', fontSizePx: 18, lineHeight: 1.5 })).toBe(true);
            expect(validateInboundCommand({ type: 'APPLY_TYPOGRAPHY', fontSizePx: '18' })).toBe(false);
        });
    });

    describe('Inbound Command Replay Exception Isolation', () => {
        it('should continue replaying subsequent commands when one command throws', () => {
            const executed: string[] = [];
            const dispatcher = (cmd: ReaderInboundCommand) => {
                if (cmd.type === 'APPLY_PALETTE') {
                    throw new Error('Simulated theme parse failure');
                }
                executed.push(cmd.type);
            };

            // Inbound ready 前接收 3 条指令
            handleReaderCommand(JSON.stringify({ type: 'APPLY_PALETTE', bgHex: '#fff', fgHex: '#000' }));
            handleReaderCommand(JSON.stringify({
                type: 'NAVIGATE_TO',
                requestId: 10,
                chapterIndex: 1,
                url: 'http://localhost/ch1.xhtml',
                direction: 'next',
                toEnd: false
            }));
            handleReaderCommand(JSON.stringify({ type: 'TURN_PAGE', forward: true }));

            // 注册分发器并标记就绪
            setupInboundBridge(dispatcher);
            markInboundReady();

            // 即使第 1 条抛异常，后续 2 条指令也必须被正常消费
            expect(executed).toEqual(['NAVIGATE_TO', 'TURN_PAGE']);
        });
    });

    describe('Damped Pull Resilience', () => {
        it('should not throw on invalid damped pull arguments', () => {
            expect(() => {
                Bridge.onDampedPullProgress(NaN, 'left');
            }).not.toThrow();

            expect(() => {
                Bridge.onDampedPullProgress(Infinity, 'left');
            }).not.toThrow();

            expect(() => {
                Bridge.onDampedPullRelease('not-a-bool' as any, 'left');
            }).not.toThrow();
        });
    });

    describe('Navigation & Progress Outbound Safeguards', () => {
        it('hasPendingNavigation should exclude RESTORE_PROGRESS and same-chapter NAVIGATE_TO', () => {
            // 模拟收到 RESTORE_PROGRESS 指令
            handleReaderCommand(JSON.stringify({
                type: 'RESTORE_PROGRESS',
                chapterIndex: 0,
                initialProgress: 0.5
            }));
            // RESTORE_PROGRESS 不被视为跨章导航
            expect(hasPendingNavigation(0)).toBe(false);

            // 模拟同章 NAVIGATE_TO 指令
            handleReaderCommand(JSON.stringify({
                type: 'NAVIGATE_TO',
                requestId: 1,
                chapterIndex: 0,
                url: 'http://localhost/ch0.xhtml',
                direction: 'next',
                toEnd: false
            }));
            expect(hasPendingNavigation(0)).toBe(false);

            // 模拟跨章 NAVIGATE_TO 指令
            handleReaderCommand(JSON.stringify({
                type: 'NAVIGATE_TO',
                requestId: 2,
                chapterIndex: 1,
                url: 'http://localhost/ch1.xhtml',
                direction: 'next',
                toEnd: false
            }));
            expect(hasPendingNavigation(0)).toBe(true);
        });

        it('Bridge.onProgressUpdate should block invalid or negative chapterIndex', () => {
            const events: any[] = [];
            const hadWindow = 'window' in globalThis;
            const originalWindow = (globalThis as any).window;

            try {
                (globalThis as any).window = {
                    ReaderBridge: {
                        onNativeEvent: (type: string, json: string) => {
                            events.push({ type, data: JSON.parse(json) });
                        }
                    }
                };

                // undefined / NaN / 负数 chapterIndex 应被阻断丢弃，绝不能回退为 0
                Bridge.onProgressUpdate(0.5, 0, undefined, 1, 10, true);
                Bridge.onProgressUpdate(0.5, 0, -1, 1, 10, true);
                Bridge.onProgressUpdate(0.5, 0, NaN as any, 1, 10, true);
                expect(events.length).toBe(0);

                // 合法非负整数正常下发
                Bridge.onProgressUpdate(0.5, 2, 3, 1, 10, true);
                expect(events.length).toBe(1);
                expect(events[0].type).toBe('PROGRESS_CHANGED');
                expect(events[0].data.chapterIndex).toBe(3);
                expect(events[0].data.blockIndex).toBe(2);
            } finally {
                if (hadWindow) {
                    (globalThis as any).window = originalWindow;
                } else {
                    delete (globalThis as any).window;
                }
            }
        });
    });
});
