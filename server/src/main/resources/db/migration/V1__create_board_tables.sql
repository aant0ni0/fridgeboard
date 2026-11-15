CREATE TABLE house (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL,
    invite_code TEXT NOT NULL UNIQUE
);

CREATE TABLE board (
    id UUID PRIMARY KEY,
    house_id UUID NOT NULL REFERENCES house (id),
    kind TEXT NOT NULL
);

CREATE TABLE card (
    id UUID PRIMARY KEY,
    board_id UUID NOT NULL REFERENCES board (id),
    type TEXT NOT NULL,
    x REAL NOT NULL,
    y REAL NOT NULL,
    z BIGINT NOT NULL,
    color TEXT NOT NULL,
    text TEXT NOT NULL DEFAULT '',
    deleted BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX card_board_id_index ON card (board_id);

CREATE TABLE operation (
    house_id UUID NOT NULL REFERENCES house (id),
    seq BIGINT NOT NULL,
    client_id UUID NOT NULL,
    mutation_id BIGINT NOT NULL,
    payload JSONB NOT NULL,
    PRIMARY KEY (house_id, seq)
);
