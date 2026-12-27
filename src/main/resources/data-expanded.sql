-- Synthetic offers and historical observations for the expanded catalog.
insert into demo_offer (perfume_id, seller, cost_cents, market_cents) values
  ('amber-dusk', 'Fictional Counter', 6400, 8200),
  ('cedar-trail', 'Demo Sample Shop', 5400, 7500),
  ('orchard-mist', 'Fictional Counter', 4700, 6700),
  ('salt-horizon', 'Demo Sample Shop', 4900, 6800),
  ('rose-ink', 'Fictional Counter', 7200, 9500),
  ('tea-veranda', 'Demo Sample Shop', 4400, 5900),
  ('spice-cabinet', 'Fictional Counter', 5900, 7800),
  ('linen-light', 'Demo Sample Shop', 5100, 6900),
  ('fig-courtyard', 'Fictional Counter', 5700, 7400),
  ('violet-hour', 'Demo Sample Shop', 6800, 9000),
  ('smoke-and-resin', 'Fictional Counter', 7400, 9700),
  ('mint-window', 'Demo Sample Shop', 3900, 5400)
on conflict (perfume_id) do nothing;

insert into demo_price_observation (perfume_id, seller, observed_at, cost_cents, market_cents) values
  ('amber-dusk', 'Fictional Counter', '2026-12-15T12:00:00Z', 6400, 8200),
  ('cedar-trail', 'Demo Sample Shop', '2026-12-15T12:00:00Z', 5400, 7500),
  ('orchard-mist', 'Fictional Counter', '2026-12-15T12:00:00Z', 4700, 6700),
  ('salt-horizon', 'Demo Sample Shop', '2026-12-15T12:00:00Z', 4900, 6800),
  ('rose-ink', 'Fictional Counter', '2026-12-15T12:00:00Z', 7200, 9500),
  ('tea-veranda', 'Demo Sample Shop', '2026-12-15T12:00:00Z', 4400, 5900),
  ('spice-cabinet', 'Fictional Counter', '2026-12-15T12:00:00Z', 5900, 7800),
  ('linen-light', 'Demo Sample Shop', '2026-12-15T12:00:00Z', 5100, 6900),
  ('fig-courtyard', 'Fictional Counter', '2026-12-15T12:00:00Z', 5700, 7400),
  ('violet-hour', 'Demo Sample Shop', '2026-12-15T12:00:00Z', 6800, 9000),
  ('smoke-and-resin', 'Fictional Counter', '2026-12-15T12:00:00Z', 7400, 9700),
  ('mint-window', 'Demo Sample Shop', '2026-12-15T12:00:00Z', 3900, 5400),
  ('amber-dusk', 'Fictional Counter', '2026-12-01T12:00:00Z', 6300, 8000),
  ('cedar-trail', 'Demo Sample Shop', '2026-12-01T12:00:00Z', 5300, 7300),
  ('orchard-mist', 'Fictional Counter', '2026-12-01T12:00:00Z', 4600, 6500),
  ('salt-horizon', 'Demo Sample Shop', '2026-12-01T12:00:00Z', 4800, 6600),
  ('rose-ink', 'Fictional Counter', '2026-12-01T12:00:00Z', 7100, 9300),
  ('tea-veranda', 'Demo Sample Shop', '2026-12-01T12:00:00Z', 4300, 5700),
  ('spice-cabinet', 'Fictional Counter', '2026-12-01T12:00:00Z', 5800, 7600),
  ('linen-light', 'Demo Sample Shop', '2026-12-01T12:00:00Z', 5000, 6700),
  ('fig-courtyard', 'Fictional Counter', '2026-12-01T12:00:00Z', 5600, 7200),
  ('violet-hour', 'Demo Sample Shop', '2026-12-01T12:00:00Z', 6700, 8800),
  ('smoke-and-resin', 'Fictional Counter', '2026-12-01T12:00:00Z', 7300, 9500),
  ('mint-window', 'Demo Sample Shop', '2026-12-01T12:00:00Z', 3800, 5200)
on conflict (perfume_id, seller, observed_at) do nothing;
