/**
 * web-reader Layer 4: 舞台排版层专用内部契约与接口
 *
 * 专注于排版执行引擎 (LayoutEngine)、章节条目 (StageEntry) 与舞台排版上下文。
 * 此文件收拢 L4 内部协作契约，避免舞台实现细节下沉泄露至 L0 全局契约。
 */

export interface StageEntry {
    chapterIndex: number;
    section: HTMLElement;
    newBodyClasses: string[];
    url: string;
    styleElements: (HTMLStyleElement | HTMLLinkElement)[];
}

export interface TurnPageContext {
    currentChapterIndex: number;
    minChapterIndex?: number;
    totalChapters: number;
    scrollOverlapPx: number;
    fromX?: number;
}

export interface ScrollStateContext {
    currentChapterIndex: number;
    minChapterIndex?: number;
    onChapterChanged?: (newChapterIndex: number) => void;
    onPreload?: (nextIdx?: number, prevIdx?: number) => void;
}

export interface ScrollProgressInfo {
    percent: number;
    blockIndex: number;
    chapterIndex: number;
    currentPage: number;
    totalPages: number;
}

export interface LayoutEngineCallbacks {
    onProgress: (info: ScrollProgressInfo, immediate?: boolean) => void;
    onBoundary: (direction: 'next' | 'prev') => void;
    onHaptic?: (type: 'boundary' | 'turn') => void;
}

export interface LayoutMountOptions {
}

export interface LayoutEngine {
    setCallbacks?(callbacks: LayoutEngineCallbacks): void;
    mount(entry: StageEntry, options?: LayoutMountOptions): void;
    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress?: number,
        initialBlockIndex?: number,
        targetImagePath?: string
    ): void;
    restoreProgress(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string
    ): void;
    checkScrollState(context: ScrollStateContext): void;
    reportProgress(current: number, max: number, blockIndex?: number, section?: HTMLElement | null, chapterIndex?: number): void;
    turnNextPage(context: TurnPageContext): void;
    turnPrevPage(context: TurnPageContext): void;
    dragFollow?(dx: number): void;
    cancelDrag?(): void;
    springBack?(fromX: number): void;
    scrollToEnd(): void;
    stopScroll?(): void;
}
