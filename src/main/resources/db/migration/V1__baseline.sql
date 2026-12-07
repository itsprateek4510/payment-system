-- Baseline schema for UPI Offline Mesh demo (MySQL). Compatible with existing JPA entities.

CREATE TABLE IF NOT EXISTS users (
    id CHAR(36) NOT NULL,
    phone VARCHAR(20) NULL,
    display_name VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_phone UNIQUE (phone)
);

CREATE TABLE IF NOT EXISTS accounts (
    id CHAR(36) NOT NULL,
    user_id CHAR(36) NULL,
    vpa VARCHAR(100) NOT NULL,
    holder_name VARCHAR(100) NOT NULL,
    balance DECIMAL(19,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_accounts PRIMARY KEY (id),
    CONSTRAINT uq_accounts_vpa UNIQUE (vpa),
    CONSTRAINT fk_accounts_user FOREIGN KEY (user_id) REFERENCES users(id)
);
CREATE INDEX idx_accounts_user_id ON accounts(user_id);

CREATE TABLE IF NOT EXISTS devices (
    id CHAR(36) NOT NULL,
    user_id CHAR(36) NULL,
    device_label VARCHAR(100) NOT NULL,
    public_key TEXT NULL,
    is_bridge_enabled BOOLEAN NOT NULL,
    last_seen_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_devices PRIMARY KEY (id),
    CONSTRAINT fk_devices_user FOREIGN KEY (user_id) REFERENCES users(id)
);
CREATE INDEX idx_devices_user_id ON devices(user_id);

CREATE TABLE IF NOT EXISTS payment_requests (
    id CHAR(36) NOT NULL,
    receiver_account_id CHAR(36) NOT NULL,
    amount DECIMAL(19,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    note VARCHAR(255) NULL,
    status VARCHAR(20) NOT NULL,
    qr_payload VARCHAR(512) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    settled_at TIMESTAMP(6) NULL,
    settled_transaction_id CHAR(36) NULL,
    CONSTRAINT pk_payment_requests PRIMARY KEY (id),
    CONSTRAINT uq_payment_requests_qr_payload UNIQUE (qr_payload),
    CONSTRAINT fk_payment_requests_receiver FOREIGN KEY (receiver_account_id) REFERENCES accounts(id)
);
CREATE INDEX idx_payment_requests_receiver_created_at ON payment_requests(receiver_account_id, created_at);
CREATE INDEX idx_payment_requests_status_expires_at ON payment_requests(status, expires_at);

CREATE TABLE IF NOT EXISTS transactions (
    id CHAR(36) NOT NULL,
    packet_hash VARCHAR(64) NOT NULL,
    sender_account_id CHAR(36) NOT NULL,
    receiver_account_id CHAR(36) NOT NULL,
    amount DECIMAL(19,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(20) NOT NULL,
    signed_at TIMESTAMP(6) NOT NULL,
    settled_at TIMESTAMP(6) NOT NULL,
    failure_reason VARCHAR(255) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_transactions PRIMARY KEY (id),
    CONSTRAINT uq_transactions_packet_hash UNIQUE (packet_hash),
    CONSTRAINT fk_transactions_sender FOREIGN KEY (sender_account_id) REFERENCES accounts(id),
    CONSTRAINT fk_transactions_receiver FOREIGN KEY (receiver_account_id) REFERENCES accounts(id)
);
CREATE INDEX idx_transactions_sender_settled_at ON transactions(sender_account_id, settled_at);
CREATE INDEX idx_transactions_receiver_settled_at ON transactions(receiver_account_id, settled_at);

ALTER TABLE payment_requests
    ADD CONSTRAINT fk_payment_requests_settled_tx FOREIGN KEY (settled_transaction_id) REFERENCES transactions(id);

CREATE TABLE IF NOT EXISTS ledger_entries (
    id CHAR(36) NOT NULL,
    transaction_id CHAR(36) NOT NULL,
    account_id CHAR(36) NOT NULL,
    direction VARCHAR(10) NOT NULL,
    amount DECIMAL(19,2) NOT NULL,
    balance_after DECIMAL(19,2) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_ledger_entries PRIMARY KEY (id),
    CONSTRAINT fk_ledger_entries_tx FOREIGN KEY (transaction_id) REFERENCES transactions(id),
    CONSTRAINT fk_ledger_entries_account FOREIGN KEY (account_id) REFERENCES accounts(id)
);
CREATE INDEX idx_ledger_entries_account_created_at ON ledger_entries(account_id, created_at);
CREATE INDEX idx_ledger_entries_transaction_id ON ledger_entries(transaction_id);

CREATE TABLE IF NOT EXISTS payment_packets (
    id CHAR(36) NOT NULL,
    packet_hash VARCHAR(64) NOT NULL,
    packet_id VARCHAR(100) NULL,
    ciphertext TEXT NULL,
    sender_vpa VARCHAR(100) NULL,
    receiver_vpa VARCHAR(100) NULL,
    amount DECIMAL(19,2) NULL,
    nonce VARCHAR(100) NULL,
    signed_at TIMESTAMP(6) NULL,
    received_at TIMESTAMP(6) NOT NULL,
    expires_at TIMESTAMP(6) NULL,
    decrypt_status VARCHAR(20) NOT NULL,
    validation_status VARCHAR(30) NOT NULL,
    failure_reason VARCHAR(255) NULL,
    CONSTRAINT pk_payment_packets PRIMARY KEY (id),
    CONSTRAINT uq_payment_packets_packet_hash UNIQUE (packet_hash)
);
CREATE INDEX idx_payment_packets_received_at ON payment_packets(received_at);
CREATE INDEX idx_payment_packets_sender_signed_at ON payment_packets(sender_vpa, signed_at);

CREATE TABLE IF NOT EXISTS bridge_uploads (
    id CHAR(36) NOT NULL,
    packet_hash VARCHAR(64) NOT NULL,
    bridge_device_id CHAR(36) NULL,
    bridge_node_label VARCHAR(100) NULL,
    hop_count INT NULL,
    received_at TIMESTAMP(6) NOT NULL,
    result VARCHAR(30) NOT NULL,
    error_reason VARCHAR(255) NULL,
    request_meta TEXT NULL,
    CONSTRAINT pk_bridge_uploads PRIMARY KEY (id),
    CONSTRAINT fk_bridge_uploads_device FOREIGN KEY (bridge_device_id) REFERENCES devices(id)
);
CREATE INDEX idx_bridge_uploads_packet_hash_received_at ON bridge_uploads(packet_hash, received_at);
CREATE INDEX idx_bridge_uploads_bridge_device_received_at ON bridge_uploads(bridge_device_id, received_at);

CREATE TABLE IF NOT EXISTS idempotency_keys (
    key_hash VARCHAR(64) NOT NULL,
    owner VARCHAR(100) NULL,
    state VARCHAR(20) NOT NULL,
    response_code INT NULL,
    response_body TEXT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    expires_at TIMESTAMP(6) NULL,
    CONSTRAINT pk_idempotency_keys PRIMARY KEY (key_hash)
);
CREATE INDEX idx_idempotency_keys_state_created_at ON idempotency_keys(state, created_at);
CREATE INDEX idx_idempotency_keys_expires_at ON idempotency_keys(expires_at);
