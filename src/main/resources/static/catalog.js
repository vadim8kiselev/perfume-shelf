const form = document.querySelector('#catalog-search');
const results = document.querySelector('#results');
const status = document.querySelector('#status');
const note = document.querySelector('#note');
const brand = document.querySelector('#brand');
const family = document.querySelector('#family');
const noteOptions = document.querySelector('#note-options');
const brandOptions = document.querySelector('#brand-options');
const facetStatus = document.querySelector('#facet-status');

function showFacetOptions(list, facets) {
  list.replaceChildren();
  for (const facet of facets) {
    const option = document.createElement('option');
    option.value = facet.value;
    option.label = facet.count + (facet.count === 1 ? ' fragrance' : ' fragrances');
    list.append(option);
  }
}

async function refreshFacets(params, signal) {
  facetStatus.textContent = '';
  try {
    const response = await fetch('/api/perfumes/facets?' + params, {signal});
    if (!response.ok) throw Error('Facet request failed');
    const data = await response.json();
    if (signal.aborted) return;
    showFacetOptions(noteOptions, data.notes);
    showFacetOptions(brandOptions, data.brands);
    facetStatus.textContent = 'Filter suggestions reflect the selected family and opposite filter.';
  } catch (error) {
    if (signal.aborted) return;
    noteOptions.replaceChildren();
    brandOptions.replaceChildren();
    facetStatus.textContent = 'Suggestions unavailable; you can still search by typing.';
  }
}
const collection = document.querySelector('#collection');
const collectionStatus = document.querySelector('#collection-status');
const collectionFilter = document.querySelector('#collection-filter');
const collectionSort = document.querySelector('#collection-sort');
let savedFragrances = null;
const profileStatus = document.querySelector('#profile-status');
const collectionProfile = document.querySelector('#collection-profile');
const profileFamilies = document.querySelector('#profile-families');
const profileNotes = document.querySelector('#profile-notes');
const profileBrands = document.querySelector('#profile-brands');
let currentSearch;
let changingCollection = true;
let checkoutBusy = false;
let activeQuote = null;
const recommendations = document.querySelector('#recommendations');
const recommendationStatus = document.querySelector('#recommendation-status');
const recommendationMode = document.querySelector('#recommendation-mode');
let recommendationRequest = 0;
const quoteStatus = document.querySelector('#quote-status');
const placeOrder = document.querySelector('#place-order');
const orders = document.querySelector('#orders');
const ordersStatus = document.querySelector('#orders-status');
const refreshOrdersButton = document.querySelector('#refresh-orders');
let ordersRequest = 0;
const prices = document.querySelector('#prices');
const pricesStatus = document.querySelector('#prices-status');
let priceRequest = 0;
let session = null;
let personalAllowed = false;
const sessionStatus = document.querySelector('#session-status');
const loginLink = document.querySelector('#login-link');
const logoutForm = document.querySelector('#logout-form');
const logoutCsrf = document.querySelector('#logout-csrf');
const preferenceStatus = document.querySelector('#preference-status');
const preferenceContent = document.querySelector('#preference-content');
const preferenceReference = document.querySelector('#preference-reference');
const preferenceMap = document.querySelector('#preference-map');
const preferenceLinks = document.querySelector('#preference-links');
let preferenceGraph = null;
const barcodeForm = document.querySelector('#barcode-search');
const barcodeInput = document.querySelector('#barcode');
const barcodeStatus = document.querySelector('#barcode-status');
const barcodeCandidate = document.querySelector('#barcode-candidate');
let barcodeRequest = 0;
const barcodePhotoForm = document.querySelector('#barcode-photo-form');
const barcodePhoto = document.querySelector('#barcode-photo');
const barcodePhotoSubmit = document.querySelector('#barcode-photo-submit');
let barcodePhotoBusy = false;
const labelForm = document.querySelector('#label-search');
const labelText = document.querySelector('#label-text');
const labelSubmit = document.querySelector('#label-submit');
const labelStatus = document.querySelector('#label-status');
const labelCandidates = document.querySelector('#label-candidates');
let labelBusy = false;
const labelPhotoForm = document.querySelector('#label-photo-form');
const labelPhoto = document.querySelector('#label-photo');
const labelPhotoSubmit = document.querySelector('#label-photo-submit');

async function scanLabelPhoto(file) {
  if (!personalAllowed || !file || labelBusy) return;
  labelCandidates.replaceChildren();
  if (file.size > 2 * 1024 * 1024) {
    labelStatus.textContent = 'Choose an image no larger than 2 MiB.';
    return;
  }
  labelBusy = true;
  synchronizeButtons();
  labelStatus.textContent = 'Reading label text…';
  const data = new FormData();
  data.append('image', file);
  try {
    const response = await apiWrite('/api/perfumes/label/image', {method:'POST', body:data});
    if (response.status === 503) {
      labelStatus.textContent = 'Label reader unavailable. Enter the visible text instead.';
      return;
    }
    if (!response.ok) throw Error('Could not read label');
    showLabelCandidates(await response.json());
  } catch (error) {
    labelStatus.textContent = 'Could not read this image. Enter the visible text instead.';
  } finally {
    labelBusy = false;
    synchronizeButtons();
    labelPhoto.value = '';
  }
}
labelPhotoForm.addEventListener('submit', event => { event.preventDefault(); scanLabelPhoto(labelPhoto.files?.[0]); });

function showLabelCandidates(items) {
  labelCandidates.replaceChildren();
  for (const item of items) {
    const row = document.createElement('li');
    row.textContent = item.name + ' · ' + item.brand + (item.brandMatched ? ' · brand matched' : ' · verify brand');
    row.append(collectionButton('Save to collection', 'PUT', item));
    labelCandidates.append(row);
  }
  labelStatus.textContent = items.length ? 'Check the candidates before saving.' : 'No fragrance name matched.';
}

async function findLabel() {
  if (!personalAllowed || labelBusy) return;
  labelBusy = true;
  synchronizeButtons();
  labelCandidates.replaceChildren();
  labelStatus.textContent = 'Looking up label…';
  try {
    const response = await apiWrite('/api/perfumes/label', {
      method: 'POST', headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({text: labelText.value})
    });
    if (!response.ok) throw Error('Label lookup failed');
    showLabelCandidates(await response.json());
  } catch (error) {
    labelStatus.textContent = 'Could not match label text.';
  } finally {
    labelBusy = false;
    synchronizeButtons();
  }
}
labelForm.addEventListener('submit', event => { event.preventDefault(); findLabel(); });


async function scanBarcodePhoto(file) {
  if (!personalAllowed || !file || barcodePhotoBusy) return;
  const request = ++barcodeRequest;
  barcodeCandidate.replaceChildren();
  if (file.size > 2 * 1024 * 1024) {
    barcodeStatus.textContent = 'Choose an image no larger than 2 MiB.';
    return;
  }
  barcodeStatus.textContent = 'Reading barcode…';
  barcodePhotoBusy = true;
  synchronizeButtons();
  const data = new FormData();
  data.append('image', file);
  try {
    const response = await apiWrite('/api/perfumes/barcode/image', {method: 'POST', body: data});
    if (request !== barcodeRequest) return;
    if (response.status === 422) {
      barcodeStatus.textContent = 'No readable barcode. Try a clearer photo or enter the digits.';
      return;
    }
    if (response.status === 404) {
      barcodeStatus.textContent = 'Barcode read, but no matching demo fragrance.';
      return;
    }
    if (!response.ok) throw Error('Image request failed');
    const item = await response.json();
    if (request === barcodeRequest) showBarcodeCandidate(item);
  } catch (error) {
    if (request === barcodeRequest) barcodeStatus.textContent = 'Could not read this image.';
  } finally {
    barcodePhotoBusy = false;
    synchronizeButtons();
    barcodePhoto.value = '';
  }
}
barcodePhotoForm.addEventListener('submit', event => { event.preventDefault(); scanBarcodePhoto(barcodePhoto.files?.[0]); });

function showBarcodeCandidate(item) {
  barcodeCandidate.replaceChildren();
  const label = document.createElement('p');
  label.textContent = item.name + ' · ' + item.brand;
  barcodeCandidate.append(label, collectionButton('Save to collection', 'PUT', item));
  barcodeStatus.textContent = 'Found a demo match. Verify the fragrance before saving.';
}

async function findBarcode(code) {
  const request = ++barcodeRequest;
  barcodeCandidate.replaceChildren();
  barcodeStatus.textContent = 'Looking up barcode…';
  try {
    const response = await fetch('/api/perfumes/barcode?' + new URLSearchParams({code}));
    if (request !== barcodeRequest) return;
    if (response.status === 404) {
      barcodeStatus.textContent = 'No matching demo fragrance.';
      return;
    }
    if (response.status === 400) {
      barcodeStatus.textContent = 'Invalid barcode. Check the digits.';
      return;
    }
    if (!response.ok) throw Error('Barcode request failed');
    const item = await response.json();
    if (request === barcodeRequest) showBarcodeCandidate(item);
  } catch (error) {
    if (request === barcodeRequest) barcodeStatus.textContent = 'Could not look up barcode.';
  }
}
barcodeForm.addEventListener('submit', event => { event.preventDefault(); findBarcode(barcodeInput.value); });

function apiWrite(url, init) {
  if (!personalAllowed) throw Error('Sign in required');
  const headers = { ...init.headers };
  if (session.csrfHeader && session.csrfToken) headers[session.csrfHeader] = session.csrfToken;
  return fetch(url, { ...init, headers }).then(response => {
    if (response.status === 401 || response.status === 403) {
      personalAllowed = false;
      activeQuote = null;
      sessionStatus.textContent = 'Session expired or request rejected. Reload to continue.';
      synchronizeButtons();
    }
    return response;
  });
}

async function initializeSession() {
  try {
    const response = await fetch('/api/session', { cache: 'no-store' });
    if (!response.ok) throw Error('Session unavailable');
    session = await response.json();
    personalAllowed = session.loginRequired === false || (session.signedIn === true
      && !!session.csrfHeader && !!session.csrfToken && !!session.csrfParameter);
    loginLink.hidden = !session.loginRequired || session.signedIn;
    logoutForm.hidden = !(session.loginRequired && session.signedIn && personalAllowed);
    if (!logoutForm.hidden) {
      logoutCsrf.name = session.csrfParameter;
      logoutCsrf.value = session.csrfToken;
    }
    sessionStatus.textContent = session.loginRequired
      ? (personalAllowed ? 'Signed in' : 'Sign in to save your collection and place demo orders.')
      : 'Anonymous demo session';
    if (personalAllowed) {
      await Promise.all([refreshOrders(), refreshCollection().then(() => Promise.all([refreshRecommendations(), refreshPreferenceGraph()]))]);
    } else {
      collectionStatus.textContent = 'Sign in to view your collection.';
      profileStatus.textContent = 'Sign in to view your fragrance profile.';
      recommendationStatus.textContent = 'Sign in to view recommendations.';
      preferenceStatus.textContent = 'Sign in to view your preference map.';
      ordersStatus.textContent = 'Sign in to view your orders.';
    }
  } catch (error) {
    if (!session) personalAllowed = false;
    sessionStatus.textContent = 'Could not load session. Reload to continue.';
  } finally {
    setCollectionBusy(false);
    refreshOrdersButton.disabled = !personalAllowed;
    barcodePhotoSubmit.disabled = !personalAllowed;
  }
}

function synchronizeButtons() {
  for (const button of document.querySelectorAll('[data-collection-action], [data-quote-action]')) {
    button.disabled = !personalAllowed || changingCollection || checkoutBusy;
  }
  placeOrder.disabled = !personalAllowed || changingCollection || checkoutBusy || !activeQuote;
  barcodePhotoSubmit.disabled = !personalAllowed || barcodePhotoBusy;
  labelSubmit.disabled = !personalAllowed || labelBusy;
  labelPhotoSubmit.disabled = !personalAllowed || labelBusy;
  recommendationMode.disabled = !personalAllowed;
  collectionFilter.disabled = !personalAllowed || savedFragrances === null || changingCollection;
  collectionSort.disabled = collectionFilter.disabled;
}

function money(amountCents, currency) {
  return new Intl.NumberFormat('en-US', { style: 'currency', currency }).format(amountCents / 100);
}

function priceButton(item) {
  const button = document.createElement('button');
  button.type = 'button';
  button.textContent = 'Compare prices';
  button.setAttribute('aria-label', 'Compare prices for ' + item.name);
  button.addEventListener('click', () => comparePrices(item));
  return button;
}

async function comparePrices(item) {
  const request = ++priceRequest;
  const path = '/api/offers/' + encodeURIComponent(item.id);
  prices.replaceChildren();
  pricesStatus.textContent = 'Loading prices for ' + item.name + '…';
  try {
    const [offerResponse, historyResponse] = await Promise.all([
      fetch(path), fetch(path + '/history?limit=20')
    ]);
    if (!offerResponse.ok || !historyResponse.ok) throw Error('Price request failed');
    const [offer, history] = await Promise.all([offerResponse.json(), historyResponse.json()]);
    if (request !== priceRequest) return;
    pricesStatus.textContent = item.name + ' · Demo quote ' + money(offer.amountCents, offer.currency) +
      ' · Current fixture market ' + money(offer.marketCents, offer.currency);
    for (const observation of history) {
      const row = document.createElement('li');
      row.textContent = observation.seller + ' · ' + money(observation.marketCents, observation.currency) +
        ' market · ' + new Date(observation.observedAt).toISOString().slice(0, 10);
      prices.append(row);
    }
    if (!history.length) {
      const row = document.createElement('li');
      row.textContent = 'No historical observations.';
      prices.append(row);
    }
  } catch (error) {
    if (request === priceRequest) pricesStatus.textContent = 'Could not load price comparison. Please try again.';
  }
}

function quoteButton(item) {
  const button = document.createElement('button');
  button.type = 'button';
  button.textContent = 'Get demo quote';
  button.setAttribute('aria-label', 'Get demo quote for ' + item.name);
  button.dataset.quoteAction = '';
  button.disabled = !personalAllowed || changingCollection || checkoutBusy;
  button.addEventListener('click', () => getQuote(item));
  return button;
}

async function getQuote(item) {
  if (!personalAllowed || changingCollection || checkoutBusy) return;
  checkoutBusy = true;
  activeQuote = null;
  synchronizeButtons();
  quoteStatus.textContent = 'Loading quote…';
  try {
    const response = await apiWrite('/api/quotes', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ perfumeId: item.id })
    });
    if (!response.ok) throw Error('Quote request failed');
    activeQuote = await response.json();
    quoteStatus.textContent = item.name + ' · ' + activeQuote.seller + ' · ' +
      money(activeQuote.amountCents, activeQuote.currency);
  } catch (error) {
    quoteStatus.textContent = 'Could not get a demo quote. Please try again.';
  } finally {
    checkoutBusy = false;
    synchronizeButtons();
  }
}

async function refreshOrders() {
  if (!personalAllowed) return;
  const request = ++ordersRequest;
  ordersStatus.textContent = 'Loading orders…';
  try {
    const response = await fetch('/api/demo-orders?limit=20');
    if (!response.ok) throw Error('Orders request failed');
    const items = await response.json();
    if (request !== ordersRequest) return;
    orders.replaceChildren();
    for (const item of items) {
      const row = document.createElement('li');
      row.textContent = 'Order ' + item.id + ' · ' + money(item.amountCents, item.currency) +
        (item.createdAt ? ' · ' + new Date(item.createdAt).toLocaleString() : '');
      orders.append(row);
    }
    ordersStatus.textContent = items.length ? items.length + ' recent order(s)' : 'No demo orders yet.';
  } catch (error) {
    if (request === ordersRequest) ordersStatus.textContent = 'Could not refresh orders. Please try again.';
  }
}

async function submitOrder() {
  if (!personalAllowed || changingCollection || checkoutBusy || !activeQuote) return;
  checkoutBusy = true;
  synchronizeButtons();
  quoteStatus.textContent = 'Placing demo order…';
  try {
    const response = await apiWrite('/api/demo-orders', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Idempotency-Key': 'quote-' + activeQuote.id },
      body: JSON.stringify({ quoteId: activeQuote.id })
    });
    if (!response.ok) throw Error('Order request failed');
    const order = await response.json();
    quoteStatus.textContent = 'Simulated order ' + order.id + ' · ' +
      money(order.amountCents, order.currency);
    activeQuote = null;
    await refreshOrders();
  } catch (error) {
    quoteStatus.textContent = 'Could not confirm the demo order. Retry to recover the same order.';
  } finally {
    checkoutBusy = false;
    synchronizeButtons();
  }
}

function svgElement(name, attributes, content) {
  const element = document.createElementNS('http://www.w3.org/2000/svg', name);
  for (const [key, value] of Object.entries(attributes)) element.setAttribute(key, value);
  if (content !== undefined) element.textContent = content;
  return element;
}

function renderPreferenceGraph() {
  preferenceMap.replaceChildren();
  preferenceLinks.replaceChildren();
  const reference = preferenceGraph?.nodes.find(node => node.id === preferenceReference.value && node.owned);
  if (!reference) return;
  const byId = new Map(preferenceGraph.nodes.map(node => [node.id, node]));
  const links = preferenceGraph.links.filter(link => link.source === reference.id || link.target === reference.id)
    .map(link => ({ ...link, node: byId.get(link.source === reference.id ? link.target : link.source) }))
    .filter(link => link.node)
    .sort((a, b) => b.similarity - a.similarity || a.node.name.localeCompare(b.node.name));
  const center = 160;
  for (const radius of [45, 90, 135]) {
    preferenceMap.append(svgElement('circle', { cx: center, cy: center, r: radius, class: 'ring' }));
  }
  const points = links.map((link, index) => {
    const angle = -Math.PI / 2 + 2 * Math.PI * index / links.length;
    const radius = 45 + 90 * (1 - link.similarity);
    return { link, x: center + radius * Math.cos(angle), y: center + radius * Math.sin(angle), number: index + 1 };
  });
  for (const { x, y } of points) {
    preferenceMap.append(svgElement('line', { x1: center, y1: center, x2: x, y2: y, class: 'link' }));
  }
  preferenceMap.append(svgElement('circle', { cx: center, cy: center, r: 16, class: 'owned' }),
    svgElement('text', { x: center, y: center }, 'Ref'));
  for (const { link, x, y, number } of points) {
    const marker = svgElement('circle', { cx: x, cy: y, r: 13, class: link.node.owned ? 'owned' : 'candidate' });
    marker.append(svgElement('title', {}, link.node.name + ' · ' + Math.round(link.similarity * 100) + '%'));
    preferenceMap.append(marker, svgElement('text', { x, y }, String(number)));
    const item = document.createElement('li');
    item.textContent = link.node.name + ' · ' + link.node.brand + ' · ' +
      (link.node.owned ? 'Saved' : 'Candidate') + ' · ' + Math.round(link.similarity * 100) +
      '% note similarity · Shared: ' + (link.sharedNotes.join(', ') || 'none') +
      (link.sameBrand ? ' · Same brand' : '');
    preferenceLinks.append(item);
  }
  preferenceMap.setAttribute('aria-label', 'Similarity to ' + reference.name + '. Comparison details follow.');
  preferenceStatus.textContent = 'Reference: ' + reference.name + ' · ' + links.length + ' comparisons';
}

async function refreshPreferenceGraph() {
  if (!personalAllowed) return;
  preferenceStatus.textContent = 'Loading preference map…';
  try {
    const response = await fetch('/api/preference-graph', { cache: 'no-store' });
    if (!response.ok) throw Error('Preference map request failed');
    preferenceGraph = await response.json();
    const previous = preferenceReference.value;
    const owned = preferenceGraph.nodes.filter(node => node.owned);
    preferenceReference.replaceChildren();
    if (!owned.length) {
      preferenceContent.hidden = true;
      preferenceMap.replaceChildren();
      preferenceLinks.replaceChildren();
      preferenceStatus.textContent = 'Save a fragrance to build your preference map.';
      return;
    }
    for (const node of owned) {
      const option = document.createElement('option');
      option.value = node.id;
      option.textContent = node.name + ' · ' + node.brand;
      preferenceReference.append(option);
    }
    preferenceReference.value = owned.some(node => node.id === previous) ? previous : owned[0].id;
    preferenceContent.hidden = false;
    renderPreferenceGraph();
  } catch (error) {
    preferenceGraph = null;
    preferenceContent.hidden = true;
    preferenceMap.replaceChildren();
    preferenceLinks.replaceChildren();
    preferenceStatus.textContent = 'Could not load preference map.';
  }
}

async function refreshRecommendations() {
  if (!personalAllowed) return;
  const request = ++recommendationRequest;
  try {
    const path = recommendationMode.value === 'different' ? '/api/recommendations?mode=different' : '/api/recommendations';
    const response = await fetch(path);
    if (!response.ok) throw Error('Recommendations request failed');
    const items = await response.json();
    if (request !== recommendationRequest) return;
    recommendations.replaceChildren();
    for (const item of items) {
      const row = document.createElement('li');
      row.textContent = item.name + ' · ' + Math.round(item.score * 100) + '% overlap. ' +
        'Shared: ' + (item.sharedNotes.join(', ') || 'none') +
        '; new: ' + (item.newNotes.join(', ') || 'none') + '. ';
      row.append(quoteButton(item));
      recommendations.append(row);
    }
    recommendationStatus.textContent = items.length
      ? (recommendationMode.value === 'different' ? 'Lowest overlap first; new notes break ties.' : 'Highest overlap first.')
      : 'Save a fragrance to find related notes.';
  } catch (error) {
    if (request !== recommendationRequest) return;
    recommendations.replaceChildren();
    recommendationStatus.textContent = 'Could not load recommendations.';
  }
}

function collectionButton(label, method, item) {
  const button = document.createElement('button');
  button.type = 'button';
  button.textContent = label;
  button.setAttribute('aria-label', label + ' ' + item.name);
  button.dataset.collectionAction = '';
  button.disabled = !personalAllowed || changingCollection || checkoutBusy;
  button.addEventListener('click', () => changeCollection(method, item.id));
  return button;
}

function setCollectionBusy(busy) {
  changingCollection = busy;
  synchronizeButtons();
}

async function refreshCollection() {
  const response = await fetch('/api/collection');
  if (!response.ok) throw Error('Collection request failed');
  savedFragrances = await response.json();
  renderCollection();
  await refreshCollectionProfile();
}

function fillProfileList(list, entries) {
  list.replaceChildren();
  for (const entry of entries) {
    const row = document.createElement('li');
    row.textContent = entry.value + ' · ' + entry.count;
    list.append(row);
  }
}

async function refreshCollectionProfile() {
  collectionProfile.hidden = true;
  try {
    const response = await fetch('/api/collection/profile', {cache: 'no-store'});
    if (!response.ok) throw Error('Profile request failed');
    const profile = await response.json();
    if (!personalAllowed) return;
    fillProfileList(profileFamilies, profile.families);
    fillProfileList(profileNotes, profile.notes.slice(0, 5));
    fillProfileList(profileBrands, profile.brands.slice(0, 5));
    collectionProfile.hidden = !profile.fragrances;
    profileStatus.textContent = profile.fragrances
      ? 'Counts show distinct saved fragrances; a fragrance can belong to several families.'
      : 'Save fragrances to discover your preferences.';
  } catch (error) {
    if (!personalAllowed) return;
    profileStatus.textContent = 'Could not load the fragrance profile.';
  }
}

function renderCollection() {
  if (!personalAllowed || savedFragrances === null) return;
  const query = (collectionFilter.value || '').trim().toLocaleLowerCase('en');
  const items = savedFragrances.filter(item => [item.name, item.brand]
    .some(value => value.toLocaleLowerCase('en').includes(query)));
  const compare = (left, right) => left.localeCompare(right, 'en', {sensitivity: 'base'});
  items.sort((left, right) =>
    (collectionSort.value === 'brand' ? compare(left.brand, right.brand) : 0)
    || compare(left.name, right.name) || compare(left.id, right.id));
  collection.replaceChildren();
  for (const item of items) {
    const row = document.createElement('li');
    const name = document.createElement('span');
    name.textContent = item.name + ' · ' + item.brand + ' ';
    row.append(name, collectionButton('Remove', 'DELETE', item));
    collection.append(row);
  }
  collectionStatus.textContent = !savedFragrances.length ? 'No saved fragrances yet.'
    : query ? items.length + ' of ' + savedFragrances.length + ' saved'
    : savedFragrances.length + ' saved';
}

async function changeCollection(method, id) {
  if (!personalAllowed || changingCollection || checkoutBusy) return;
  setCollectionBusy(true);
  collectionStatus.textContent = 'Updating collection…';
  try {
    const response = await apiWrite('/api/collection/' + encodeURIComponent(id), { method });
    if (!response.ok) throw Error('Collection update failed');
    await refreshCollection();
    await Promise.all([refreshRecommendations(), refreshPreferenceGraph()]);
  } catch (error) {
    collectionStatus.textContent = 'Could not update your collection. Please try again.';
  } finally {
    setCollectionBusy(false);
  }
}

async function browse(query, brandQuery = '', familyQuery = '') {
  currentSearch?.abort();
  const search = new AbortController();
  currentSearch = search;
  results.replaceChildren();
  status.textContent = 'Loading…';
  try {
    const params = new URLSearchParams({ note: query, brand: brandQuery });
    if (familyQuery) params.set('family', familyQuery);
    void refreshFacets(params, search.signal);
    const response = await fetch('/api/perfumes?' + params, { signal: search.signal });
    if (!response.ok) throw Error('Catalog request failed');
    const items = await response.json();
    if (search.signal.aborted) return;
    for (const item of items) {
      const card = document.createElement('article');
      const heading = document.createElement('h2');
      const description = document.createElement('p');
      const notes = document.createElement('p');
      heading.textContent = item.name + ' · ' + item.brand;
      description.textContent = item.description;
      notes.textContent = 'Notes: ' + item.notes.join(', ');
      card.append(heading, description, notes, collectionButton('Save', 'PUT', item), quoteButton(item), priceButton(item));
      results.append(card);
    }
    status.textContent = items.length ? items.length + (items.length === 1 ? ' fragrance' : ' fragrances') : 'No matching fragrances.';
  } catch (error) {
    if (!search.signal.aborted) status.textContent = 'Could not load the catalog. Please try again.';
  }
}
form.addEventListener('submit', event => { event.preventDefault(); browse(note.value, brand.value, family.value); });
form.addEventListener('reset', () => browse(''));
preferenceReference.addEventListener('change', renderPreferenceGraph);
recommendationMode.addEventListener('change', refreshRecommendations);
collectionFilter.addEventListener('input', renderCollection);
collectionSort.addEventListener('change', renderCollection);
placeOrder.addEventListener('click', submitOrder);
refreshOrdersButton.addEventListener('click', refreshOrders);
browse('');
initializeSession();
