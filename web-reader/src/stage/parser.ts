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

const CHARSET_REGEX = /@charset\s+["'][^"']*["'];?/gi;
const INITIAL_THEME_ID_REGEX = /\bid\s*=\s*["']mr-initial-theme["']/i;
const CHAPTER_STYLE_ID_REGEX = /\bid\s*=\s*["']mr-chapter-style["']/i;
const CUSTOM_FONTS_ID_REGEX = /\bid\s*=\s*["']mr-custom-fonts["']/i;
const CUSTOM_CSS_ID_REGEX = /\bid\s*=\s*["']mr-custom-css["']/i;
const STYLE_TAG_REGEX = /<style(?:\s+[^>]*)?>([\s\S]*?)<\/style>/gi;
const LINK_STYLESHEET_REGEX = /<link\b(?=[^>]*\brel=["']stylesheet["'])(?=[^>]*\bhref=["']([^"']+)["'])[^>]*>/gi;
const BODY_CLASS_REGEX = /<body[^>]*class=["']([^"']*)["'][^>]*>/i;
const SECTION_MR_CHAPTER_REGEX = /<section[^>]*class=["'][^"']*mr-chapter[^"']*["'][^>]*>([\s\S]*?)<\/section>/i;
const BODY_CONTENT_REGEX = /<body[^>]*>([\s\S]*?)<\/body>/i;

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
 * 清空专属章节样式
 */
export function removeChapterStyles(_chapterIndex?: number): void {
    if (typeof document === 'undefined' || typeof document.getElementById !== 'function') return;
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
 * 健壮且极速地从 HTML 纯文本提取章节样式、body 类名及规范化正文
 * 1. 外联 <link rel="stylesheet" href="..."> 转换为头部 @import url("...")，保证外部 CSS 级联生效
 * 2. 剥离内联 <style> 中的 @charset，杜绝多 style 合并时的语法解析中断
 * 3. 严格排除 #mr-initial-theme 与 #mr-chapter-style
 */
export function extractChapterData(htmlText: string, chapterIndex: number): ExtractedChapter {
    const importRules: string[] = [];
    const styleRules: string[] = [];

    // 1. 扫描并转换外联样式表为 @import 规则
    let linkMatch: RegExpExecArray | null;
    LINK_STYLESHEET_REGEX.lastIndex = 0;
    while ((linkMatch = LINK_STYLESHEET_REGEX.exec(htmlText)) !== null) {
        const href = linkMatch[1]?.trim();
        if (href && !href.includes('__aperire')) {
            importRules.push(`@import url("${href}");`);
        }
    }

    // 2. 扫描并清洗内联样式标签
    let styleMatch: RegExpExecArray | null;
    STYLE_TAG_REGEX.lastIndex = 0;
    while ((styleMatch = STYLE_TAG_REGEX.exec(htmlText)) !== null) {
        const fullTag = styleMatch[0];
        if (!INITIAL_THEME_ID_REGEX.test(fullTag) &&
            !CHAPTER_STYLE_ID_REGEX.test(fullTag) &&
            !CUSTOM_FONTS_ID_REGEX.test(fullTag) &&
            !CUSTOM_CSS_ID_REGEX.test(fullTag)) {
            const rawCss = styleMatch[1].replace(CHARSET_REGEX, '').trim();
            if (rawCss) {
                styleRules.push(rawCss);
            }
        }
    }

    // 3. 构建合法的单一样式表：@import 规则置顶，后接内联局部样式
    const cssText = [...importRules, ...styleRules].join('\n');

    // 4. 提取 body 类名
    const bodyClassMatch = BODY_CLASS_REGEX.exec(htmlText);
    const bodyClasses = bodyClassMatch && bodyClassMatch[1]
        ? bodyClassMatch[1].trim().split(/\s+/).filter(Boolean)
        : [];

    // 5. 提取正文内容
    let bodyContent = '';
    const sectionMatch = SECTION_MR_CHAPTER_REGEX.exec(htmlText);
    if (sectionMatch) {
        bodyContent = sectionMatch[1];
    } else {
        const bodyContentMatch = BODY_CONTENT_REGEX.exec(htmlText);
        bodyContent = bodyContentMatch ? bodyContentMatch[1] : htmlText;
    }

    const filteredClasses = bodyClasses.filter(
        (cls) => !cls.startsWith('mr-') && cls !== 'paged-mode' && cls !== 'vertical-mode' && cls !== 'dark-mode' && cls !== 'hide-scrollbar'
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
 * 1. 样式优先原子注入：确保 DOM 挂载时 CSSOM 规则已就绪，消除 FOUC
 * 2. innerHTML 单步直连：原生 C++ 构建当前章节 DOM，一步回收旧章节
 * 3. firstElementChild 优先获取：以 O(1) 替代慢速 querySelector 属性检索
 */
export function mountChapterDirect(
    htmlText: string,
    chapterIndex: number
): { section: HTMLElement; bodyClasses: string[] } {
    const data = extractChapterData(htmlText, chapterIndex);
    applyChapterStyles(data.cssText);

    const legacyStage = document.getElementById('mr-active-stage');
    if (legacyStage) {
        legacyStage.remove();
    }

    const temp = document.createElement('div');
    temp.innerHTML = data.cleanHtml;
    const newSection = temp.firstElementChild as HTMLElement;

    const existingSections = document.body.querySelectorAll<HTMLElement>('section.mr-chapter');
    if (existingSections.length > 0) {
        existingSections[0].replaceWith(newSection);
        for (let i = 1; i < existingSections.length; i++) {
            existingSections[i].remove();
        }
    } else {
        document.body.appendChild(newSection);
    }

    return {
        section: newSection,
        bodyClasses: data.bodyClasses
    };
}
