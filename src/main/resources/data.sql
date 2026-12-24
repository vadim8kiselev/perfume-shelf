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

insert into demo_offer (perfume_id, seller, cost_cents, market_cents) values
  ('citrus-switch', 'Demo Sample Shop', 5000, 7200),
  ('quiet-library', 'Demo Sample Shop', 6500, 7600),
  ('rain-garden', 'Fictional Counter', 4000, 5100)
on conflict (perfume_id) do nothing;

-- Fictional historical observations; no real seller data.
insert into demo_price_observation (perfume_id, seller, observed_at, cost_cents, market_cents) values
  ('citrus-switch', 'Demo Sample Shop', '2026-12-01T12:00:00Z', 4800, 7000),
  ('citrus-switch', 'Demo Sample Shop', '2026-12-15T12:00:00Z', 5000, 7200),
  ('citrus-switch', 'Fictional Counter', '2026-12-15T12:00:00Z', 5300, 7300),
  ('quiet-library', 'Demo Sample Shop', '2026-12-15T12:00:00Z', 6500, 7600),
  ('rain-garden', 'Fictional Counter', '2026-12-15T12:00:00Z', 4000, 5100)
on conflict (perfume_id, seller, observed_at) do nothing;
