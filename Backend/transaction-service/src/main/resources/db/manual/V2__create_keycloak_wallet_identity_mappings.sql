-- Apply manually after the base schema exists and the team validates each mapping.
-- No mapping rows or wallets are created by this migration.

CREATE TABLE IF NOT EXISTS merchant_wallet_identity_mappings (
    keycloak_subject VARCHAR(255) PRIMARY KEY,
    keycloak_merchant_id VARCHAR(64) NOT NULL UNIQUE,
    merchant_id BIGINT NOT NULL UNIQUE
        REFERENCES merchant_wallets (merchant_id) ON DELETE RESTRICT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS supplier_wallet_identity_mappings (
    keycloak_subject VARCHAR(255) PRIMARY KEY,
    keycloak_supplier_id VARCHAR(64) NOT NULL UNIQUE,
    supplier_id BIGINT NOT NULL UNIQUE
        REFERENCES supplier_wallets (supplier_id) ON DELETE RESTRICT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
