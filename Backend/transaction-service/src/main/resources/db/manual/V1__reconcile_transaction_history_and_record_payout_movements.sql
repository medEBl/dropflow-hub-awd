-- Manual migration only. It is not executed by Spring Boot or Maven.
-- Review and back up the database before applying it.

BEGIN;

CREATE UNIQUE INDEX IF NOT EXISTS uk_transaction_history_order_type
    ON transaction_history (order_id, transaction_type);

CREATE UNIQUE INDEX IF NOT EXISTS uk_transaction_order_wallet_type
    ON transactions (order_id, wallet_type, transaction_type);

CREATE TABLE IF NOT EXISTS payout_movements (
    id BIGSERIAL PRIMARY KEY,
    payout_id BIGINT NOT NULL REFERENCES payouts (id),
    merchant_id BIGINT NOT NULL,
    movement_type VARCHAR(30) NOT NULL,
    payout_amount NUMERIC(12, 2) NOT NULL,
    balance_change NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_payout_movement_type UNIQUE (payout_id, movement_type),
    CONSTRAINT ck_payout_movement_type
        CHECK (movement_type IN ('RESERVATION', 'PAID', 'REJECTED', 'CANCELLED'))
);

INSERT INTO payout_movements
    (payout_id, merchant_id, movement_type, payout_amount, balance_change, created_at)
SELECT payout.id, payout.owner_id, 'RESERVATION', payout.amount, -payout.amount, payout.requested_at
FROM payouts payout
WHERE payout.wallet_type = 'MERCHANT'
ON CONFLICT (payout_id, movement_type) DO NOTHING;

INSERT INTO payout_movements
    (payout_id, merchant_id, movement_type, payout_amount, balance_change, created_at)
SELECT payout.id, payout.owner_id, 'PAID', payout.amount, 0,
       COALESCE(payout.processed_at, payout.requested_at)
FROM payouts payout
WHERE payout.wallet_type = 'MERCHANT'
  AND payout.status = 'PAID'
ON CONFLICT (payout_id, movement_type) DO NOTHING;

INSERT INTO payout_movements
    (payout_id, merchant_id, movement_type, payout_amount, balance_change, created_at)
SELECT payout.id, payout.owner_id, payout.status, payout.amount, payout.amount,
       COALESCE(payout.processed_at, payout.requested_at)
FROM payouts payout
WHERE payout.wallet_type = 'MERCHANT'
  AND payout.status IN ('REJECTED', 'CANCELLED')
ON CONFLICT (payout_id, movement_type) DO NOTHING;

INSERT INTO transaction_history
    (order_id, supplier_id, merchant_id, transaction_type, amount, description, status, created_at)
SELECT settlement.order_id, settlement.supplier_id, settlement.merchant_id,
       'SUPPLIER_EARNING', settlement.supplier_earning,
       'Supplier collected payment directly on delivery', 'COMPLETED',
       COALESCE(settlement.processed_at, settlement.delivered_at, settlement.created_at)
FROM order_settlements settlement
WHERE settlement.status = 'PROCESSED'
ON CONFLICT (order_id, transaction_type) DO NOTHING;

INSERT INTO transaction_history
    (order_id, supplier_id, merchant_id, transaction_type, amount, description, status, created_at)
SELECT settlement.order_id, settlement.supplier_id, settlement.merchant_id,
       'MERCHANT_EARNING', settlement.merchant_earning,
       'Merchant earning after platform commission', 'COMPLETED',
       COALESCE(settlement.processed_at, settlement.delivered_at, settlement.created_at)
FROM order_settlements settlement
WHERE settlement.status = 'PROCESSED'
ON CONFLICT (order_id, transaction_type) DO NOTHING;

INSERT INTO transaction_history
    (order_id, supplier_id, merchant_id, transaction_type, amount, description, status, created_at)
SELECT settlement.order_id, settlement.supplier_id, settlement.merchant_id,
       'PLATFORM_COMMISSION', settlement.platform_commission,
       'Platform commission calculated on order margin', 'COMPLETED',
       COALESCE(settlement.processed_at, settlement.delivered_at, settlement.created_at)
FROM order_settlements settlement
WHERE settlement.status = 'PROCESSED'
ON CONFLICT (order_id, transaction_type) DO NOTHING;

COMMIT;
