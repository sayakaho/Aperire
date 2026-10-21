/**
 * Web Reader 动效执行引擎与翻页转场调度器。
 *
 * 职责与业务边界：
 * - 负责驱动章节切入、手势跟随、翻页吸附及弹簧回弹的纯 GPU 加速 WAAPI 动画；
 * - 绝不触发浏览器重排（Reflow），所有位移与透明度变更局限于 transform 与 opacity；
 * - 动画结束后自动清理图层残留样式，保证舞台状态确定性。
 */

import { MotionTokens, PageMotionTokens, type TransitionOptions } from './tokens';
import { ensureAnimationLayers, resetAnimationLayers } from './layers';

const DEFAULT_CHAPTER_TRANSITION: Readonly<Required<TransitionOptions>> = {
    duration: MotionTokens.DefaultDuration,
    easing: MotionTokens.EmphasizedDecelerate,
    mode: 'subtle-slide',
};

/**
 * 包装 WAAPI 动画结束 Promise。
 *
 * 仅安全吞掉用户后续手势打断引发的 [AbortError]，其余非预期异常原生向上抛出。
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
 * 手势拖拽阶段实时驱动舞台及辅助图层的 1:1 跟手矩阵变换。
 *
 * @param stage 主舞台 DOM 节点
 * @param dx 水平累计拖拽位移物理像素（px）
 * @param animType 当前配置的动效类型（'slide' | 'cover' | 'fade' | 'none'）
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
 * 目标章节切入主舞台时，通过 Web Animations API 播放纯 GPU 加速的轻微过渡动效。
 *
 * @param enteringSection 即将进场的章节 DOM 节点
 * @param direction 换章方向（'next' 为下一章，'prev' 为上一章，'jump' 为跨章跳转）
 * @param options 可选的动效时长、缓动曲线与模式参数
 * @returns 动效完成的 Promise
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
 * 播放平移滑动（Slide）模式的页面吸附动画。
 *
 * @param stage 主舞台容器节点
 * @param fromX 起始水平位移像素
 * @param toX 目标水平位移像素
 * @param duration 动效持续物理时长（毫秒）
 * @returns 动画完成 Promise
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
 * 播放仿真层叠覆盖（Cover）模式的页面吸附与阴影消隐动画。
 *
 * @param stage 主舞台容器节点
 * @param shadow 边缘阴影节点
 * @param scrim 底层半透明遮罩节点
 * @param direction 翻页方向（'next' | 'prev'）
 * @param fromX 当前手指松开时的水平位移
 * @param duration 动效物理时长（毫秒）
 * @param distance 目标总位移（默认为屏幕视窗宽度）
 * @returns 动画全量完成 Promise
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
 * 播放未达到翻页判定阈值时的弹簧回弹归位动画（Spring Back）。
 *
 * @param stage 主舞台容器节点
 * @param shadow 边缘阴影节点
 * @param scrim 底层遮罩节点
 * @param fromX 当前手指松开时的水平位移
 * @param duration 回弹物理时长（毫秒）
 * @returns 动画全量完成 Promise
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
 * 播放呼吸淡入淡出动效（Fade），并在半程透明度为 0 时执行内容滚动重定位。
 *
 * @param stage 主舞台容器节点
 * @param onMidpoint 动画播放至中点（透明度为 0）时的更新回调
 * @param duration 动效整体时长（毫秒）
 * @returns 动画完成 Promise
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

/**
 * 翻页动效统一执行参数契约。
 */
export interface PageTurnOptions {
    /** 主阅读舞台 DOM 容器 */
    stage: HTMLElement;
    /** 起始平移位移（px） */
    fromX: number;
    /** 当前滚动视口位置（px） */
    currentX?: number;
    /** 翻页完成后的目标滚动位置（px） */
    toTargetX: number;
    /** 翻页方向（'next' | 'prev'） */
    direction: 'next' | 'prev';
    /** 当前生效的翻页动效类型 */
    animType: 'slide' | 'cover' | 'fade' | 'none';
    /** 单页基础跨度步长（px） */
    step: number;
    /** 真正将目标位置写盘并应用到文档 scrollLeft 的回调函数 */
    onApplyScroll: (targetX: number) => void;
    /** 动画开始前的状态通知 */
    onStartAnimation?: () => void;
    /** 动画彻底完成后的状态通知 */
    onEndAnimation?: () => void;
}

/**
 * 统一翻页动效调度器。
 *
 * 集中分发 slide / cover / fade / none 各动效分支，管理辅助图层并确保状态自愈。
 *
 * @param options 翻页动效执行参数 [PageTurnOptions]
 * @returns 动画全流程执行完毕的 Promise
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
 * 统一未达到翻页判定阈值时的回弹动效调度器。
 *
 * @param stage 主阅读舞台 DOM 容器
 * @param fromX 手指松开时的当前位移
 * @param animType 当前生效的动效类型
 * @param onStartAnimation 动画开始回调
 * @param onEndAnimation 动画结束回调
 * @returns 回弹完毕 Promise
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
