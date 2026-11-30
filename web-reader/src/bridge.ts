import type {
    TapAction,
    TapConfig,
    PageMode,
    WritingMode,
    ReadingProgression,
    PageTurnAnimationType,
    PagedColumnMode,
    CustomFontDto
} from './types';

export interface NativeBridge {
    onNativeEvent(type: string, payloadJson: string): void;
}

export interface NormalizedImageRect {
    left: number;
    top: number;
    right: number;
    bottom: number;
}

export interface ReaderOutboundEventMap {
    INIT_READY: Record<string, never>;
    STAGE_READY: { chapterIndex: number; bookUuid?: string };
    NAV_ACK: { requestId: number; chapterIndex: number; success?: boolean; error?: string };
    PROGRESS_CHANGED: {
        epoch: number;
        chapterIndex: number;
        progress: number;
        blockIndex: number;
        currentPage?: number;
        totalPages?: number;
        snippet?: string;
    };
    TAP_CENTER: Record<string, never>;
    TAP_ACTION: { action: TapAction };
    DOUBLE_TAP: Record<string, never>;
    IMAGE_LONG_PRESS: {
        url: string;
        alt?: string;
        width?: number;
        height?: number;
        rect?: NormalizedImageRect;
    };
    PREV_CHAPTER: Record<string, never>;
    NEXT_CHAPTER: Record<string, never>;
    HAPTIC: { type: 'boundary' | 'turn' };
    TEXT_SELECTION_CHANGED: {
        active: boolean;
        isScrolling?: boolean;
        selectedText?: string;
        rect?: {
            left: number;
            top: number;
            right: number;
            bottom: number;
            width: number;
            height: number;
            firstLineTop?: number;
            firstLineBottom?: number;
            lastLineTop?: number;
            lastLineBottom?: number;
        };
        anchor?: {
            blockIndex: number;
            startOffset: number;
            endOffset: number;
            textPrefix?: string;
            textExact: string;
            textSuffix?: string;
        };
    };
    ERROR: { message: string; stack?: string };
}

export type ReaderOutboundType = keyof ReaderOutboundEventMap;

export interface InboundConfigureBookCommand {
    type: 'CONFIGURE_BOOK';
    bookUuid: string;
    totalChapters: number;
    minChapterIndex: number;
    chapterUrls: (string | null)[];
    expandedPreloadWindow?: boolean;
}

export interface InboundSetBookBoundariesCommand {
    type: 'SET_BOOK_BOUNDARIES';
    canPullPrevBook: boolean;
    canPullNextBook: boolean;
}

export interface InboundResetStageCommand {
    type: 'RESET_STAGE';
    preserveCache?: boolean;
}

export interface InboundApplyPaletteCommand {
    type: 'APPLY_PALETTE';
    bgHex: string;
    fgHex: string;
    imgBrightness?: number;
    isDark?: boolean;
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
    textAutospace?: string;
    textSpacingTrim?: string;
    styleClasses?: string[];
    customFonts?: CustomFontDto[];
}

export interface InboundReloadChapterCommand {
    type: 'RELOAD_CHAPTER';
}

export interface InboundApplyCustomCssCommand {
    type: 'APPLY_CUSTOM_CSS';
    cssText: string;
}

export interface InboundUpdateGesturesCommand {
    type: 'UPDATE_GESTURES';
    tapConfig: TapConfig;
}

export interface InboundSetPageModeCommand {
    type: 'SET_PAGE_MODE';
    mode: PageMode;
    writingMode?: WritingMode;
    progression?: ReadingProgression;
    animation: PageTurnAnimationType;
    columnMode?: PagedColumnMode;
    scrollStepFraction?: number;
}

export interface InboundNavigateCommand {
    type: 'NAVIGATE';
    requestId: number;
    chapterIndex: number;
    url?: string;
    direction?: 'next' | 'prev' | 'jump';
    toEnd?: boolean;
    initialProgress?: number;
    initialCharOffset?: number;
    targetImagePath?: string;
}

export interface InboundTurnPageCommand {
    type: 'TURN_PAGE';
    forward: boolean;
}

export interface InboundClearSelectionCommand {
    type: 'CLEAR_SELECTION';
}

export interface InboundSetSearchHighlightsCommand {
    type: 'SET_SEARCH_HIGHLIGHTS';
    query: string;
    activeChapterIndex?: number;
    activeBlockIndex?: number;
    activeOccurrenceInBlock?: number;
    activeOccurrenceInChapter?: number;
}

export interface InboundSetTtsHighlightCommand {
    type: 'SET_TTS_HIGHLIGHT';
    chapterIndex: number;
    blockIndex: number;
    startOffset: number;
    endOffset: number;
    autoScroll?: boolean;
}

export type ReaderInboundCommand =
    | InboundConfigureBookCommand
    | InboundSetBookBoundariesCommand
    | InboundResetStageCommand
    | InboundApplyPaletteCommand
    | InboundApplyTypographyCommand
    | InboundReloadChapterCommand
    | InboundApplyCustomCssCommand
    | InboundSetPageModeCommand
    | InboundUpdateGesturesCommand
    | InboundNavigateCommand
    | InboundTurnPageCommand
    | InboundClearSelectionCommand
    | InboundSetSearchHighlightsCommand
    | InboundSetTtsHighlightCommand;

declare global {
    interface Window {
        ReaderBridge?: NativeBridge;
        onReaderCommand?(cmd: string | ReaderInboundCommand): void;
    }
}

function getBridge(): NativeBridge | null {
    if (typeof window === 'undefined') return null;
    return window.ReaderBridge ?? null;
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
        (a.snippet ?? '') === (b.snippet ?? '') &&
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

    notifyStageReady(chapterIndex: number, bookUuid?: string): void {
        if (!Number.isInteger(chapterIndex) || chapterIndex < 0) return;
        this.sendEvent('STAGE_READY', {
            chapterIndex,
            ...(bookUuid ? { bookUuid } : {})
        });
    },

    notifyNavAck(requestId: number, chapterIndex: number, success = true, error?: string): void {
        if (!requestId || requestId <= 0) return;
        this.sendEvent('NAV_ACK', { requestId, chapterIndex, success, error });
    },

    onTapCenter(): void {
        this.sendEvent('TAP_CENTER');
    },

    onTapAction(action: TapAction): void {
        this.sendEvent('TAP_ACTION', { action });
    },

    onDoubleTap(): void {
        this.sendEvent('DOUBLE_TAP');
    },

    onImageLongPress(
        url: string,
        alt?: string,
        width?: number,
        height?: number,
        rect?: NormalizedImageRect
    ): void {
        if (!url || typeof url !== 'string') return;
        this.sendEvent('IMAGE_LONG_PRESS', {
            url,
            alt: alt || undefined,
            width: width && width > 0 ? Math.round(width) : undefined,
            height: height && height > 0 ? Math.round(height) : undefined,
            rect: rect && rect.right > rect.left && rect.bottom > rect.top ? rect : undefined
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
        epoch: number = 0,
        snippet?: string
    ): void {
        if (!Number.isFinite(percent)) {
            console.warn(`Bridge.onProgressUpdate: Non-finite progress percentage: ${percent}`);
            return;
        }
        if (chapterIndex === undefined || !Number.isInteger(chapterIndex) || chapterIndex < 0) {
            console.warn(`Bridge.onProgressUpdate: Dropped invalid progress update with chapterIndex: ${chapterIndex}`);
            return;
        }
        const normalizedSnippet = snippet?.trim();
        const payload: ReaderOutboundEventMap['PROGRESS_CHANGED'] = {
            epoch,
            chapterIndex,
            progress: percent,
            blockIndex: Math.round(blockIndex),
            ...(currentPage !== undefined ? { currentPage: Math.round(currentPage) } : {}),
            ...(totalPages !== undefined ? { totalPages: Math.max(1, Math.round(totalPages)) } : {}),
            ...(normalizedSnippet ? { snippet: normalizedSnippet } : {})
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
    }
};

export type CommandDispatcher = (cmd: ReaderInboundCommand) => void;

let commandDispatcher: CommandDispatcher | null = null;
let isClientReady = false;
let isReplaying = false;
const pendingCommands: ReaderInboundCommand[] = [];

function drainPendingCommands(): void {
    if (isReplaying || !isClientReady || !commandDispatcher) return;
    isReplaying = true;
    try {
        while (pendingCommands.length > 0) {
            const cmd = pendingCommands.shift()!;
            try {
                commandDispatcher(cmd);
            } catch (err: any) {
                console.error('[WebReader] Failed to replay pending command:', cmd, err);
                Bridge.reportError(err?.message || String(err), err?.stack);
            }
        }
    } finally {
        isReplaying = false;
    }
}

export function validateInboundCommand(cmd: any): boolean {
    if (!cmd || typeof cmd !== 'object' || typeof cmd.type !== 'string') return false;
    switch (cmd.type) {
        case 'CONFIGURE_BOOK':
            return (
                typeof cmd.bookUuid === 'string' &&
                typeof cmd.totalChapters === 'number' &&
                typeof cmd.minChapterIndex === 'number' &&
                Array.isArray(cmd.chapterUrls)
            );
        case 'SET_BOOK_BOUNDARIES':
            return (
                typeof cmd.canPullPrevBook === 'boolean' &&
                typeof cmd.canPullNextBook === 'boolean'
            );
        case 'RESET_STAGE':
            return true;
        case 'NAVIGATE':
            return (
                typeof cmd.requestId === 'number' &&
                typeof cmd.chapterIndex === 'number' &&
                cmd.chapterIndex >= 0
            );
        case 'APPLY_PALETTE':
            return typeof cmd.bgHex === 'string' && typeof cmd.fgHex === 'string';
        case 'APPLY_TYPOGRAPHY':
            return typeof cmd.fontSizePx === 'number' && typeof cmd.lineHeight === 'number';
        case 'RELOAD_CHAPTER':
            return true;
        case 'APPLY_CUSTOM_CSS':
            return typeof cmd.cssText === 'string';
        case 'SET_PAGE_MODE':
            return typeof cmd.mode === 'string' && typeof cmd.animation === 'string';
        case 'UPDATE_GESTURES':
            return !!cmd.tapConfig && typeof cmd.tapConfig === 'object';
        case 'TURN_PAGE':
            return typeof cmd.forward === 'boolean';
        case 'CLEAR_SELECTION':
            return true;
        case 'SET_SEARCH_HIGHLIGHTS':
            return typeof cmd.query === 'string';
        case 'SET_TTS_HIGHLIGHT':
            return (
                typeof cmd.chapterIndex === 'number' &&
                typeof cmd.blockIndex === 'number' &&
                typeof cmd.startOffset === 'number' &&
                typeof cmd.endOffset === 'number'
            );
        default:
            return false;
    }
}

export function setupInboundBridge(dispatcher: CommandDispatcher): void {
    commandDispatcher = dispatcher;
    drainPendingCommands();
}

export function markInboundReady(): void {
    isClientReady = true;
    drainPendingCommands();
}

export function _resetInboundBridgeForTesting(): void {
    commandDispatcher = null;
    isClientReady = false;
    isReplaying = false;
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

export function handleReaderCommand(cmd: string | ReaderInboundCommand): void {
    try {
        if (!cmd) {
            throw new Error('Reader command payload cannot be empty');
        }
        const parsedCmd = typeof cmd === 'string' ? JSON.parse(cmd) : cmd;
        if (!parsedCmd || typeof parsedCmd.type !== 'string') {
            throw new Error(`Invalid ReaderInboundCommand: missing valid 'type' property: ${JSON.stringify(parsedCmd)}`);
        }
        if (!validateInboundCommand(parsedCmd)) {
            throw new Error(`Invalid ReaderInboundCommand payload: ${JSON.stringify(parsedCmd)}`);
        }

        if (commandDispatcher && isClientReady && !isReplaying && pendingCommands.length === 0) {
            commandDispatcher(parsedCmd);
        } else {
            pendingCommands.push(parsedCmd);
            drainPendingCommands();
        }
    } catch (err: any) {
        console.error('[WebReader] onReaderCommand failed:', err);
        Bridge.reportError(err?.message || String(err), err?.stack);
    }
}

if (typeof window !== 'undefined') {
    window.onReaderCommand = handleReaderCommand;
}
