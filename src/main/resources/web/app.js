'use strict';

const $ = id => document.getElementById(id);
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
const MAX_SHOWN = 300;

let token = location.hash.slice(1);
let state;        // What the server last sent.
let ranks;        // The edited copy of the ranks.
let defaultRank;
let assignments;  // Player ID -> {rank, length, reason}, only for changed players.
let selected;
let descriptions; // Known permission -> description.

// Drop the secret from the address bar and history, but let a refresh of this tab keep working.
if (token) {
  sessionStorage.setItem('token', token);
  history.replaceState(null, '', location.pathname);
} else {
  token = sessionStorage.getItem('token') || '';
}

/** Builds an element. Text is always set as text, never as HTML. */
function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else if (key.startsWith('aria-') || key === 'list' || key === 'for') node.setAttribute(key, value);
    else node[key] = value;
  }
  node.append(...children);
  return node;
}

async function request(method, path, body) {
  let response;
  try {
    response = await fetch(path, {
      method, body: body && JSON.stringify(body), headers: { Authorization: `Bearer ${token}` },
    });
  } catch {
    throw Object.assign(new Error("Can't reach the server. Is it still running?"), { status: 0 });
  }
  const data = await response.json();
  if (!response.ok) throw Object.assign(new Error(data.error), { status: response.status });
  return data;
}

function showMessage(...lines) {
  $('app').hidden = true;
  $('message').hidden = false;
  $('message').replaceChildren(...lines.map(line => el('p', {}, line)));
}

function accept(newState) {
  state = newState;
  descriptions = new Map(state.known.map(p => [p.name, p.description]));
  $('known-permissions').replaceChildren(...state.known.map(p => el('option', { value: p.name })));
  $('known-icons').replaceChildren(...state.icons.map(i => el('option', { value: i })));
  const until = new Date(state.expiresAt).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
  $('session').textContent = `${state.user}, link works until ${until}`;
  reset();
}

function reset() {
  ranks = structuredClone(state.ranks);
  defaultRank = state.defaultRank;
  assignments = {};
  if (!ranks.some(r => r.id === selected)) selected = ranks[0].id;
  render();
}

function render() {
  renderRankList();
  renderRank();
  renderPlayers();
  changed();
}

function isDirty() {
  return defaultRank !== state.defaultRank || Object.keys(assignments).length > 0
    || JSON.stringify(ranks) !== JSON.stringify(state.ranks);
}

function changed(status = 'You have unsaved changes') {
  $('save-bar').hidden = !isDirty();
  $('save-status').textContent = status;
  $('save-status').className = '';
}

const current = () => ranks.find(r => r.id === selected);

// Ranks

function renderRankList() {
  const sorted = [...ranks].sort((a, b) => b.weight - a.weight || a.id.localeCompare(b.id));
  $('rank-list').replaceChildren(...sorted.map(rank => {
    const button = el('button', { type: 'button', onclick: () => { selected = rank.id; renderRankList(); renderRank(); } },
      el('span', { className: 'label' }, plain(rank.name)),
      el('span', { className: 'muted' }, rank.id === defaultRank ? 'default' : String(rank.weight)));
    if (rank.id === selected) button.setAttribute('aria-current', 'true');
    return el('li', {}, button);
  }));
}

function field(label, props) {
  return el('label', {}, label, el('input', { autocomplete: 'off', spellcheck: false, ...props }));
}

function renderRank() {
  const rank = current();
  const title = el('h1', {}, plain(rank.name));
  const preview = el('div', { className: 'preview' });
  const drawPreview = () => preview.replaceChildren(...styled(rank.prefix), `${state.user}: Hello!`);
  drawPreview();

  const header = el('div', { className: 'title' }, title, el('span', { className: 'muted' }, rank.id), el('span', { className: 'spacer' }));
  if (rank.id === defaultRank) {
    header.append(el('span', { className: 'muted' }, 'New players get this rank'));
  } else {
    header.append(
      el('button', { type: 'button', onclick: () => { defaultRank = rank.id; render(); } }, 'Make default'),
      deleteButton(rank));
  }

  $('rank-editor').replaceChildren(header,
    el('section', {},
      el('div', { className: 'fields' },
        field('Name', { value: rank.name, maxLength: 64, oninput: e => {
          rank.name = e.target.value; title.textContent = plain(rank.name); renderRankList(); changed();
        } }),
        field('Prefix', { value: rank.prefix, maxLength: 128, oninput: e => { rank.prefix = e.target.value; drawPreview(); changed(); } }),
        field('Weight', { type: 'number', min: 0, max: 9999, value: rank.weight, oninput: e => {
          rank.weight = Math.min(9999, Math.max(0, Math.trunc(Number(e.target.value)) || 0)); renderRankList(); changed();
        }, onblur: e => { e.target.value = rank.weight; } }),
        field('Menu icon', { value: rank.icon, list: 'known-icons', oninput: e => {
          rank.icon = e.target.value.trim().toUpperCase().replaceAll(' ', '_'); changed();
        } })),
      preview),
    parentsSection(rank),
    permissionsSection(rank));
}

/** Needs a second click, so a rank isn't lost by accident. */
function deleteButton(rank) {
  const button = el('button', { type: 'button', className: 'danger' }, 'Delete');
  button.addEventListener('blur', () => { button.textContent = 'Delete'; });
  button.addEventListener('click', () => {
    if (button.textContent === 'Delete') {
      button.textContent = 'Click again to delete';
      return;
    }
    ranks = ranks.filter(r => r !== rank);
    ranks.forEach(r => { r.parents = r.parents.filter(p => p !== rank.id); });
    for (const [player, change] of Object.entries(assignments)) if (change.rank === rank.id) delete assignments[player];
    selected = defaultRank;
    render();
  });
  return button;
}

function reaches(from, target, seen = new Set()) {
  if (from === target) return true;
  if (seen.has(from)) return false;
  seen.add(from);
  return ranks.find(r => r.id === from).parents.some(p => reaches(p, target, seen));
}

function parentsSection(rank) {
  const boxes = ranks.filter(r => r !== rank).map(other => {
    const loop = reaches(other.id, rank.id);
    return el('label', { title: loop ? `${other.id} already inherits from ${rank.id}` : '' },
      el('input', { type: 'checkbox', checked: rank.parents.includes(other.id), disabled: loop, onchange: e => {
        rank.parents = e.target.checked ? [...rank.parents, other.id] : rank.parents.filter(p => p !== other.id);
        changed();
      } }), plain(other.name));
  });
  return el('section', {}, el('h2', {}, 'Also gets everything from'),
    boxes.length ? el('div', { className: 'parents' }, ...boxes) : el('p', { className: 'muted' }, 'There are no other ranks yet.'));
}

function permissionsSection(rank) {
  const heading = el('h2');
  const list = el('ul', { className: 'perm-list' });
  const error = el('p', { className: 'error', role: 'alert' });
  const search = el('input', { type: 'search', placeholder: 'Search this rank', 'aria-label': 'Search this rank', oninput: () => draw() });
  const input = el('input', {
    placeholder: 'essentials.fly', list: 'known-permissions', autocomplete: 'off', spellcheck: false, 'aria-label': 'Permissions to add',
    onpaste: e => {
      // A plain text box would join pasted lines together.
      const text = e.clipboardData.getData('text');
      if (/\s/.test(text.trim())) { e.preventDefault(); add(text, true); }
    },
  });

  function add(text, allowed) {
    const nodes = text.toLowerCase().split(/[\s,]+/).filter(Boolean);
    const bad = nodes.filter(n => !/^-?[a-z0-9_.:*][a-z0-9_.:*-]{0,127}$/.test(n));
    error.textContent = bad.length ? `Not a valid permission: ${bad.slice(0, 3).join(', ')}` : '';
    if (bad.length || !nodes.length) return;
    for (const node of nodes) {
      if (node.startsWith('-')) rank.permissions[node.slice(1)] = false;
      else rank.permissions[node] = allowed;
    }
    input.value = '';
    search.value = '';
    draw();
    changed();
  }

  function draw() {
    const all = Object.keys(rank.permissions).sort();
    const shown = all.filter(n => n.includes(search.value.trim().toLowerCase()));
    heading.textContent = `Permissions (${all.length})`;
    search.hidden = all.length < 8;
    const rows = shown.slice(0, MAX_SHOWN).map(node => {
      const allowed = rank.permissions[node];
      const description = descriptions.get(node);
      return el('li', {},
        el('div', { className: 'node' }, el('code', {}, node),
          ...(description ? [el('span', { className: 'description' }, description)] : [])),
        el('button', { type: 'button', className: allowed ? 'state' : 'state deny', title: `Click to ${allowed ? 'deny' : 'allow'}`,
          'aria-label': `${node}: ${allowed ? 'allowed' : 'denied'}. Click to ${allowed ? 'deny' : 'allow'}`,
          onclick: () => { rank.permissions[node] = !allowed; draw(); changed(); } }, allowed ? 'Allowed' : 'Denied'),
        el('button', { type: 'button', 'aria-label': `Remove ${node}`, onclick: () => { delete rank.permissions[node]; draw(); changed(); } }, 'Remove'));
    });
    if (!rows.length) rows.push(el('li', { className: 'empty' }, all.length ? 'Nothing matches your search.' : 'No permissions yet. Add one above.'));
    if (shown.length > MAX_SHOWN) rows.push(el('li', { className: 'empty' }, `Showing ${MAX_SHOWN} of ${shown.length}. Search to narrow it down.`));
    list.replaceChildren(...rows);
  }

  draw();
  return el('section', {}, heading,
    el('div', { className: 'perm-tools' },
      el('form', { className: 'row', onsubmit: e => { e.preventDefault(); add(input.value, true); } }, input,
        el('button', { type: 'submit' }, 'Allow'),
        el('button', { type: 'button', className: 'danger', onclick: () => add(input.value, false) }, 'Deny')),
      el('p', { className: 'muted' }, 'Paste a list to add many at once. End with .* for a whole group.'),
      error, search),
    list);
}

$('new-rank').addEventListener('submit', event => {
  event.preventDefault();
  const id = $('new-rank-id').value.trim().toLowerCase();
  const problem = !/^[a-z0-9_-]{1,32}$/.test(id) ? 'Use letters, numbers, - or _.'
    : ranks.some(r => r.id === id) ? 'That rank already exists.' : '';
  $('new-rank-error').textContent = problem;
  if (problem) return;
  ranks.push({ id, name: id, prefix: '', weight: 0, icon: 'NAME_TAG', parents: [], permissions: {} });
  $('new-rank-id').value = '';
  selected = id;
  render();
});

// Players

function renderPlayers() {
  const query = $('player-search').value.trim().toLowerCase();
  const shown = state.players.filter(p => p.name.toLowerCase().includes(query));
  const rows = shown.slice(0, MAX_SHOWN).map(playerRow);
  if (!rows.length) rows.push(el('p', { className: 'empty' }, state.players.length ? 'No players match.' : 'Players show up here once they have joined.'));
  if (shown.length > MAX_SHOWN) rows.push(el('p', { className: 'empty' }, `Showing ${MAX_SHOWN} of ${shown.length}. Search to narrow it down.`));
  $('player-list').replaceChildren(...rows);
}

/** What is left of a timed rank, such as 29d23h59m, so editing the reason alone keeps the time. */
function timeLeft(until) {
  if (!until) return "";
  const minutes = Math.max(1, Math.ceil((until - Date.now()) / 60000));
  return [[Math.floor(minutes / 1440), "d"], [Math.floor(minutes / 60) % 24, "h"], [minutes % 60, "m"]]
    .filter(([amount]) => amount).map(part => part.join("")).join("");
}

function playerRow(player) {
  const saved = ranks.some(r => r.id === player.rank) ? player.rank : '';
  const change = assignments[player.id];
  const row = el('div', { className: 'player' });
  const redraw = () => {
    const next = playerRow(player);
    row.replaceWith(next);
    next.querySelector('select').focus();
    changed();
  };

  const select = el('select', { 'aria-label': `Rank for ${player.name}`, onchange: e => {
    if (e.target.value === saved) delete assignments[player.id];
    else assignments[player.id] = { length: '', reason: '', ...change, rank: e.target.value };
    redraw();
  } }, el('option', { value: '' }, `Default (${defaultRank})`), ...ranks.map(r => el('option', { value: r.id }, plain(r.name))));
  select.value = change ? change.rank : saved;

  const about = [];
  if (saved && !change) {
    if (player.until) about.push(`Ends ${new Date(player.until).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' })}`);
    if (player.reason) about.push(`${player.reason} (by ${player.by})`);
  }
  row.append(el('div', { className: 'who' }, player.name, ...(about.length ? [el('span', { className: 'description' }, about.join(' · '))] : [])));
  if (saved && !change) {
    row.append(el('button', { type: 'button', 'aria-label': `Change time or reason for ${player.name}`, onclick: () => {
      assignments[player.id] = { rank: saved, length: timeLeft(player.until), reason: player.reason };
      redraw();
    } }, 'Time or reason'));
  }
  row.append(select);
  if (change && change.rank) {
    row.append(el('div', { className: 'grant' },
      field('Lasts for', { value: change.length, list: 'lengths', placeholder: 'Permanent, or 30d', oninput: e => {
        change.length = e.target.value.trim(); changed();
      } }),
      field('Reason', { value: change.reason, list: 'reasons', maxLength: 100, placeholder: 'Promotion or demotion', oninput: e => {
        change.reason = e.target.value; changed();
      } })));
  }
  return row;
}
$('player-search').addEventListener('input', renderPlayers);

function showTab(name) {
  for (const tab of ['ranks', 'players']) {
    $(`${tab}-view`).hidden = tab !== name;
    if (tab === name) $(`tab-${tab}`).setAttribute('aria-current', 'page');
    else $(`tab-${tab}`).removeAttribute('aria-current');
  }
  renderPlayers();
}
$('tab-ranks').addEventListener('click', () => showTab('ranks'));
$('tab-players').addEventListener('click', () => showTab('players'));

// Text preview. Covers colours and basic styles; gradients and other effects show as plain text.

const hasTags = text => /<[a-z#/!][^<>]*>/i.test(text);

function plain(text) {
  return styled(text).map(part => part.textContent).join('').trim() || text;
}

function styled(text) {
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

// Saving

$('discard').addEventListener('click', reset);
$('save').addEventListener('click', async () => {
  $('save').disabled = $('discard').disabled = true;
  $('save-status').className = '';
  $('save-status').textContent = 'Saving…';
  try {
    accept(await request('POST', '/api/save', { revision: state.revision, defaultRank, ranks, players: assignments }));
  } catch (error) {
    $('save-status').className = 'error';
    $('save-status').textContent = error.status === 401 ? 'This link has expired. Run /rank web for a new one.'
      : error.status === 409 ? `${error.message} Reload the page to get the latest, then make your changes again.`
      : error.message;
  } finally {
    $('save').disabled = $('discard').disabled = false;
  }
});

window.addEventListener('beforeunload', event => {
  if (state && isDirty()) event.preventDefault();
});
// Opening a new link in this tab only changes the part after the #, which doesn't reload the page.
window.addEventListener('hashchange', () => location.reload());

(async () => {
  try {
    accept(await request('GET', '/api/state'));
    $('message').hidden = true;
    $('app').hidden = false;
    showTab('ranks');
  } catch (error) {
    if (error.status === 401) showMessage('This link has expired or is not complete.', 'Run /rank web in the game to get a new one.');
    else showMessage(error.message);
  }
})();
