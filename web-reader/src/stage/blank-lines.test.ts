import { describe, expect, it } from 'bun:test';
import { annotateBlankLines, isEffectivelyBlankText } from './blank-lines';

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
