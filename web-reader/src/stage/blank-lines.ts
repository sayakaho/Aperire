/**
 * Idempotent blank-line & redundant <br> annotator for mounted chapter sections.
 *
 * Annotates elements with CSS classes (`mr-blank-line` / `mr-redundant-br`) or wraps
 * leading whitespace in `span.mr-leading-space` without altering block indices.
 */

const IGNORED_WHITESPACE_REGEX = /[\s\u00A0\u1680\u2000-\u200D\u2028\u2029\u202F\u205F\u3000\uFEFF]+/g;
const LEADING_WHITESPACE_REGEX = /^[\s\u00A0\u1680\u2000-\u200B\u202F\u205F\u3000\uFEFF]+/;
const NON_TEXT_MEDIA_SELECTOR = 'img, svg, hr, table, video, audio, canvas, iframe, object, embed, input, button, select, textarea';
const BLOCK_DESCENDANT_SELECTOR = 'p, div, h1, h2, h3, h4, h5, h6, ul, ol, dl, blockquote, pre, table, figure, section, article, main, aside, nav, header, footer, hr';
const LEADING_SPACE_SKIP_TAGS = new Set(['SCRIPT', 'STYLE', 'RT', 'RP']);
const LEADING_SPACE_STOP_TAGS = new Set(['BR', 'IMG', 'SVG', 'HR', 'TABLE', 'VIDEO', 'AUDIO', 'CANVAS', 'IFRAME']);

const annotatedSections = new WeakSet<HTMLElement>();
const leadingSpaceAnnotatedSections = new WeakSet<HTMLElement>();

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
    return typeof el.closest === 'function' && Boolean(el.closest('figure, pre, code, table'));
}

function findSignificantSibling(node: Node, dir: 'previousSibling' | 'nextSibling'): Node | null {
    let cur = node[dir];
    while (cur) {
        if (cur.nodeType === 8 || (cur.nodeType === 3 && isEffectivelyBlankText(cur.textContent))) {
            cur = cur[dir];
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
        const prev = findSignificantSibling(br, 'previousSibling');
        const next = findSignificantSibling(br, 'nextSibling');
        if (isBrElement(prev) || (prev !== null && next === null)) {
            br.classList?.add?.('mr-redundant-br');
        }
    }
}

function wrapLeadingWhitespaceInBlock(container: Node): boolean {
    const doc = container.ownerDocument ?? (typeof document !== 'undefined' ? document : null);
    if (!doc || typeof doc.createElement !== 'function') return true;

    const children = Array.from(container.childNodes);
    for (let i = 0; i < children.length; i++) {
        const child = children[i];
        if (child.nodeType === 8) continue;

        if (child.nodeType === 3) {
            const textNode = child as Text;
            const raw = textNode.nodeValue ?? '';
            if (raw.length === 0) continue;

            const match = LEADING_WHITESPACE_REGEX.exec(raw);
            if (!match) return true;

            const leadingLen = match[0].length;
            const parent = textNode.parentNode;
            if (!parent) return true;

            const span = doc.createElement('span');
            span.className = 'mr-leading-space';
            if (leadingLen < raw.length) {
                textNode.splitText(leadingLen);
                parent.insertBefore(span, textNode);
                span.appendChild(textNode);
                return true;
            }
            parent.insertBefore(span, textNode);
            span.appendChild(textNode);
            continue;
        }

        if (child.nodeType === 1) {
            const el = child as HTMLElement;
            const tag = el.tagName?.toUpperCase() ?? '';
            if (LEADING_SPACE_SKIP_TAGS.has(tag) || el.classList?.contains?.('mr-leading-space')) {
                continue;
            }
            if (LEADING_SPACE_STOP_TAGS.has(tag) || wrapLeadingWhitespaceInBlock(el)) {
                return true;
            }
        }
    }
    return false;
}

export function annotateLeadingSpaces(section: HTMLElement | null | undefined): void {
    if (!section || typeof section.querySelectorAll !== 'function') return;
    if (leadingSpaceAnnotatedSections.has(section)) return;
    leadingSpaceAnnotatedSections.add(section);

    const blocks = section.querySelectorAll<HTMLElement>('p, div');
    for (let i = 0; i < blocks.length; i++) {
        const el = blocks[i];
        if (isProtectedContainer(el) || el.classList?.contains?.('mr-blank-line')) continue;
        if (el.tagName?.toUpperCase() === 'DIV' && el.querySelector(BLOCK_DESCENDANT_SELECTOR) !== null) {
            continue;
        }
        if (isEffectivelyBlankText(el.textContent)) continue;
        wrapLeadingWhitespaceInBlock(el);
    }
}

export function annotateSectionIfEnabled(
    section: HTMLElement | null | undefined,
    styleClasses?: readonly string[]
): void {
    if (!section || !styleClasses || styleClasses.length === 0) return;
    if (styleClasses.includes('collapse-blank-lines')) {
        annotateBlankLines(section);
    }
    if (styleClasses.includes('strip-leading-spaces')) {
        annotateLeadingSpaces(section);
    }
}
