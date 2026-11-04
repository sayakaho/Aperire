import type { TapAction, TapConfig } from './types';
import { Bridge } from './bridge';
import { readerStore, getMetadata, isPaged } from './store';
import { getScrollY, getViewportWidth, getViewportHeight } from './utils';
import { stageManager } from './stage';
import { isSelectionActive, clearSelection } from './selection';

function isInteractiveElement(target: EventTarget | null): boolean {
    if (!target || !(target instanceof Element)) return false;
    return Boolean(target.closest('a, button, [role="button"], input, select, textarea'));
}

export interface ImageTargetInfo {
    url: string;
    alt?: string;
    width?: number;
    height?: number;
}

export function findImageTargetAtPoint(clientX: number, clientY: number): ImageTargetInfo | null {
    if (typeof document === 'undefined' || typeof document.elementFromPoint !== 'function') return null;
    const el = document.elementFromPoint(clientX, clientY);
    if (!el || !(el instanceof Element)) return null;

    const imgEl = el.closest('img');
    if (imgEl instanceof HTMLImageElement) {
        const src = imgEl.currentSrc || imgEl.src;
        if (!src) return null;
        const rect = imgEl.getBoundingClientRect();
        const displayW = rect.width;
        const displayH = rect.height;
        const naturalW = imgEl.naturalWidth || displayW;
        const naturalH = imgEl.naturalHeight || displayH;
        if (
            displayW < 16 || displayH < 16 ||
            (displayW < 48 && displayH < 48) ||
            (naturalW > 0 && naturalH > 0 && naturalW < 48 && naturalH < 48)
        ) {
            return null;
        }
        return {
            url: src,
            alt: imgEl.alt || undefined,
            width: naturalW || displayW,
            height: naturalH || displayH,
        };
    }

    const svgImg = el.closest('image');
    if (svgImg instanceof SVGImageElement) {
        const rawHref = svgImg.getAttribute('href') || svgImg.getAttribute('xlink:href');
        if (!rawHref) return null;
        const rect = svgImg.getBoundingClientRect();
        if (rect.width < 16 || rect.height < 16 || (rect.width < 48 && rect.height < 48)) {
            return null;
        }
        let resolvedUrl = rawHref;
        try {
            resolvedUrl = new URL(rawHref, document.baseURI).href;
        } catch {
            resolvedUrl = rawHref;
        }
        return {
            url: resolvedUrl,
            width: rect.width,
            height: rect.height,
        };
    }

    return null;
}

export function resolveTapAction(fractionX: number, fractionY: number, config: TapConfig): TapAction {
    if (!config.tapSidesToTurn) {
        return 'toggle';
    }

    const fx = Math.max(0, Math.min(1, fractionX));
    const fy = Math.max(0, Math.min(1, fractionY));

    let baseAction: TapAction = 'toggle';

    switch (config.tapZoneLayout) {
        case 'left_right':
            if (fx < 0.30) {
                baseAction = 'prev';
            } else if (fx > 0.70) {
                baseAction = 'next';
            } else {
                baseAction = 'toggle';
            }
            break;
        case 'up_down':
            if (fy < 0.30) {
                baseAction = 'prev';
            } else if (fy > 0.70) {
                baseAction = 'next';
            } else {
                baseAction = 'toggle';
            }
            break;
        case 'edge_only':
            if (fx < 0.15) {
                baseAction = 'prev';
            } else if (fx > 0.85) {
                baseAction = 'next';
            } else {
                baseAction = 'toggle';
            }
            break;
        case 'custom': {
            const x1 = config.customTapGridX1 ?? 0.33;
            const x2 = config.customTapGridX2 ?? 0.67;
            const y1 = config.customTapGridY1 ?? 0.33;
            const y2 = config.customTapGridY2 ?? 0.67;
            const col = fx < x1 ? 0 : (fx < x2 ? 1 : 2);
            const row = fy < y1 ? 0 : (fy < y2 ? 1 : 2);
            const index = row * 3 + col;
            baseAction = config.customTapGridActions?.[index] ?? 'toggle';
            break;
        }
        default:
            baseAction = 'toggle';
    }

    if (baseAction === 'toggle') {
        return 'toggle';
    }

    if (config.oneHandedMode) {
        return 'next';
    }

    if (config.swapTapZones) {
        return baseAction === 'prev' ? 'next' : 'prev';
    }

    return baseAction;
}

function handleTap(fractionX: number, fractionY: number): void {
    const action = resolveTapAction(fractionX, fractionY, readerStore.getState().gestures);
    if (action === 'toggle') {
        Bridge.onTapCenter();
        return;
    }
    if (action === 'prev') {
        stageManager.turnPrevPage();
    } else if (action === 'next') {
        stageManager.turnNextPage();
    }
}

export type GestureMode = 'undecided' | 'boundary' | 'drag';

export interface TouchState {
    identifier: number;
    startX: number;
    startY: number;
    lastX: number;
    lastY: number;
    startTime: number;
    startScrollX: number;
    startScrollY: number;
    gestureMode: GestureMode;
    consumed: boolean;
}

function createTouchState(touch: Touch): TouchState {
    return {
        identifier: touch.identifier,
        startX: touch.clientX,
        startY: touch.clientY,
        lastX: touch.clientX,
        lastY: touch.clientY,
        startTime: performance.now(),
        startScrollX: stageManager.pagedLayout.getCurrentOffsetX(),
        startScrollY: getScrollY(),
        gestureMode: 'undecided',
        consumed: false,
    };
}

function handlePagedMove(
    state: TouchState,
    dx: number,
    absDx: number,
    absDy: number
): void {
    if (isSelectionActive()) {
        return;
    }

    state.lastX = state.startX + dx;

    if (state.gestureMode === 'undecided') {
        if (absDx < 10 || absDx <= absDy) return;

        // 从 PagedLayout 纯内存度量缓存直接读取，零 DOM 查询，彻底杜绝 touchmove 关键路径上的强制同步重排
        const metrics = stageManager.pagedLayout.getMetrics();
        const maxScroll = metrics.maxScroll;
        const currentChapterIdx = stageManager.getCurrentChapterIndex();
        const { totalChapters, minChapterIndex } = getMetadata();

        const isAtLeftBoundary = state.startScrollX <= 5;
        const isAtRightBoundary = state.startScrollX >= maxScroll - 5;

        const isBoundaryPullRight = isAtLeftBoundary && dx > 0 && currentChapterIdx > 0;
        const isBoundaryPullLeft = isAtRightBoundary && dx < 0 && (totalChapters === 0 || currentChapterIdx < totalChapters - 1);

        if (isBoundaryPullRight || isBoundaryPullLeft) {
            state.gestureMode = 'boundary';
            stageManager.cancelDrag();
            return;
        }
        state.gestureMode = 'drag';
    }

    if (state.gestureMode === 'drag') {
        stageManager.dragFollow(dx);
    }
}

export const DOUBLE_TAP_TIMEOUT_MS = 280;
export const DOUBLE_TAP_DISTANCE_THRESHOLD_PX = 36;

let singleTapTimer: ReturnType<typeof setTimeout> | null = null;
let lastTapTimestamp = 0;
let lastTapX = 0;
let lastTapY = 0;

export function clearPendingSingleTap(): void {
    if (singleTapTimer !== null) {
        clearTimeout(singleTapTimer);
        singleTapTimer = null;
    }
}

export function resetDoubleTapState(): void {
    clearPendingSingleTap();
    lastTapTimestamp = 0;
    lastTapX = 0;
    lastTapY = 0;
}

function tryDispatchTap(
    clientX: number,
    clientY: number,
    dx: number,
    dy: number,
    duration: number
): boolean {
    if (duration < 350 && Math.abs(dx) < 15 && Math.abs(dy) < 15) {
        if (isSelectionActive()) {
            clearSelection();
            resetDoubleTapState();
            return true;
        }

        const hitEl = document.elementFromPoint(clientX, clientY);
        const highlightEl = hitEl?.closest<HTMLElement>('.mr-highlight');
        if (highlightEl && highlightEl.dataset.highlightId) {
            resetDoubleTapState();
            const rect = highlightEl.getBoundingClientRect();
            const dpr = (typeof window !== 'undefined' && window.devicePixelRatio) ? window.devicePixelRatio : 1;
            const highlightId = parseInt(highlightEl.dataset.highlightId, 10);
            if (!isNaN(highlightId)) {
                Bridge.sendEvent('HIGHLIGHT_CLICKED', {
                    highlightId,
                    colorHex: highlightEl.dataset.color || '#FFE082',
                    style: highlightEl.dataset.style || 'MARKER',
                    rect: {
                        left: rect.left * dpr,
                        top: rect.top * dpr,
                        right: rect.right * dpr,
                        bottom: rect.bottom * dpr,
                        width: rect.width * dpr,
                        height: rect.height * dpr,
                        firstLineTop: rect.top * dpr,
                        firstLineBottom: rect.bottom * dpr,
                        lastLineTop: rect.bottom * dpr,
                        lastLineBottom: rect.bottom * dpr
                    }
                });
                return true;
            }
        }

        if (isInteractiveElement(hitEl)) {
            resetDoubleTapState();
            return true;
        }
        const vw = getViewportWidth();
        const vh = getViewportHeight();
        const fractionX = vw > 0 ? (clientX / vw) : 0.5;
        const fractionY = vh > 0 ? (clientY / vh) : 0.5;

        const gesturesConfig = readerStore.getState().gestures;
        const doubleTapAction = gesturesConfig.doubleTapAction;
        const isDoubleTapEnabled = Boolean(doubleTapAction && doubleTapAction !== 'none');

        if (!isDoubleTapEnabled) {
            // 零延迟不变式：未启用双击手势时立即执行单击，绝不引入额外延迟
            resetDoubleTapState();
            handleTap(fractionX, fractionY);
            return true;
        }

        const now = performance.now();
        const timeDiff = now - lastTapTimestamp;
        const dist = Math.hypot(clientX - lastTapX, clientY - lastTapY);

        if (timeDiff < DOUBLE_TAP_TIMEOUT_MS && dist < DOUBLE_TAP_DISTANCE_THRESHOLD_PX && singleTapTimer !== null) {
            // 命中双击！取消待发的第一次单击并重置状态，派发 DOUBLE_TAP
            resetDoubleTapState();
            Bridge.onDoubleTap();
            return true;
        }

        // 判定为潜在的第一击：清空旧任务，记录锚点并启动消歧窗口
        clearPendingSingleTap();
        lastTapTimestamp = now;
        lastTapX = clientX;
        lastTapY = clientY;

        singleTapTimer = setTimeout(() => {
            singleTapTimer = null;
            lastTapTimestamp = 0;
            handleTap(fractionX, fractionY);
        }, DOUBLE_TAP_TIMEOUT_MS);

        return true;
    }
    return false;
}

function handlePagedEnd(
    state: TouchState,
    clientX: number,
    clientY: number,
    dx: number,
    dy: number,
    duration: number
): void {
    if (state.consumed) {
        if (state.gestureMode === 'drag') {
            stageManager.cancelDrag();
            state.gestureMode = 'undecided';
        }
        return;
    }

    if (state.gestureMode === 'boundary') {
        return;
    }

    if (state.gestureMode === 'drag') {
        stageManager.handleDragEnd(dx, duration);
        return;
    }

    if (state.gestureMode === 'undecided') {
        tryDispatchTap(clientX, clientY, dx, dy, duration);
    }
}

function handleVerticalEnd(
    state: TouchState,
    clientX: number,
    clientY: number,
    dx: number,
    dy: number,
    duration: number
): void {
    if (state.consumed) {
        return;
    }
    tryDispatchTap(clientX, clientY, dx, dy, duration);
}

export function initGestures(): void {
    let touchState: TouchState | null = null;
    let holdTimer: ReturnType<typeof setTimeout> | null = null;
    let imageLongPressTimer: ReturnType<typeof setTimeout> | null = null;
    let didHoldBrake = false;
    let isMultiTouchLocked = false;

    document.addEventListener('contextmenu', (e) => {
        e.preventDefault();
    });

    const resetMultiTouchDefense = () => {
        resetDoubleTapState();
        if (holdTimer !== null) {
            clearTimeout(holdTimer);
            holdTimer = null;
        }
        if (imageLongPressTimer !== null) {
            clearTimeout(imageLongPressTimer);
            imageLongPressTimer = null;
        }
        if (touchState) {
            if (touchState.gestureMode === 'drag') {
                stageManager.cancelDrag();
            }
            touchState = null;
        }
    };

    document.addEventListener('touchstart', (e) => {
        didHoldBrake = false;
        if (holdTimer !== null) {
            clearTimeout(holdTimer);
            holdTimer = null;
        }
        if (imageLongPressTimer !== null) {
            clearTimeout(imageLongPressTimer);
            imageLongPressTimer = null;
        }

        // 检测到多指操作立即进入多指闭锁状态并重置手势，防止双指缩放被误判为翻页或阻尼拉动
        if (e.touches.length > 1) {
            isMultiTouchLocked = true;
            resetMultiTouchDefense();
            return;
        }

        // 若前序多指尚未完全离屏（touches 仍有残留手指），拒绝接受新的单指手势
        if (isMultiTouchLocked) {
            return;
        }

        if (touchState === null && e.touches.length === 1) {
            const touch = e.touches[0];
            touchState = createTouchState(touch);
            const clientX = touch.clientX;
            const clientY = touch.clientY;

            if (!isPaged()) {
                holdTimer = setTimeout(() => {
                    didHoldBrake = true;
                    stageManager.stopScroll();
                }, 180);
            }

            // 长按图片探测完全移出 touchstart 首帧关键路径，仅在 500ms 计时器到期确认长按时才按需计算
            imageLongPressTimer = setTimeout(() => {
                imageLongPressTimer = null;
                if (!touchState || touchState.consumed) return;
                const imgTarget = findImageTargetAtPoint(clientX, clientY);
                if (imgTarget) {
                    resetDoubleTapState();
                    touchState.consumed = true;
                    if (touchState.gestureMode === 'drag') {
                        stageManager.cancelDrag();
                        touchState.gestureMode = 'undecided';
                    }
                    Bridge.onHaptic('boundary');
                    Bridge.onImageLongPress(imgTarget.url, imgTarget.alt, imgTarget.width, imgTarget.height);
                }
            }, 500);
        }
    }, { passive: true });

    // 全局通用被动 touchmove 监听器：零阻塞滚动线程，专用于取消定时器与停止垂直惯性
    document.addEventListener('touchmove', (e) => {
        if (e.touches.length > 1) {
            isMultiTouchLocked = true;
            resetMultiTouchDefense();
            return;
        }
        if (isMultiTouchLocked || !touchState || touchState.consumed) return;

        let targetTouch: Touch | null = null;
        for (let i = 0; i < e.touches.length; i++) {
            if (e.touches[i].identifier === touchState.identifier) {
                targetTouch = e.touches[i];
                break;
            }
        }
        if (!targetTouch) return;

        const currentX = targetTouch.clientX;
        const dx = currentX - touchState.startX;
        const absDx = Math.abs(dx);
        const absDy = Math.abs(targetTouch.clientY - touchState.startY);

        if (absDx > 10 || absDy > 10) {
            resetDoubleTapState();
            if (imageLongPressTimer !== null) {
                clearTimeout(imageLongPressTimer);
                imageLongPressTimer = null;
            }
        }

        if (!isPaged() && (absDx > 10 || absDy > 10)) {
            if (holdTimer !== null) {
                clearTimeout(holdTimer);
                holdTimer = null;
            }
            stageManager.stopScroll();
        }
    }, { passive: true });

    // 水平分页模式专用的非被动 touchmove 监听器：垂直模式下完全不挂载，彻底释放硬件滚动合成器
    const onPagedTouchMove = (e: TouchEvent) => {
        if (!isPaged() || isMultiTouchLocked || !touchState || touchState.consumed) return;
        if (e.touches.length > 1) {
            isMultiTouchLocked = true;
            resetMultiTouchDefense();
            return;
        }

        let targetTouch: Touch | null = null;
        for (let i = 0; i < e.touches.length; i++) {
            if (e.touches[i].identifier === touchState.identifier) {
                targetTouch = e.touches[i];
                break;
            }
        }
        if (!targetTouch) return;

        const currentX = targetTouch.clientX;
        const dx = currentX - touchState.startX;
        const absDx = Math.abs(dx);
        const absDy = Math.abs(targetTouch.clientY - touchState.startY);

        handlePagedMove(touchState, dx, absDx, absDy);
        if (touchState.gestureMode === 'drag' && e.cancelable) {
            e.preventDefault();
        }
    };

    let pagedMoveAttached = false;
    const syncTouchMoveListener = (paged: boolean) => {
        if (paged) {
            if (!pagedMoveAttached) {
                document.addEventListener('touchmove', onPagedTouchMove, { passive: false });
                pagedMoveAttached = true;
            }
        } else {
            if (pagedMoveAttached) {
                document.removeEventListener('touchmove', onPagedTouchMove);
                pagedMoveAttached = false;
            }
        }
    };

    syncTouchMoveListener(isPaged());
    readerStore.subscribeKey('layout', (curr) => {
        syncTouchMoveListener(curr.mode === 'paged');
    });

    document.addEventListener('touchcancel', (e) => {
        resetDoubleTapState();
        if (holdTimer !== null) {
            clearTimeout(holdTimer);
            holdTimer = null;
        }
        if (imageLongPressTimer !== null) {
            clearTimeout(imageLongPressTimer);
            imageLongPressTimer = null;
        }
        didHoldBrake = false;
        if (e.touches.length === 0) {
            isMultiTouchLocked = false;
        }
        if (!touchState) return;
        try {
            if (touchState.gestureMode === 'drag') {
                stageManager.cancelDrag();
            }
        } finally {
            touchState = null;
        }
    }, { passive: true });

    document.addEventListener('touchend', (e) => {
        if (holdTimer !== null) {
            clearTimeout(holdTimer);
            holdTimer = null;
        }
        if (imageLongPressTimer !== null) {
            clearTimeout(imageLongPressTimer);
            imageLongPressTimer = null;
        }

        // 所有手指完全离开屏幕时解除多指闭锁状态
        if (e.touches.length === 0) {
            isMultiTouchLocked = false;
        }

        if (!touchState) return;
        try {
            let targetTouch: Touch | null = null;
            for (let i = 0; i < e.changedTouches.length; i++) {
                if (e.changedTouches[i].identifier === touchState.identifier) {
                    targetTouch = e.changedTouches[i];
                    break;
                }
            }

            if (targetTouch) {
                const clientX = targetTouch.clientX;
                const clientY = targetTouch.clientY;
                const dx = clientX - touchState.startX;
                const dy = clientY - touchState.startY;
                const duration = Math.max(1, performance.now() - touchState.startTime);

                if (isPaged()) {
                    handlePagedEnd(touchState, clientX, clientY, dx, dy, duration);
                } else {
                    if (didHoldBrake) {
                        didHoldBrake = false;
                        return;
                    }
                    handleVerticalEnd(touchState, clientX, clientY, dx, dy, duration);
                }
            } else if (e.touches.length === 0) {
                if (touchState.gestureMode === 'drag') {
                    stageManager.cancelDrag();
                }
            }
        } finally {
            touchState = null;
            didHoldBrake = false;
            // 段落基线对齐低频执行：仅在用户手势抬起 touchend 停止滚动后触发一次
            requestAnimationFrame(() => {
                if (stageManager.isStageInitialized()) {
                    stageManager.getVisibleBlockIndex();
                }
            });
        }
    }, { passive: true });
}
