import type { TapAction, TapConfig } from './types';
import { Bridge } from './bridge';
import { readerStore, getMetadata, isPaged } from './store';
import { getScrollWidth, getScrollX, getScrollY } from './utils';
import { stageManager } from './stage';
import { DampedOverscrollTokens } from './motion/tokens';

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
        stageManager.turnPrevPage?.();
    } else if (action === 'next') {
        stageManager.turnNextPage?.();
    }
}

function getPullThreshold(): number {
    return readerStore.getState().gestures.pullThresholdDp ?? 72;
}

export type GestureMode = 'undecided' | 'damped' | 'drag';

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
    dampedAccumulated: number;
    dampedDirection: 'left' | 'right';
    dampedProgress: number;
    hapticTriggered: boolean;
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
        startScrollX: getScrollX(),
        startScrollY: getScrollY(),
        gestureMode: 'undecided',
        dampedAccumulated: 0,
        dampedDirection: 'left',
        dampedProgress: 0,
        hapticTriggered: false,
        consumed: false,
    };
}

/**
 * 水平多栏分页模式的实时滑动与阻尼处理
 */
function handlePagedMove(
    state: TouchState,
    dx: number,
    absDx: number,
    absDy: number
): void {
    // 逐帧 X 增量（用于阻尼累积计算）
    const currentX = state.startX + dx;
    const deltaX = currentX - state.lastX;
    state.lastX = currentX;

    if (state.gestureMode === 'undecided') {
        if (absDx < 10 || absDx <= absDy) return;

        const step = window.innerWidth;
        const maxScroll = Math.max(0, getScrollWidth() - step);
        const currentChapterIdx = stageManager.getCurrentChapterIndex();
        const { totalChapters } = getMetadata();

        const isAtLeftBoundary = state.startScrollX <= 5;
        const isAtRightBoundary = state.startScrollX >= maxScroll - 5;

        const minChapterIdx = getMetadata().minChapterIndex;

        // 判定首次滑动的边界阻尼条件
        const canPullRight = isAtLeftBoundary && dx > 0 && currentChapterIdx > minChapterIdx;
        const canPullLeft = isAtRightBoundary && dx < 0 && (totalChapters === 0 || currentChapterIdx < totalChapters - 1);

        if (canPullRight) {
            state.gestureMode = 'damped';
            state.dampedDirection = 'right';
        } else if (canPullLeft) {
            state.gestureMode = 'damped';
            state.dampedDirection = 'left';
        } else {
            state.gestureMode = 'drag';
        }
    }

    if (state.gestureMode === 'damped') {
        const pullThreshold = getPullThreshold();
        const rawPull = state.dampedDirection === 'right' ? deltaX : -deltaX;
        const decayRange = pullThreshold * DampedOverscrollTokens.DecayRangeFactor;
        const ratio = Math.max(0, Math.min(1, state.dampedAccumulated / decayRange));
        const friction = rawPull > 0 ? Math.max(DampedOverscrollTokens.MinFriction, 1 - ratio) : 1.0;
        const framePull = rawPull * friction;
        const newAccumulated = state.dampedAccumulated + framePull;

        if (newAccumulated <= 0) {
            state.dampedAccumulated = 0;
            state.dampedProgress = 0;
            Bridge.onDampedPullProgress(0, state.dampedDirection);
            state.hapticTriggered = false;
            state.gestureMode = 'drag';
            state.startX = currentX;
            return;
        }

        const maxPull = pullThreshold * DampedOverscrollTokens.MaxPullFactor;
        state.dampedAccumulated = Math.min(newAccumulated, maxPull);
        state.dampedProgress = Math.min(DampedOverscrollTokens.MaxProgress, state.dampedAccumulated / pullThreshold);
        Bridge.onDampedPullProgress(state.dampedProgress, state.dampedDirection);

        if (state.dampedProgress >= 1.0 && !state.hapticTriggered) {
            state.hapticTriggered = true;
            Bridge.onHaptic('boundary');
        } else if (state.dampedProgress < 0.85 && state.hapticTriggered) {
            state.hapticTriggered = false;
        }

        stageManager.cancelDrag?.();
        return; // 阻尼手势域独占，严格拦截并阻止页内拖拽渲染
    }

    if (state.gestureMode === 'drag') {
        stageManager.dragFollow?.(dx);
    }
}

function tryDispatchTap(
    clientX: number,
    clientY: number,
    dx: number,
    dy: number,
    duration: number
): boolean {
    if (duration < 350 && Math.abs(dx) < 15 && Math.abs(dy) < 15) {
        const hitEl = document.elementFromPoint(clientX, clientY);
        if (isInteractiveElement(hitEl)) {
            return true;
        }
        const fractionX = window.innerWidth > 0 ? (clientX / window.innerWidth) : 0.5;
        const fractionY = window.innerHeight > 0 ? (clientY / window.innerHeight) : 0.5;
        handleTap(fractionX, fractionY);
        return true;
    }
    return false;
}

/**
 * 水平多栏分页模式的抬手判定
 */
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
            stageManager.cancelDrag?.();
            state.gestureMode = 'undecided';
        }
        return;
    }

    if (state.gestureMode === 'damped') {
        const triggered = state.dampedProgress >= 1.0;
        Bridge.onDampedPullRelease(triggered, state.dampedDirection);
        state.dampedProgress = 0;
        state.hapticTriggered = false;
        return;
    }

    if (state.gestureMode === 'drag') {
        stageManager.handleDragEnd(dx, duration);
        return;
    }

    // 点击手势 (短耗时且位移微小)：仅在未进入拖拽或阻尼手势时判定
    if (state.gestureMode === 'undecided') {
        tryDispatchTap(clientX, clientY, dx, dy, duration);
    }
}

/**
 * 垂直阅读模式的抬手判定
 */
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
    // 垂直滚动模式下的点击手势：仅在短耗时且位移微小时判定
    tryDispatchTap(clientX, clientY, dx, dy, duration);
}

export function initGestures(): void {
    let touchState: TouchState | null = null;
    let holdTimer: ReturnType<typeof setTimeout> | null = null;
    let imageLongPressTimer: ReturnType<typeof setTimeout> | null = null;
    let didHoldBrake = false;

    document.addEventListener('contextmenu', (e) => {
        e.preventDefault();
    });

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

        if (touchState === null && e.touches.length === 1) {
            const touch = e.touches[0];
            touchState = createTouchState(touch);
            if (!isPaged()) {
                holdTimer = setTimeout(() => {
                    didHoldBrake = true;
                    stageManager.stopScroll?.();
                }, 180);
            }

            const imgTarget = findImageTargetAtPoint(touch.clientX, touch.clientY);
            if (imgTarget) {
                imageLongPressTimer = setTimeout(() => {
                    imageLongPressTimer = null;
                    if (!touchState) return;
                    touchState.consumed = true;
                    if (touchState.gestureMode === 'drag') {
                        stageManager.cancelDrag?.();
                        touchState.gestureMode = 'undecided';
                    }
                    Bridge.onHaptic('boundary');
                    Bridge.onImageLongPress(imgTarget.url, imgTarget.alt, imgTarget.width, imgTarget.height);
                }, 500);
            }
        }
    }, { passive: true });

    document.addEventListener('touchmove', (e) => {
        if (!touchState) return;
        if (touchState.consumed) return;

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
            stageManager.stopScroll?.();
        }

        if (isPaged()) {
            handlePagedMove(touchState, dx, absDx, absDy);
            if ((touchState.gestureMode === 'damped' || touchState.gestureMode === 'drag') && e.cancelable) {
                e.preventDefault();
            }
        }
    }, { passive: false });

    document.addEventListener('touchcancel', () => {
        if (holdTimer !== null) {
            clearTimeout(holdTimer);
            holdTimer = null;
        }
        if (imageLongPressTimer !== null) {
            clearTimeout(imageLongPressTimer);
            imageLongPressTimer = null;
        }
        didHoldBrake = false;
        if (!touchState) return;
        try {
            if (touchState.gestureMode === 'damped') {
                Bridge.onDampedPullProgress(0, touchState.dampedDirection);
                Bridge.onDampedPullRelease(false, touchState.dampedDirection);
            } else if (touchState.gestureMode === 'drag') {
                stageManager.cancelDrag?.();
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
                if (touchState.gestureMode === 'damped') {
                    Bridge.onDampedPullProgress(0, touchState.dampedDirection);
                    Bridge.onDampedPullRelease(false, touchState.dampedDirection);
                } else if (touchState.gestureMode === 'drag') {
                    stageManager.cancelDrag?.();
                }
            }
        } finally {
            touchState = null;
            didHoldBrake = false;
        }
    }, { passive: true });
}
