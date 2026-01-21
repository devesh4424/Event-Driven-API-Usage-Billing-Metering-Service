# API Usage Billing & Metering Service

A SaaS-grade backend system for API usage tracking, quota enforcement, and billing - similar to Stripe/Twilio's internal billing infrastructure.

## Overview

This service provides a complete solution for:
- **Usage Tracking**: Capture millions of API calls per day with minimal latency
- **Quota Enforcement**: Real-time quota checks with Redis-backed counters
- **Billing**: Automated invoice generation with tiered pricing and overage calculation
- **Analytics**: Usage insights, trends, and revenue reporting

## Architecture

```
┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐
│   API Gateway   │────▶│  Usage Service  │────▶│     Kafka       │
└─────────────────┘     └─────────────────┘     └────────┬────────┘
                                                         │
┌─────────────────┐     ┌─────────────────┐     ┌────────▼────────┐
│     Redis       │◀────│  Quota Service  │◀────│ Event Consumer  │
│  (Hot Counters) │     └─────────────────┘     └────────┬────────┘
└─────────────────┘                                      │
                        ┌─────────────────┐     ┌────────▼────────┐
                        │   PostgreSQL    │◀────│ Aggregation Job │
                        │  (Cold Storage) │     └─────────────────┘
                        └─────────────────┘
```

## Tech Stack

| Component | Technology |
|-----------|------------|
| Backend | Spring Boot 3.2 (Java 21) |
| Database | PostgreSQL 16 |
| Cache | Redis 7 |
| Message Queue | Apache Kafka |
| Monitoring | Prometheus + Grafana |
| Documentation | OpenAPI 3 (Swagger) |
| Containerization | Docker |

## Features

### Customer & API Key Management
- Create customers with assigned pricing plans
- Generate multiple API keys per customer
- Enable/disable API keys instantly
- Rotate keys without losing usage continuity

### Usage Ingestion (Hot Path)
- Non-blocking ingestion (<5ms overhead)
- Idempotent event processing via `event_id`
- Handle burst traffic (10k+ RPS)
- At-least-once ingestion → exactly-once billing

### Pricing Plans & Quotas
- Tiered plans: Free / Pro / Enterprise
- Monthly quota limits
- Configurable overage pricing
- Plan upgrades/downgrades support

### Real-Time Quota Enforcement
- Redis-based hot counters
- Soft limit warnings (90%)
- Hard limit enforcement (100%)
- Sub-millisecond quota checks

### Billing & Invoicing
- Automated monthly invoice generation
- Overage calculation
- Tax-ready invoice records
- Immutable billing periods

### Analytics
- Usage by endpoint
- Daily/monthly trends
- Top customers by usage
- Revenue reporting

## Quick Start

### Prerequisites
- Java 21
- Maven 3.9+
- Docker & Docker Compose

### 1. Start Infrastructure Services

```bash
# Start PostgreSQL, Redis, Kafka, and monitoring tools
docker-compose -f docker-compose.dev.yml up -d
```

### 2. Run the Application

```bash
# Build and run
mvn clean spring-boot:run
```

Or with specific profile:
```bash
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

### 3. Access the Services

| Service | URL |
|---------|-----|
| API | http://localhost:8080/api/v1 |
| Swagger UI | http://localhost:8080/api/v1/swagger-ui.html |
| Kafka UI | http://localhost:8090 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 |

## API Endpoints

### Plans
```http
POST   /api/v1/plans              # Create a pricing plan
GET    /api/v1/plans              # List all plans
GET    /api/v1/plans/{id}         # Get plan by ID
PUT    /api/v1/plans/{id}         # Update plan
DELETE /api/v1/plans/{id}         # Deactivate plan
```

### Customers
```http
POST   /api/v1/customers          # Create customer
GET    /api/v1/customers          # List customers (paginated)
GET    /api/v1/customers/{id}     # Get customer by ID
PUT    /api/v1/customers/{id}     # Update customer
DELETE /api/v1/customers/{id}     # Cancel customer
POST   /api/v1/customers/{id}/change-plan/{planId}  # Change plan
```

### API Keys
```http
POST   /api/v1/api-keys                      # Create API key
GET    /api/v1/api-keys/{id}                 # Get API key details
GET    /api/v1/api-keys/customer/{customerId} # List customer's keys
POST   /api/v1/api-keys/{id}/disable         # Disable key
POST   /api/v1/api-keys/{id}/enable          # Enable key
POST   /api/v1/api-keys/{id}/rotate          # Rotate key
DELETE /api/v1/api-keys/{id}                 # Revoke key
```

### Usage Ingestion
```http
POST   /api/v1/usage              # Ingest event (async via Kafka)
POST   /api/v1/usage/sync         # Ingest event (synchronous)
GET    /api/v1/usage/customer/{customerId}   # Get current month usage
GET    /api/v1/usage/customer/{customerId}/period/{period}  # Get period usage
GET    /api/v1/usage/customer/{customerId}/endpoints  # Usage by endpoint
GET    /api/v1/usage/customer/{customerId}/daily      # Daily breakdown
```

### Quota
```http
GET    /api/v1/quota/status/{customerId}     # Get quota status
GET    /api/v1/quota/current/{customerId}    # Get current usage count
POST   /api/v1/quota/reset/{customerId}      # Reset quota (admin)
```

### Billing
```http
GET    /api/v1/billing/usage                 # Get usage for billing
POST   /api/v1/billing/invoice/generate      # Generate invoice
GET    /api/v1/billing/invoice/{id}          # Get invoice by ID
GET    /api/v1/billing/invoice/customer/{customerId}  # Customer invoices
POST   /api/v1/billing/invoice/{id}/issue    # Issue invoice
POST   /api/v1/billing/invoice/{id}/pay      # Mark as paid
POST   /api/v1/billing/close-month           # Close billing month
GET    /api/v1/billing/revenue/{period}      # Get revenue
```

### Analytics
```http
GET    /api/v1/analytics/platform            # Platform metrics
GET    /api/v1/analytics/top-customers       # Top customers by usage
GET    /api/v1/analytics/over-quota          # Customers over quota
GET    /api/v1/analytics/customer/{id}       # Customer analytics
GET    /api/v1/analytics/revenue-history     # Revenue history
```

## Usage Examples

### Create a Customer

```bash
curl -X POST http://localhost:8080/api/v1/customers \
  -H "Content-Type: application/json" \
  -d '{
    "email": "customer@example.com",
    "name": "Acme Corp",
    "companyName": "Acme Corporation"
  }'
```

### Create an API Key

```bash
curl -X POST http://localhost:8080/api/v1/api-keys \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "uuid-from-previous-step",
    "name": "Production API Key"
  }'
```

**Response:**
```json
{
  "success": true,
  "data": {
    "id": "...",
    "apiKey": "bm_abc123...",
    "keyPrefix": "bm_abc123...",
    "message": "Store this API key securely. It will not be shown again."
  }
}
```

### Track Usage

```bash
curl -X POST http://localhost:8080/api/v1/usage \
  -H "Content-Type: application/json" \
  -d '{
    "apiKey": "bm_abc123...",
    "endpoint": "/v1/search",
    "units": 1,
    "timestamp": "2026-01-18T10:30:00Z",
    "eventId": "unique-event-uuid"
  }'
```

### Check Quota Status

```bash
curl http://localhost:8080/api/v1/quota/status/{customerId}
```

**Response:**
```json
{
  "success": true,
  "data": {
    "customerId": "...",
    "billingPeriod": "2026-01",
    "usedUnits": 45000,
    "quotaLimit": 100000,
    "remainingUnits": 55000,
    "usagePercentage": 45.0,
    "softLimitReached": false,
    "hardLimitReached": false,
    "status": "OK",
    "planName": "Pro"
  }
}
```

## Configuration

### Environment Variables

| Variable | Description | Default |
|----------|-------------|---------|
| `DB_USERNAME` | PostgreSQL username | `billing_user` |
| `DB_PASSWORD` | PostgreSQL password | `billing_pass` |
| `REDIS_HOST` | Redis host | `localhost` |
| `REDIS_PORT` | Redis port | `6379` |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka servers | `localhost:9092` |
| `JWT_SECRET` | JWT signing secret | (required in production) |

### Application Properties

Key configuration in `application.yml`:

```yaml
app:
  quota:
    soft-limit-percentage: 90    # Warning threshold
    redis-key-prefix: "quota:"
    ttl-seconds: 2678400         # 31 days

  billing:
    close-day: 1                 # Day to close billing
    invoice-due-days: 30
    currency: USD

  usage:
    batch-size: 1000
    aggregation-cron: "0 */5 * * * *"  # Every 5 minutes
```

## Database Schema

The service uses PostgreSQL with the following main tables:

- `plans` - Pricing plans configuration
- `customers` - Customer information
- `api_keys` - API key management (hashed)
- `usage_events` - Raw usage events
- `monthly_usage` - Aggregated monthly usage
- `invoices` - Generated invoices
- `invoice_line_items` - Invoice details
- `audit_logs` - Audit trail for billing changes

Flyway migrations are automatically applied on startup.

## Default Plans

The system comes with three default plans:

| Plan | Quota | Base Price | Overage Price |
|------|-------|------------|---------------|
| Free | 1,000/month | $0 | $0.001/unit |
| Pro | 100,000/month | $49 | $0.001/unit |
| Enterprise | 1,000,000/month | $499 | $0.0005/unit |

## Scheduled Jobs

| Job | Schedule | Description |
|-----|----------|-------------|
| Usage Aggregation | Every 5 minutes | Aggregate raw events into monthly usage |
| Redis Sync | Hourly | Sync Redis counters with database |
| Billing Close | 1st of month, 2 AM | Close previous month billing |
| Overdue Check | Daily, 9 AM | Mark overdue invoices |
| API Key Expiry | Daily, midnight | Expire old API keys |

## Monitoring

### Metrics Endpoints

- Health: `/api/v1/actuator/health`
- Metrics: `/api/v1/actuator/metrics`
- Prometheus: `/api/v1/actuator/prometheus`

### Key Metrics

- `usage_events_processed_total` - Total events processed
- `quota_checks_total` - Quota check operations
- `invoice_generated_total` - Invoices generated
- `api_key_validations_total` - API key validations

## Production Deployment

### Using Docker Compose

```bash
# Build and start all services
docker-compose up -d --build

# Check logs
docker-compose logs -f app

# Scale the application
docker-compose up -d --scale app=3
```

### Kubernetes

For Kubernetes deployment, you'll need:
1. Create ConfigMaps for configuration
2. Create Secrets for sensitive data
3. Deploy with appropriate resource limits
4. Set up Ingress for external access

## Development

### Running Tests

```bash
# Unit tests
mvn test

# Integration tests
mvn verify -P integration-tests
```

### Building

```bash
# Build JAR
mvn clean package

# Build Docker image
docker build -t billing-metering-service .
```

## API Guarantees

- **Idempotency**: Usage events are deduplicated by `event_id`
- **Exactly-once billing**: At-least-once ingestion with deduplication ensures accurate billing
- **Performance**: 
  - Usage ingestion: <10ms P99
  - Quota checks: <1ms
  - Invoice generation: Async, resumable