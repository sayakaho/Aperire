import { MotionTokens, PageMotionTokens, type TransitionOptions } from './tokens';
import { ensureAnimationLayers, resetAnimationLayers } from './layers';

const DEFAULT_CHAPTER_TRANSITION: Readonly<Required<TransitionOptions>> = {
    duration: MotionTokens.DefaultDuration,
    easing: MotionTokens.EmphasizedDecelerate,
    mode: 'subtle-slide',
};

/**
 * 规范化 WAAPI 动画结束 Promise
 * 仅安全消化用户手势打断产生的 AbortError，其余非预期异常原生抛出并崩溃
 */
function handleAnimationFinished(anim: Animation): Promise<void> {
    return anim.finished.then(() => {}).catch((err: unknown) => {
        if (err instanceof DOMException && err.name === 'AbortError') {
            return;
        }
        throw err;
    });
}

/**
 * 实时跟随手指滑动的动效变换渲染 (1:1 跟手)
 */
export function applyDragFollow(stage: HTMLElement, dx: number, animType: string): void {
    if (animType === 'none') return;

    if (animType === 'slide') {
        stage.style.transform = `translate3d(${dx}px, 0, 0)`;
    } else if (animType === 'cover') {
        const { shadow, scrim } = ensureAnimationLayers();
        stage.style.transform = `translate3d(${dx}px, 0, 0)`;
        shadow.style.opacity = '1';
        const absDx = Math.abs(dx);
        const w = window.innerWidth;
        if (dx < 0) {
            shadow.style.transform = `translate3d(${w + dx}px, 0, 0)`;
            const scrimAlpha = Math.min(0.20, (absDx / w) * 0.20);
            scrim.style.opacity = scrimAlpha.toString();
        } else {
            shadow.style.transform = `translate3d(${dx}px, 0, 0)`;
            scrim.style.opacity = '0';
        }
    } else if (animType === 'fade') {
        const absDx = Math.abs(dx);
        const w = window.innerWidth;
        const alpha = Math.max(0.65, 1 - (absDx / w) * 0.35);
        stage.style.opacity = alpha.toString();
    }
}

/**
 * 在目标章节切入主舞台时，通过 Web Animations API 播放纯 GPU 加速的轻微过渡动画
 * 1. 纯 GPU 合成图层驱动 (transform + opacity)，绝不触发页面回流 (Reflow)；
 * 2. 动画仅作用于新切入的章节，绝不产生多图层文字交叉重叠；
 * 3. 动画结束后自动清理，绝不残留内联样式。
 */
export function animateChapterTransition(
    enteringSection: HTMLElement,
    direction: 'next' | 'prev' | 'jump',
    options?: TransitionOptions
): Promise<void> {
    const opts = { ...DEFAULT_CHAPTER_TRANSITION, ...options };
    if (opts.mode === 'none' || !opts.duration || opts.duration <= 0 || direction === 'jump') {
        return Promise.resolve();
    }

    if (typeof enteringSection.animate !== 'function') {
        return Promise.resolve();
    }

    const translateYFrom = direction === 'next' ? '28px' : '-28px';

    let keyframes: Keyframe[];
    if (opts.mode === 'fade') {
        keyframes = [
            { opacity: 0.6 },
            { opacity: 1.0 }
        ];
    } else {
        keyframes = [
            { transform: `translateY(${translateYFrom})`, opacity: 0.75 },
            { transform: 'translateY(0)', opacity: 1.0 }
        ];
    }

    const animation = enteringSection.animate(keyframes, {
        duration: opts.duration,
        easing: opts.easing ?? MotionTokens.EmphasizedDecelerate,
        fill: 'none',
    });

    return handleAnimationFinished(animation);
}

/**
 * 页级平移滑动吸附动画 (Slide)
 */
export function animateSlideTransition(
    stage: HTMLElement,
    fromX: number,
    toX: number,
    duration = PageMotionTokens.DefaultPageDuration
): Promise<void> {
    if (typeof stage.animate !== 'function') {
        return Promise.resolve();
    }
    const anim = stage.animate([
        { transform: `translate3d(${fromX}px, 0, 0)` },
        { transform: `translate3d(${toX}px, 0, 0)` }
    ], {
        duration,
        easing: PageMotionTokens.EmphasizedDecelerate,
        fill: 'none',
    });
    return handleAnimationFinished(anim);
}

/**
 * 页级层叠覆盖吸附动画 (Cover)
 */
export function animateCoverTransition(
    stage: HTMLElement,
    shadow: HTMLElement,
    scrim: HTMLElement,
    direction: 'next' | 'prev',
    fromX: number,
    duration = PageMotionTokens.DefaultPageDuration,
    distance = window.innerWidth
): Promise<void> {
    const toX = direction === 'next' ? -distance : distance;
    const shadowFromX = direction === 'next' ? (distance + fromX) : fromX;
    const shadowToX = direction === 'next' ? 0 : distance;

    const anims: Promise<void>[] = [];
    if (typeof stage.animate === 'function') {
        const stageAnim = stage.animate([
            { transform: `translate3d(${fromX}px, 0, 0)` },
            { transform: `translate3d(${toX}px, 0, 0)` }
        ], {
            duration,
            easing: PageMotionTokens.EmphasizedDecelerate,
            fill: 'none',
        });
        anims.push(handleAnimationFinished(stageAnim));

        const shadowAnim = shadow.animate([
            { transform: `translate3d(${shadowFromX}px, 0, 0)`, opacity: 1 },
            { transform: `translate3d(${shadowToX}px, 0, 0)`, opacity: 0 }
        ], {
            duration,
            easing: PageMotionTokens.EmphasizedDecelerate,
            fill: 'none',
        });
        anims.push(handleAnimationFinished(shadowAnim));

        const currentScrimAlpha = parseFloat(scrim.style.opacity || '0');
        const scrimAnim = scrim.animate([
            { opacity: currentScrimAlpha },
            { opacity: 0 }
        ], {
            duration,
            easing: PageMotionTokens.EmphasizedDecelerate,
            fill: 'none',
        });
        anims.push(handleAnimationFinished(scrimAnim));
    }
    return Promise.all(anims).then(() => {});
}

/**
 * 页级未触发翻页时的弹簧回弹 (Spring Back)
 */
export function animateSpringBack(
    stage: HTMLElement,
    shadow: HTMLElement,
    scrim: HTMLElement,
    fromX: number,
    duration = 160
): Promise<void> {
    const anims: Promise<void>[] = [];
    if (typeof stage.animate === 'function') {
        const stageAnim = stage.animate([
            { transform: `translate3d(${fromX}px, 0, 0)` },
            { transform: 'translate3d(0, 0, 0)' }
        ], {
            duration,
            easing: PageMotionTokens.SpringBack,
            fill: 'none',
        });
        anims.push(handleAnimationFinished(stageAnim));

        const currentShadowAlpha = parseFloat(shadow.style.opacity || '0');
        if (currentShadowAlpha > 0) {
            const shadowAnim = shadow.animate([
                { opacity: currentShadowAlpha },
                { opacity: 0 }
            ], {
                duration,
                easing: PageMotionTokens.SpringBack,
                fill: 'none',
            });
            anims.push(handleAnimationFinished(shadowAnim));
        }

        const currentScrimAlpha = parseFloat(scrim.style.opacity || '0');
        if (currentScrimAlpha > 0) {
            const scrimAnim = scrim.animate([
                { opacity: currentScrimAlpha },
                { opacity: 0 }
            ], {
                duration,
                easing: PageMotionTokens.SpringBack,
                fill: 'none',
            });
            anims.push(handleAnimationFinished(scrimAnim));
        }
    }
    return Promise.all(anims).then(() => {});
}

/**
 * 页级呼吸淡入淡出动效 (Fade)
 */
export function animateFadeTransition(
    stage: HTMLElement,
    onMidpoint: () => void,
    duration = PageMotionTokens.FadeDuration
): Promise<void> {
    if (typeof stage.animate !== 'function') {
        onMidpoint();
        return Promise.resolve();
    }
    const half = Math.max(50, Math.floor(duration / 2));
    const startOpacity = parseFloat(stage.style.opacity || '1');
    const fadeOut = stage.animate([
        { opacity: startOpacity },
        { opacity: 0 }
    ], {
        duration: half,
        easing: 'ease-out',
        fill: 'none',
    });
    return handleAnimationFinished(fadeOut).then(() => {
        onMidpoint();
        const fadeIn = stage.animate([
            { opacity: 0 },
            { opacity: 1 }
        ], {
            duration: half,
            easing: 'ease-in',
            fill: 'none',
        });
        return handleAnimationFinished(fadeIn);
    });
}

export interface PageTurnOptions {
    stage: HTMLElement;
    fromX: number;
    currentX?: number;
    toTargetX: number;
    direction: 'next' | 'prev';
    animType: 'slide' | 'cover' | 'fade' | 'none';
    step: number;
    onApplyScroll: (targetX: number) => void;
    onStartAnimation?: () => void;
    onEndAnimation?: () => void;
}

/**
 * 统一翻页动效调度器
 * 统一收拢 slide / cover / fade / none 各动效分支、阴影遮罩管理与状态门禁
 */
export function executePageTurnTransition(options: PageTurnOptions): Promise<void> {
    const {
        stage,
        fromX,
        currentX,
        toTargetX,
        direction,
        animType,
        step,
        onApplyScroll,
        onStartAnimation,
        onEndAnimation
    } = options;

    if (animType === 'none') {
        onApplyScroll(toTargetX);
        resetAnimationLayers(stage);
        return Promise.resolve();
    }

    onStartAnimation?.();

    const distance = (currentX !== undefined && Math.abs(toTargetX - currentX) > 0)
        ? Math.abs(toTargetX - currentX)
        : step;

    let animationPromise: Promise<void>;
    if (animType === 'fade') {
        animationPromise = animateFadeTransition(stage, () => {
            onApplyScroll(toTargetX);
        });
    } else if (animType === 'cover') {
        const { shadow, scrim } = ensureAnimationLayers();
        animationPromise = animateCoverTransition(stage, shadow, scrim, direction, fromX, PageMotionTokens.DefaultPageDuration, distance)
            .then(() => {
                onApplyScroll(toTargetX);
            });
    } else {
        const targetOffset = direction === 'next' ? -distance : distance;
        animationPromise = animateSlideTransition(stage, fromX, targetOffset, PageMotionTokens.DefaultPageDuration)
            .then(() => {
                onApplyScroll(toTargetX);
            });
    }

    return animationPromise.finally(() => {
        resetAnimationLayers(stage);
        onEndAnimation?.();
    });
}

/**
 * 统一未达阈值时的回弹动效调度器
 */
export function executeSpringBackTransition(
    stage: HTMLElement,
    fromX: number,
    animType: 'slide' | 'cover' | 'fade' | 'none',
    onStartAnimation?: () => void,
    onEndAnimation?: () => void
): Promise<void> {
    onStartAnimation?.();

    let animPromise: Promise<void>;
    if (animType === 'fade') {
        animPromise = (typeof stage.animate === 'function')
            ? handleAnimationFinished(stage.animate([
                { opacity: stage.style.opacity || '1' },
                { opacity: '1' }
            ], {
                duration: 120,
                easing: PageMotionTokens.SpringBack,
                fill: 'none'
            }))
            : Promise.resolve();
    } else {
        const { shadow, scrim } = ensureAnimationLayers();
        animPromise = animateSpringBack(stage, shadow, scrim, fromX);
    }

    return animPromise.finally(() => {
        resetAnimationLayers(stage);
        onEndAnimation?.();
    });
}
