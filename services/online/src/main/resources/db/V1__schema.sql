-- Skate online service schema, version 1. Times are epoch milliseconds (BIGINT), so the
-- SQL stays portable between Postgres and the tests' H2. Join codes are not stored: they live in memory.
CREATE TABLE games (
    id VARCHAR(64) PRIMARY KEY,
    created_at BIGINT NOT NULL
);

CREATE TABLE boards (
    game_id VARCHAR(64) NOT NULL REFERENCES games (id),
    id VARCHAR(64) NOT NULL,
    sort_asc BOOLEAN NOT NULL,
    min_score BIGINT NOT NULL,
    max_score BIGINT NOT NULL,
    display VARCHAR(16) NOT NULL,
    PRIMARY KEY (game_id, id)
);

CREATE TABLE installs (
    id UUID PRIMARY KEY,
    game_id VARCHAR(64) NOT NULL REFERENCES games (id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(32) NOT NULL,
    created_at BIGINT NOT NULL,
    last_seen BIGINT NOT NULL,
    banned BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE scores (
    game_id VARCHAR(64) NOT NULL,
    board_id VARCHAR(64) NOT NULL,
    install_id UUID NOT NULL REFERENCES installs (id),
    score BIGINT NOT NULL,
    details VARCHAR(128) NOT NULL,
    updated_at BIGINT NOT NULL,
    PRIMARY KEY (game_id, board_id, install_id),
    FOREIGN KEY (game_id, board_id) REFERENCES boards (game_id, id)
);

CREATE INDEX scores_rank ON scores (game_id, board_id, score, updated_at);

-- Admin IP bans (POST /v1/admin/bans). The rate limiter's IPs are never stored.
CREATE TABLE ip_bans (
    ip VARCHAR(64) PRIMARY KEY,
    created_at BIGINT NOT NULL
);
