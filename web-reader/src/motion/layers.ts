/**
 * 确保 Cover 模式所需的扁平边缘阴影与底层 Scrim 遮罩存在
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
 * 重置主动画图层的变换与透明度，隐藏阴影和遮罩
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
