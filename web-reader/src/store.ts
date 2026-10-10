import type { ReaderState, MetadataState, PageTurnAnimationType, InitialReaderConfig, TapConfig, TapAction } from './types';

const DEFAULT_TAP_CONFIG: Readonly<TapConfig> = Object.freeze({
    tapSidesToTurn: true,
    swapTapZones: false,
    oneHandedMode: false,
    tapZoneLayout: 'left_right',
    customTapGridX1: 0.33,
    customTapGridX2: 0.67,
    customTapGridY1: 0.33,
    customTapGridY2: 0.67,
    customTapGridActions: [
        'prev', 'prev', 'next',
        'prev', 'toggle', 'next',
        'prev', 'next', 'next'
    ] as TapAction[],
    pullThresholdDp: 72
});

export const DEFAULT_READER_STATE: Readonly<ReaderState> = Object.freeze({
    palette: Object.freeze({
        bgHex: '#ffffff',
        fgHex: '#000000',
        imgBrightness: 1.0,
    }),
    typography: Object.freeze({
        fontSizePx: 18,
        lineHeight: 1.6,
        paraSpacingPx: 12,
        styleClasses: [],
        divider: null,
    }),
    layout: Object.freeze({
        mode: 'paged',
        isolated: false,
        animation: 'slide',
        scrollOverlapPx: 40,
    }),
    gestures: DEFAULT_TAP_CONFIG,
    metadata: Object.freeze({
        totalChapters: 0,
        minChapterIndex: 0,
        chapterUrls: [],
    }),
});

function shallowEqual<T extends Record<string, any>>(a: T, b: T): boolean {
    if (a === b) return true;
    if (!a || !b) return false;
    const keysA = Object.keys(a);
    const keysB = Object.keys(b);
    if (keysA.length !== keysB.length) return false;
    for (let i = 0; i < keysA.length; i++) {
        const key = keysA[i];
        if (a[key] !== b[key]) {
            if (Array.isArray(a[key]) && Array.isArray(b[key])) {
                if (a[key].length !== b[key].length) return false;
                for (let j = 0; j < a[key].length; j++) {
                    if (a[key][j] !== b[key][j]) return false;
                }
            } else {
                return false;
            }
        }
    }
    return true;
}

export type StateListener = (state: ReaderState, prev: ReaderState) => void;
export type SliceListener<K extends keyof ReaderState> = (curr: ReaderState[K], prev: ReaderState[K]) => void;

/**
 * 单一、轻量、不可变的响应式配置与内核状态容器
 */
export class ConfigStore {
    private state: ReaderState;
    private listeners = new Set<StateListener>();
    private keyListeners = new Map<keyof ReaderState, Set<SliceListener<any>>>();

    constructor(initial: ReaderState = DEFAULT_READER_STATE) {
        this.state = {
            palette: { ...initial.palette },
            typography: { ...initial.typography, styleClasses: [...(initial.typography.styleClasses || [])] },
            layout: { ...initial.layout },
            gestures: { ...initial.gestures },
            metadata: { ...initial.metadata, chapterUrls: [...initial.metadata.chapterUrls] },
        };
    }

    getState(): Readonly<ReaderState> {
        return this.state;
    }

    update<K extends keyof ReaderState>(key: K, partial: Partial<ReaderState[K]>): void {
        const prevSlice = this.state[key];
        const nextSlice = { ...prevSlice, ...partial };
        if (shallowEqual(prevSlice, nextSlice)) {
            return;
        }

        const prevState = this.state;
        this.state = {
            ...prevState,
            [key]: nextSlice,
        };

        const keySet = this.keyListeners.get(key);
        if (keySet) {
            for (const listener of keySet) {
                listener(nextSlice, prevSlice);
            }
        }

        for (const listener of this.listeners) {
            listener(this.state, prevState);
        }
    }

    setSlice<K extends keyof ReaderState>(key: K, slice: ReaderState[K]): void {
        const prevSlice = this.state[key];
        if (shallowEqual(prevSlice, slice)) {
            return;
        }

        const prevState = this.state;
        this.state = {
            ...prevState,
            [key]: { ...slice },
        };

        const keySet = this.keyListeners.get(key);
        if (keySet) {
            for (const listener of keySet) {
                listener(this.state[key], prevSlice);
            }
        }

        for (const listener of this.listeners) {
            listener(this.state, prevState);
        }
    }

    subscribe(listener: StateListener): () => void {
        this.listeners.add(listener);
        return () => {
            this.listeners.delete(listener);
        };
    }

    subscribeKey<K extends keyof ReaderState>(key: K, listener: SliceListener<K>): () => void {
        let set = this.keyListeners.get(key);
        if (!set) {
            set = new Set();
            this.keyListeners.set(key, set);
        }
        set.add(listener);
        return () => {
            set?.delete(listener);
        };
    }

    reset(initial: ReaderState = DEFAULT_READER_STATE): void {
        const prevState = this.state;
        this.state = {
            palette: { ...initial.palette },
            typography: { ...initial.typography, styleClasses: [...(initial.typography.styleClasses || [])] },
            layout: { ...initial.layout },
            gestures: { ...initial.gestures },
            metadata: { ...initial.metadata, chapterUrls: [...initial.metadata.chapterUrls] },
        };
        for (const [key, keySet] of this.keyListeners) {
            for (const listener of keySet) {
                listener(this.state[key], prevState[key]);
            }
        }
        for (const listener of this.listeners) {
            listener(this.state, prevState);
        }
    }
}

export const readerStore = new ConfigStore();

export function getMetadata(): Readonly<MetadataState> {
    return readerStore.getState().metadata;
}

export function setMetadata(metadata: Partial<MetadataState>): void {
    readerStore.update('metadata', metadata);
}

export function isPaged(): boolean {
    return readerStore.getState().layout.mode === 'paged';
}

export function isIsolatedChapters(): boolean {
    return readerStore.getState().layout.isolated;
}

export function getPageTurnAnimation(): PageTurnAnimationType {
    return readerStore.getState().layout.animation;
}

export function getScrollOverlapPx(): number {
    return readerStore.getState().layout.scrollOverlapPx;
}

export function initReaderState(cfg: InitialReaderConfig): void {
    if (typeof cfg.totalChapters === 'number' && typeof cfg.minChapterIndex === 'number') {
        readerStore.update('metadata', {
            totalChapters: cfg.totalChapters,
            minChapterIndex: cfg.minChapterIndex,
            chapterUrls: cfg.chapterUrls ?? [],
        });
    }
    readerStore.update('layout', {
        mode: cfg.pageMode,
        isolated: cfg.isolatedChapters,
        animation: cfg.pageTurnAnimation,
        scrollOverlapPx: typeof cfg.scrollOverlapPx === 'number' ? cfg.scrollOverlapPx : 40,
    });
    if (cfg.tapConfig) {
        readerStore.update('gestures', cfg.tapConfig);
    }
    readerStore.update('palette', {
        bgHex: cfg.bgHex,
        fgHex: cfg.fgHex,
        imgBrightness: cfg.imgBrightness ?? 1.0,
    });
    readerStore.update('typography', {
        fontSizePx: cfg.fontSizeSp,
        lineHeight: cfg.lineHeightMultiplier,
        paraSpacingPx: cfg.paragraphSpacingDp,
        fontFamily: cfg.fontFamily,
        fontWeight: cfg.fontWeight,
        letterSpacingPx: cfg.letterSpacingPx,
        wordSpacingPx: cfg.wordSpacingPx,
        indentEm: cfg.indentEm,
        textAlign: cfg.textAlign,
        hyphens: cfg.hyphens,
        styleClasses: cfg.styleClasses,
        divider: cfg.divider,
    });
}
