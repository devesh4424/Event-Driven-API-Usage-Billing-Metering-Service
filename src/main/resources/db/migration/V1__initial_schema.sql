-- Plans table
CREATE TABLE plans (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255) NOT NULL UNIQUE,
    description TEXT,
    monthly_quota BIGINT NOT NULL,
    base_price DECIMAL(10, 2) NOT NULL,
    price_per_unit DECIMAL(10, 6) NOT NULL,
    overage_price_per_unit DECIMAL(10, 6),
    type VARCHAR(50) NOT NULL DEFAULT 'STANDARD',
    active BOOLEAN NOT NULL DEFAULT true,
    rate_limit_per_second INTEGER,
    rate_limit_per_minute INTEGER,
    max_api_keys INTEGER DEFAULT 5,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT DEFAULT 0
);

-- Customers table
CREATE TABLE customers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    company_name VARCHAR(255),
    plan_id UUID NOT NULL REFERENCES plans(id),
    status VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',
    billing_email VARCHAR(255),
    tax_id VARCHAR(100),
    address TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT DEFAULT 0
);

CREATE INDEX idx_customer_email ON customers(email);
CREATE INDEX idx_customer_status ON customers(status);
CREATE INDEX idx_customer_plan ON customers(plan_id);

-- API Keys table
CREATE TABLE api_keys (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    key_hash VARCHAR(255) NOT NULL UNIQUE,
    key_prefix VARCHAR(12) NOT NULL,
    name VARCHAR(255) NOT NULL,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    status VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',
    expires_at TIMESTAMP WITH TIME ZONE,
    last_used_at TIMESTAMP WITH TIME ZONE,
    usage_count BIGINT DEFAULT 0,
    scopes TEXT,
    ip_whitelist TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    rotated_from_id UUID,
    version BIGINT DEFAULT 0
);

CREATE INDEX idx_api_key_hash ON api_keys(key_hash);
CREATE INDEX idx_api_key_prefix ON api_keys(key_prefix);
CREATE INDEX idx_api_key_customer ON api_keys(customer_id);
CREATE INDEX idx_api_key_status ON api_keys(status);

-- Usage Events table (partitioned by month for better performance)
CREATE TABLE usage_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id VARCHAR(255) NOT NULL UNIQUE,
    customer_id UUID NOT NULL REFERENCES customers(id),
    api_key_id UUID NOT NULL REFERENCES api_keys(id),
    endpoint VARCHAR(500) NOT NULL,
    units BIGINT NOT NULL DEFAULT 1,
    timestamp TIMESTAMP WITH TIME ZONE NOT NULL,
    response_time_ms INTEGER,
    status_code INTEGER,
    request_size_bytes BIGINT,
    response_size_bytes BIGINT,
    ip_address VARCHAR(45),
    user_agent TEXT,
    metadata TEXT,
    processed BOOLEAN NOT NULL DEFAULT false,
    billing_period VARCHAR(7),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_usage_event_id ON usage_events(event_id);
CREATE INDEX idx_usage_customer_timestamp ON usage_events(customer_id, timestamp);
CREATE INDEX idx_usage_api_key ON usage_events(api_key_id);
CREATE INDEX idx_usage_endpoint ON usage_events(endpoint);
CREATE INDEX idx_usage_timestamp ON usage_events(timestamp);
CREATE INDEX idx_usage_processed ON usage_events(processed);
CREATE INDEX idx_usage_billing_period ON usage_events(billing_period);

-- Monthly Usage aggregation table
CREATE TABLE monthly_usage (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id UUID NOT NULL REFERENCES customers(id),
    billing_period VARCHAR(7) NOT NULL,
    total_units BIGINT NOT NULL DEFAULT 0,
    quota_limit BIGINT NOT NULL,
    overage_units BIGINT DEFAULT 0,
    total_requests BIGINT NOT NULL DEFAULT 0,
    successful_requests BIGINT DEFAULT 0,
    failed_requests BIGINT DEFAULT 0,
    usage_by_endpoint TEXT,
    usage_by_day TEXT,
    peak_usage_hour INTEGER,
    avg_response_time_ms DOUBLE PRECISION,
    finalized BOOLEAN NOT NULL DEFAULT false,
    finalized_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT DEFAULT 0,
    UNIQUE(customer_id, billing_period)
);

CREATE INDEX idx_monthly_usage_customer_period ON monthly_usage(customer_id, billing_period);
CREATE INDEX idx_monthly_usage_period ON monthly_usage(billing_period);
CREATE INDEX idx_monthly_usage_finalized ON monthly_usage(finalized);

-- Invoices table
CREATE TABLE invoices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    invoice_number VARCHAR(50) NOT NULL UNIQUE,
    customer_id UUID NOT NULL REFERENCES customers(id),
    billing_period VARCHAR(7) NOT NULL,
    base_amount DECIMAL(12, 2) NOT NULL,
    usage_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    overage_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    discount_amount DECIMAL(12, 2) DEFAULT 0,
    tax_amount DECIMAL(12, 2) DEFAULT 0,
    total_amount DECIMAL(12, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    total_units BIGINT NOT NULL,
    quota_units BIGINT NOT NULL,
    overage_units BIGINT DEFAULT 0,
    status VARCHAR(50) NOT NULL DEFAULT 'DRAFT',
    issue_date DATE,
    due_date DATE,
    paid_at TIMESTAMP WITH TIME ZONE,
    payment_method VARCHAR(100),
    payment_reference VARCHAR(255),
    notes TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT DEFAULT 0,
    UNIQUE(customer_id, billing_period)
);

CREATE INDEX idx_invoice_customer_period ON invoices(customer_id, billing_period);
CREATE INDEX idx_invoice_number ON invoices(invoice_number);
CREATE INDEX idx_invoice_status ON invoices(status);
CREATE INDEX idx_invoice_due_date ON invoices(due_date);

-- Invoice Line Items table
CREATE TABLE invoice_line_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    invoice_id UUID NOT NULL REFERENCES invoices(id) ON DELETE CASCADE,
    description VARCHAR(500) NOT NULL,
    quantity BIGINT NOT NULL,
    unit_price DECIMAL(10, 6) NOT NULL,
    amount DECIMAL(12, 2) NOT NULL,
    type VARCHAR(50) NOT NULL,
    sort_order INTEGER DEFAULT 0
);

CREATE INDEX idx_line_item_invoice ON invoice_line_items(invoice_id);

-- Audit Log table for billing changes
CREATE TABLE audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    entity_type VARCHAR(100) NOT NULL,
    entity_id UUID NOT NULL,
    action VARCHAR(50) NOT NULL,
    old_value TEXT,
    new_value TEXT,
    performed_by VARCHAR(255),
    ip_address VARCHAR(45),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_entity ON audit_logs(entity_type, entity_id);
CREATE INDEX idx_audit_created_at ON audit_logs(created_at);

-- Insert default plans
INSERT INTO plans (id, name, description, monthly_quota, base_price, price_per_unit, overage_price_per_unit, type, rate_limit_per_second, rate_limit_per_minute, max_api_keys)
VALUES 
    (gen_random_uuid(), 'Free', 'Free tier with limited usage', 1000, 0.00, 0.000000, 0.001000, 'FREE', 1, 60, 1),
    (gen_random_uuid(), 'Pro', 'Professional plan for growing businesses', 100000, 49.00, 0.000500, 0.001000, 'PRO', 10, 600, 5),
    (gen_random_uuid(), 'Enterprise', 'Enterprise plan with unlimited features', 1000000, 499.00, 0.000100, 0.000500, 'ENTERPRISE', 100, 6000, 50);
