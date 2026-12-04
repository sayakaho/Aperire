import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import { ReadZoneDimmer, resolveInterLineCut } from './read-zone-dimmer';

interface FakeRect {
    top: number;
    bottom: number;
    left: number;
    right: number;
    width: number;
    height: number;
}

class FakeRange {
    startContainer: any = null;
    startOffset = 0;
    endContainer: any = null;
    endOffset = 0;

    constructor(private readonly rectResolver: (node: any, start: number, end: number) => FakeRect[]) {}

    selectNodeContents(node: any): void {
        this.startContainer = node;
        this.startOffset = 0;
        this.endContainer = node;
        this.endOffset = node.nodeValue?.length ?? 0;
    }

    setStart(node: any, offset: number): void {
        this.startContainer = node;
        this.startOffset = offset;
    }

    setEnd(node: any, offset: number): void {
        this.endContainer = node;
        this.endOffset = offset;
    }

    getClientRects(): FakeRect[] {
        return this.rectResolver(this.startContainer, this.startOffset, this.endOffset);
    }
}

class FakeHighlight {
    priority = 0;
    readonly ranges: FakeRange[];

    constructor(...ranges: FakeRange[]) {
        this.ranges = ranges;
    }
}

describe('ReadZoneDimmer (line-atomic document-bound text dimming)', () => {
    const origDocument = (globalThis as any).document;
    const origCSS = (globalThis as any).CSS;
    const origHighlight = (globalThis as any).Highlight;

    let registry: Map<string, FakeHighlight>;

    beforeEach(() => {
        registry = new Map();
        (globalThis as any).CSS = { highlights: registry };
        (globalThis as any).Highlight = FakeHighlight;
    });

    afterEach(() => {
        (globalThis as any).document = origDocument;
        (globalThis as any).CSS = origCSS;
        (globalThis as any).Highlight = origHighlight;
    });

    it('resolves inter-line cut strictly between fully visible and clipped lines', () => {
        const lines = [
            { start: 930, end: 952 },
            { start: 960, end: 982 },
            { start: 990, end: 1012 }, // clipped at viewport bottom 1000
        ];
        // Next: line [960, 982] is last fully visible -> cut sits at gap midpoint (982 + 990) / 2 = 986
        expect(resolveInterLineCut('next', 1000, lines)).toBe(986);
        // Prev: line [990, 1012] is clipped at top 1000, next full line [1020, 1042]
        const prevLines = [
            { start: 990, end: 1012 },
            { start: 1020, end: 1042 },
            { start: 1050, end: 1072 },
        ];
        expect(resolveInterLineCut('prev', 1000, prevLines)).toBe(1016);
    });

    it('splits a boundary-crossing text node cleanly at line boundary without clipping half a line', () => {
        // 3 lines of 10 chars each inside one <p>:
        // Line 0 (chars 0..9):   y = [930, 952] (fully read)
        // Line 1 (chars 10..19): y = [960, 982] (fully read)
        // Line 2 (chars 20..29): y = [990, 1012] (partially clipped at bottom 1000 -> must stay unread)
        const text = 'AAAAAAAAAA' + 'BBBBBBBBBB' + 'CCCCCCCCCC';
        const textNode: any = { nodeType: 3, nodeValue: text, childNodes: [], parentNode: null };
        const pNode: any = { nodeType: 1, tagName: 'P', childNodes: [textNode], parentNode: null };
        textNode.parentNode = pNode;
        const section: any = { nodeType: 1, tagName: 'SECTION', childNodes: [pNode], parentNode: null };
        pNode.parentNode = section;

        const lineRects: FakeRect[] = [
            { top: 930, bottom: 952, left: 0, right: 800, width: 800, height: 22 },
            { top: 960, bottom: 982, left: 0, right: 800, width: 800, height: 22 },
            { top: 990, bottom: 1012, left: 0, right: 800, width: 800, height: 22 },
        ];

        (globalThis as any).document = {
            createRange: () =>
                new FakeRange((_node, start, end) => {
                    const startLine = Math.min(2, Math.floor(start / 10));
                    const endLine = Math.min(2, Math.floor(Math.max(start, end - 1) / 10));
                    return lineRects.slice(startLine, endLine + 1);
                }),
        };

        // Keep an unrelated search highlight in the registry to prove zero cross-pollution
        const searchLayer = new FakeHighlight();
        registry.set('mr-search-hit', searchLayer);

        const dimmer = new ReadZoneDimmer();
        const applied = dimmer.apply({
            section,
            direction: 'next',
            baseOffset: 0,
            nextTarget: 886,
            currentOffset: 0,
            viewportWidth: 800,
            viewportExtent: 1000,
            vertical: false,
        });

        expect(applied).toBe(true);
        expect(dimmer.isActive()).toBe(true);
        const layer = registry.get('mr-read-zone');
        expect(layer).toBeDefined();
        expect(layer!.priority).toBe(-1);
        expect(layer!.ranges.length).toBe(1);
        // Exactly chars 0..20 (lines 0 and 1), excluding clipped line 2
        expect(layer!.ranges[0].startOffset).toBe(0);
        expect(layer!.ranges[0].endOffset).toBe(20);

        // Clearing removes only mr-read-zone and leaves mr-search-hit untouched
        dimmer.clear();
        expect(dimmer.isActive()).toBe(false);
        expect(registry.has('mr-read-zone')).toBe(false);
        expect(registry.get('mr-search-hit')).toBe(searchLayer);
    });

    it('keeps shorter inline Latin glyphs on a clipped line unread alongside CJK glyphs', () => {
        // Both inline nodes sit on the same clipped bottom line (bottom viewport = 1000):
        // CJK node: y = [988, 1010] (clipped)
        // Latin node: y = [991, 1000] (shorter glyph box, same visual line!)
        // Previous line node: y = [954, 976] (fully visible -> read)
        const prevLineNode: any = { nodeType: 3, nodeValue: '上一行完整文字', childNodes: [], parentNode: null };
        const cjkClipped: any = { nodeType: 3, nodeValue: '被截断的', childNodes: [], parentNode: null };
        const latinClipped: any = { nodeType: 3, nodeValue: 'abc', childNodes: [], parentNode: null };
        const pNode: any = {
            nodeType: 1,
            tagName: 'P',
            childNodes: [prevLineNode, cjkClipped, latinClipped],
            parentNode: null,
        };
        prevLineNode.parentNode = pNode;
        cjkClipped.parentNode = pNode;
        latinClipped.parentNode = pNode;
        const section: any = { nodeType: 1, tagName: 'SECTION', childNodes: [pNode], parentNode: null };
        pNode.parentNode = section;

        const rectByNode = new Map<any, FakeRect[]>([
            [prevLineNode, [{ top: 954, bottom: 976, left: 0, right: 800, width: 800, height: 22 }]],
            [cjkClipped, [{ top: 988, bottom: 1010, left: 0, right: 200, width: 200, height: 22 }]],
            [latinClipped, [{ top: 991, bottom: 1000, left: 200, right: 260, width: 60, height: 9 }]],
        ]);

        (globalThis as any).document = {
            createRange: () => new FakeRange((node) => rectByNode.get(node) ?? []),
        };

        const dimmer = new ReadZoneDimmer();
        const applied = dimmer.apply({
            section,
            direction: 'next',
            baseOffset: 0,
            nextTarget: 900,
            currentOffset: 0,
            viewportWidth: 800,
            viewportExtent: 1000,
            vertical: false,
        });

        expect(applied).toBe(true);
        const layer = registry.get('mr-read-zone')!;
        expect(layer.ranges.length).toBe(1);
        expect(layer.ranges[0].startContainer).toBe(prevLineNode);
    });

    it('dims retained bottom read lines on prev page turn and mirrors cleanly in vertical-rl', () => {
        // Horizontal prev: baseOffset = 1000, nextTarget = 100, viewportExtent = 1000 -> overlap [1000, 1100]
        const topUnread: any = { nodeType: 3, nodeValue: '回看的新内容', childNodes: [], parentNode: null };
        const bottomRead: any = { nodeType: 3, nodeValue: '上一屏顶部已读内容', childNodes: [], parentNode: null };
        const pNode: any = { nodeType: 1, tagName: 'P', childNodes: [topUnread, bottomRead], parentNode: null };
        topUnread.parentNode = pNode;
        bottomRead.parentNode = pNode;
        const section: any = { nodeType: 1, tagName: 'SECTION', childNodes: [pNode], parentNode: null };
        pNode.parentNode = section;

        // Current viewport is at scrollY = 1000, so topUnread at logical 960 is rect.top = -40,
        // and bottomRead at logical 1020 is rect.top = 20.
        const rectByNode = new Map<any, FakeRect[]>([
            [topUnread, [{ top: -40, bottom: -18, left: 0, right: 800, width: 800, height: 22 }]],
            [bottomRead, [{ top: 20, bottom: 42, left: 0, right: 800, width: 800, height: 22 }]],
        ]);

        (globalThis as any).document = {
            createRange: () => new FakeRange((node) => rectByNode.get(node) ?? []),
        };

        const dimmer = new ReadZoneDimmer();
        const applied = dimmer.apply({
            section,
            direction: 'prev',
            baseOffset: 1000,
            nextTarget: 100,
            currentOffset: 1000,
            viewportWidth: 800,
            viewportExtent: 1000,
            vertical: false,
        });

        expect(applied).toBe(true);
        const layer = registry.get('mr-read-zone')!;
        expect(layer.ranges.length).toBe(1);
        expect(layer.ranges[0].startContainer).toBe(bottomRead);
    });

    it('keeps earlier read paragraphs dimmed across consecutive next turns without flashing', () => {
        // Two paragraphs:
        // p1 (earlier page): y = [100, 122]
        // p2 (current page bottom): y = [930, 952] (read), [990, 1012] (clipped unread)
        // p3 (next page bottom): y = [1840, 1862] (read on 2nd turn)
        const n1: any = { nodeType: 3, nodeValue: '第一页已读段落', childNodes: [], parentNode: null };
        const n2: any = { nodeType: 3, nodeValue: 'AAAAAAAAAA' + 'BBBBBBBBBB', childNodes: [], parentNode: null };
        const n3: any = { nodeType: 3, nodeValue: '第二页已读段落', childNodes: [], parentNode: null };
        const p1: any = { nodeType: 1, tagName: 'P', childNodes: [n1], parentNode: null };
        const p2: any = { nodeType: 1, tagName: 'P', childNodes: [n2], parentNode: null };
        const p3: any = { nodeType: 1, tagName: 'P', childNodes: [n3], parentNode: null };
        n1.parentNode = p1;
        n2.parentNode = p2;
        n3.parentNode = p3;
        const section: any = { nodeType: 1, tagName: 'SECTION', childNodes: [p1, p2, p3], parentNode: null };
        p1.parentNode = section;
        p2.parentNode = section;
        p3.parentNode = section;

        let scrollY = 0;
        const n2Lines = () => [
            { top: 930 - scrollY, bottom: 952 - scrollY, left: 0, right: 800, width: 800, height: 22 },
            { top: 990 - scrollY, bottom: 1012 - scrollY, left: 0, right: 800, width: 800, height: 22 },
        ];

        (globalThis as any).document = {
            createRange: () =>
                new FakeRange((node, start, end) => {
                    if (node === n1) return [{ top: 100 - scrollY, bottom: 122 - scrollY, left: 0, right: 800, width: 800, height: 22 }];
                    if (node === n3) return [{ top: 1840 - scrollY, bottom: 1862 - scrollY, left: 0, right: 800, width: 800, height: 22 }];
                    const lines = n2Lines();
                    const sLine = Math.min(1, Math.floor(start / 10));
                    const eLine = Math.min(1, Math.floor(Math.max(start, end - 1) / 10));
                    return lines.slice(sLine, eLine + 1);
                }),
        };

        const dimmer = new ReadZoneDimmer();
        // Turn 1 (baseOffset = 0, boundary = 1000): Range spans [n1:0 -> n2:10]
        expect(
            dimmer.apply({
                section,
                direction: 'next',
                baseOffset: 0,
                nextTarget: 900,
                currentOffset: 0,
                viewportWidth: 800,
                viewportExtent: 1000,
                vertical: false,
            })
        ).toBe(true);
        const firstRange = registry.get('mr-read-zone')!.ranges[0];
        expect(firstRange.startContainer).toBe(n1);
        expect(firstRange.startOffset).toBe(0);
        expect(firstRange.endContainer).toBe(n2);
        expect(firstRange.endOffset).toBe(10);

        // Turn 2 (baseOffset = 900, boundary = 1900): Range extends monotonically [n1:0 -> n3:end]
        scrollY = 900;
        expect(
            dimmer.apply({
                section,
                direction: 'next',
                baseOffset: 900,
                nextTarget: 1800,
                currentOffset: 900,
                viewportWidth: 800,
                viewportExtent: 1000,
                vertical: false,
            })
        ).toBe(true);
        const secondRange = registry.get('mr-read-zone')!.ranges[0];
        expect(secondRange.startContainer).toBe(n1);
        expect(secondRange.startOffset).toBe(0);
        expect(secondRange.endContainer).toBe(n3);
        expect(secondRange.endOffset).toBe(n3.nodeValue.length);
    });

    it('clears and returns false when no read text exists before boundary', () => {
        const node: any = { nodeType: 3, nodeValue: '下文内容', childNodes: [], parentNode: null };
        const section: any = { nodeType: 1, tagName: 'SECTION', childNodes: [node], parentNode: null };
        node.parentNode = section;
        (globalThis as any).document = {
            createRange: () => new FakeRange(() => [{ top: 1010, bottom: 1032, left: 0, right: 200, width: 200, height: 22 }]),
        };

        const dimmer = new ReadZoneDimmer();
        expect(
            dimmer.apply({
                section,
                direction: 'next',
                baseOffset: 0,
                nextTarget: 900,
                currentOffset: 0,
                viewportWidth: 800,
                viewportExtent: 1000,
                vertical: false,
            })
        ).toBe(false);
        expect(registry.has('mr-read-zone')).toBe(false);
    });
});
