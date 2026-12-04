import { getViewportWidth } from './utils';

export interface TransitionOptions {
    duration?: number;
    easing?: string;
    mode?: 'subtle-slide' | 'fade' | 'none';
    verticalWriting?: boolean;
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
    return Math.round(Math.min(PageMotionTokens.MaxDuration, Math.max(PageMotionTokens.MinDuration, remainingPx / absVelocity)));
}

/**
 * 垂直阅读模式 RAF 临界阻尼弹簧数值积分物理常数。
 * 对齐 Compose [Spring.StiffnessMediumLow] (k ≈ 180) 与 [Spring.DampingRatioNoBouncy] (ζ = 1.0, c = 2*sqrt(k) ≈ 26.83)。
 */
export const SpringPhysicsTokens = {
    Stiffness: 180,
    Damping: 26.83,
    MaxVelocity: 3600,
    RestVelocityThreshold: 25,
    RestDistanceThreshold: 1.0,
};

function ensureOverlayLayer(id: string): HTMLElement {
    let el = document.getElementById(id);
    if (!el) {
        el = document.createElement('div');
        el.id = id;
        document.body.appendChild(el);
    }
    return el;
}

export function ensureAnimationLayers(): { scrim: HTMLElement; shadow: HTMLElement } {
    return {
        scrim: ensureOverlayLayer('mr-page-scrim'),
        shadow: ensureOverlayLayer('mr-cover-shadow'),
    };
}

const stageMotionGenerations = new WeakMap<HTMLElement, number>();

function getStageGeneration(stage?: HTMLElement | null): number {
    return stage ? (stageMotionGenerations.get(stage) ?? 0) : 0;
}

function bumpStageGeneration(stage?: HTMLElement | null): number {
    if (!stage) return 0;
    const next = getStageGeneration(stage) + 1;
    stageMotionGenerations.set(stage, next);
    return next;
}

export function cancelActiveAnimations(el?: HTMLElement | null): void {
    if (!el || typeof el.getAnimations !== 'function') return;
    const anims = el.getAnimations();
    for (let i = 0; i < anims.length; i++) {
        anims[i].cancel();
    }
}

function formatTranslate3d(x: number, y: number = 0): string {
    return `translate3d(${x === 0 ? '0px' : `${x}px`}, ${y === 0 ? '0' : `${y}px`}, 0)`;
}

export function resetAnimationLayers(stage?: HTMLElement | null, baseTranslateX?: number, baseTranslateY: number = 0): void {
    if (stage) {
        bumpStageGeneration(stage);
        cancelActiveAnimations(stage);
        if (stage.style) {
            if (typeof baseTranslateX === 'number') {
                stage.style.transform = formatTranslate3d(baseTranslateX, baseTranslateY);
            }
            stage.style.opacity = '1';
        }
    }
    if (typeof document === 'undefined' || typeof document.getElementById !== 'function') return;
    const shadow = document.getElementById('mr-cover-shadow');
    if (shadow) {
        cancelActiveAnimations(shadow);
        shadow.style.opacity = '0';
        shadow.style.transform = 'translate3d(-9999px, 0, 0)';
    }
    const scrim = document.getElementById('mr-page-scrim');
    if (scrim) {
        cancelActiveAnimations(scrim);
        scrim.style.opacity = '0';
    }
}

const DEFAULT_CHAPTER_TRANSITION: Readonly<Required<TransitionOptions>> = {
    duration: MotionTokens.DefaultDuration,
    easing: MotionTokens.EmphasizedDecelerate,
    mode: 'subtle-slide',
    verticalWriting: false,
};

function handleAnimationFinished(anim: Animation): Promise<boolean> {
    return anim.finished.then(() => true).catch((err: unknown) => {
        if ((err instanceof DOMException || err instanceof Error) && err.name === 'AbortError') {
            return false;
        }
        throw err;
    });
}

function fadeLayerToZero(el: HTMLElement, duration: number, easing: string): Promise<boolean> | null {
    const alpha = parseFloat(el.style.opacity || '0');
    if (alpha <= 0) return null;
    return handleAnimationFinished(el.animate([{ opacity: alpha }, { opacity: 0 }], { duration, easing, fill: 'none' }));
}

export function applyDragFollow(
    stage: HTMLElement,
    baseTranslateX: number,
    dx: number,
    animType: string,
    baseTranslateY: number = 0
): void {
    if (animType === 'none' || animType === 'curl') return;

    bumpStageGeneration(stage);
    cancelActiveAnimations(stage);
    const currentTranslateX = baseTranslateX + dx;
    if (animType === 'slide') {
        stage.style.transform = formatTranslate3d(currentTranslateX, baseTranslateY);
    } else if (animType === 'cover') {
        const { shadow, scrim } = ensureAnimationLayers();
        cancelActiveAnimations(shadow);
        cancelActiveAnimations(scrim);
        stage.style.transform = formatTranslate3d(currentTranslateX, baseTranslateY);
        shadow.style.opacity = '1';
        const w = getViewportWidth();
        if (dx < 0) {
            shadow.style.transform = `translate3d(${w + dx}px, 0, 0)`;
            scrim.style.opacity = Math.min(0.28, (Math.abs(dx) / w) * 0.28).toString();
        } else {
            shadow.style.transform = `translate3d(${dx}px, 0, 0)`;
            scrim.style.opacity = '0';
        }
    } else if (animType === 'fade') {
        const w = getViewportWidth();
        stage.style.opacity = Math.max(0.65, 1 - (Math.abs(dx) / w) * 0.35).toString();
    }
}

export function animateChapterTransition(
    enteringSection: HTMLElement,
    direction: 'next' | 'prev' | 'jump',
    options?: TransitionOptions
): Promise<void> {
    const opts = { ...DEFAULT_CHAPTER_TRANSITION, ...options };
    if (opts.mode === 'none' || !opts.duration || opts.duration <= 0 || direction === 'jump' || typeof enteringSection.animate !== 'function') {
        return Promise.resolve();
    }

    let keyframes: Keyframe[];
    if (opts.mode === 'fade') {
        keyframes = [{ opacity: 0.6 }, { opacity: 1.0 }];
    } else if (opts.verticalWriting) {
        keyframes = [
            { transform: `translateX(${direction === 'next' ? '-28px' : '28px'})`, opacity: 0.75 },
            { transform: 'translateX(0)', opacity: 1.0 }
        ];
    } else {
        keyframes = [
            { transform: `translateY(${direction === 'next' ? '28px' : '-28px'})`, opacity: 0.75 },
            { transform: 'translateY(0)', opacity: 1.0 }
        ];
    }

    const animation = enteringSection.animate(keyframes, {
        duration: opts.duration,
        easing: opts.easing ?? MotionTokens.EmphasizedDecelerate,
        fill: 'none',
    });
    return handleAnimationFinished(animation).then(() => {});
}

export function animateSlideTransition(
    stage: HTMLElement,
    fromTranslateX: number,
    toTranslateX: number,
    duration = PageMotionTokens.DefaultPageDuration,
    translateY: number = 0
): Promise<void> {
    stage.style.transform = formatTranslate3d(toTranslateX, translateY);
    if (typeof stage.animate !== 'function') return Promise.resolve();
    const anim = stage.animate([
        { transform: formatTranslate3d(fromTranslateX, translateY) },
        { transform: formatTranslate3d(toTranslateX, translateY) }
    ], {
        duration,
        easing: PageMotionTokens.EmphasizedDecelerate,
        fill: 'none',
    });
    return handleAnimationFinished(anim).then(() => {});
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
    distance = getViewportWidth(),
    translateY: number = 0,
    isRtl: boolean = false
): Promise<void> {
    stage.style.transform = formatTranslate3d(toTranslateX, translateY);
    if (typeof stage.animate !== 'function') return Promise.resolve();

    const movingRightward = isRtl ? direction === 'next' : direction === 'prev';
    const shadowFromX = movingRightward ? dragDx : (distance + dragDx);
    const shadowToX = movingRightward ? distance : 0;
    const timing: KeyframeAnimationOptions = { duration, easing: PageMotionTokens.EmphasizedDecelerate, fill: 'none' };

    return Promise.all([
        handleAnimationFinished(stage.animate([
            { transform: formatTranslate3d(fromTranslateX, translateY) },
            { transform: formatTranslate3d(toTranslateX, translateY) }
        ], timing)),
        handleAnimationFinished(shadow.animate([
            { transform: `translate3d(${shadowFromX}px, 0, 0)`, opacity: 1 },
            { transform: `translate3d(${shadowToX}px, 0, 0)`, opacity: 0 }
        ], timing)),
        handleAnimationFinished(scrim.animate([
            { opacity: parseFloat(scrim.style.opacity || '0') },
            { opacity: 0 }
        ], timing)),
    ]).then(() => {});
}

export function animateSpringBack(
    stage: HTMLElement,
    shadow: HTMLElement,
    scrim: HTMLElement,
    fromTranslateX: number,
    toTranslateX: number,
    duration = 160,
    translateY: number = 0
): Promise<void> {
    stage.style.transform = formatTranslate3d(toTranslateX, translateY);
    if (typeof stage.animate !== 'function') return Promise.resolve();

    const anims: Promise<boolean>[] = [
        handleAnimationFinished(stage.animate([
            { transform: formatTranslate3d(fromTranslateX, translateY) },
            { transform: formatTranslate3d(toTranslateX, translateY) }
        ], { duration, easing: PageMotionTokens.SpringBack, fill: 'none' }))
    ];
    const shadowFade = fadeLayerToZero(shadow, duration, PageMotionTokens.SpringBack);
    if (shadowFade) anims.push(shadowFade);
    const scrimFade = fadeLayerToZero(scrim, duration, PageMotionTokens.SpringBack);
    if (scrimFade) anims.push(scrimFade);
    return Promise.all(anims).then(() => {});
}

export function animateFadeTransition(
    stage: HTMLElement,
    toTranslateX: number,
    onMidpoint?: () => void,
    duration = PageMotionTokens.FadeDuration,
    isCurrentGeneration?: () => boolean,
    toTranslateY: number = 0
): Promise<void> {
    const entryStageGen = getStageGeneration(stage);
    const isCurrent = () =>
        getStageGeneration(stage) === entryStageGen &&
        (isCurrentGeneration ? isCurrentGeneration() : true);

    if (!isCurrent()) return Promise.resolve();

    const applyTransform = () => {
        stage.style.transform = formatTranslate3d(toTranslateX, toTranslateY);
        onMidpoint?.();
    };
    if (typeof stage.animate !== 'function') {
        applyTransform();
        return Promise.resolve();
    }

    const half = Math.max(50, Math.floor(duration / 2));
    const fadeOut = stage.animate([
        { opacity: parseFloat(stage.style.opacity || '1') },
        { opacity: 0 }
    ], { duration: half, easing: 'ease-in', fill: 'none' });

    return handleAnimationFinished(fadeOut).then((completed) => {
        if (!completed || !isCurrent()) return;
        applyTransform();
        if (!isCurrent()) return;
        const fadeIn = stage.animate([{ opacity: 0 }, { opacity: 1 }], {
            duration: half,
            easing: 'ease-out',
            fill: 'none',
        });
        return handleAnimationFinished(fadeIn).then(() => {});
    });
}

export interface PageTurnOptions {
    stage: HTMLElement;
    dragDx: number;
    fromOffsetX: number;
    toOffsetX: number;
    direction: 'next' | 'prev';
    animType: 'slide' | 'cover' | 'fade' | 'curl' | 'none';
    step: number;
    axis?: 'x' | 'y';
    isRtl?: boolean;
    duration?: number;
    onCommitTarget?: (targetOffsetX: number) => void;
    onStartAnimation?: () => void;
    onEndAnimation?: () => void;
    isCurrentGeneration?: () => boolean;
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
        axis = 'x',
        isRtl = false,
        duration: explicitDuration,
        onCommitTarget,
        onStartAnimation,
        onEndAnimation,
        isCurrentGeneration
    } = options;

    if (isCurrentGeneration && !isCurrentGeneration()) return Promise.resolve();

    const isVerticalAxis = axis === 'y';
    const vw = getViewportWidth();
    const toTranslateX = isVerticalAxis ? 0 : -toOffsetX;
    const toTranslateY = isVerticalAxis ? -toOffsetX : 0;

    let fromTranslateX: number;
    if (isVerticalAxis) {
        const movingRightward = isRtl ? direction === 'next' : direction === 'prev';
        const remainingEnter = Math.max(0, vw - Math.min(vw, Math.abs(dragDx)));
        fromTranslateX = movingRightward ? -remainingEnter : remainingEnter;
    } else {
        fromTranslateX = -fromOffsetX + dragDx;
    }

    if (animType === 'none' || animType === 'curl') {
        resetAnimationLayers(stage, toTranslateX, toTranslateY);
        onCommitTarget?.(toOffsetX);
        return Promise.resolve();
    }

    const motionGen = bumpStageGeneration(stage);
    const isCurrent = () =>
        getStageGeneration(stage) === motionGen &&
        (isCurrentGeneration ? isCurrentGeneration() : true);

    cancelActiveAnimations(stage);
    onStartAnimation?.();
    if (!isCurrent()) return Promise.resolve();

    const distance = isVerticalAxis
        ? vw
        : (Math.abs(toOffsetX - fromOffsetX) > 0 ? Math.abs(toOffsetX - fromOffsetX) : step);
    const dur = explicitDuration ?? PageMotionTokens.DefaultPageDuration;

    let animationPromise: Promise<void>;
    if (animType === 'fade') {
        animationPromise = animateFadeTransition(
            stage,
            toTranslateX,
            () => { if (isCurrent()) onCommitTarget?.(toOffsetX); },
            dur,
            isCurrent,
            toTranslateY
        );
    } else if (animType === 'cover') {
        const { shadow, scrim } = ensureAnimationLayers();
        cancelActiveAnimations(shadow);
        cancelActiveAnimations(scrim);
        onCommitTarget?.(toOffsetX);
        if (!isCurrent()) return Promise.resolve();
        animationPromise = animateCoverTransition(
            stage, shadow, scrim, direction, fromTranslateX, toTranslateX, dragDx, dur, distance, toTranslateY, isRtl
        );
    } else {
        onCommitTarget?.(toOffsetX);
        if (!isCurrent()) return Promise.resolve();
        animationPromise = animateSlideTransition(stage, fromTranslateX, toTranslateX, dur, toTranslateY);
    }

    // 已被后续操作覆写的动画在 .finished 微任务中严格空操作，防止覆盖新变换或提前释放动画锁
    return animationPromise.finally(() => {
        if (!isCurrent()) return;
        resetAnimationLayers(stage, toTranslateX, toTranslateY);
        onEndAnimation?.();
    });
}

export interface SpringBackOptions {
    stage: HTMLElement;
    baseTranslateX: number;
    baseTranslateY?: number;
    dragDx: number;
    animType: 'slide' | 'cover' | 'fade' | 'curl' | 'none';
    onStartAnimation?: () => void;
    onEndAnimation?: () => void;
    isCurrentGeneration?: () => boolean;
}

export function executeSpringBackTransition(options: SpringBackOptions): Promise<void> {
    const {
        stage,
        baseTranslateX,
        baseTranslateY = 0,
        dragDx,
        animType,
        onStartAnimation,
        onEndAnimation,
        isCurrentGeneration
    } = options;

    if (isCurrentGeneration && !isCurrentGeneration()) return Promise.resolve();

    if (animType === 'none' || animType === 'curl') {
        resetAnimationLayers(stage, baseTranslateX, baseTranslateY);
        return Promise.resolve();
    }

    const motionGen = bumpStageGeneration(stage);
    const isCurrent = () =>
        getStageGeneration(stage) === motionGen &&
        (isCurrentGeneration ? isCurrentGeneration() : true);

    cancelActiveAnimations(stage);
    onStartAnimation?.();
    if (!isCurrent()) return Promise.resolve();

    const fromTranslateX = baseTranslateX + dragDx;
    let animPromise: Promise<void>;
    if (animType === 'fade') {
        animPromise = typeof stage.animate === 'function'
            ? handleAnimationFinished(stage.animate(
                [{ opacity: stage.style.opacity || '1' }, { opacity: '1' }],
                { duration: 120, easing: PageMotionTokens.SpringBack, fill: 'none' }
            )).then(() => {})
            : Promise.resolve();
    } else {
        const { shadow, scrim } = ensureAnimationLayers();
        cancelActiveAnimations(shadow);
        cancelActiveAnimations(scrim);
        animPromise = animateSpringBack(stage, shadow, scrim, fromTranslateX, baseTranslateX, 160, baseTranslateY);
    }

    return animPromise.finally(() => {
        if (!isCurrent()) return;
        resetAnimationLayers(stage, baseTranslateX, baseTranslateY);
        onEndAnimation?.();
    });
}
