const fs = require('node:fs'),
  vm = require('node:vm'),
  assert = require('node:assert/strict');
const html = fs.readFileSync(process.argv[2], 'utf8');
const payload = JSON.parse(html.match(/id="curfew-native-catalog-data">([\s\S]*?)<\/script>/)[1]);
const node = (tagName = 'DIV') => ({
  tagName,
  dataset: {},
  value: '',
  type: '',
  hidden: false,
  children: [],
  options: [],
  listeners: {},
  append(...items) {
    this.children.push(...items);
    if (this.tagName === 'SELECT') this.options.push(...items);
  },
  replaceChildren() {
    this.children = [];
    this.options = [];
  },
  addEventListener(t, fn) {
    this.listeners[t] = fn;
  },
  focus() {},
});
const root = node();
root.style = { setProperty() {} };
const elements = new Map(),
  get = (selector) => {
    if (!elements.has(selector)) elements.set(selector, node());
    return elements.get(selector);
  };
const controls = ['screen', 'state', 'device', 'appearance', 'position', 'search'].map((field) => {
  const c = node(field === 'search' ? 'INPUT' : 'SELECT');
  c.dataset.field = field;
  c.type = field === 'search' ? 'search' : '';
  return c;
});
const appearance = controls.find((c) => c.dataset.field === 'appearance');
appearance.value = 'light';
appearance.options = [{ value: 'light' }, { value: 'dark' }];
root.querySelector = get;
root.querySelectorAll = () => controls;
const document = {
  getElementById(id) {
    if (id === 'curfew-native-catalog') return root;
    return { textContent: JSON.stringify(payload) };
  },
  createElement: node,
};
const URL = { createObjectURL: () => '', revokeObjectURL() {} };
const window = {
  addEventListener() {},
  openai: {
    setWidgetState(value) {
      window.saved = value;
      return Promise.resolve();
    },
  },
};
vm.runInNewContext(html.match(/<script>([\s\S]*?)<\/script>/)[1], {
  document,
  window,
  URL,
  Map,
  Set,
  console,
  crypto: require('node:crypto').webcrypto,
  TextEncoder,
  Uint8Array,
});
const shown = () => get('[data-role="captures"]').children;
assert.equal(shown().length, 12);
assert.ok(shown().every((f) => f.children.at(-1).textContent.includes(' · light · ')));
appearance.value = 'dark';
appearance.listeners.change();
assert.ok(shown().every((f) => f.children.at(-1).textContent.includes(' · dark · ')));
get('[data-action="next"]').listeners.click();
const pageTwo = payload.captures.filter((c) => c[2] === 'dark')[12];
assert.equal(window.saved.modelContent.capture.state, pageTwo[0]);
assert.equal(window.saved.modelContent.capture.device, pageTwo[1]);
get('[data-action="previous"]').listeners.click();
get('[data-action="present"]').listeners.click();
assert.equal(shown().length, 1);
const first = shown()[0].children.at(-1).textContent;
root.listeners.keydown({ key: 'Tab', target: { tagName: 'BUTTON' }, preventDefault() {} });
assert.notEqual(shown()[0].children.at(-1).textContent, first);
root.listeners.keydown({
  key: 'Tab',
  shiftKey: true,
  target: { tagName: 'BUTTON' },
  preventDefault() {},
});
assert.equal(shown()[0].children.at(-1).textContent, first);
root.listeners.keydown({ key: 'Escape', target: { tagName: 'BUTTON' }, preventDefault() {} });
assert.equal(shown().length, 12);
controls.find((c) => c.dataset.field === 'search').value = 'no match definitely';
controls.find((c) => c.dataset.field === 'search').listeners.input();
assert.equal(shown().length, 0);
assert.equal(get('[data-action="present"]').disabled, true);
assert.ok(Buffer.byteLength(html) < 1000000);
console.log(
  'Passed inline catalog: exclusive themes, pagination, presentation, forward/backward keyboard navigation, Escape, search, and payload size.',
);
(async () => {
  const search = controls.find((c) => c.dataset.field === 'search');
  search.value = '';
  search.listeners.input();
  const capture = payload.captures.find((c) => c[2] === 'dark');
  const imageFile = {
    name: capture[4].split('/').at(-1),
    webkitRelativePath: 'screenshot-catalog/' + capture[4],
  };
  const manifestFile = {
    name: 'manifest.json',
    webkitRelativePath: 'screenshot-catalog/manifest.json',
    text: async () => JSON.stringify({ complete: true, coverageContractSha256: 'wrong' }),
  };
  const folder = get('[data-role="folder"]');
  await folder.listeners.change({ target: { files: [manifestFile, imageFile] } });
  assert.match(get('[data-role="files"]').textContent, /different capture version/);
  manifestFile.text = async () => fs.readFileSync(process.argv[3] + '/manifest.json', 'utf8');
  const nativeFile = {
    name: 'manifest.json',
    webkitRelativePath: 'screenshot-catalog/native/manifest.json',
    text: async () => fs.readFileSync(process.argv[3] + '/native/manifest.json', 'utf8'),
  };
  await folder.listeners.change({ target: { files: [manifestFile, imageFile, nativeFile] } });
  assert.match(get('[data-role="files"]').textContent, /1 \/ .*full-resolution captures connected/);
  console.log('Passed inline folder selection: stale version rejected; matching capture resolved.');
})().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
