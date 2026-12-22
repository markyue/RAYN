// Tab order stays native. Only the large-screen arrow keys use geometry.
const arrows = new Set(['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown']);
const focusables = 'button:not(:disabled),a[href],input:not(:disabled),select:not(:disabled),[tabindex="0"]';

export function nextControl(origin, controls, key, rects) {
    const a = rects?.get(origin) ?? origin.getBoundingClientRect();
    const horizontal = key === 'ArrowLeft' || key === 'ArrowRight';
    let candidate,
        best = Infinity;
    for (const el of controls) {
        if (el === origin) continue;
        const b = rects?.get(el) ?? el.getBoundingClientRect();
        // Measure from the facing edges. A label inside the x span of a
        // wide card is not to its right just because its centre is farther right.
        const gap =
            key === 'ArrowRight'
                ? b.left - a.right
                : key === 'ArrowLeft'
                  ? a.left - b.right
                  : key === 'ArrowDown'
                    ? b.top - a.bottom
                    : a.top - b.bottom;
        if (gap < -1) continue; // allow a fractional pixel at adjacent edges
        const across = horizontal
            ? Math.max(a.top - b.bottom, b.top - a.bottom)
            : Math.max(a.left - b.right, b.left - a.right);
        // Left/right stays in the row. Up/down also bridges staggered
        // sections, such as the close button above a two-column settings row.
        if (horizontal && across >= 0) continue;
        const offset = horizontal
            ? Math.abs(a.top + a.bottom - b.top - b.bottom) / 2
            : Math.abs(a.left + a.right - b.left - b.right) / 2;
        // A wide forecast row spans several tabs. Moving back up should
        // land on the active tab before its neighbours.
        const currentTab = key === 'ArrowUp' && across < 0 && el.getAttribute('aria-current') === 'page';
        const score =
            Math.max(0, gap) + (currentTab ? 0 : offset * (horizontal ? 1 : 0.25)) + Math.max(0, across) * 2;
        if (score < best) {
            best = score;
            candidate = el;
        }
    }
    return candidate;
}

// 焦点移动与滚动分离：目标当前完全可见（含 sticky 头部遮挡判断）时不再 scrollIntoView。
// rects 用焦点几何快照，避免每键重新同步布局；没有快照的少数分支才现场量。
function move(event, target, snapshot) {
    if (!target) return;
    event.preventDefault();
    target.focus({ preventScroll: true });
    if (typeof window === 'undefined') return; // Node 测试没有 window
    // Keep the fixed header clear of the first row on both TV screens.
    if (target.closest?.('.tv-overview')) {
        if (window.scrollY) window.scrollTo(0, 0);
        return;
    }
    if (target.closest?.('.tv-more')) {
        window.scrollTo(0, window.innerHeight);
        return;
    }
    let r = snapshot?.rects?.get(target);
    if (!r) r = target.getBoundingClientRect();
    const v = snapshot?.viewport ?? { top: 0, left: 0, bottom: window.innerHeight, right: window.innerWidth };
    // header 自己里面的元素不算被 header 遮挡（否则 current-city 的 top 57 < header bottom 60 会被误判不可见）。
    const top = v.header?.contains?.(target) ? 0 : v.top;
    if (r.top >= top && r.bottom <= v.bottom && r.left >= v.left && r.right <= v.right) return;
    target.scrollIntoView({ block: 'nearest', inline: 'nearest', behavior: 'instant' });
}

export function enableArrows({ stage, back, panels }) {
    const doc = stage.ownerDocument;
    // 焦点几何快照：原来每次方向键都 querySelectorAll + getClientRects + 逐个 getBoundingClientRect。
    // DOM/尺寸变化时整体失效；滚动是整页平移，不改变相对几何，所以不失效。
    const snapshots = new WeakMap();
    let layoutEpoch = 0;
    const invalidate = () => { layoutEpoch++; };
    if (typeof MutationObserver !== 'undefined' && stage && stage.nodeType === 1) {
        new MutationObserver((records) => {
            for (const r of records) {
                // selectPoint 在焦点变化时只改 aria-pressed：不是几何变化，不失效。
                if (r.type === 'attributes' && r.attributeName?.startsWith('aria-')) continue;
                invalidate();
                return;
            }
        }).observe(stage, { subtree: true, childList: true, characterData: true, attributes: true });
    }
    if (doc.defaultView?.addEventListener) {
        doc.defaultView.addEventListener('resize', invalidate, { passive: true });
        // 滚动后 sticky/固定头部在视口中的坐标不再平移 → 旧快照失效。
        doc.addEventListener('scroll', invalidate, { capture: true, passive: true });
    }
    function viewportBox() {
        const v = doc.defaultView;
        if (!v || typeof v.innerHeight !== 'number') return { top: 0, left: 0, bottom: Infinity, right: Infinity };
        const box = { top: 0, left: 0, bottom: v.innerHeight, right: v.innerWidth };
        const header = doc.querySelector?.('header');
        if (header) {
            const h = header.getBoundingClientRect();
            if (h.height > 0 && h.top <= 1) {
                box.top = Math.max(box.top, Math.round(h.bottom));
                box.header = header;
            }
        }
        return box;
    }
    function snapshotFor(root) {
        const cached = snapshots.get(root);
        if (cached && cached.epoch === layoutEpoch) return cached;
        const list = [...root.querySelectorAll(focusables)].filter(
            (el) => el.getClientRects().length && !el.matches('.hours-step')
        );
        const rects = new Map();
        for (const el of list) {
            rects.set(el, el.getBoundingClientRect());
            if (el.matches('.hour') && !rects.has(el.parentElement))
                rects.set(el.parentElement, el.parentElement.getBoundingClientRect());
        }
        const snap = { epoch: layoutEpoch, list, rects, viewport: viewportBox() };
        snapshots.set(root, snap);
        return snap;
    }
    doc.addEventListener('keydown', (event) => {
        const { key, target } = event;
        if (
            event.defaultPrevented ||
            event.isComposing ||
            event.metaKey ||
            event.ctrlKey ||
            event.altKey ||
            event.shiftKey
        )
            return;
        if (key === 'Escape') {
            if (panels.active) return; // native search cancellation or dialog dismissal
            event.preventDefault();
            if (!event.repeat) back();
            return;
        }
        if (!arrows.has(key) || target.isContentEditable || target.matches('textarea,select')) return;
        const vertical = key === 'ArrowDown' || key === 'ArrowUp';
        if (!panels.active && doc.body.classList.contains('compact') && (vertical || target === doc.body)) return;
        const root = panels.active ? doc.getElementById('panel') : stage;
        const origin = doc.activeElement;
        if (target.matches('input')) {
            // The radar owns scrubbing and the search field owns text editing.
            if (!vertical || !target.matches('#city-search,input[type=range]')) return;
            if (key === 'ArrowDown' && target.id === 'city-search' && target.value.trim()) {
                // Never land on Use Current Location while waiting for search results.
                move(event, root.querySelector('#city-results [data-select]'));
                return;
            }
        }
        if (key === 'ArrowUp' && panels.active && origin === root.querySelector('#city-results [data-select]')) {
            const search = root.querySelector('#city-search');
            if (search?.value.trim()) {
                move(event, search);
                return;
            }
        }
        if (vertical && (origin.matches('.alerts') || origin.matches('.clothing-detail'))) {
            const canScroll =
                key === 'ArrowDown'
                    ? origin.scrollTop + origin.clientHeight < origin.scrollHeight - 1
                    : origin.scrollTop > 0;
            if (canScroll) return;
        }
        if (!panels.active && key === 'ArrowDown' && origin.matches('.city') && root.querySelector('.reading')) {
            move(event, root.querySelector('.reading'));
            return;
        }
        const snapshot = snapshotFor(root);
        // Offscreen hours belong to horizontal navigation. An invisible
        // hour under the adjacent map must not receive a vertical move.
        const upFromReadings = key === 'ArrowUp' && origin.closest?.('.tv-more');
        const list = snapshot.list.filter((el) => {
            // Return to the overview before visiting the fixed toolbar.
            if (upFromReadings && el.closest('header')) return false;
            if (el.matches('.hour') && (vertical || !origin.matches('.hour'))) {
                const strip = snapshot.rects.get(el.parentElement);
                const b = snapshot.rects.get(el);
                return (b.left + b.right) / 2 >= strip.left && (b.left + b.right) / 2 <= strip.right;
            }
            return true;
        });
        if (!list.includes(origin)) {
            move(event, root.querySelector('.city') || root.querySelector('nav .selected') || list[0]);
            return;
        }
        move(event, nextControl(origin, list, key, snapshot.rects), snapshot);
    });
}
