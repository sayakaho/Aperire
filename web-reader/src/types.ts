/**
 * web-reader Layer 0: 统一底层基础契约与常量定义
 * 
 * 严格规则：
 * 1. 本文件纯由 TypeScript 类型声明与无副作用常量组成，严禁引入任何业务实现或 DOM 运行时操作。
 * 2. 仅收归被 2 个或以上文件共同引用的公共契约；单文件私有类型必须留在实现文件内部。
 */

// ==========================================
// 1. 核心数值哨兵
// ==========================================

/** Kotlin Int.MAX_VALUE 跳转末尾哨兵，与 EpubBridgeProtocol 的 initialCharOffset 契约对齐 */
export const JUMP_TO_END_SENTINEL = 2147483647;

// ==========================================
// 2. 排版模式与动效枚举
// ==========================================

export type PageMode = 'paged' | 'vertical';
export type PageTurnAnimationType = 'slide' | 'cover' | 'fade' | 'none';

// ==========================================
// 3. 点击热区与手势契约
// ==========================================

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
    pullThresholdDp?: number;
}

// ==========================================
// 4. 样式与主题受管白名单
// ==========================================

/** 主题样式管理的 body 类名集合，章节切换与 DOM 清洗时强制受白名单保护 */
export const THEME_MANAGED_CLASSES: ReadonlySet<string> = new Set([
    'override-font', 'override-layout',
    'filter-colors', 'filter-fonts', 'filter-sizes',
    'filter-margins', 'filter-align', 'filter-decorations',
    'merge-empty-lines', 'chinese-simplified', 'chinese-traditional'
]);

// ==========================================
// 5. 核心响应式状态切片 (ReaderState)
// ==========================================

export interface PaletteState {
    bgHex: string;
    fgHex: string;
    imgBrightness: number;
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
    divider?: string | null;
}

export interface LayoutState {
    mode: PageMode;
    isolated: boolean;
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

// ==========================================
// 5. 排版样式与宿主首屏配置契约
// ==========================================

export interface InitialReaderConfig {
    chapterIndex: number;
    initialProgress: number;
    initialCharOffset: number;
    bgHex: string;
    fgHex: string;
    fontSizeSp: number;
    lineHeightMultiplier: number;
    pageMode: PageMode;
    isolatedChapters: boolean;
    pageTurnAnimation: PageTurnAnimationType;
    paragraphSpacingDp: number;
    imgBrightness: number;
    fontFamily?: string;
    fontWeight?: number;
    letterSpacingPx?: number;
    wordSpacingPx?: number;
    indentEm?: number;
    textAlign?: string;
    hyphens?: string;
    scrollOverlapPx?: number;
    styleClasses?: string[];
    divider?: string | null;
    totalChapters?: number;
    minChapterIndex?: number;
    chapterUrls?: (string | null)[];
    tapConfig?: TapConfig;
    requestId?: number;
}
