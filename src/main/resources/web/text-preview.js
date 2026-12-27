// Shows rank names and prefixes the way the game would. Covers colours and basic styles;
// gradients and other effects show as plain text.

import { el } from './dom.js';

const COLORS = {
  black: '#000000', dark_blue: '#0000aa', dark_green: '#00aa00', dark_aqua: '#00aaaa', dark_red: '#aa0000',
  dark_purple: '#aa00aa', gold: '#ffaa00', gray: '#aaaaaa', grey: '#aaaaaa', dark_gray: '#555555',
  dark_grey: '#555555', blue: '#5555ff', green: '#55ff55', aqua: '#55ffff', red: '#ff5555',
  light_purple: '#ff55ff', yellow: '#ffff55', white: '#ffffff',
};
const CODES = {
  0: 'black', 1: 'dark_blue', 2: 'dark_green', 3: 'dark_aqua', 4: 'dark_red', 5: 'dark_purple', 6: 'gold',
  7: 'gray', 8: 'dark_gray', 9: 'blue', a: 'green', b: 'aqua', c: 'red', d: 'light_purple', e: 'yellow', f: 'white',
};

const hasTags = text => /<[a-z#/!][^<>]*>/i.test(text);

/** The text without any formatting codes. */
export function plain(text) {
  return styled(text).map(part => part.textContent).join('').trim() || text;
}

/** The text as coloured elements. Reads MiniMessage tags or & codes. */
export function styled(text) {
  const parts = [];
  const pattern = hasTags(text) ? /<(\/?)([^<>]+)>/g : /[&§](#[0-9a-f]{6}|[0-9a-fk-or])/gi;
  const tags = hasTags(text);
  let open = [];
  let last = 0;
  const push = chunk => {
    if (!chunk) return;
    const span = el('span', {}, chunk);
    for (const style of open) {
      if (style === 'bold') span.style.fontWeight = '700';
      else if (style === 'italic') span.style.fontStyle = 'italic';
      else if (style === 'underlined') span.style.textDecoration = 'underline';
      else if (style === 'strikethrough') span.style.textDecoration = 'line-through';
      else if (style.startsWith('#')) span.style.color = style;
      else if (COLORS[style]) span.style.color = COLORS[style];
    }
    parts.push(span);
  };
  const short = { b: 'bold', i: 'italic', em: 'italic', u: 'underlined', st: 'strikethrough' };
  const legacy = { l: 'bold', o: 'italic', n: 'underlined', m: 'strikethrough', k: 'obfuscated' };
  for (const match of text.matchAll(pattern)) {
    push(text.slice(last, match.index));
    last = match.index + match[0].length;
    if (tags) {
      let name = match[2].toLowerCase();
      name = short[name] || name.replace(/^(color|colour|c):/, '');
      if (name === 'reset') open = [];
      else if (match[1]) { const at = open.lastIndexOf(name); if (at >= 0) open = open.slice(0, at); }
      else open.push(name);
    } else {
      const code = match[1].toLowerCase();
      if (code === 'r') open = [];
      else if (code.startsWith('#')) open = [code];
      else if (CODES[code]) open = [CODES[code]];
      else open.push(legacy[code]);
    }
  }
  push(text.slice(last));
  return parts;
}
