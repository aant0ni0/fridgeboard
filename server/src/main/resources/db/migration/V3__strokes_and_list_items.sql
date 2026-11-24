ALTER TABLE card ADD COLUMN title TEXT NOT NULL DEFAULT '';

CREATE TABLE stroke (
    id UUID NOT NULL,
    board_id UUID NOT NULL,
    card_id UUID NOT NULL,
    points JSONB NOT NULL,
    color TEXT NOT NULL,
    width REAL NOT NULL,
    z BIGINT NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (board_id, id),
    FOREIGN KEY (board_id, card_id) REFERENCES card (board_id, id)
);

-- "C" compares the keys byte by byte, like Kotlin; the default collation would order fractional keys differently.
CREATE TABLE list_item (
    id UUID NOT NULL,
    board_id UUID NOT NULL,
    card_id UUID NOT NULL,
    text TEXT NOT NULL DEFAULT '',
    checked BOOLEAN NOT NULL DEFAULT FALSE,
    sort_key TEXT COLLATE "C" NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (board_id, id),
    FOREIGN KEY (board_id, card_id) REFERENCES card (board_id, id)
);
