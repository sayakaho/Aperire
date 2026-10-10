export interface ParsedChapter {
    section: HTMLElement;
    newBody: HTMLElement;
    styleElements: (HTMLStyleElement | HTMLLinkElement)[];
}

/**
 * 将章节独立专属样式标签挂载到主页面 head
 */
export function mountChapterStyles(chapterIndex: number, styles: (HTMLStyleElement | HTMLLinkElement)[]): void {
    if (!styles || styles.length === 0) return;
    for (const styleEl of styles) {
        if (!document.head.contains(styleEl)) {
            document.head.appendChild(styleEl);
        }
    }
}

/**
 * 卸载指定章节挂载在 head 中的专属样式标签 (style 与 link)，杜绝全局 CSS 污染与内存泄漏
 */
export function removeChapterStyles(chapterIndex: number): void {
    const elements = document.head.querySelectorAll(
        `style[data-chapter-index="${chapterIndex}"], link[data-chapter-index="${chapterIndex}"]`
    );
    elements.forEach((el) => el.remove());
}

/**
 * 解析章节 HTML 文本并提取正文 section 与关联样式
 * 数据层已在 Kotlin 管道完成终态 URL 绝对化变基与外壳包装，此处直接消费
 */
export function parseChapterHtml(htmlText: string, url: string, chapterIndex: number): ParsedChapter | null {
    const parser = new DOMParser();
    const doc = parser.parseFromString(htmlText, 'text/html');

    // 提取章节内部样式节点并打上 data-chapter-index 标记
    const styleElements: (HTMLStyleElement | HTMLLinkElement)[] = [];
    const styles = doc.querySelectorAll('head style:not(#mr-initial-theme), head link[rel="stylesheet"]:not([href*="__aperire"])');
    styles.forEach((st) => {
        if (st.tagName.toLowerCase() === 'style') {
            const clone = st.cloneNode(true) as HTMLStyleElement;
            clone.setAttribute('data-chapter-index', chapterIndex.toString());
            styleElements.push(clone);
        } else if (st.tagName.toLowerCase() === 'link') {
            const href = st.getAttribute('href');
            if (href) {
                const clone = st.cloneNode(true) as HTMLLinkElement;
                clone.setAttribute('data-chapter-index', chapterIndex.toString());
                styleElements.push(clone);
            }
        }
    });

    const newBody = doc.body;
    if (!newBody) return null;

    // 优先复用数据层 SSR 预包装的舞台结构，杜绝 #mr-active-stage 重复嵌套
    const existingSection = newBody.querySelector<HTMLElement>('#mr-active-stage > section.mr-chapter') ||
                            newBody.querySelector<HTMLElement>('section.mr-chapter');
    let section: HTMLElement;
    if (existingSection) {
        section = existingSection;
        section.id = `chapter-${chapterIndex}`;
        section.setAttribute('data-chapter-index', chapterIndex.toString());
    } else {
        section = document.createElement('section');
        section.className = `mr-chapter ${newBody.className}`.trim();
        section.id = `chapter-${chapterIndex}`;
        section.setAttribute('data-chapter-index', chapterIndex.toString());

        // 采用节点指针搬迁（Node Adoption）替代 innerHTML 序列化，消除大章节二次反序列化解析开销
        while (newBody.firstChild) {
            section.appendChild(newBody.firstChild);
        }
    }

    return { section, newBody, styleElements };
}
