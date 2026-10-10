import { readerStore, getMetadata } from '../store';
import { scopeSvgIds } from '../utils';

/**
 * 获取当前经过规范化清洗的章节分割线 SVG 模板
 */
export function getDividerTemplate(): string | null {
    const raw = readerStore.getState().typography.divider;
    return (raw && raw !== 'none' && raw.trim() !== '') ? raw : null;
}

/**
 * 动态同步活动舞台中所有章节的分割线状态
 */
export function syncAllChapterDividers(): void {
    const sections = document.querySelectorAll<HTMLElement>('section.mr-chapter');
    sections.forEach((section) => {
        const idxStr = section.getAttribute('data-chapter-index');
        if (idxStr !== null) {
            const idx = parseInt(idxStr, 10);
            attachChapterDivider(section, idx);
        }
    });
}

export function createChapterDivider(chapterIndex: number): HTMLElement | null {
    const template = getDividerTemplate();
    if (!template) return null;
    const divider = document.createElement('div');
    divider.className = 'mr-chapter-divider';
    divider.setAttribute('role', 'separator');
    divider.setAttribute('aria-hidden', 'true');
    divider.innerHTML = scopeSvgIds(template, `mr-div-ch${chapterIndex}-`);
    return divider;
}

export function attachChapterDivider(section: HTMLElement, chapterIndex: number): void {
    const totalChapters = getMetadata().totalChapters;
    if (totalChapters > 0 && chapterIndex >= totalChapters - 1) {
        section.setAttribute('data-last-chapter', 'true');
        const existing = section.querySelector('.mr-chapter-divider');
        if (existing) existing.remove();
        return;
    }

    const template = getDividerTemplate();
    const existing = section.querySelector<HTMLElement>('.mr-chapter-divider');
    if (!template) {
        if (existing) existing.remove();
        return;
    }

    if (!existing) {
        const divider = createChapterDivider(chapterIndex);
        if (divider) {
            section.appendChild(divider);
        }
    } else {
        existing.innerHTML = scopeSvgIds(template, `mr-div-ch${chapterIndex}-`);
    }
}

// 自动响应 Store 中 typography.divider 变更并同步活动 DOM
readerStore.subscribeKey('typography', (curr, prev) => {
    if (curr.divider !== prev.divider) {
        syncAllChapterDividers();
    }
});

