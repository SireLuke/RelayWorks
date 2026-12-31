(() => {
  if (location.href !== __EXPECTED_URL__ || document.readyState !== "complete" ||
      !document.querySelector('meta[name="contextlens-fixture"][content="dual2-owned-v1"]')) return null;

  const excluded = 'input, textarea, select, iframe, [role="textbox"], [contenteditable]:not([contenteditable="false"])';
  const selection = window.getSelection();
  if (!selection || selection.isCollapsed || selection.rangeCount !== 1 ||
      document.activeElement?.closest(excluded)) return null;
  const range = selection.getRangeAt(0);
  const element = node => node.nodeType === Node.ELEMENT_NODE ? node : node.parentElement;
  const start = element(range.startContainer);
  const end = element(range.endContainer);
  const scope = element(range.commonAncestorContainer);
  if (!start || !end || !scope || [start, end, scope].some(node => node.closest(excluded) || node.isContentEditable)) return null;
  if (Array.from(scope.querySelectorAll(excluded)).some(node => range.intersectsNode(node))) return null;

  const text = selection.toString().trim();
  if (!text || text.length > 500) return null;
  // Only pass surrounding text from the same plain-text region.
  const block = start.closest("[data-contextlens-context]") || start;
  const context = block.contains(end) && !block.querySelector(excluded) ? block.textContent.slice(0, 1200) : "";
  return { text, context, url: location.href };
})()
