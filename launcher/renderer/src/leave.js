/**
 * Hold a page or tab in place while it fades out, over the one that replaces it. It takes up no room and causes no
 * scrollbar, so the new one is in its final place from the first frame, scrolled to the top.
 */
export function leave(el) {
  el.inert = true;
  const view = el.closest('.launcher-content'), from = el.getBoundingClientRect(), bottom = view.getBoundingClientRect().bottom;
  Object.assign(el.style, {
    position: 'absolute',
    inset: '0 auto auto 0',
    gridArea: 'auto',
    margin: 0,
    width: `${from.width}px`,
    height: `${Math.max(0, Math.min(from.height, bottom - from.top))}px`,
    overflow: 'clip'
  });
  view.scrollTop = 0;
  const now = el.getBoundingClientRect();
  el.style.left = `${from.left - now.left}px`;
  el.style.top = `${from.top - now.top}px`;
}
