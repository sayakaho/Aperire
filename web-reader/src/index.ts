import { initGestures } from './gestures';
import { initSelection, clearSelection } from './selection';
import { stageManager } from './stage';
import { applyHighlights, pulseHighlight } from './stage/highlight';
import { initViewportVars, syncAllThemeToDom, applyCustomCssToDom } from './theme';
import {
    setupInboundBridge,
    markInboundReady,
    hasPendingNavigation,
    Bridge,
    type ReaderInboundCommand
} from './bridge';
import { readerStore, initReaderState } from './store';
import type { InitialReaderConfig } from './types';

initViewportVars();
initGestures();
initSelection();

function consumeInitialConfig(): InitialReaderConfig | null {
    const cfg = window.__INITIAL_CONFIG__;
    if (cfg) {
        delete window.__INITIAL_CONFIG__;
        return cfg;
    }
    return null;
}

const initialConfig = consumeInitialConfig();
if (initialConfig) {
    initReaderState(initialConfig);
}

function handleReaderCommand(cmd: ReaderInboundCommand): void {
    switch (cmd.type) {
        case 'APPLY_PALETTE':
            readerStore.update('palette', {
                bgHex: cmd.bgHex,
                fgHex: cmd.fgHex,
                imgBrightness: cmd.imgBrightness ?? 1.0,
                isDark: cmd.isDark ?? false,
            });
            break;
        case 'APPLY_TYPOGRAPHY': {
            const anchorBlockIndex = stageManager.isStageInitialized()
                ? stageManager.getVisibleBlockIndex()
                : 0;
            readerStore.update('typography', {
                fontSizePx: cmd.fontSizePx,
                lineHeight: cmd.lineHeight,
                paraSpacingPx: cmd.paraSpacingPx,
                fontFamily: cmd.fontFamily,
                fontWeight: cmd.fontWeight,
                letterSpacingPx: cmd.letterSpacingPx,
                wordSpacingPx: cmd.wordSpacingPx,
                indentEm: cmd.indentEm,
                textAlign: cmd.textAlign,
                hyphens: cmd.hyphens,
                styleClasses: cmd.styleClasses,
                customFonts: cmd.customFonts,
            });
            if (stageManager.isStageInitialized() && anchorBlockIndex >= 0) {
                const reanchor = () => {
                    stageManager.scrollToBlock(anchorBlockIndex);
                };
                if (typeof document !== 'undefined' && document.fonts && document.fonts.ready) {
                    document.fonts.ready.then(() => {
                        requestAnimationFrame(reanchor);
                    }).catch(() => {
                        requestAnimationFrame(reanchor);
                    });
                } else {
                    requestAnimationFrame(reanchor);
                }
            }
            break;
        }
        case 'APPLY_CUSTOM_CSS': {
            const anchorBlockIndex = stageManager.isStageInitialized()
                ? stageManager.getVisibleBlockIndex()
                : 0;
            applyCustomCssToDom(cmd.cssText);
            if (stageManager.isStageInitialized() && anchorBlockIndex >= 0) {
                stageManager.pagedLayout.markDirty();
                stageManager.scrollLayout.markDirty();
                requestAnimationFrame(() => {
                    stageManager.scrollToBlock(anchorBlockIndex);
                });
            }
            break;
        }
        case 'UPDATE_GESTURES':
            readerStore.update('gestures', cmd.tapConfig);
            break;
        case 'SET_PAGE_MODE':
            readerStore.update('layout', {
                mode: cmd.mode === 'paged' ? 'paged' : 'vertical',
                ...(cmd.animation ? { animation: cmd.animation } : {}),
                ...(typeof cmd.scrollOverlapPx === 'number' ? { scrollOverlapPx: cmd.scrollOverlapPx } : {})
            });
            break;
        case 'NAVIGATE':
            stageManager.navigate({
                requestId: cmd.requestId,
                chapterIndex: cmd.chapterIndex,
                url: cmd.url,
                direction: cmd.direction,
                toEnd: cmd.toEnd,
                initialProgress: cmd.initialProgress,
                initialCharOffset: cmd.initialCharOffset,
                targetImagePath: cmd.targetImagePath
            }).catch((err: any) => {
                console.error('[WebReader] NAVIGATE failed:', err);
                Bridge.reportError(err?.message || String(err), err?.stack);
                if (cmd.requestId && cmd.requestId > 0) {
                    Bridge.notifyNavAck(cmd.requestId, cmd.chapterIndex, false, err?.message || String(err));
                }
            });
            break;
        case 'TURN_PAGE':
            if (cmd.forward) {
                stageManager.turnNextPage();
            } else {
                stageManager.turnPrevPage();
            }
            break;
        case 'CLEAR_SELECTION':
            clearSelection();
            break;
        case 'APPLY_HIGHLIGHTS':
            applyHighlights(cmd.chapterIndex, cmd.highlights);
            break;
        case 'PULSE_HIGHLIGHT':
            pulseHighlight(cmd.highlightId);
            break;
        default: {
            const unknownCmd = cmd as { type?: string };
            throw new Error(`Unsupported ReaderInboundCommand type: ${unknownCmd?.type}`);
        }
    }
}

setupInboundBridge(handleReaderCommand);

function bootstrap(): void {
    syncAllThemeToDom();

    if (initialConfig && !hasPendingNavigation(initialConfig.chapterIndex)) {
        stageManager.initFirstChapter(
            initialConfig.chapterIndex,
            initialConfig.initialProgress,
            initialConfig.initialCharOffset,
            initialConfig.requestId
        );
    }
    markInboundReady();
    Bridge.notifyInitReady();
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bootstrap, { once: true });
} else {
    bootstrap();
}
