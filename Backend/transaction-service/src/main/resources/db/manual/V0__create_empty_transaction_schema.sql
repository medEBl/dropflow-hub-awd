-- Full schema for an EMPTY database. Docker applies it when the m5-db volume is created.
-- Do not run V1 and V2 after it: they only upgrade a database created by an older version.
-- Owner ids are the team's text ids (Keycloak claims merchant_id / supplier_id: mrc_007, sup_001).

CREATE TABLE IF NOT EXISTS merchant_wallets (
    id BIGSERIAL PRIMARY KEY,
    merchant_id VARCHAR(64) NOT NULL UNIQUE,
    total_earnings NUMERIC(12, 2) NOT NULL,
    available_balance NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS supplier_wallets (
    id BIGSERIAL PRIMARY KEY,
    supplier_id VARCHAR(64) NOT NULL UNIQUE,
    total_earnings NUMERIC(12, 2) NOT NULL,
    available_balance NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS order_settlements (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL,
    supplier_id VARCHAR(64),
    merchant_id VARCHAR(64) NOT NULL,
    selling_price NUMERIC(12, 2) NOT NULL,
    supplier_price NUMERIC(12, 2) NOT NULL,
    margin NUMERIC(12, 2) NOT NULL,
    commission_rate NUMERIC(5, 2) NOT NULL,
    platform_commission NUMERIC(12, 2) NOT NULL,
    merchant_earning NUMERIC(12, 2) NOT NULL,
    supplier_earning NUMERIC(12, 2) NOT NULL,
    status VARCHAR(255) NOT NULL,
    delivered_at TIMESTAMP,
    processed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP,
    CONSTRAINT uk_settlement_order UNIQUE (order_id)
);

CREATE TABLE IF NOT EXISTS payouts (
    id BIGSERIAL PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(100) UNIQUE,
    wallet_type VARCHAR(255) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    payment_method VARCHAR(100),
    payment_details VARCHAR(255),
    status VARCHAR(255) NOT NULL,
    admin_note VARCHAR(500),
    requested_at TIMESTAMP NOT NULL,
    processed_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_payout_owner_wallet_requested
    ON payouts (owner_id, wallet_type, requested_at);

CREATE TABLE IF NOT EXISTS transactions (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL,
    owner_id VARCHAR(64) NOT NULL,
    wallet_type VARCHAR(255) NOT NULL,
    transaction_type VARCHAR(255) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    description VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_transaction_order_wallet_type
        UNIQUE (order_id, owner_id, wallet_type, transaction_type)
);

CREATE INDEX IF NOT EXISTS idx_transaction_order ON transactions (order_id);
CREATE INDEX IF NOT EXISTS idx_transaction_owner ON transactions (owner_id);

CREATE TABLE IF NOT EXISTS transaction_history (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL,
    supplier_id VARCHAR(64),
    merchant_id VARCHAR(64) NOT NULL,
    transaction_type VARCHAR(50) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    description VARCHAR(255),
    status VARCHAR(50) NOT NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_history_supplier_created
    ON transaction_history (supplier_id, created_at);
CREATE INDEX IF NOT EXISTS idx_history_merchant_created
    ON transaction_history (merchant_id, created_at);
CREATE INDEX IF NOT EXISTS idx_history_type_status
    ON transaction_history (transaction_type, status);

-- supplier_id is empty when the order mixes several suppliers
CREATE UNIQUE INDEX IF NOT EXISTS uk_transaction_history_order_type_supplier
    ON transaction_history (order_id, transaction_type, COALESCE(supplier_id, ''));

CREATE TABLE IF NOT EXISTS payout_movements (
    id BIGSERIAL PRIMARY KEY,
    payout_id BIGINT NOT NULL REFERENCES payouts (id),
    merchant_id VARCHAR(64) NOT NULL,
    movement_type VARCHAR(30) NOT NULL,
    payout_amount NUMERIC(12, 2) NOT NULL,
    balance_change NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_payout_movement_type UNIQUE (payout_id, movement_type),
    CONSTRAINT ck_payout_movement_type
        CHECK (movement_type IN ('RESERVATION', 'PAID', 'REJECTED', 'CANCELLED'))
);

CREATE TABLE IF NOT EXISTS commission_rules (
    id BIGSERIAL PRIMARY KEY,
    rule_type VARCHAR(20) NOT NULL,
    rate NUMERIC(5, 4) NOT NULL CHECK (rate BETWEEN 0 AND 1),
    valid_from DATE NOT NULL
);

CREATE TABLE IF NOT EXISTS ledger_entries (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT,
    payout_id BIGINT,
    account VARCHAR(80) NOT NULL,
    debit NUMERIC(12, 2) NOT NULL,
    credit NUMERIC(12, 2) NOT NULL,
    posted_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_ledger_order ON ledger_entries (order_id);
CREATE INDEX IF NOT EXISTS idx_ledger_payout ON ledger_entries (payout_id);
