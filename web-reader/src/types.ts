/** Kotlin Int.MAX_VALUE 跳转末尾哨兵，与 EpubBridgeProtocol 的 initialCharOffset 契约对齐 */
export const JUMP_TO_END_SENTINEL = 2147483647;

export type PageMode = 'paged' | 'vertical';
export type PageTurnAnimationType = 'slide' | 'cover' | 'fade' | 'none';

export type TapAction = 'prev' | 'next' | 'toggle';

export interface TapConfig {
    tapSidesToTurn: boolean;
    swapTapZones: boolean;
    oneHandedMode: boolean;
    tapZoneLayout: 'left_right' | 'up_down' | 'edge_only' | 'custom';
    customTapGridX1?: number;
    customTapGridX2?: number;
    customTapGridY1?: number;
    customTapGridY2?: number;
    customTapGridActions?: TapAction[];
    doubleTapAction?: 'none' | 'toggle_bookmark' | 'toggle_auto_turn' | 'toggle_theme';
}

/** 主题样式管理的 body 类名集合，章节切换与 DOM 清洗时强制受白名单保护 */
export const THEME_MANAGED_CLASSES: ReadonlySet<string> = new Set([
    'override-font', 'override-layout',
    'filter-colors', 'filter-fonts', 'filter-sizes',
    'filter-margins', 'filter-align', 'filter-decorations'
]);

export interface PaletteState {
    bgHex: string;
    fgHex: string;
    imgBrightness: number;
    isDark?: boolean;
}

export interface CustomFontDto {
    id: string;
    url: string;
    format: string;
    isVariable?: boolean;
    minWeight?: number;
    maxWeight?: number;
    nativeWeight?: number;
}

export interface TypographyState {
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
    customFonts?: CustomFontDto[];
}

export interface LayoutState {
    mode: PageMode;
    animation: PageTurnAnimationType;
    scrollOverlapPx: number;
}

export interface MetadataState {
    totalChapters: number;
    minChapterIndex: number;
    chapterUrls: (string | null)[];
}

export interface ReaderState {
    palette: PaletteState;
    typography: TypographyState;
    layout: LayoutState;
    gestures: TapConfig;
    metadata: MetadataState;
}

export interface InitialReaderConfig {
    chapterIndex: number;
    initialProgress: number;
    initialCharOffset: number;
    bgHex: string;
    fgHex: string;
    fontSizePx: number;
    lineHeightMultiplier: number;
    pageMode: PageMode;
    pageTurnAnimation: PageTurnAnimationType;
    paraSpacingPx: number;
    imgBrightness: number;
    isDark?: boolean;
    fontFamily?: string;
    fontWeight?: number;
    letterSpacingPx?: number;
    wordSpacingPx?: number;
    indentEm?: number;
    textAlign?: string;
    hyphens?: string;
    scrollOverlapPx?: number;
    styleClasses?: string[];
    customFonts?: CustomFontDto[];
    totalChapters?: number;
    minChapterIndex?: number;
    chapterUrls?: (string | null)[];
    tapConfig?: TapConfig;
    requestId?: number;
}
