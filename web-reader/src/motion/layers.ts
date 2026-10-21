/**
 * Web Reader 动效图层与视效辅助节点管理模块。
 *
 * 职责与业务边界：
 * - 负责创建与挂载 Cover 仿真模式所需的边缘投影图层（#mr-cover-shadow）与底层半透明遮罩（#mr-page-scrim）；
 * - 负责动画结束或中断时，原子清理所有图层的 GPU 变换、透明度与运行中的 Web Animations。
 */

/**
 * 确保 Cover 仿真翻页模式所需的扁平边缘阴影与底层 Scrim 遮罩 DOM 节点已注入文档。
 *
 * @returns 包含底层遮罩节点与阴影节点的图层对象
 */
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

/**
 * 重置主舞台及辅助动效图层的矩阵变换与透明度，取消正在执行的 WAAPI 动画。
 *
 * @param stage 可选的主阅读舞台容器节点，传入时将清除其内部所有动画与内联样式
 */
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

