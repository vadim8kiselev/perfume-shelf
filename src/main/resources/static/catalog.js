const form = document.querySelector('form');
const results = document.querySelector('#results');
const status = document.querySelector('#status');
const note = document.querySelector('#note');
const collection = document.querySelector('#collection');
const collectionStatus = document.querySelector('#collection-status');
let currentSearch;
let changingCollection = true;

function collectionButton(label, method, item) {
  const button = document.createElement('button');
  button.type = 'button';
  button.textContent = label;
  button.setAttribute('aria-label', label + ' ' + item.name);
  button.dataset.collectionAction = '';
  button.disabled = changingCollection;
  button.addEventListener('click', () => changeCollection(method, item.id));
  return button;
}

function setCollectionBusy(busy) {
  changingCollection = busy;
  for (const button of document.querySelectorAll('[data-collection-action]')) {
    button.disabled = busy;
  }
}

async function refreshCollection() {
  const response = await fetch('/api/collection');
  if (!response.ok) throw Error('Collection request failed');
  const items = await response.json();
  collection.replaceChildren();
  for (const item of items) {
    const row = document.createElement('li');
    const name = document.createElement('span');
    name.textContent = item.name + ' · ' + item.brand + ' ';
    row.append(name, collectionButton('Remove', 'DELETE', item));
    collection.append(row);
  }
  collectionStatus.textContent = items.length ? items.length + ' saved' : 'No saved fragrances yet.';
}

async function changeCollection(method, id) {
  if (changingCollection) return;
  setCollectionBusy(true);
  collectionStatus.textContent = 'Updating collection…';
  try {
    const response = await fetch('/api/collection/' + encodeURIComponent(id), { method });
    if (!response.ok) throw Error('Collection update failed');
    await refreshCollection();
  } catch (error) {
    collectionStatus.textContent = 'Could not update your collection. Please try again.';
  } finally {
    setCollectionBusy(false);
  }
}

async function browse(query) {
  currentSearch?.abort();
  const search = new AbortController();
  currentSearch = search;
  results.replaceChildren();
  status.textContent = 'Loading…';
  try {
    const params = new URLSearchParams({ note: query });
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
      card.append(heading, description, notes, collectionButton('Save', 'PUT', item));
      results.append(card);
    }
    status.textContent = items.length ? items.length + (items.length === 1 ? ' fragrance' : ' fragrances') : 'No matching fragrances.';
  } catch (error) {
    if (!search.signal.aborted) status.textContent = 'Could not load the catalog. Please try again.';
  }
}
form.addEventListener('submit', event => { event.preventDefault(); browse(note.value); });
form.addEventListener('reset', () => browse(''));
browse('');
refreshCollection()
  .catch(() => { collectionStatus.textContent = 'Could not load your collection.'; })
  .finally(() => setCollectionBusy(false));
