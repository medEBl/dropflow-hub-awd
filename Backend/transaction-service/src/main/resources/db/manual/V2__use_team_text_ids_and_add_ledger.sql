-- Manual upgrade of a database that already went through the older V0 and V1. Back it up first.
-- Not for a new database: V0 already contains everything below.
--
-- Numeric owner ids become text ('20'). They do not match the Keycloak ids yet: afterwards, rename each owner in the
-- tables below, for example  UPDATE merchant_wallets SET merchant_id = 'mrc_007' WHERE merchant_id = '20';

BEGIN;

-- Only existed in an unreleased version; the Keycloak claims now carry the owner ids directly
DROP TABLE IF EXISTS merchant_wallet_identity_mappings;
DROP TABLE IF EXISTS supplier_wallet_identity_mappings;

ALTER TABLE merchant_wallets ALTER COLUMN merchant_id TYPE VARCHAR(64) USING merchant_id::text;
ALTER TABLE supplier_wallets ALTER COLUMN supplier_id TYPE VARCHAR(64) USING supplier_id::text;
ALTER TABLE order_settlements ALTER COLUMN supplier_id TYPE VARCHAR(64) USING supplier_id::text;
ALTER TABLE order_settlements ALTER COLUMN merchant_id TYPE VARCHAR(64) USING merchant_id::text;
ALTER TABLE payouts ALTER COLUMN owner_id TYPE VARCHAR(64) USING owner_id::text;
ALTER TABLE transactions ALTER COLUMN owner_id TYPE VARCHAR(64) USING owner_id::text;
ALTER TABLE transaction_history ALTER COLUMN supplier_id TYPE VARCHAR(64) USING supplier_id::text;
ALTER TABLE transaction_history ALTER COLUMN merchant_id TYPE VARCHAR(64) USING merchant_id::text;
ALTER TABLE payout_movements ALTER COLUMN merchant_id TYPE VARCHAR(64) USING merchant_id::text;

-- An order may contain products of several suppliers
ALTER TABLE order_settlements ALTER COLUMN supplier_id DROP NOT NULL;
ALTER TABLE transaction_history ALTER COLUMN supplier_id DROP NOT NULL;

ALTER TABLE transactions DROP CONSTRAINT IF EXISTS uk_transaction_order_wallet_type;
DROP INDEX IF EXISTS uk_transaction_order_wallet_type;
ALTER TABLE transactions ADD CONSTRAINT uk_transaction_order_wallet_type
    UNIQUE (order_id, owner_id, wallet_type, transaction_type);

ALTER TABLE transaction_history DROP CONSTRAINT IF EXISTS uk_transaction_history_order_type;
DROP INDEX IF EXISTS uk_transaction_history_order_type;
-- supplier_id is empty when the order mixes several suppliers
CREATE UNIQUE INDEX IF NOT EXISTS uk_transaction_history_order_type_supplier
    ON transaction_history (order_id, transaction_type, COALESCE(supplier_id, ''));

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

COMMIT;
