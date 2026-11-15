CREATE TABLE member (
    id UUID PRIMARY KEY,
    house_id UUID NOT NULL REFERENCES house (id),
    display_name TEXT NOT NULL,
    token_hash TEXT NOT NULL UNIQUE
);
