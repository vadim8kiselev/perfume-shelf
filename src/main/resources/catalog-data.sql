insert into perfume (id, name, brand, description) values
  ('citrus-switch', 'Citrus Switch', 'Example Atelier', 'Bright citrus with a dry woody finish.'),
  ('quiet-library', 'Quiet Library', 'Example Atelier', 'Soft vanilla warmed by cedar.'),
  ('rain-garden', 'Rain Garden', 'Fictional Studio', 'Green tea and fresh citrus.')
on conflict (id) do nothing;
insert into perfume_note (perfume_id, note) values
  ('citrus-switch', 'bergamot'), ('citrus-switch', 'cedar'),
  ('quiet-library', 'cedar'), ('quiet-library', 'vanilla'),
  ('rain-garden', 'bergamot'), ('rain-garden', 'green tea')
on conflict (perfume_id, note) do nothing;

-- Fictional internal-circulation barcode fixtures, not a real product registry.
insert into perfume_barcode(gtin, perfume_id) values
    ('02000000000015', 'citrus-switch'),
    ('02000000000022', 'quiet-library'),
    ('02000000000039', 'rain-garden')
on conflict (gtin) do nothing;
