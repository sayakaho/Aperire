/**
 * web-reader Layer 4: 极简原子级章节解析与样式直连模块
 *
 * 彻底废黜 DOMParser 与脱机 Document 树构建开销，
 * 采用极速纯文本正则清洗并在 head 中维护单一专用的 <style id="mr-chapter-style">。
 */

export interface ExtractedChapter {
    chapterIndex: number;
    cssText: string;
    bodyClasses: string[];
    cleanHtml: string;
}

/**
 * 在 <head> 中维护单一专用的 <style id="mr-chapter-style">，切章时直接替换 textContent 为当前章节 CSS
 */
export function applyChapterStyles(cssText: string): void {
    if (typeof document === 'undefined') return;
    let styleEl = document.getElementById('mr-chapter-style') as HTMLStyleElement | null;
    if (!styleEl) {
        styleEl = document.createElement('style');
        styleEl.id = 'mr-chapter-style';
        document.head.appendChild(styleEl);
    }
    styleEl.textContent = cssText;
}

/**
 * 清空或移除专属章节样式
 */
export function removeChapterStyles(_chapterIndex?: number): void {
    if (typeof document === 'undefined') return;
    const styleEl = document.getElementById('mr-chapter-style');
    if (styleEl) {
        styleEl.textContent = '';
    }
    const legacyElements = document.head.querySelectorAll(
        'style[data-chapter-index], link[data-chapter-index]'
    );
    legacyElements.forEach((el) => el.remove());
}

/**
 * 极简高效纯文本提取章节数据：提取 CSS 文本、body 类名和正文 section HTML，彻底消除 DOMParser 开销
 */
export function extractChapterData(htmlText: string, chapterIndex: number): ExtractedChapter {
    let cssText = '';
    const styleRegex = /<style(?:\s+[^>]*)?>([\s\S]*?)<\/style>/gi;
    let match: RegExpExecArray | null;
    while ((match = styleRegex.exec(htmlText)) !== null) {
        const fullTag = match[0];
        if (!fullTag.includes('id="mr-initial-theme"') && !fullTag.includes("id='mr-initial-theme'")) {
            cssText += match[1] + '\n';
        }
    }

    const bodyClassMatch = /<body[^>]*class=["']([^"']*)["'][^>]*>/i.exec(htmlText);
    const bodyClasses = bodyClassMatch && bodyClassMatch[1]
        ? bodyClassMatch[1].trim().split(/\s+/).filter(Boolean)
        : [];

    let bodyContent = '';
    const sectionMatch = /<section[^>]*class=["'][^"']*mr-chapter[^"']*["'][^>]*>([\s\S]*?)<\/section>/i.exec(htmlText);
    if (sectionMatch) {
        bodyContent = sectionMatch[1];
    } else {
        const bodyContentMatch = /<body[^>]*>([\s\S]*?)<\/body>/i.exec(htmlText);
        if (bodyContentMatch) {
            bodyContent = bodyContentMatch[1];
        } else {
            bodyContent = htmlText;
        }
    }

    const filteredClasses = bodyClasses.filter(
        (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode'
    );
    const classAttr = ['mr-chapter', ...filteredClasses].join(' ').trim();
    const cleanHtml = `<section id="chapter-${chapterIndex}" class="${classAttr}" data-chapter-index="${chapterIndex}">${bodyContent}</section>`;

    return {
        chapterIndex,
        cssText: cssText.trim(),
        bodyClasses: filteredClasses,
        cleanHtml
    };
}

/**
 * 极简原子直连切章挂载：
 * 1. 在 <head> 中更新单一专用的 <style id="mr-chapter-style"> 为当前章节 CSS；
 * 2. 将清洗好的 HTML 字符串直接注入 activeStage 容器。
 */
export function mountChapterDirect(
    activeStage: HTMLElement,
    htmlText: string,
    chapterIndex: number
): { section: HTMLElement; bodyClasses: string[] } {
    const data = extractChapterData(htmlText, chapterIndex);
    applyChapterStyles(data.cssText);
    activeStage.innerHTML = data.cleanHtml;
    const section = (activeStage.querySelector<HTMLElement>(`[data-chapter-index="${chapterIndex}"]`)
        || activeStage.firstElementChild) as HTMLElement;
    return {
        section,
        bodyClasses: data.bodyClasses
    };
}
