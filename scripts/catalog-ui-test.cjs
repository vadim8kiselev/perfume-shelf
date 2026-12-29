const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

class Element {
  dataset = {};
  children = [];
  listeners = {};
  append(...nodes) { this.children.push(...nodes); }
  replaceChildren() { this.children = []; }
  addEventListener(event, handler) { this.listeners[event] = handler; }
  setAttribute() {}
}
const nodes = new Map([
  '#note-options', '#brand-options', '#facet-status', '#catalog-search', '#session-status', '#login-link', '#logout-form', '#logout-csrf', '#results', '#status', '#note', '#brand', '#family', '#collection', '#collection-status', '#collection-filter', '#collection-sort', '#profile-status', '#collection-profile', '#profile-families', '#profile-notes', '#profile-brands',
  '#label-photo-form', '#label-photo', '#label-photo-submit', '#label-search', '#label-text', '#label-submit', '#label-status', '#label-candidates', '#barcode-search', '#barcode', '#barcode-status', '#barcode-candidate', '#barcode-photo-form', '#barcode-photo', '#barcode-photo-submit', '#recommendation-mode', '#recommendations', '#recommendation-status', '#preference-status', '#preference-content', '#preference-reference', '#preference-map', '#preference-links', '#quote-status', '#place-order', '#orders', '#orders-status', '#refresh-orders', '#prices', '#prices-status'
].map(id => [id, new Element()]));
const citrus = { id: 'citrus-switch', name: 'Citrus Switch', brand: 'Example Atelier',
  description: 'Bright citrus', notes: ['bergamot', 'cedar'] };
const rain = { id: 'rain-garden', name: 'Rain Garden', brand: 'Fictional Studio',
  description: 'Fresh citrus', notes: ['bergamot', 'green tea'] };
const cedar = { id: 'cedar-trail', name: 'Cedar Trail', brand: 'Fictional Studio' };
const quote = { id: 'q-1', seller: 'Demo', amountCents: 4800, currency: 'USD' };
const order = { id: 'o-1', quoteId: quote.id, amountCents: 4800, currency: 'USD' };
const pending = [];
const mode = process.argv[2] || 'demo';
const oidc = mode !== 'demo';
const signedIn = mode === 'signed-in';
let saved = false;
let orderRequests = 0;
let storedOrder = false;
let failHistory = false;
let failPrices = false;
let failGraph = false;
let failProfile = false;
let failFacets = false;
let secondSaved = false;
const orderKeys = [];
const response = (body, ok = true) => ({ ok, json: async () => body });
const tick = () => new Promise(setImmediate);
const document = {
  querySelector: id => nodes.get(id),
  createElement: () => new Element(),
  createElementNS: () => new Element(),
  querySelectorAll() {
    const visit = n => [n, ...n.children.flatMap(visit)];
    return [...nodes.values()].flatMap(visit).filter(n =>
      Object.hasOwn(n.dataset, 'collectionAction') || Object.hasOwn(n.dataset, 'quoteAction'));
  }
};
const fetch = async (url, init = {}) => {
  pending.push([url, init.method]);
  if (url === '/api/session') return response({ loginRequired: oidc, signedIn, csrfHeader: oidc ? 'X-CSRF-TOKEN' : null,
    csrfParameter: oidc ? '_csrf' : null, csrfToken: oidc ? 'mock-csrf' : null });
  if (signedIn && init.method) assert.equal(init.headers['X-CSRF-TOKEN'], 'mock-csrf');
  if (url === '/api/perfumes/label/image') return response([{...citrus, brandMatched: true}]);
  if (url === '/api/perfumes/label') {
    const text = JSON.parse(init.body).text;
    return response(text.includes('Citrus Switch') ? [{...citrus, brandMatched: true}] : []);
  }
  if (url === '/api/perfumes/barcode/image') return response({...citrus, barcode: '02000000000015'});
  if (url.startsWith('/api/perfumes/barcode?')) {
    if (url.endsWith('2000000000015')) return response({...citrus, barcode: '02000000000015'});
    return {status: 404, ok: false};
  }
  if (url.startsWith('/api/perfumes/facets?')) return response({notes:[{value:'bergamot',count:2}],
    brands:[{value:'Example Atelier',count:1}]}, !failFacets);
  if (url.startsWith('/api/perfumes?')) return response([citrus, rain]);
  if (url === '/api/collection/profile') return response(saved
    ? {fragrances: 1, brands: [{value: 'Example Atelier', count: 1}],
        notes: [{value: 'bergamot', count: 1}, {value: 'cedar', count: 1}],
        families: [{value: 'citrus', count: 1}, {value: 'woody', count: 1}]}
    : {fragrances: 0, brands: [], notes: [], families: []}, !failProfile);
  if (url === '/api/collection') return response(saved ? (secondSaved ? [rain, citrus, cedar] : [citrus]) : []);
  if (url === '/api/recommendations' || url === '/api/recommendations?mode=different') return response(saved
    ? [{ ...rain, score: 1 / 3, sharedNotes: ['bergamot'], newNotes: ['green tea'] }] : []);
  if (url === '/api/preference-graph') return response(saved ? {
    nodes: [{ ...citrus, owned: true }, { ...rain, owned: secondSaved }],
    links: [{source: citrus.id, target: rain.id, similarity: 1 / 3, sharedNotes: ['bergamot'], sameBrand: false}]
  } : {nodes: [], links: []}, !failGraph);
  if (url === '/api/collection/citrus-switch') {
    saved = init.method === 'PUT';
    return response(null);
  }
  if (url === '/api/offers/rain-garden') return response({amountCents: 4800, marketCents: 5100, currency: 'USD'}, !failPrices);
  if (url === '/api/offers/rain-garden/history?limit=20') return response([
    {seller: 'Fictional Counter', observedAt: '2026-12-15T12:00:00Z', marketCents: 5100, currency: 'USD'}
  ]);
  if (url === '/api/quotes') {
    assert.deepEqual(JSON.parse(init.body), { perfumeId: rain.id });
    return response(quote);
  }
  if (url === '/api/demo-orders?limit=20') {
    if (failHistory) return response(null, false);
    return response(storedOrder ? [{ ...order, createdAt: '2026-12-24T08:00:00Z' }] : []);
  }
  if (url === '/api/demo-orders') {
    orderKeys.push(init.headers['Idempotency-Key']);
    assert.deepEqual(JSON.parse(init.body), { quoteId: quote.id });
    storedOrder = true;
    if (++orderRequests === 1) throw Error('Lost response');
    return response(order);
  }
  throw Error('Unexpected request: ' + url);
};

(async () => {
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../src/main/resources/static/catalog.js'), 'utf8'),
    { document, fetch, URLSearchParams, AbortController, FormData: class { append() {} } });
  await tick();
  assert.equal(nodes.get('#note-options').children[0].value, 'bergamot');
  assert.equal(nodes.get('#note-options').children[0].label, '2 fragrances');
  assert.equal(nodes.get('#brand-options').children[0].value, 'Example Atelier');
  const cards = nodes.get('#results').children;
  const save = cards[0].children[3];
  const getQuote = cards[1].children[4];
  const place = nodes.get('#place-order');
  const status = nodes.get('#quote-status');
  if (mode === 'signed-out') {
    assert.equal(save.disabled, true);
    assert.equal(getQuote.disabled, true);
    assert.equal(nodes.get('#barcode-photo-submit').disabled, true);
    assert.equal(nodes.get('#label-submit').disabled, true);
    assert.equal(nodes.get('#label-photo-submit').disabled, true);
    assert.equal(nodes.get('#recommendation-mode').disabled, true);
    assert.equal(nodes.get('#collection-filter').disabled, true);
    assert.equal(nodes.get('#collection-sort').disabled, true);
    assert.equal(nodes.get('#login-link').hidden, false);
    assert.equal(nodes.get('#logout-form').hidden, true);
    save.listeners.click();
    getQuote.listeners.click();
    await tick();
    assert.equal(pending.some(([url]) => url !== '/api/session' && !url.startsWith('/api/perfumes?') && !url.startsWith('/api/perfumes/facets?')), false);
    console.log('Signed-out catalog is read-only');
    return;
  }
  assert.equal(save.disabled, false);
  if (signedIn) {
    assert.equal(nodes.get('#login-link').hidden, true);
    assert.equal(nodes.get('#logout-form').hidden, false);
    assert.equal(nodes.get('#logout-csrf').value, 'mock-csrf');
    assert.equal(nodes.get('#logout-csrf').name, '_csrf');
  }
  nodes.get('#label-text').value = 'Example Atelier Citrus Switch';
  nodes.get('#label-search').listeners.submit({preventDefault() {}});
  await tick();
  assert.match(nodes.get('#label-candidates').children[0].textContent, /Citrus Switch.*brand matched/);
  assert.equal(pending.filter(([,method]) => method === 'PUT').length, 0);
  nodes.get('#label-text').value = 'Example Atelier';
  nodes.get('#label-search').listeners.submit({preventDefault() {}});
  await tick();
  assert.equal(nodes.get('#label-candidates').children.length, 0);
  nodes.get('#label-photo').files = [{size: 1024}];
  nodes.get('#label-photo-form').listeners.submit({preventDefault() {}});
  await tick();
  assert.match(nodes.get('#label-candidates').children[0].textContent, /Citrus Switch.*brand matched/);
  assert.equal(pending.filter(([,method]) => method === 'PUT').length, 0);
  nodes.get('#barcode').value = '2000000000015';
  nodes.get('#barcode-search').listeners.submit({preventDefault() {}});
  await tick();
  assert.match(nodes.get('#barcode-candidate').children[0].textContent, /Citrus Switch/);
  assert.equal(pending.filter(([,method]) => method === 'PUT').length, 0);
  nodes.get('#barcode').value = '9999999999999';
  nodes.get('#barcode-search').listeners.submit({preventDefault() {}});
  await tick();
  assert.match(nodes.get('#barcode-status').textContent, /No matching/);
  assert.equal(nodes.get('#barcode-candidate').children.length, 0);
  nodes.get('#barcode-photo').files = [{size: 1024}];
  nodes.get('#barcode-photo-form').listeners.submit({preventDefault() {}});
  await tick();
  assert.match(nodes.get('#barcode-candidate').children[0].textContent, /Citrus Switch/);
  assert.equal(pending.filter(([,method]) => method === 'PUT').length, 0);
  assert.equal(place.disabled, true);
  assert.match(nodes.get('#orders-status').textContent, /No demo orders/);
  const confirmBarcode = nodes.get('#barcode-candidate').children[1];
  confirmBarcode.listeners.click();
  confirmBarcode.listeners.click();
  await tick();
  assert.equal(pending.filter(([, method]) => method === 'PUT').length, 1);
  assert.match(nodes.get('#recommendations').children[0].textContent, /Shared: bergamot; new: green tea/);
  assert.equal(nodes.get('#collection-profile').hidden, false);
  assert.match(nodes.get('#profile-families').children[0].textContent, /citrus · 1/);
  failProfile = true;
  save.listeners.click();
  await tick();
  assert.equal(nodes.get('#collection-profile').hidden, true);
  assert.match(nodes.get('#profile-status').textContent, /Could not load/);
  assert.equal(nodes.get('#collection').children.length, 1);
  failProfile = false;
  save.listeners.click();
  await tick();
  assert.equal(nodes.get('#collection-profile').hidden, false);
  nodes.get('#recommendation-mode').value = 'different';
  nodes.get('#recommendation-mode').listeners.change();
  await tick();
  assert.ok(pending.some(([url]) => url === '/api/recommendations?mode=different'));
  assert.match(nodes.get('#recommendation-status').textContent, /Lowest overlap/);
  nodes.get('#recommendation-mode').value = 'similar';
  nodes.get('#recommendation-mode').listeners.change();
  await tick();
  assert.equal(nodes.get('#preference-content').hidden, false);
  assert.match(nodes.get('#preference-status').textContent, /Reference: Citrus Switch/);
  assert.match(nodes.get('#preference-links').children[0].textContent, /Rain Garden.*33% note similarity.*bergamot/);
  assert.equal(nodes.get('#preference-map').children.length, 8);
  secondSaved = true;
  save.listeners.click();
  await tick();
  assert.equal(nodes.get('#preference-reference').children.length, 2);
  const filter = nodes.get('#collection-filter');
  const sort = nodes.get('#collection-sort');
  const savedList = nodes.get('#collection');
  const apiCount = pending.length;
  assert.equal(filter.disabled, false);
  assert.equal(savedList.children.length, 3);
  assert.match(savedList.children[0].children[0].textContent, /Cedar Trail/);
  filter.value = '  FICTIONAL ';
  filter.listeners.input();
  assert.equal(savedList.children.length, 2);
  assert.match(savedList.children[1].children[0].textContent, /Rain Garden/);
  assert.equal(nodes.get('#collection-status').textContent, '2 of 3 saved');
  filter.value = 'rain garden';
  filter.listeners.input();
  assert.equal(savedList.children.length, 1);
  assert.match(savedList.children[0].children[0].textContent, /Rain Garden/);
  filter.value = 'not found';
  filter.listeners.input();
  assert.equal(savedList.children.length, 0);
  assert.equal(nodes.get('#collection-status').textContent, '0 of 3 saved');
  filter.value = '';
  filter.listeners.input();
  sort.value = 'brand';
  sort.listeners.change();
  assert.equal(savedList.children.length, 3);
  assert.match(savedList.children[0].children[0].textContent, /Citrus Switch/);
  assert.equal(pending.length, apiCount);

  nodes.get('#preference-reference').value = rain.id;
  nodes.get('#preference-reference').listeners.change();
  assert.match(nodes.get('#preference-status').textContent, /Reference: Rain Garden/);
  assert.match(nodes.get('#preference-links').children[0].textContent, /Citrus Switch.*Saved/);
  failGraph = true;
  save.listeners.click();
  await tick();
  assert.equal(nodes.get('#preference-content').hidden, true);
  assert.match(nodes.get('#preference-status').textContent, /Could not load/);
  failGraph = false;
  save.listeners.click();
  await tick();
  assert.equal(nodes.get('#preference-content').hidden, false);
  cards[1].children[5].listeners.click();
  await tick();
  assert.match(nodes.get('#prices-status').textContent, /Rain Garden · Demo quote \$48\.00/);
  assert.match(nodes.get('#prices').children[0].textContent, /Fictional Counter · \$51\.00 market · 2026-12-15/);
  failPrices = true;
  cards[1].children[5].listeners.click();
  await tick();
  assert.match(nodes.get('#prices-status').textContent, /Could not load/);
  failPrices = false;
  getQuote.listeners.click();
  await tick();
  assert.match(status.textContent, /\$48\.00/);
  assert.equal(place.disabled, false);
  place.listeners.click();
  await tick();
  assert.match(status.textContent, /Retry/);
  place.listeners.click();
  await tick();
  assert.match(status.textContent, /Simulated order o-1/);
  assert.deepEqual(orderKeys, ['quote-q-1', 'quote-q-1']);
  assert.equal(place.disabled, true);
  assert.match(nodes.get('#orders').children[0].textContent, /Order o-1 · \$48\.00/);
  failHistory = true;
  nodes.get('#refresh-orders').listeners.click();
  await tick();
  assert.match(nodes.get('#orders-status').textContent, /Could not refresh/);
  assert.match(nodes.get('#orders').children[0].textContent, /Order o-1/);
  failHistory = false;
  nodes.get('#refresh-orders').listeners.click();
  await tick();
  assert.match(nodes.get('#orders-status').textContent, /1 recent/);
  nodes.get('#collection').children[0].children[1].listeners.click();
  await tick();
  assert.equal(nodes.get('#recommendations').children.length, 0);
  assert.equal(nodes.get('#collection-profile').hidden, true);
  assert.equal(nodes.get('#preference-content').hidden, true);
  assert.equal(nodes.get('#preference-map').children.length, 0);
  nodes.get('#note').value = 'bergamot';
  nodes.get('#brand').value = 'Example Atelier';
  nodes.get('#family').value = 'citrus';
  nodes.get('#catalog-search').listeners.submit({ preventDefault() {} });
  await tick();
  assert.ok(pending.some(([url]) => url.includes('note=bergamot&brand=Example+Atelier&family=citrus')));
  failFacets = true;
  nodes.get('#catalog-search').listeners.reset();
  await tick();
  assert.ok(pending.some(([url]) => url.includes('note=&brand=')));
  assert.equal(nodes.get('#note-options').children.length, 0);
  assert.match(nodes.get('#facet-status').textContent, /Suggestions unavailable/);
  assert.ok(nodes.get('#results').children.length > 0);
  console.log('Collection, recommendation, quote and lost-response retry UI logic passed');
})().catch(error => { console.error(error); process.exitCode = 1; });
