create table if not exists shelf_entry (
    owner_id uuid not null,
    perfume_id text not null references perfume(id) on delete cascade,
    primary key (owner_id, perfume_id)
);

create table if not exists demo_offer (
    perfume_id text primary key references perfume(id),
    seller text not null,
    cost_cents integer not null check (cost_cents between 1 and 10000000),
    market_cents integer not null check (market_cents >= cost_cents)
);
create table if not exists demo_quote (
    id uuid primary key,
    owner_id uuid not null,
    perfume_id text not null references perfume(id),
    seller text not null,
    amount_cents integer not null check (amount_cents > 0),
    currency text not null check (currency = 'USD'),
    unique (owner_id, id)
);
create table if not exists demo_order (
    id uuid primary key,
    owner_id uuid not null,
    quote_id uuid not null unique,
    request_key text not null,
    amount_cents integer not null check (amount_cents > 0),
    currency text not null check (currency = 'USD'),
    unique (owner_id, request_key),
    foreign key (owner_id, quote_id) references demo_quote(owner_id, id)
);

-- Existing demo orders have unknown creation times.
alter table demo_order add column if not exists created_at timestamptz;
alter table demo_order alter column created_at set default current_timestamp;
create index if not exists demo_order_owner_created_idx
    on demo_order(owner_id, created_at desc nulls last, id);

create table if not exists order_outbox (
    id uuid primary key,
    order_id uuid not null unique references demo_order(id),
    event_type text not null check (event_type = 'OrderPlaced'),
    payload jsonb not null,
    created_at timestamptz not null default current_timestamp,
    published_at timestamptz
);
create index if not exists order_outbox_pending_idx
    on order_outbox(created_at, id) where published_at is null;

create table if not exists demo_price_observation (
    perfume_id text not null references perfume(id),
    seller text not null,
    observed_at timestamptz not null,
    cost_cents integer not null check (cost_cents between 1 and 10000000),
    market_cents integer not null check (market_cents >= cost_cents),
    primary key (perfume_id, seller, observed_at)
);
create index if not exists demo_price_history_idx
    on demo_price_observation(perfume_id, observed_at desc, seller);

-- Independent consumer projection; duplicate delivery must not duplicate the order.
create table if not exists received_order_event (
    event_id uuid primary key,
    order_id uuid not null unique,
    quote_id uuid not null,
    amount_cents integer not null check (amount_cents > 0),
    currency text not null check (currency = 'USD'),
    received_at timestamptz not null default current_timestamp
);

create table if not exists shelf_account (
    id uuid primary key,
    issuer text not null,
    subject text not null,
    unique (issuer, subject)
);

-- Separate identities for the local Telegram fixture transport. Never link by username.
create table if not exists telegram_demo_actor (
    bot_id bigint not null check (bot_id > 0),
    user_id bigint not null check (user_id > 0),
    owner_id uuid not null unique,
    primary key (bot_id, user_id)
);
create table if not exists telegram_demo_update (
    bot_id bigint not null check (bot_id > 0),
    update_id bigint not null check (update_id >= 0),
    user_id bigint not null check (user_id > 0),
    action text not null check (action in ('QUOTE', 'CONFIRM')),
    argument text not null,
    response jsonb,
    primary key (bot_id, update_id)
);
