import { initGestures } from './gestures';
import { stageManager } from './stage';
import { initViewportVars, syncAllThemeToDom } from './theme';
import {
    setupInboundBridge,
    markInboundReady,
    hasPendingNavigation,
    Bridge,
    type ReaderInboundCommand
} from './bridge';
import { readerStore, initReaderState } from './store';
import type { InitialReaderConfig } from './types';

// 1. 初始化视口 CSS 变量与手势监听
initViewportVars();
initGestures();

// 2. 消费宿主内联注入的首屏初始配置并初始化状态机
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

// 3. 统一入站指令分发
function handleReaderCommand(cmd: ReaderInboundCommand): void {
    switch (cmd.type) {
        case 'APPLY_PALETTE':
            readerStore.update('palette', {
                bgHex: cmd.bgHex,
                fgHex: cmd.fgHex,
                imgBrightness: cmd.imgBrightness ?? 1.0,
            });
            break;
        case 'APPLY_TYPOGRAPHY':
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
                divider: cmd.divider,
            });
            break;
        case 'UPDATE_GESTURES':
            readerStore.update('gestures', cmd.tapConfig);
            break;
        case 'SET_PAGE_MODE':
            readerStore.update('layout', {
                mode: cmd.mode === 'paged' ? 'paged' : 'vertical',
                isolated: Boolean(cmd.isolated),
                ...(cmd.animation ? { animation: cmd.animation } : {}),
                ...(typeof cmd.scrollOverlapPx === 'number' ? { scrollOverlapPx: cmd.scrollOverlapPx } : {})
            });
            break;
        case 'NAVIGATE_TO':
            stageManager.loadChapterSpa(
                cmd.url,
                cmd.chapterIndex,
                cmd.direction,
                cmd.toEnd,
                cmd.initialProgress,
                cmd.initialCharOffset,
                cmd.requestId
            ).catch((err: any) => {
                console.error('[WebReader] NAVIGATE_TO failed:', err);
                Bridge.reportError(err?.message || String(err), err?.stack);
                if (cmd.requestId && cmd.requestId > 0) {
                    Bridge.notifyNavAck(cmd.requestId, cmd.chapterIndex, false, err?.message || String(err));
                }
            });
            break;
        case 'RESTORE_PROGRESS':
            stageManager.restoreProgress(
                cmd.initialProgress,
                cmd.initialCharOffset,
                cmd.requestId,
                cmd.chapterIndex
            ).catch((err: any) => {
                console.error('[WebReader] RESTORE_PROGRESS failed:', err);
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
        default: {
            const unknownCmd = cmd as { type?: string };
            throw new Error(`Unsupported ReaderInboundCommand type: ${unknownCmd?.type}`);
        }
    }
}

// 4. 挂载入站网关
setupInboundBridge(handleReaderCommand);

// 5. 挂载首屏或等待 DOM 就绪后激活通信与舞台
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
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bootstrap, { once: true });
} else {
    bootstrap();
}
