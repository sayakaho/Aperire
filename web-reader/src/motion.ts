import { getViewportWidth } from './utils';

export interface TransitionOptions {
    duration?: number;
    easing?: string;
    mode?: 'subtle-slide' | 'fade' | 'none';
}

export const MotionTokens = {
    EmphasizedDecelerate: 'cubic-bezier(0.05, 0.7, 0.1, 1.0)',
    StandardDecelerate: 'cubic-bezier(0.0, 0.0, 0.2, 1.0)',
    DefaultDuration: 220,
};

export const PageMotionTokens = {
    EmphasizedDecelerate: 'cubic-bezier(0.05, 0.7, 0.1, 1.0)',
    SpringBack: 'cubic-bezier(0.2, 0.8, 0.2, 1.0)',
    DefaultPageDuration: 200,
    FadeDuration: 160,
    MinDuration: 120,
    MaxDuration: 320,
};

export function computeTransitionDuration(remainingPx: number, absVelocity: number): number {
    if (absVelocity < 0.05) return PageMotionTokens.DefaultPageDuration;
    const raw = remainingPx / absVelocity;
    return Math.round(Math.min(PageMotionTokens.MaxDuration, Math.max(PageMotionTokens.MinDuration, raw)));
}

/**
 * 垂直阅读模式 RAF 临界阻尼弹簧数值积分物理常数。
 * 严格对齐 Compose [Spring.StiffnessMediumLow] (k ≈ 180) 与 [Spring.DampingRatioNoBouncy] (ζ = 1.0, c = 2*sqrt(k) ≈ 26.83)。
 */
export const SpringPhysicsTokens = {
    Stiffness: 180,
    Damping: 26.83,
    MaxVelocity: 3600,
    RestVelocityThreshold: 25,
    RestDistanceThreshold: 1.0,
};

export function ensureAnimationLayers(): { scrim: HTMLElement; shadow: HTMLElement } {
    let scrim = document.getElementById('mr-page-scrim');
    if (!scrim) {
        scrim = document.createElement('div');
        scrim.id = 'mr-page-scrim';
        document.body.appendChild(scrim);
    }
    let shadow = document.getElementById('mr-cover-shadow');
    if (!shadow) {
        shadow = document.createElement('div');
        shadow.id = 'mr-cover-shadow';
        document.body.appendChild(shadow);
    }
    return { scrim, shadow };
}

export function resetAnimationLayers(stage?: HTMLElement | null, baseTranslateX?: number): void {
    if (stage) {
        if (typeof stage.getAnimations === 'function') {
            for (const anim of stage.getAnimations()) {
                anim.cancel();
            }
        }
        if (typeof baseTranslateX === 'number') {
            stage.style.transform = baseTranslateX === 0 ? 'translate3d(0px, 0, 0)' : `translate3d(${baseTranslateX}px, 0, 0)`;
        }
        stage.style.opacity = '1';
    }
    const shadow = document.getElementById('mr-cover-shadow');
    if (shadow) {
        if (typeof shadow.getAnimations === 'function') {
            for (const anim of shadow.getAnimations()) {
                anim.cancel();
            }
        }
        shadow.style.opacity = '0';
        shadow.style.transform = 'translate3d(-9999px, 0, 0)';
    }
    const scrim = document.getElementById('mr-page-scrim');
    if (scrim) {
        if (typeof scrim.getAnimations === 'function') {
            for (const anim of scrim.getAnimations()) {
                anim.cancel();
            }
        }
        scrim.style.opacity = '0';
    }
}

const DEFAULT_CHAPTER_TRANSITION: Readonly<Required<TransitionOptions>> = {
    duration: MotionTokens.DefaultDuration,
    easing: MotionTokens.EmphasizedDecelerate,
    mode: 'subtle-slide',
};

/**
 * 包装 WAAPI 动画结束 Promise。
 * 忽略用户后续手势打断引发的 DOMException [AbortError]，其余非预期异常原生向上抛出。
 */
function handleAnimationFinished(anim: Animation): Promise<void> {
    return anim.finished.then(() => {}).catch((err: unknown) => {
        if (err instanceof DOMException && err.name === 'AbortError') {
            return;
        }
        throw err;
    });
}

export function applyDragFollow(stage: HTMLElement, baseTranslateX: number, dx: number, animType: string): void {
    if (animType === 'none') return;

    const currentTranslateX = baseTranslateX + dx;
    if (animType === 'slide') {
        stage.style.transform = `translate3d(${currentTranslateX}px, 0, 0)`;
    } else if (animType === 'cover') {
        const { shadow, scrim } = ensureAnimationLayers();
        stage.style.transform = `translate3d(${currentTranslateX}px, 0, 0)`;
        shadow.style.opacity = '1';
        const absDx = Math.abs(dx);
        const w = getViewportWidth();
        if (dx < 0) {
            shadow.style.transform = `translate3d(${w + dx}px, 0, 0)`;
            const scrimAlpha = Math.min(0.28, (absDx / w) * 0.28);
            scrim.style.opacity = scrimAlpha.toString();
        } else {
            shadow.style.transform = `translate3d(${dx}px, 0, 0)`;
            scrim.style.opacity = '0';
        }
    } else if (animType === 'fade') {
        const absDx = Math.abs(dx);
        const w = getViewportWidth();
        const alpha = Math.max(0.65, 1 - (absDx / w) * 0.35);
        stage.style.opacity = alpha.toString();
    }
}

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

export function animateSlideTransition(
    stage: HTMLElement,
    fromTranslateX: number,
    toTranslateX: number,
    duration = PageMotionTokens.DefaultPageDuration
): Promise<void> {
    stage.style.transform = toTranslateX === 0 ? 'translate3d(0px, 0, 0)' : `translate3d(${toTranslateX}px, 0, 0)`;
    if (typeof stage.animate !== 'function') {
        return Promise.resolve();
    }
    const anim = stage.animate([
        { transform: `translate3d(${fromTranslateX}px, 0, 0)` },
        { transform: `translate3d(${toTranslateX}px, 0, 0)` }
    ], {
        duration,
        easing: PageMotionTokens.EmphasizedDecelerate,
        fill: 'none',
    });
    return handleAnimationFinished(anim);
}

export function animateCoverTransition(
    stage: HTMLElement,
    shadow: HTMLElement,
    scrim: HTMLElement,
    direction: 'next' | 'prev',
    fromTranslateX: number,
    toTranslateX: number,
    dragDx: number,
    duration = PageMotionTokens.DefaultPageDuration,
    distance = getViewportWidth()
): Promise<void> {
    stage.style.transform = toTranslateX === 0 ? 'translate3d(0px, 0, 0)' : `translate3d(${toTranslateX}px, 0, 0)`;
    const shadowFromX = direction === 'next' ? (distance + dragDx) : dragDx;
    const shadowToX = direction === 'next' ? 0 : distance;

    const anims: Promise<void>[] = [];
    if (typeof stage.animate === 'function') {
        const stageAnim = stage.animate([
            { transform: `translate3d(${fromTranslateX}px, 0, 0)` },
            { transform: `translate3d(${toTranslateX}px, 0, 0)` }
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

export function animateSpringBack(
    stage: HTMLElement,
    shadow: HTMLElement,
    scrim: HTMLElement,
    fromTranslateX: number,
    toTranslateX: number,
    duration = 160
): Promise<void> {
    stage.style.transform = toTranslateX === 0 ? 'translate3d(0px, 0, 0)' : `translate3d(${toTranslateX}px, 0, 0)`;
    const anims: Promise<void>[] = [];
    if (typeof stage.animate === 'function') {
        const stageAnim = stage.animate([
            { transform: `translate3d(${fromTranslateX}px, 0, 0)` },
            { transform: `translate3d(${toTranslateX}px, 0, 0)` }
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

export function animateFadeTransition(
    stage: HTMLElement,
    toTranslateX: number,
    onMidpoint?: () => void,
    duration = PageMotionTokens.FadeDuration
): Promise<void> {
    const applyTransform = () => {
        stage.style.transform = toTranslateX === 0 ? 'translate3d(0px, 0, 0)' : `translate3d(${toTranslateX}px, 0, 0)`;
        onMidpoint?.();
    };
    if (typeof stage.animate !== 'function') {
        applyTransform();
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
        applyTransform();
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
    dragDx: number;
    fromOffsetX: number;
    toOffsetX: number;
    direction: 'next' | 'prev';
    animType: 'slide' | 'cover' | 'fade' | 'none';
    step: number;
    duration?: number;
    onCommitTarget?: (targetOffsetX: number) => void;
    onStartAnimation?: () => void;
    onEndAnimation?: () => void;
}

export function executePageTurnTransition(options: PageTurnOptions): Promise<void> {
    const {
        stage,
        dragDx,
        fromOffsetX,
        toOffsetX,
        direction,
        animType,
        step,
        duration: explicitDuration,
        onCommitTarget,
        onStartAnimation,
        onEndAnimation
    } = options;

    const fromTranslateX = -fromOffsetX + dragDx;
    const toTranslateX = -toOffsetX;

    if (animType === 'none') {
        resetAnimationLayers(stage, toTranslateX);
        onCommitTarget?.(toOffsetX);
        return Promise.resolve();
    }

    onStartAnimation?.();

    const distance = Math.abs(toOffsetX - fromOffsetX) > 0
        ? Math.abs(toOffsetX - fromOffsetX)
        : step;

    const dur = explicitDuration ?? PageMotionTokens.DefaultPageDuration;

    let animationPromise: Promise<void>;
    if (animType === 'fade') {
        animationPromise = animateFadeTransition(stage, toTranslateX, () => {
            onCommitTarget?.(toOffsetX);
        }, dur);
    } else if (animType === 'cover') {
        const { shadow, scrim } = ensureAnimationLayers();
        onCommitTarget?.(toOffsetX);
        animationPromise = animateCoverTransition(
            stage,
            shadow,
            scrim,
            direction,
            fromTranslateX,
            toTranslateX,
            dragDx,
            dur,
            distance
        );
    } else {
        onCommitTarget?.(toOffsetX);
        animationPromise = animateSlideTransition(
            stage,
            fromTranslateX,
            toTranslateX,
            dur
        );
    }

    return animationPromise.finally(() => {
        resetAnimationLayers(stage, toTranslateX);
        onEndAnimation?.();
    });
}

export function executeSpringBackTransition(
    stage: HTMLElement,
    baseTranslateX: number,
    dragDx: number,
    animType: 'slide' | 'cover' | 'fade' | 'none',
    onStartAnimation?: () => void,
    onEndAnimation?: () => void
): Promise<void> {
    onStartAnimation?.();

    const fromTranslateX = baseTranslateX + dragDx;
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
        animPromise = animateSpringBack(stage, shadow, scrim, fromTranslateX, baseTranslateX);
    }

    return animPromise.finally(() => {
        resetAnimationLayers(stage, baseTranslateX);
        onEndAnimation?.();
    });
}
