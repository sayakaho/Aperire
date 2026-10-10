import { describe, it, expect, beforeEach } from 'bun:test';
import { PagedLayout } from './paged-layout';
import type { StageEntry } from './types';

describe('PagedLayout Isolation & Style Cleaning', () => {
    let pagedLayout: PagedLayout;
    let headElements: { getAttribute: (attr: string) => string | null; remove: () => void }[] = [];

    beforeEach(() => {
        pagedLayout = new PagedLayout();
        headElements = [];

        // 模拟最小 DOM 环境
        (globalThis as any).document = {
            head: {
                querySelectorAll: (selector: string) => {
                    if (selector.includes('data-chapter-index')) {
                        return headElements;
                    }
                    return [];
                },
                appendChild: (el: any) => {
                    headElements.push(el);
                },
                contains: (_el: any) => false
            },
            getElementById: (id: string) => {
                return {
                    id,
                    innerHTML: '',
                    appendChild: () => {},
                    querySelectorAll: () => []
                };
            },
            documentElement: {
                scrollLeft: 0,
                scrollWidth: 1000
            },
            body: {
                className: '',
                classList: {
                    value: '',
                    contains: () => false,
                    remove: () => {},
                    add: () => {}
                }
            }
        };

        (globalThis as any).window = {
            innerWidth: 400,
            scrollTo: () => {}
        };
    });

    it('should strip head styles belonging to other chapters upon mount', () => {
        let removedCh1 = false;
        let removedCh2 = false;

        headElements = [
            {
                getAttribute: (attr: string) => attr === 'data-chapter-index' ? '1' : null,
                remove: () => { removedCh1 = true; }
            },
            {
                getAttribute: (attr: string) => attr === 'data-chapter-index' ? '2' : null,
                remove: () => { removedCh2 = true; }
            }
        ];

        const dummySection = {
            querySelector: () => null,
            querySelectorAll: () => [],
            appendChild: () => {},
            setAttribute: () => {},
            style: {}
        } as unknown as HTMLElement;

        const entryChapter2: StageEntry = {
            chapterIndex: 2,
            section: dummySection,
            newBodyClasses: [],
            url: 'https://test/ch2.xhtml',
            styleElements: []
        };

        pagedLayout.mount(entryChapter2);

        // 第 1 章样式必须被卸载，第 2 章样式必须被保留
        expect(removedCh1).toBe(true);
        expect(removedCh2).toBe(false);
    });
});
