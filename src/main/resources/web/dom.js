// Small helpers for building the page.

/** Finds an element by its ID. */
export const $ = id => document.getElementById(id);

/** Builds an element. Text is always set as text, never as HTML. */
export function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else if (key.startsWith('aria-') || key === 'list' || key === 'for') node.setAttribute(key, value);
    else node[key] = value;
  }
  node.append(...children);
  return node;
}

/** A labelled text box. */
export function field(label, props) {
  return el('label', {}, label, el('input', { autocomplete: 'off', spellcheck: false, ...props }));
}
