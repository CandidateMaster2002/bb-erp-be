-- V27: Saved unique seller & client company profiles from invoices
CREATE TABLE IF NOT EXISTS invoice_companies (
    id BIGSERIAL PRIMARY KEY,
    role VARCHAR(20) NOT NULL,
    dedup_key VARCHAR(255) NOT NULL,
    company_name VARCHAR(255),
    contact_name VARCHAR(255),
    gstin VARCHAR(50),
    address TEXT,
    city VARCHAR(100),
    state VARCHAR(100),
    state_code VARCHAR(10),
    pincode VARCHAR(20),
    country VARCHAR(100),
    place_of_supply VARCHAR(100),
    phone VARCHAR(50),
    email VARCHAR(100),
    account_holder_name VARCHAR(255),
    bank_name VARCHAR(255),
    account_number VARCHAR(100),
    ifsc_code VARCHAR(50),
    upi_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_invoice_companies_role_dedup UNIQUE (role, dedup_key)
);

CREATE INDEX IF NOT EXISTS idx_invoice_companies_role ON invoice_companies(role);
