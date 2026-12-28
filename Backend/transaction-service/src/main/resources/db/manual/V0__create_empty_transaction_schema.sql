-- Apply manually only to a verified empty dropflow_transactions database.
-- This script creates the base schema; it does not migrate or seed financial data.
-- Never run it against an existing local or production database.

CREATE TABLE IF NOT EXISTS merchant_wallets (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL UNIQUE,
    total_earnings NUMERIC(12, 2) NOT NULL,
    available_balance NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS supplier_wallets (
    id BIGSERIAL PRIMARY KEY,
    supplier_id BIGINT NOT NULL UNIQUE,
    total_earnings NUMERIC(12, 2) NOT NULL,
    available_balance NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS order_settlements (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL,
    supplier_id BIGINT NOT NULL,
    merchant_id BIGINT NOT NULL,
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
    owner_id BIGINT NOT NULL,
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
    owner_id BIGINT NOT NULL,
    wallet_type VARCHAR(255) NOT NULL,
    transaction_type VARCHAR(255) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    description VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_transaction_order_wallet_type
        UNIQUE (order_id, wallet_type, transaction_type)
);

CREATE INDEX IF NOT EXISTS idx_transaction_order ON transactions (order_id);
CREATE INDEX IF NOT EXISTS idx_transaction_owner ON transactions (owner_id);

CREATE TABLE IF NOT EXISTS transaction_history (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL,
    supplier_id BIGINT NOT NULL,
    merchant_id BIGINT NOT NULL,
    transaction_type VARCHAR(50) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    description VARCHAR(255),
    status VARCHAR(50) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_transaction_history_order_type UNIQUE (order_id, transaction_type)
);

CREATE INDEX IF NOT EXISTS idx_history_supplier_created
    ON transaction_history (supplier_id, created_at);
CREATE INDEX IF NOT EXISTS idx_history_merchant_created
    ON transaction_history (merchant_id, created_at);
CREATE INDEX IF NOT EXISTS idx_history_type_status
    ON transaction_history (transaction_type, status);
