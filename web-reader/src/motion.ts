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
};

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

/**
 * 72dp 边界阻尼物理常数。
 * 与 Native [DampedOverscrollMath] 保持 100% 物理一致。
 */
export const DampedOverscrollTokens = {
    ThresholdDp: 72,
    MaxPullFactor: 1.20,
    MaxProgress: 1.20,
    MinFriction: 0.15,
    DecayRangeFactor: 1.50,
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

export function resetAnimationLayers(stage?: HTMLElement | null): void {
    if (stage) {
        if (typeof stage.getAnimations === 'function') {
            for (const anim of stage.getAnimations()) {
                anim.cancel();
            }
        }
        stage.style.transform = '';
        stage.style.opacity = '1';
    }
    const shadow = document.getElementById('mr-cover-shadow');
    if (shadow) {
        shadow.style.opacity = '0';
        shadow.style.transform = 'translate3d(-9999px, 0, 0)';
    }
    const scrim = document.getElementById('mr-page-scrim');
    if (scrim) {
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
