/**
 * Idempotent blank-line & redundant <br> annotator for mounted chapter sections.
 *
 * Strictly annotates elements with CSS classes (`mr-blank-line` / `mr-redundant-br`)
 * without inserting or removing DOM nodes, keeping block indices stable for search,
 * selection anchors, and TTS playback.
 */

const IGNORED_WHITESPACE_REGEX = /[\s\u00A0\u1680\u2000-\u200D\u2028\u2029\u202F\u205F\u3000\uFEFF]+/g;
const NON_TEXT_MEDIA_SELECTOR = 'img, svg, hr, table, video, audio, canvas, iframe, object, embed, input, button, select, textarea';
const BLOCK_DESCENDANT_SELECTOR = 'p, div, h1, h2, h3, h4, h5, h6, ul, ol, dl, blockquote, pre, table, figure, section, article, main, aside, nav, header, footer, hr';

const annotatedSections = new WeakSet<HTMLElement>();

export function isEffectivelyBlankText(text: string | null | undefined): boolean {
    if (!text) return true;
    return text.replace(IGNORED_WHITESPACE_REGEX, '').length === 0;
}

function isProtectedContainer(el: HTMLElement): boolean {
    if (
        el.classList?.contains?.('mr-image-container') ||
        el.classList?.contains?.('mr-multi-image-page') ||
        el.classList?.contains?.('mr-chapter')
    ) {
        return true;
    }
    if (typeof el.closest === 'function' && el.closest('figure, pre, code, table')) {
        return true;
    }
    return false;
}

function findPrevSignificantSibling(node: Node): Node | null {
    let cur = node.previousSibling;
    while (cur) {
        if (cur.nodeType === 8) { // Comment
            cur = cur.previousSibling;
            continue;
        }
        if (cur.nodeType === 3 && isEffectivelyBlankText(cur.textContent)) {
            cur = cur.previousSibling;
            continue;
        }
        return cur;
    }
    return null;
}

function findNextSignificantSibling(node: Node): Node | null {
    let cur = node.nextSibling;
    while (cur) {
        if (cur.nodeType === 8) {
            cur = cur.nextSibling;
            continue;
        }
        if (cur.nodeType === 3 && isEffectivelyBlankText(cur.textContent)) {
            cur = cur.nextSibling;
            continue;
        }
        return cur;
    }
    return null;
}

function isBrElement(node: Node | null): boolean {
    return !!node && node.nodeType === 1 && (node as Element).tagName?.toUpperCase() === 'BR';
}

export function annotateBlankLines(section: HTMLElement | null | undefined): void {
    if (!section || typeof section.querySelectorAll !== 'function') return;
    if (annotatedSections.has(section)) return;
    annotatedSections.add(section);

    const blocks = section.querySelectorAll<HTMLElement>('p, div');
    for (let i = 0; i < blocks.length; i++) {
        const el = blocks[i];
        if (isProtectedContainer(el)) continue;
        if (el.querySelector(NON_TEXT_MEDIA_SELECTOR) !== null) continue;
        if (el.tagName?.toUpperCase() === 'DIV' && el.querySelector(BLOCK_DESCENDANT_SELECTOR) !== null) {
            continue;
        }
        if (isEffectivelyBlankText(el.textContent)) {
            el.classList?.add?.('mr-blank-line');
        }
    }

    const breaks = section.querySelectorAll<HTMLElement>('br');
    for (let i = 0; i < breaks.length; i++) {
        const br = breaks[i];
        if (typeof br.closest === 'function' && br.closest('pre, code, .mr-blank-line')) {
            continue;
        }
        const prev = findPrevSignificantSibling(br);
        const next = findNextSignificantSibling(br);
        if (isBrElement(prev) || (prev !== null && next === null)) {
            br.classList?.add?.('mr-redundant-br');
        }
    }
}
