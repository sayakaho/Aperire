import type { TapConfig, InitialReaderConfig, PageMode, PageTurnAnimationType } from './types';

/**
 * Android 宿主注入的 JavascriptInterface 接口定义
 */
export interface NativeBridge {
    onNativeEvent(type: string, payloadJson: string): void;
}

/**
 * Web Reader 向 Native 宿主上报的强类型事件映射表
 */
export interface ReaderOutboundEventMap {
    INIT_READY: Record<string, never>;
    NAV_ACK: { requestId: number; chapterIndex: number; success?: boolean; error?: string };
    PROGRESS_CHANGED: {
        epoch: number;
        chapterIndex: number;
        progress: number;
        blockIndex: number;
        currentPage?: number;
        totalPages?: number;
    };
    DAMPED_PULL: { progress: number; direction: string };
    DAMPED_RELEASE: { triggered: boolean; direction: string };
    TAP_CENTER: Record<string, never>;
    IMAGE_LONG_PRESS: {
        url: string;
        alt?: string;
        width?: number;
        height?: number;
    };
    PREV_CHAPTER: Record<string, never>;
    NEXT_CHAPTER: Record<string, never>;
    HAPTIC: { type: 'boundary' | 'turn' };
    ERROR: { message: string; stack?: string };
}

export type ReaderOutboundType = keyof ReaderOutboundEventMap;

export interface InboundApplyPaletteCommand {
    type: 'APPLY_PALETTE';
    bgHex: string;
    fgHex: string;
    imgBrightness?: number;
}

export interface InboundApplyTypographyCommand {
    type: 'APPLY_TYPOGRAPHY';
    fontSizePx: number;
    lineHeight: number;
    paraSpacingPx: number;
    fontFamily?: string;
    fontWeight?: number;
    letterSpacingPx?: number;
    wordSpacingPx?: number;
    indentEm?: number;
    textAlign?: string;
    hyphens?: string;
    styleClasses?: string[];
}

export interface InboundUpdateGesturesCommand {
    type: 'UPDATE_GESTURES';
    tapConfig: TapConfig;
}

export interface InboundSetPageModeCommand {
    type: 'SET_PAGE_MODE';
    mode: PageMode;
    animation: PageTurnAnimationType;
    scrollOverlapPx?: number;
}

export interface InboundNavigateToCommand {
    type: 'NAVIGATE_TO';
    requestId: number;
    chapterIndex: number;
    url: string;
    direction: 'next' | 'prev' | 'jump';
    toEnd: boolean;
    initialProgress?: number;
    /**
     * 富文本阅读流下的段落/块索引 (blockIndex)，支持 Int.MAX_VALUE (2147483647) 作为跳转末尾哨兵
     */
    initialCharOffset?: number;
    targetImagePath?: string;
}

export interface InboundRestoreProgressCommand {
    type: 'RESTORE_PROGRESS';
    requestId?: number;
    chapterIndex: number;
    initialProgress: number;
    /**
     * 富文本阅读流下的段落/块索引 (blockIndex)，支持 Int.MAX_VALUE (2147483647) 作为跳转末尾哨兵
     */
    initialCharOffset?: number;
    targetImagePath?: string;
}

export interface InboundTurnPageCommand {
    type: 'TURN_PAGE';
    forward: boolean;
}

export type ReaderInboundCommand =
    | InboundApplyPaletteCommand
    | InboundApplyTypographyCommand
    | InboundSetPageModeCommand
    | InboundUpdateGesturesCommand
    | InboundNavigateToCommand
    | InboundRestoreProgressCommand
    | InboundTurnPageCommand;

declare global {
    interface Window {
        ReaderBridge?: NativeBridge;
        __INITIAL_CONFIG__?: InitialReaderConfig;
        onReaderCommand?(cmdJson: string): void;
    }
}

function getBridge(): NativeBridge | null {
    if (typeof window === 'undefined') return null;
    const bridge = window.ReaderBridge;
    if (!bridge) {
        return null;
    }
    return bridge;
}

let progressRafId: number | null = null;
let pendingProgressPayload: ReaderOutboundEventMap['PROGRESS_CHANGED'] | null = null;
let lastDispatchedProgress: ReaderOutboundEventMap['PROGRESS_CHANGED'] | null = null;

function isSameProgressPayload(
    a: ReaderOutboundEventMap['PROGRESS_CHANGED'] | null,
    b: ReaderOutboundEventMap['PROGRESS_CHANGED']
): boolean {
    if (!a) return false;
    return (
        a.epoch === b.epoch &&
        a.chapterIndex === b.chapterIndex &&
        a.blockIndex === b.blockIndex &&
        a.currentPage === b.currentPage &&
        a.totalPages === b.totalPages &&
        Math.abs(a.progress - b.progress) < 0.0005
    );
}

export const Bridge = {
    sendEvent<K extends ReaderOutboundType>(
        type: K,
        ...args: ReaderOutboundEventMap[K] extends Record<string, never> ? [] : [payload: ReaderOutboundEventMap[K]]
    ): void {
        if (!type || typeof type !== 'string') {
            console.warn(`Bridge.sendEvent: Invalid event type: ${String(type)}`);
            return;
        }
        const bridge = getBridge();
        if (!bridge) {
            console.warn(`Bridge.sendEvent: ReaderBridge is not injected by Android host (dropping ${type})`);
            return;
        }
        const payload = args[0];
        const json = payload !== undefined ? JSON.stringify(payload) : '';
        bridge.onNativeEvent(type, json);
    },

    notifyInitReady(): void {
        this.sendEvent('INIT_READY');
    },

    notifyNavAck(requestId: number, chapterIndex: number, success = true, error?: string): void {
        if (!requestId || requestId <= 0) return;
        this.sendEvent('NAV_ACK', { requestId, chapterIndex, success, error });
    },

    onTapCenter(): void {
        this.sendEvent('TAP_CENTER');
    },

    onImageLongPress(url: string, alt?: string, width?: number, height?: number): void {
        if (!url || typeof url !== 'string') return;
        this.sendEvent('IMAGE_LONG_PRESS', {
            url,
            alt: alt || undefined,
            width: width && width > 0 ? Math.round(width) : undefined,
            height: height && height > 0 ? Math.round(height) : undefined
        });
    },

    onPrevChapter(): void {
        this.sendEvent('PREV_CHAPTER');
    },

    onNextChapter(): void {
        this.sendEvent('NEXT_CHAPTER');
    },

    onProgressUpdate(
        percent: number,
        blockIndex: number = 0,
        chapterIndex?: number,
        currentPage?: number,
        totalPages?: number,
        immediate: boolean = false,
        epoch: number = 0
    ): void {
        if (!Number.isFinite(percent)) {
            console.warn(`Bridge.onProgressUpdate: Non-finite progress percentage: ${percent}`);
            return;
        }
        if (chapterIndex === undefined || !Number.isInteger(chapterIndex) || chapterIndex < 0) {
            console.warn(`Bridge.onProgressUpdate: Dropped invalid progress update with chapterIndex: ${chapterIndex}`);
            return;
        }
        const payload: ReaderOutboundEventMap['PROGRESS_CHANGED'] = {
            epoch,
            chapterIndex,
            progress: percent,
            blockIndex: Math.round(blockIndex),
            ...(currentPage !== undefined ? { currentPage: Math.round(currentPage) } : {}),
            ...(totalPages !== undefined ? { totalPages: Math.max(1, Math.round(totalPages)) } : {})
        };

        const safeCancelRaf = (id: number) => {
            if (typeof cancelAnimationFrame === 'function') {
                cancelAnimationFrame(id);
            } else {
                clearTimeout(id as any);
            }
        };

        const safeRequestRaf = (cb: () => void): number => {
            if (typeof requestAnimationFrame === 'function') {
                return requestAnimationFrame(cb);
            }
            return setTimeout(cb, 16) as unknown as number;
        };

        if (immediate) {
            if (progressRafId !== null) {
                safeCancelRaf(progressRafId);
                progressRafId = null;
            }
            pendingProgressPayload = null;
            lastDispatchedProgress = payload;
            this.sendEvent('PROGRESS_CHANGED', payload);
            return;
        }

        if (isSameProgressPayload(lastDispatchedProgress, payload)) {
            return;
        }

        pendingProgressPayload = payload;

        if (progressRafId === null) {
            progressRafId = safeRequestRaf(() => {
                progressRafId = null;
                if (pendingProgressPayload) {
                    if (!isSameProgressPayload(lastDispatchedProgress, pendingProgressPayload)) {
                        const toSend = pendingProgressPayload;
                        pendingProgressPayload = null;
                        lastDispatchedProgress = toSend;
                        this.sendEvent('PROGRESS_CHANGED', toSend);
                    } else {
                        pendingProgressPayload = null;
                    }
                }
            });
        }
    },

    reportError(message: string, stack?: string): void {
        this.sendEvent('ERROR', { message, stack });
    },

    onHaptic(type: 'boundary' | 'turn' = 'boundary'): void {
        this.sendEvent('HAPTIC', { type });
    },

    onDampedPullProgress(progress: number, direction: string): void {
        if (!Number.isFinite(progress) || !direction) {
            console.warn(`Bridge.onDampedPullProgress: Invalid progress or direction (${progress}, ${direction})`);
            return;
        }
        this.sendEvent('DAMPED_PULL', { progress, direction });
    },

    onDampedPullRelease(triggered: boolean, direction: string): void {
        if (typeof triggered !== 'boolean' || !direction) {
            console.warn(`Bridge.onDampedPullRelease: Invalid arguments (${triggered}, ${direction})`);
            return;
        }
        this.sendEvent('DAMPED_RELEASE', { triggered, direction });
    }
};

export type CommandDispatcher = (cmd: ReaderInboundCommand) => void;

let commandDispatcher: CommandDispatcher | null = null;
let isClientReady = false;
const pendingCommands: ReaderInboundCommand[] = [];

/**
 * 校验入站指令关键字段结构合法性 (Boundary Validation)
 */
export function validateInboundCommand(cmd: any): boolean {
    if (!cmd || typeof cmd !== 'object' || typeof cmd.type !== 'string') return false;
    switch (cmd.type) {
        case 'NAVIGATE_TO':
            return (
                typeof cmd.requestId === 'number' &&
                typeof cmd.chapterIndex === 'number' &&
                cmd.chapterIndex >= 0 &&
                typeof cmd.url === 'string'
            );
        case 'RESTORE_PROGRESS':
            return (
                typeof cmd.chapterIndex === 'number' &&
                cmd.chapterIndex >= 0 &&
                typeof cmd.initialProgress === 'number'
            );
        case 'APPLY_PALETTE':
            return typeof cmd.bgHex === 'string' && typeof cmd.fgHex === 'string';
        case 'APPLY_TYPOGRAPHY':
            return typeof cmd.fontSizePx === 'number' && typeof cmd.lineHeight === 'number';
        case 'SET_PAGE_MODE':
            return typeof cmd.mode === 'string' && typeof cmd.animation === 'string';
        case 'UPDATE_GESTURES':
            return !!cmd.tapConfig && typeof cmd.tapConfig === 'object';
        case 'TURN_PAGE':
            return typeof cmd.forward === 'boolean';
        default:
            return true;
    }
}

/**
 * 注册统一入站指令分发器 (Inbound)
 */
export function setupInboundBridge(dispatcher: CommandDispatcher): void {
    commandDispatcher = dispatcher;
    if (isClientReady) {
        while (pendingCommands.length > 0) {
            const cmd = pendingCommands.shift()!;
            try {
                commandDispatcher(cmd);
            } catch (err: any) {
                console.error('[WebReader] Failed to replay pending command:', cmd, err);
                Bridge.reportError(err?.message || String(err), err?.stack);
            }
        }
    }
}

/**
 * 标记阅读器主舞台/DOM 已就绪，并按序回放就绪前缓冲的入站指令
 */
export function markInboundReady(): void {
    isClientReady = true;
    if (!commandDispatcher) return;
    while (pendingCommands.length > 0) {
        const cmd = pendingCommands.shift()!;
        try {
            commandDispatcher(cmd);
        } catch (err: any) {
            console.error('[WebReader] Failed to replay pending command:', cmd, err);
            Bridge.reportError(err?.message || String(err), err?.stack);
        }
    }
}

export function _resetInboundBridgeForTesting(): void {
    commandDispatcher = null;
    isClientReady = false;
    pendingCommands.length = 0;
    if (progressRafId !== null) {
        if (typeof cancelAnimationFrame === 'function') {
            cancelAnimationFrame(progressRafId);
        } else {
            clearTimeout(progressRafId as any);
        }
        progressRafId = null;
    }
    pendingProgressPayload = null;
    lastDispatchedProgress = null;
}

/**
 * 检查当前是否有尚未回放的跨章跳转导航指令 (NAVIGATE_TO 且目标章节不是当前初始章)
 * 注意：RESTORE_PROGRESS 为同章进度定位，绝不能视作跨章导航，首屏必须照常初始化舞台 DOM。
 */
export function hasPendingNavigation(currentChapterIndex?: number): boolean {
    return pendingCommands.some(
        (c) => c.type === 'NAVIGATE_TO' && (currentChapterIndex === undefined || c.chapterIndex !== currentChapterIndex)
    );
}

export function handleReaderCommand(cmdJson: string): void {
    try {
        if (!cmdJson) {
            throw new Error('Reader command payload cannot be empty');
        }
        const cmd = typeof cmdJson === 'string' ? JSON.parse(cmdJson) : cmdJson;
        if (!cmd || typeof cmd.type !== 'string') {
            throw new Error(`Invalid ReaderInboundCommand: missing valid 'type' property: ${JSON.stringify(cmd)}`);
        }
        if (!validateInboundCommand(cmd)) {
            throw new Error(`Invalid ReaderInboundCommand payload: ${JSON.stringify(cmd)}`);
        }

        if (commandDispatcher && isClientReady) {
            commandDispatcher(cmd);
        } else {
            pendingCommands.push(cmd);
        }
    } catch (err: any) {
        console.error('[WebReader] onReaderCommand failed:', err);
        Bridge.reportError(err?.message || String(err), err?.stack);
    }
}

if (typeof window !== 'undefined') {
    window.onReaderCommand = handleReaderCommand;
}
