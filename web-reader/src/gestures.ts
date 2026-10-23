import type { TapAction, TapConfig } from './types';
import { Bridge } from './bridge';
import { readerStore, getMetadata, isPaged } from './store';
import { getScrollWidth, getScrollX, getScrollY } from './utils';
import { stageManager } from './stage';
import { DampedOverscrollTokens } from './motion';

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

function getPullThreshold(): number {
    return readerStore.getState().gestures.pullThresholdDp ?? DampedOverscrollTokens.ThresholdDp;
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

function handlePagedMove(
    state: TouchState,
    dx: number,
    absDx: number,
    absDy: number
): void {
    const currentX = state.startX + dx;
    const deltaX = currentX - state.lastX;
    state.lastX = currentX;

    if (state.gestureMode === 'undecided') {
        if (absDx < 10 || absDx <= absDy) return;

        // 从 PagedLayout 纯内存度量缓存直接读取，零 DOM 查询，彻底杜绝 touchmove 关键路径上的强制同步重排
        const metrics = stageManager.pagedLayout.getMetrics();
        const maxScroll = metrics.maxScroll;
        const currentChapterIdx = stageManager.getCurrentChapterIndex();
        const { totalChapters } = getMetadata();

        const isAtLeftBoundary = state.startScrollX <= 5;
        const isAtRightBoundary = state.startScrollX >= maxScroll - 5;

        const minChapterIdx = getMetadata().minChapterIndex;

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

        stageManager.cancelDrag();
        return;
    }

    if (state.gestureMode === 'drag') {
        stageManager.dragFollow(dx);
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
        if (holdTimer !== null) {
            clearTimeout(holdTimer);
            holdTimer = null;
        }
        if (imageLongPressTimer !== null) {
            clearTimeout(imageLongPressTimer);
            imageLongPressTimer = null;
        }
        if (touchState) {
            if (touchState.gestureMode === 'damped') {
                Bridge.onDampedPullProgress(0, touchState.dampedDirection);
                Bridge.onDampedPullRelease(false, touchState.dampedDirection);
            } else if (touchState.gestureMode === 'drag') {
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
        if ((touchState.gestureMode === 'damped' || touchState.gestureMode === 'drag') && e.cancelable) {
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
            if (touchState.gestureMode === 'damped') {
                Bridge.onDampedPullProgress(0, touchState.dampedDirection);
                Bridge.onDampedPullRelease(false, touchState.dampedDirection);
            } else if (touchState.gestureMode === 'drag') {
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
                if (touchState.gestureMode === 'damped') {
                    Bridge.onDampedPullProgress(0, touchState.dampedDirection);
                    Bridge.onDampedPullRelease(false, touchState.dampedDirection);
                } else if (touchState.gestureMode === 'drag') {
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
