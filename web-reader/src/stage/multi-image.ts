/**
 * Dynamic viewport-aware multi-image page grouping for horizontal paged mode.
 *
 * Vertical continuous mode keeps `.mr-image-container` elements completely flat.
 * Horizontal paged mode groups consecutive short/landscape illustrations into
 * `.mr-multi-image-page` based on real viewport dimensions and intrinsic/loaded
 * image aspect ratios, with WeakMap-backed signature caching for zero-churn idempotency.
 */

export const MULTI_IMAGE_GAP_PX = 10;
const VIEWPORT_HEIGHT_FILL_LIMIT = 0.96;

const appliedSignatures = new WeakMap<HTMLElement, string>();

/**
 * Pure grouping algorithm: given aspect ratios (height / width) of consecutive
 * image containers and the real viewport size, partition indices into groups
 * whose combined scaled height (including gaps) fits within a single page.
 */
export function computeMultiImageGroups(
    aspectRatios: readonly number[],
    viewportWidth: number,
    viewportHeight: number,
    gapPx: number = MULTI_IMAGE_GAP_PX
): number[][] {
    if (aspectRatios.length === 0 || viewportWidth <= 0 || viewportHeight <= 0) {
        return [];
    }

    const maxPageHeight = viewportHeight * VIEWPORT_HEIGHT_FILL_LIMIT;
    const groups: number[][] = [];
    let i = 0;

    while (i < aspectRatios.length) {
        const firstRatio = sanitizeAspectRatio(aspectRatios[i]);
        let currentHeight = viewportWidth * firstRatio;
        const group = [i];
        let j = i + 1;

        while (j < aspectRatios.length) {
            const nextRatio = sanitizeAspectRatio(aspectRatios[j]);
            const nextHeight = viewportWidth * nextRatio;
            if (currentHeight + gapPx + nextHeight <= maxPageHeight) {
                group.push(j);
                currentHeight += gapPx + nextHeight;
                j += 1;
            } else {
                break;
            }
        }

        groups.push(group);
        i = j;
    }

    return groups;
}

function sanitizeAspectRatio(ratio: number): number {
    return Number.isFinite(ratio) && ratio > 0 ? ratio : 1.0;
}

function resolveContainerAspectRatio(container: HTMLElement): number {
    const img = container.querySelector?.<HTMLImageElement>('img');
    if (!img) return 1.0;

    const natW = typeof img.naturalWidth === 'number' ? img.naturalWidth : 0;
    const natH = typeof img.naturalHeight === 'number' ? img.naturalHeight : 0;
    if (natW > 0 && natH > 0) {
        return natH / natW;
    }

    const attrW = parseInt(img.getAttribute?.('width') || '', 10);
    const attrH = parseInt(img.getAttribute?.('height') || '', 10);
    if (attrW > 0 && attrH > 0) {
        return attrH / attrW;
    }

    return 1.0;
}

function buildSectionSignature(
    containers: readonly HTMLElement[],
    viewportWidth: number,
    viewportHeight: number
): string {
    const parts = new Array<string>(containers.length);
    for (let i = 0; i < containers.length; i++) {
        parts[i] = resolveContainerAspectRatio(containers[i]).toFixed(3);
    }
    return `${Math.round(viewportWidth)}x${Math.round(viewportHeight)}|${parts.join(',')}`;
}

/**
 * Removes all `.mr-multi-image-page` wrappers in a section, restoring its
 * `.mr-image-container` children back to flat siblings.
 */
export function unwrapMultiImagePages(section: HTMLElement | null | undefined): void {
    if (!section || typeof section.querySelectorAll !== 'function') return;
    appliedSignatures.delete(section);
    const wrappers = Array.from(section.querySelectorAll<HTMLElement>('.mr-multi-image-page'));
    for (let i = 0; i < wrappers.length; i++) {
        const wrapper = wrappers[i];
        const parent = wrapper.parentNode;
        if (!parent || typeof parent.insertBefore !== 'function') continue;
        while (wrapper.firstChild) {
            parent.insertBefore(wrapper.firstChild, wrapper);
        }
        wrapper.remove?.();
    }
}

/**
 * Idempotently groups consecutive `.mr-image-container` siblings inside a chapter section
 * for horizontal paged mode based on the actual viewport width, height, and image ratios.
 * Returns true if the DOM was updated, false if the existing grouping was already up to date.
 */
export function groupMultiImagePagesForViewport(
    section: HTMLElement | null | undefined,
    viewportWidth: number,
    viewportHeight: number
): boolean {
    if (!section || typeof section.querySelectorAll !== 'function') return false;

    if (
        viewportWidth <= 0 ||
        viewportHeight <= 0 ||
        section.classList?.contains?.('mr-single-illustration-chapter')
    ) {
        unwrapMultiImagePages(section);
        return false;
    }

    const containers = Array.from(section.querySelectorAll<HTMLElement>('.mr-image-container'));
    if (containers.length < 2) {
        if (appliedSignatures.has(section)) {
            unwrapMultiImagePages(section);
        }
        return false;
    }

    const signature = buildSectionSignature(containers, viewportWidth, viewportHeight);
    if (appliedSignatures.get(section) === signature) {
        return false;
    }

    unwrapMultiImagePages(section);

    const visited = new Set<HTMLElement>();
    for (let i = 0; i < containers.length; i++) {
        const start = containers[i];
        if (visited.has(start)) continue;

        const run: HTMLElement[] = [start];
        visited.add(start);

        let cursor: Element | null = start.nextElementSibling ?? null;
        while (cursor && cursor.classList?.contains?.('mr-image-container')) {
            const el = cursor as HTMLElement;
            run.push(el);
            visited.add(el);
            cursor = el.nextElementSibling ?? null;
        }

        if (run.length < 2) continue;

        const ratios = run.map(resolveContainerAspectRatio);
        const groups = computeMultiImageGroups(ratios, viewportWidth, viewportHeight);

        for (let g = 0; g < groups.length; g++) {
            const indices = groups[g];
            if (indices.length < 2) continue;

            const firstEl = run[indices[0]];
            const parent = firstEl.parentNode;
            if (!parent || typeof parent.insertBefore !== 'function' || typeof document?.createElement !== 'function') {
                continue;
            }

            const wrapper = document.createElement('div');
            wrapper.className = 'mr-multi-image-page';
            parent.insertBefore(wrapper, firstEl);
            for (let k = 0; k < indices.length; k++) {
                wrapper.appendChild(run[indices[k]]);
            }
        }
    }

    appliedSignatures.set(section, signature);
    return true;
}
