const form = document.querySelector('form');
const results = document.querySelector('#results');
const status = document.querySelector('#status');
const note = document.querySelector('#note');
let currentSearch;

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
      card.append(heading, description, notes);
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
