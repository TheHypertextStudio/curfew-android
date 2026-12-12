const fs = require('node:fs'),
  vm = require('node:vm'),
  assert = require('node:assert/strict');
const path = require('node:path');
const root =
  (process.argv[2]
    ? path.resolve(process.argv[2])
    : path.resolve(__dirname, '../../artifacts/screenshot-catalog')) + '/';
const html = fs.readFileSync(root + 'index.html', 'utf8'),
  manifest = JSON.parse(fs.readFileSync(root + 'manifest.json', 'utf8'));
const makeNode = (extra = {}) => ({
  hidden: false,
  disabled: false,
  textContent: '',
  listeners: {},
  addEventListener(type, fn) {
    this.listeners[type] = fn;
  },
  focus() {},
  scrollIntoView() {},
  ...extra,
});
const figures = manifest.captures.map((row) =>
  makeNode({
    dataset: {
      screen: row.screen,
      state: row.state,
      device: row.device,
      appearance: row.appearance,
      position: row.position,
      search: [row.title, row.deviceLabel, row.appearanceLabel, row.positionLabel]
        .join(', ')
        .toLowerCase(),
    },
    querySelector(selector) {
      return selector === 'img' && row.image ? { src: row.image, alt: row.title } : null;
    },
    querySelectorAll() {
      return [row.title, row.deviceLabel, row.appearanceLabel, row.positionLabel].map(
        (textContent) => ({ textContent }),
      );
    },
  }),
);
const filters = ['screen', 'state', 'device', 'appearance', 'position'].map((field) =>
  makeNode({ dataset: { filter: field }, value: field === 'appearance' ? 'light' : '' }),
);
const nodes = new Map();
const get = (id) => {
  if (!nodes.has(id)) nodes.set(id, makeNode());
  return nodes.get(id);
};
const previous = [makeNode(), makeNode()],
  next = [makeNode(), makeNode()],
  labels = [makeNode(), makeNode()];
const document = {
  querySelector: get,
  querySelectorAll(selector) {
    return (
      {
        figure: figures,
        '[data-filter]': filters,
        '.screen': [makeNode({ querySelectorAll: () => figures })],
        '.page-previous': previous,
        '.page-next': next,
        '.page-label': labels,
      }[selector] || []
    );
  },
};
get('#search').value = '';
get('#presentation').showModal = function () {
  this.open = true;
};
get('#presentation').close = function () {
  this.open = false;
  this.listeners.close();
};
vm.runInNewContext(html.match(/<script>([\s\S]*?)<\/script>/)[1], { document, Set });
assert.equal(figures.filter((f) => !f.hidden).length, 12);
assert.ok(figures.filter((f) => !f.hidden).every((f) => f.dataset.appearance === 'light'));
const first = figures.find((f) => !f.hidden);
next[0].listeners.click();
assert.equal(first.hidden, true);
assert.equal(
  labels[0].textContent,
  `2 / ${Math.ceil(manifest.captures.filter((c) => c.appearance === 'light').length / 12)}`,
);
const appearance = filters.find((f) => f.dataset.filter === 'appearance');
appearance.value = 'dark';
appearance.listeners.change();
assert.equal(
  labels[0].textContent,
  `1 / ${Math.ceil(manifest.captures.filter((c) => c.appearance === 'dark').length / 12)}`,
);
assert.ok(figures.filter((f) => !f.hidden).every((f) => f.dataset.appearance === 'dark'));
get('#present').listeners.click();
assert.equal(
  get('#slide-count').textContent,
  `1 / ${manifest.captures.filter((c) => c.appearance === 'dark').length}`,
);
get('#presentation').listeners.keydown({ key: 'Tab', shiftKey: false, preventDefault() {} });
assert.equal(
  get('#slide-count').textContent,
  `2 / ${manifest.captures.filter((c) => c.appearance === 'dark').length}`,
);
get('#search').value = 'no matching capture anywhere';
get('#search').listeners.input();
assert.equal(figures.filter((f) => !f.hidden).length, 0);
assert.equal(get('#present').disabled, true);
const appearanceOptions = html.match(/<select data-filter="appearance">([\s\S]*?)<\/select>/)[1];
assert.ok(!appearanceOptions.includes('value=""'));
console.log(
  'Passed: exclusive light/dark previews, 12-item pagination, reset on filter change, full filtered presentation, keyboard advance, and empty-state handling.',
);
