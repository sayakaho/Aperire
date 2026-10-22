import type {
    PaletteState,
    TypographyState
} from './types';
import { THEME_MANAGED_CLASSES } from './types';
import { readerStore } from './store';

export function applyPaletteToDom(palette: PaletteState): void {
    const root = document.documentElement;
    root.style.setProperty('--reader-bg', palette.bgHex);
    root.style.setProperty('--reader-fg', palette.fgHex);
    root.style.setProperty('--reader-img-brightness', `${palette.imgBrightness ?? 1.0}`);
}

export function applyTypographyToDom(typography: TypographyState): void {
    updateViewportVars();
    const root = document.documentElement;
    root.style.setProperty('--reader-font-size', `${typography.fontSizePx}px`);
    root.style.setProperty('--reader-line-height', typography.lineHeight.toString());
    root.style.setProperty('--reader-para-spacing', `${typography.paraSpacingPx}px`);

    if (typography.fontFamily) root.style.setProperty('--reader-font-family', typography.fontFamily);
    if (typography.fontWeight !== undefined) root.style.setProperty('--reader-font-weight', `${typography.fontWeight}`);
    if (typography.letterSpacingPx !== undefined) root.style.setProperty('--reader-letter-spacing', `${typography.letterSpacingPx}px`);
    if (typography.wordSpacingPx !== undefined) root.style.setProperty('--reader-word-spacing', `${typography.wordSpacingPx}px`);
    if (typography.indentEm !== undefined) root.style.setProperty('--reader-indent', `${typography.indentEm}em`);
    if (typography.textAlign) root.style.setProperty('--reader-text-align', typography.textAlign);
    if (typography.hyphens) root.style.setProperty('--reader-hyphens', typography.hyphens);

    if (typography.styleClasses) {
        setStyleClasses(typography.styleClasses);
    }
}

export function applyLayoutClassesToDom(isPaged: boolean): void {
    const html = document.documentElement;
    const body = document.body;
    if (isPaged) {
        html.classList.remove('vertical-mode');
        html.classList.add('paged-mode');
        html.style.touchAction = '';
        if (body) {
            body.classList.remove('vertical-mode');
            body.classList.add('paged-mode');
            body.style.touchAction = '';
        }
    } else {
        html.classList.remove('paged-mode');
        html.classList.add('vertical-mode');
        html.style.touchAction = 'pan-y';
        if (body) {
            body.classList.remove('paged-mode');
            body.classList.add('vertical-mode');
            body.style.touchAction = 'pan-y';
        }
    }
}

export function setStyleClasses(classes: string[]): void {
    const body = document.body;
    if (!body || !Array.isArray(classes)) return;
    for (const cls of THEME_MANAGED_CLASSES) {
        body.classList.remove(cls);
    }
    for (let i = 0; i < classes.length; i++) {
        if (classes[i]) body.classList.add(classes[i]);
    }
}

/**
 * 在 DOM 就绪时全量同步当前 Store 的全部主题与布局类名至 DOM
 */
export function syncAllThemeToDom(): void {
    const state = readerStore.getState();
    applyPaletteToDom(state.palette);
    applyTypographyToDom(state.typography);
    applyLayoutClassesToDom(state.layout.mode === 'paged');
}

readerStore.subscribeKey('palette', (curr) => {
    applyPaletteToDom(curr);
});

readerStore.subscribeKey('typography', (curr) => {
    applyTypographyToDom(curr);
});

readerStore.subscribeKey('layout', (curr) => {
    applyLayoutClassesToDom(curr.mode === 'paged');
});

let lastViewportW = 0;
let lastViewportH = 0;

export const updateViewportVars = (): void => {
    const w = window.innerWidth;
    const h = window.innerHeight;
    if (w <= 0 || h <= 0) return;
    if (w === lastViewportW && h === lastViewportH) return;
    lastViewportW = w;
    lastViewportH = h;
    const root = document.documentElement;
    root.style.setProperty('--reader-viewport-height', `${h}px`);
    root.style.setProperty('--reader-viewport-width', `${w}px`);
};

let viewportObserverInitialized = false;

export function initViewportVars(): () => void {
    updateViewportVars();
    if (viewportObserverInitialized) return () => {};
    viewportObserverInitialized = true;

    const handleResize = () => updateViewportVars();
    window.addEventListener('resize', handleResize, { passive: true });
    let observer: ResizeObserver | null = null;
    if (typeof ResizeObserver !== 'undefined') {
        observer = new ResizeObserver(() => {
            updateViewportVars();
        });
        observer.observe(document.documentElement);
    }

    return () => {
        window.removeEventListener('resize', handleResize);
        observer?.disconnect();
        viewportObserverInitialized = false;
    };
}
