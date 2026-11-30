import { describe, expect, it } from 'bun:test';
import { annotateBlankLines, annotateLeadingSpaces, annotateSectionIfEnabled, isEffectivelyBlankText } from './blank-lines';

interface FakeNode {
    nodeType: number;
    tagName?: string;
    textContent: string;
    previousSibling: FakeNode | null;
    nextSibling: FakeNode | null;
    classes: Set<string>;
    classList: {
        contains: (cls: string) => boolean;
        add: (cls: string) => void;
    };
    querySelector: (selector: string) => FakeNode | null;
    closest: (selector: string) => FakeNode | null;
}

function createFakeElement(
    tagName: string,
    options: {
        textContent?: string;
        classes?: string[];
        hasMedia?: boolean;
        hasBlockChild?: boolean;
        closestMatches?: string[];
    } = {}
): FakeNode {
    const classes = new Set<string>(options.classes ?? []);
    const node: FakeNode = {
        nodeType: 1,
        tagName: tagName.toUpperCase(),
        textContent: options.textContent ?? '',
        previousSibling: null,
        nextSibling: null,
        classes,
        classList: {
            contains: (cls: string) => classes.has(cls),
            add: (cls: string) => {
                classes.add(cls);
            }
        },
        querySelector: (selector: string) => {
            if (selector.includes('img') && options.hasMedia) return node;
            if (selector.includes('blockquote') && options.hasBlockChild) return node;
            return null;
        },
        closest: (selector: string) => {
            const matched = options.closestMatches ?? [];
            for (let i = 0; i < matched.length; i++) {
                if (selector.includes(matched[i])) return node;
            }
            return null;
        }
    };
    return node;
}

function createTextNode(text: string): FakeNode {
    return {
        nodeType: 3,
        textContent: text,
        previousSibling: null,
        nextSibling: null,
        classes: new Set<string>(),
        classList: { contains: () => false, add: () => {} },
        querySelector: () => null,
        closest: () => null
    };
}

function linkSiblings(nodes: FakeNode[]): void {
    for (let i = 0; i < nodes.length; i++) {
        nodes[i].previousSibling = i > 0 ? nodes[i - 1] : null;
        nodes[i].nextSibling = i < nodes.length - 1 ? nodes[i + 1] : null;
    }
}

describe('isEffectivelyBlankText', () => {
    it('treats ASCII spaces, NBSP, full-width spaces, and zero-width chars as blank', () => {
        expect(isEffectivelyBlankText('')).toBe(true);
        expect(isEffectivelyBlankText('   \n\t  ')).toBe(true);
        expect(isEffectivelyBlankText('\u00A0\u3000\u200B\uFEFF')).toBe(true);
    });

    it('treats visible text as non-blank', () => {
        expect(isEffectivelyBlankText('正文')).toBe(false);
        expect(isEffectivelyBlankText('\u3000a\u00A0')).toBe(false);
    });
});

describe('annotateBlankLines', () => {
    it('marks empty paragraphs and leaf divs while protecting media and wrapper divs', () => {
        const emptyP = createFakeElement('p', { textContent: '' });
        const nbspP = createFakeElement('p', { textContent: '\u00A0' });
        const fullWidthSpaceP = createFakeElement('p', { textContent: '\u3000\u3000' });
        const leafEmptyDiv = createFakeElement('div', { textContent: '  ' });
        const textP = createFakeElement('p', { textContent: 'Hello' });
        const mediaP = createFakeElement('p', { textContent: '', hasMedia: true });
        const imageContainerDiv = createFakeElement('div', { textContent: '', classes: ['mr-image-container'] });
        const wrapperDiv = createFakeElement('div', { textContent: '', hasBlockChild: true });
        const tableEmptyP = createFakeElement('p', { textContent: '', closestMatches: ['table'] });

        const section: any = {
            querySelectorAll: (sel: string) =>
                sel === 'p, div'
                    ? [emptyP, nbspP, fullWidthSpaceP, leafEmptyDiv, textP, mediaP, imageContainerDiv, wrapperDiv, tableEmptyP]
                    : []
        };

        annotateBlankLines(section);

        expect(emptyP.classes.has('mr-blank-line')).toBe(true);
        expect(nbspP.classes.has('mr-blank-line')).toBe(true);
        expect(fullWidthSpaceP.classes.has('mr-blank-line')).toBe(true);
        expect(leafEmptyDiv.classes.has('mr-blank-line')).toBe(true);
        expect(textP.classes.has('mr-blank-line')).toBe(false);
        expect(mediaP.classes.has('mr-blank-line')).toBe(false);
        expect(imageContainerDiv.classes.has('mr-blank-line')).toBe(false);
        expect(wrapperDiv.classes.has('mr-blank-line')).toBe(false);
        expect(tableEmptyP.classes.has('mr-blank-line')).toBe(false);
    });

    it('marks consecutive and trailing <br> elements while preserving single inline <br>', () => {
        const text1 = createTextNode('Line 1');
        const br1 = createFakeElement('br');
        const whitespace = createTextNode(' \u00A0 ');
        const br2 = createFakeElement('br');
        const text2 = createTextNode('Line 2');
        const brSingle = createFakeElement('br');
        const text3 = createTextNode('Line 3');
        const brTrailing = createFakeElement('br');
        linkSiblings([text1, br1, whitespace, br2, text2, brSingle, text3, brTrailing]);

        const brInsidePre = createFakeElement('br', { closestMatches: ['pre'] });
        const brInsidePre2 = createFakeElement('br', { closestMatches: ['pre'] });
        linkSiblings([brInsidePre, brInsidePre2]);

        const section: any = {
            querySelectorAll: (sel: string) =>
                sel === 'br'
                    ? [br1, br2, brSingle, brTrailing, brInsidePre, brInsidePre2]
                    : []
        };

        annotateBlankLines(section);

        expect(br1.classes.has('mr-redundant-br')).toBe(false);
        expect(br2.classes.has('mr-redundant-br')).toBe(true);
        expect(brSingle.classes.has('mr-redundant-br')).toBe(false);
        expect(brTrailing.classes.has('mr-redundant-br')).toBe(true);
        expect(brInsidePre2.classes.has('mr-redundant-br')).toBe(false);
    });
});

describe('annotateLeadingSpaces', () => {
    function createDomTree() {
        interface MiniNode {
            nodeType: number;
            tagName?: string;
            className?: string;
            nodeValue?: string;
            parentNode: MiniNode | null;
            childNodes: MiniNode[];
            ownerDocument: any;
            classes: Set<string>;
            classList: { contains: (c: string) => boolean; add: (c: string) => void };
            textContent: string;
            querySelector: (s: string) => MiniNode | null;
            closest: (s: string) => MiniNode | null;
            appendChild: (c: MiniNode) => MiniNode;
            insertBefore: (c: MiniNode, ref: MiniNode | null) => MiniNode;
            splitText?: (offset: number) => MiniNode;
        }

        const doc: any = {
            createElement: (tag: string) => createEl(tag)
        };

        function attach(parent: MiniNode, child: MiniNode, ref: MiniNode | null = null): MiniNode {
            if (child.parentNode) {
                const idx = child.parentNode.childNodes.indexOf(child);
                if (idx >= 0) child.parentNode.childNodes.splice(idx, 1);
            }
            child.parentNode = parent;
            if (ref) {
                const idx = parent.childNodes.indexOf(ref);
                if (idx >= 0) {
                    parent.childNodes.splice(idx, 0, child);
                    return child;
                }
            }
            parent.childNodes.push(child);
            return child;
        }

        function createEl(tag: string, closestMatches: string[] = []): MiniNode {
            const classes = new Set<string>();
            const el: MiniNode = {
                nodeType: 1,
                tagName: tag.toUpperCase(),
                parentNode: null,
                childNodes: [],
                ownerDocument: doc,
                classes,
                get className() {
                    return Array.from(classes).join(' ');
                },
                set className(val: string) {
                    classes.clear();
                    val.split(/\s+/).filter(Boolean).forEach((c) => classes.add(c));
                },
                classList: {
                    contains: (c: string) => classes.has(c),
                    add: (c: string) => { classes.add(c); }
                },
                get textContent() {
                    return el.childNodes.map((c) => c.textContent).join('');
                },
                querySelector: () => null,
                closest: (sel: string) => closestMatches.some((m) => sel.includes(m)) ? el : null,
                appendChild: (c: MiniNode) => attach(el, c, null),
                insertBefore: (c: MiniNode, ref: MiniNode | null) => attach(el, c, ref)
            };
            return el;
        }

        function createText(value: string): MiniNode {
            const node: MiniNode = {
                nodeType: 3,
                nodeValue: value,
                parentNode: null,
                childNodes: [],
                ownerDocument: doc,
                classes: new Set<string>(),
                classList: { contains: () => false, add: () => {} },
                get textContent() {
                    return node.nodeValue ?? '';
                },
                querySelector: () => null,
                closest: () => null,
                appendChild: (c) => c,
                insertBefore: (c) => c,
                splitText(offset: number) {
                    const tail = createText((node.nodeValue ?? '').slice(offset));
                    node.nodeValue = (node.nodeValue ?? '').slice(0, offset);
                    if (node.parentNode) {
                        const idx = node.parentNode.childNodes.indexOf(node);
                        node.parentNode.childNodes.splice(idx + 1, 0, tail);
                        tail.parentNode = node.parentNode;
                    }
                    return tail;
                }
            };
            return node;
        }

        return { createEl, createText };
    }

    it('wraps leading full-width and NBSP spaces into span.mr-leading-space without altering body text', () => {
        const { createEl, createText } = createDomTree();
        const p = createEl('p');
        p.appendChild(createText('\u3000\u3000\u00A0正文内容'));

        const cleanP = createEl('p');
        cleanP.appendChild(createText('没有缩进空格'));

        const preP = createEl('p', ['pre']);
        preP.appendChild(createText('    indented code'));

        const section: any = {
            querySelectorAll: (sel: string) => (sel === 'p, div' ? [p, cleanP, preP] : [])
        };

        annotateLeadingSpaces(section);

        expect(p.childNodes.length).toBe(2);
        expect(p.childNodes[0].tagName).toBe('SPAN');
        expect(p.childNodes[0].classList.contains('mr-leading-space')).toBe(true);
        expect(p.childNodes[0].textContent).toBe('\u3000\u3000\u00A0');
        expect(p.childNodes[1].textContent).toBe('正文内容');
        expect(p.textContent).toBe('\u3000\u3000\u00A0正文内容');

        expect(cleanP.childNodes.length).toBe(1);
        expect(cleanP.childNodes[0].textContent).toBe('没有缩进空格');

        expect(preP.childNodes.length).toBe(1);
        expect(preP.childNodes[0].textContent).toBe('    indented code');
    });

    it('skips DOM traversal and mutation when collapse/strip style classes are disabled', () => {
        const { createEl, createText } = createDomTree();
        const blankP = createEl('p');
        blankP.appendChild(createText('\u3000'));
        const indentedP = createEl('p');
        indentedP.appendChild(createText('\u3000正文'));

        let queries = 0;
        const section: any = {
            querySelectorAll: (sel: string) => {
                queries += 1;
                return sel === 'p, div' ? [blankP, indentedP] : [];
            }
        };

        annotateSectionIfEnabled(section, []);
        expect(queries).toBe(0);
        expect(blankP.classList.contains('mr-blank-line')).toBe(false);
        expect(indentedP.childNodes.length).toBe(1);

        annotateSectionIfEnabled(section, ['collapse-blank-lines', 'strip-leading-spaces']);
        expect(queries).toBeGreaterThan(0);
        expect(blankP.classList.contains('mr-blank-line')).toBe(true);
        expect(indentedP.childNodes.length).toBe(2);
        expect(indentedP.childNodes[0].classList.contains('mr-leading-space')).toBe(true);
    });
});
