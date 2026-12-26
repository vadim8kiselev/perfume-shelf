create table if not exists perfume (
    id text primary key,
    name text not null,
    brand text not null,
    description text not null
);
create index if not exists perfume_brand_idx on perfume(lower(brand));
create table if not exists perfume_note (
    perfume_id text not null references perfume(id) on delete cascade,
    note text not null,
    primary key (perfume_id, note)
);
create index if not exists perfume_note_note_idx on perfume_note(note, perfume_id);
