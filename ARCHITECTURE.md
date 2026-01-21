# API Usage Billing & Metering Service - Technical Architecture Document

## Table of Contents

1. [System Overview](#system-overview)
2. [Technology Stack Deep Dive](#technology-stack-deep-dive)
3. [Component Architecture](#component-architecture)
4. [Data Flow Patterns](#data-flow-patterns)
5. [Database Design](#database-design)
6. [Caching Strategy](#caching-strategy)
7. [Message Queue Architecture](#message-queue-architecture)
8. [Security Implementation](#security-implementation)
9. [Scheduled Jobs](#scheduled-jobs)
10. [Monitoring & Observability](#monitoring--observability)
11. [Scalability Considerations](#scalability-considerations)

---

## System Overview

### Purpose

This service provides enterprise-grade API usage tracking, quota enforcement, and billing capabilities. It's designed to handle high-throughput scenarios (10,000+ requests per second) while maintaining accurate billing records and real-time quota enforcement.

### High-Level Architecture

```
                                    ┌─────────────────────────────────────────────────────────────┐
                                    │                    BILLING METERING SERVICE                  │
                                    └─────────────────────────────────────────────────────────────┘
                                                              │
                    ┌─────────────────────────────────────────┼─────────────────────────────────────────┐
                    │                                         │                                         │
                    ▼                                         ▼                                         ▼
        ┌───────────────────┐                     ┌───────────────────┐                     ┌───────────────────┐
        │   HOT PATH        │                     │   WARM PATH       │                     │   COLD PATH       │
        │   (Real-time)     │                     │   (Near real-time)│                     │   (Batch)         │
        └───────────────────┘                     └───────────────────┘                     └───────────────────┘
                │                                         │                                         │
                ▼                                         ▼                                         ▼
        ┌───────────────┐                         ┌───────────────┐                         ┌───────────────┐
        │    Redis      │                         │    Kafka      │                         │  PostgreSQL   │
        │  (Counters)   │                         │   (Events)    │                         │  (Permanent)  │
        └───────────────┘                         └───────────────┘                         └───────────────┘
```

### Three-Path Data Strategy

| Path | Latency | Use Case | Storage |
|------|---------|----------|---------|
| **Hot Path** | < 1ms | Quota checks, rate limiting | Redis |
| **Warm Path** | < 100ms | Event ingestion, async processing | Kafka |
| **Cold Path** | Minutes | Aggregation, billing, analytics | PostgreSQL |

---

## Technology Stack Deep Dive

### 1. Spring Boot 3.2 (Backend Framework)

**Role**: Application framework providing dependency injection, auto-configuration, and web server capabilities.

**Key Features Used**:

```
Spring Boot Application
├── Spring Web (REST APIs)
├── Spring Data JPA (Database access)
├── Spring Data Redis (Cache operations)
├── Spring Kafka (Message queue)
├── Spring Security (Authentication/Authorization)
├── Spring Actuator (Health & Metrics)
└── Spring Scheduling (Background jobs)
```

**How It Works**:

1. **Auto-Configuration**: Spring Boot automatically configures beans based on classpath dependencies and `application.yml` settings.

2. **Dependency Injection**: Components are wired together using `@Autowired` or constructor injection:
   ```java
   @Service
   public class UsageService {
       private final UsageEventRepository repository;
       private final KafkaTemplate<String, UsageEventRequest> kafkaTemplate;
       private final QuotaService quotaService;
       
       // Constructor injection - Spring automatically provides implementations
       public UsageService(UsageEventRepository repository, 
                          KafkaTemplate<String, UsageEventRequest> kafkaTemplate,
                          QuotaService quotaService) {
           this.repository = repository;
           this.kafkaTemplate = kafkaTemplate;
           this.quotaService = quotaService;
       }
   }
   ```

3. **Request Lifecycle**:
   ```
   HTTP Request
        │
        ▼
   ┌─────────────┐
   │   Tomcat    │  (Embedded web server)
   └─────────────┘
        │
        ▼
   ┌─────────────┐
   │   Filters   │  (Security, CORS, Logging)
   └─────────────┘
        │
        ▼
   ┌─────────────┐
   │ Controller  │  (Request mapping, validation)
   └─────────────┘
        │
        ▼
   ┌─────────────┐
   │   Service   │  (Business logic)
   └─────────────┘
        │
        ▼
   ┌─────────────┐
   │ Repository  │  (Data access)
   └─────────────┘
        │
        ▼
   ┌─────────────┐
   │  Database   │
   └─────────────┘
   ```

---

### 2. PostgreSQL 16 (Primary Database)

**Role**: Persistent storage for all business data - customers, plans, invoices, and aggregated usage.

**Why PostgreSQL**:
- ACID compliance for financial data integrity
- Rich indexing capabilities for complex queries
- JSON support for flexible metadata storage
- Excellent performance with proper indexing

**Schema Design Philosophy**:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           DATABASE SCHEMA                                    │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  ┌─────────┐     ┌───────────┐     ┌─────────────┐     ┌──────────────┐   │
│  │  plans  │────▶│ customers │────▶│  api_keys   │────▶│ usage_events │   │
│  └─────────┘     └───────────┘     └─────────────┘     └──────────────┘   │
│       │               │                                        │           │
│       │               │                                        ▼           │
│       │               │              ┌─────────────┐    ┌─────────────┐   │
│       │               └─────────────▶│monthly_usage│───▶│  invoices   │   │
│       │                              └─────────────┘    └─────────────┘   │
│       │                                                        │           │
│       │                                                        ▼           │
│       │                                              ┌──────────────────┐  │
│       └─────────────────────────────────────────────▶│invoice_line_items│  │
│                                                      └──────────────────┘  │
└─────────────────────────────────────────────────────────────────────────────┘
```

**Key Tables Explained**:

| Table | Purpose | Key Columns |
|-------|---------|-------------|
| `plans` | Pricing configuration | `name`, `monthly_quota`, `base_price`, `overage_price` |
| `customers` | Customer accounts | `email`, `plan_id`, `status`, `billing_cycle_start` |
| `api_keys` | Authentication tokens | `key_hash` (SHA-256), `customer_id`, `is_active` |
| `usage_events` | Raw API call records | `api_key_id`, `endpoint`, `units`, `timestamp`, `processed` |
| `monthly_usage` | Aggregated monthly data | `customer_id`, `billing_period`, `total_units`, `status` |
| `invoices` | Billing records | `customer_id`, `period`, `amount`, `status` |

**Indexing Strategy**:

```sql
-- Fast API key lookups (used on every API call)
CREATE INDEX idx_api_keys_key_hash ON api_keys(key_hash);

-- Efficient usage aggregation queries
CREATE INDEX idx_usage_events_api_key_timestamp ON usage_events(api_key_id, timestamp);

-- Billing period queries
CREATE INDEX idx_monthly_usage_customer_period ON monthly_usage(customer_id, billing_period);

-- Unprocessed event retrieval for batch jobs
CREATE INDEX idx_usage_events_unprocessed ON usage_events(processed, timestamp) WHERE NOT processed;
```

**Connection Pooling (HikariCP)**:

```yaml
spring:
  datasource:
    hikari:
      maximum-pool-size: 20      # Max concurrent connections
      minimum-idle: 5            # Keep 5 connections ready
      connection-timeout: 30000  # Wait 30s for connection
      idle-timeout: 600000       # Close idle after 10 min
      max-lifetime: 1800000      # Recycle connections every 30 min
```

**How Connection Pooling Works**:
```
Application Threads                    Connection Pool                    PostgreSQL
     │                                      │                                  │
     │──── Request Connection ─────────────▶│                                  │
     │                                      │──── Reuse Existing ─────────────▶│
     │◀─── Return Pooled Connection ────────│                                  │
     │                                      │                                  │
     │──── Execute Query ──────────────────────────────────────────────────────▶│
     │◀─── Results ────────────────────────────────────────────────────────────│
     │                                      │                                  │
     │──── Return Connection ──────────────▶│ (Back to pool, not closed)       │
     │                                      │                                  │
```

---

### 3. Redis 7 (In-Memory Cache & Counters)

**Role**: Real-time quota tracking, caching, and distributed locking.

**Why Redis**:
- Sub-millisecond latency for quota checks
- Atomic increment operations (INCR)
- Built-in TTL for automatic cleanup
- Pub/Sub for real-time notifications

**Data Structures Used**:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         REDIS DATA STRUCTURES                                │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  1. STRINGS (Quota Counters)                                                │
│     ┌─────────────────────────────────────────┐                            │
│     │ Key: "quota:customer123:2026-01"        │                            │
│     │ Value: 45000 (current usage count)      │                            │
│     │ TTL: 31 days                            │                            │
│     └─────────────────────────────────────────┘                            │
│                                                                             │
│  2. HASHES (Customer Cache)                                                 │
│     ┌─────────────────────────────────────────┐                            │
│     │ Key: "customer:cache:123"               │                            │
│     │ Fields:                                 │                            │
│     │   - name: "Acme Corp"                   │                            │
│     │   - plan_id: "uuid"                     │                            │
│     │   - quota_limit: 100000                 │                            │
│     └─────────────────────────────────────────┘                            │
│                                                                             │
│  3. SETS (Processed Event IDs - Deduplication)                             │
│     ┌─────────────────────────────────────────┐                            │
│     │ Key: "processed:events:2026-01-18"      │                            │
│     │ Members: [event-id-1, event-id-2, ...]  │                            │
│     └─────────────────────────────────────────┘                            │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

**Quota Check Flow**:

```
┌──────────────┐     ┌─────────────────┐     ┌─────────────────┐
│  API Request │────▶│  QuotaService   │────▶│     Redis       │
└──────────────┘     └─────────────────┘     └─────────────────┘
                              │                       │
                              │   INCRBY key 1       │
                              │──────────────────────▶│
                              │                       │
                              │   Return new value   │
                              │◀──────────────────────│
                              │                       │
                              ▼                       
                     ┌─────────────────┐
                     │  Compare with   │
                     │  Plan Quota     │
                     └─────────────────┘
                              │
              ┌───────────────┼───────────────┐
              ▼               ▼               ▼
        ┌─────────┐    ┌───────────┐   ┌────────────┐
        │   OK    │    │  WARNING  │   │  EXCEEDED  │
        │  < 90%  │    │  90-100%  │   │   > 100%   │
        └─────────┘    └───────────┘   └────────────┘
```

**Atomic Operations (Critical for Accuracy)**:

```java
// This is atomic - no race conditions even with concurrent requests
public long incrementUsage(UUID customerId, String period, long units) {
    String key = String.format("quota:%s:%s", customerId, period);
    
    // Redis INCRBY is atomic - perfect for counters
    Long newValue = redisTemplate.opsForValue().increment(key, units);
    
    // Set TTL only on first increment
    if (newValue != null && newValue == units) {
        redisTemplate.expire(key, Duration.ofDays(31));
    }
    
    return newValue != null ? newValue : 0;
}
```

**Redisson Integration**:

Redisson provides higher-level abstractions over Redis:

```java
// Distributed Locks (for billing jobs)
RLock lock = redissonClient.getLock("billing:close:2026-01");
try {
    if (lock.tryLock(10, 60, TimeUnit.SECONDS)) {
        // Only one instance processes billing
        closeBillingPeriod("2026-01");
    }
} finally {
    lock.unlock();
}

// Atomic Long (for counters with more features)
RAtomicLong counter = redissonClient.getAtomicLong("quota:customer:123");
counter.incrementAndGet();
```

---

### 4. Apache Kafka (Message Queue)

**Role**: Asynchronous event processing, decoupling ingestion from processing.

**Why Kafka**:
- High throughput (millions of messages/second)
- Durability (messages persisted to disk)
- Replay capability (reprocess events if needed)
- Consumer groups (parallel processing)

**Architecture**:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           KAFKA ARCHITECTURE                                 │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  PRODUCERS                      BROKER                      CONSUMERS       │
│                                                                             │
│  ┌───────────┐              ┌─────────────┐              ┌───────────┐     │
│  │  Usage    │──────────────▶│  Topic:     │──────────────▶│ Consumer  │     │
│  │ Controller│              │usage-events │              │  Group    │     │
│  └───────────┘              └─────────────┘              └───────────┘     │
│                                    │                           │           │
│                             ┌──────┴──────┐                   │           │
│                             │             │                    │           │
│                        ┌────▼────┐  ┌────▼────┐         ┌────▼────┐      │
│                        │Partition│  │Partition│         │ Consumer │      │
│                        │    0    │  │    1    │         │ Instance │      │
│                        └─────────┘  └─────────┘         │   1,2,3  │      │
│                                                         └──────────┘      │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

**Message Flow**:

```
1. PRODUCE (Usage Controller)
   ┌─────────────────────────────────────────────────────────────┐
   │ {                                                           │
   │   "apiKey": "bm_abc123...",                                │
   │   "endpoint": "/v1/search",                                │
   │   "units": 1,                                              │
   │   "timestamp": "2026-01-18T10:30:00Z",                     │
   │   "eventId": "550e8400-e29b-41d4-a716-446655440000"        │
   │ }                                                           │
   └─────────────────────────────────────────────────────────────┘
                              │
                              ▼
2. PARTITION (Key-based routing)
   - Key: customerId (ensures ordering per customer)
   - Partition = hash(customerId) % numPartitions
                              │
                              ▼
3. CONSUME (Usage Event Consumer)
   - Deserialize JSON
   - Validate API key
   - Check for duplicates (event_id)
   - Persist to PostgreSQL
   - Acknowledge message
```

**Producer Configuration**:

```java
@Configuration
public class KafkaConfig {
    @Bean
    public ProducerFactory<String, UsageEventRequest> producerFactory() {
        Map<String, Object> config = new HashMap<>();
        
        // Broker connection
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        
        // Serialization
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        
        // Reliability settings
        config.put(ProducerConfig.ACKS_CONFIG, "all");        // Wait for all replicas
        config.put(ProducerConfig.RETRIES_CONFIG, 3);         // Retry on failure
        config.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);  // Prevent duplicates
        
        return new DefaultKafkaProducerFactory<>(config);
    }
}
```

**Consumer with Manual Acknowledgment**:

```java
@KafkaListener(topics = "usage-events", groupId = "billing-metering-group")
public void consume(UsageEventRequest event, Acknowledgment ack) {
    try {
        // 1. Check for duplicate (idempotency)
        if (isProcessed(event.getEventId())) {
            ack.acknowledge();  // Already processed, skip
            return;
        }
        
        // 2. Process the event
        usageService.processEvent(event);
        
        // 3. Mark as processed
        markProcessed(event.getEventId());
        
        // 4. Acknowledge ONLY after successful processing
        ack.acknowledge();
        
    } catch (Exception e) {
        // Don't acknowledge - message will be redelivered
        log.error("Failed to process event", e);
        throw e;
    }
}
```

**Delivery Guarantees**:

| Guarantee | Configuration | Trade-off |
|-----------|--------------|-----------|
| At-most-once | Auto-commit, no retries | May lose messages |
| At-least-once | Manual ack, retries | May have duplicates |
| Exactly-once | Idempotent producer + consumer dedup | Highest reliability |

This system uses **at-least-once delivery with application-level deduplication** for exactly-once semantics.

---

### 5. Flyway (Database Migrations)

**Role**: Version control for database schema changes.

**How It Works**:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         FLYWAY MIGRATION PROCESS                             │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  1. Application Starts                                                      │
│                    │                                                        │
│                    ▼                                                        │
│  2. Flyway Scans: src/main/resources/db/migration/                         │
│     ┌─────────────────────────────────────────┐                            │
│     │ V1__initial_schema.sql                  │                            │
│     │ V2__add_audit_logs.sql                  │                            │
│     │ V3__add_indexes.sql                     │                            │
│     └─────────────────────────────────────────┘                            │
│                    │                                                        │
│                    ▼                                                        │
│  3. Check flyway_schema_history table                                       │
│     ┌────────────────────────────────────────────────────────┐             │
│     │ version │ description      │ installed_on │ success   │             │
│     │ 1       │ initial schema   │ 2026-01-18   │ true      │             │
│     │ 2       │ add audit logs   │ 2026-01-18   │ true      │             │
│     └────────────────────────────────────────────────────────┘             │
│                    │                                                        │
│                    ▼                                                        │
│  4. Apply only NEW migrations (V3 in this case)                            │
│                    │                                                        │
│                    ▼                                                        │
│  5. Update flyway_schema_history                                           │
│                    │                                                        │
│                    ▼                                                        │
│  6. Application continues startup                                          │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

**Naming Convention**:
```
V{version}__{description}.sql
  │             │
  │             └── Human readable, underscores become spaces
  │
  └── Version number (integer or semver-like: 1, 2, 1.1, 2.0.1)

Examples:
- V1__initial_schema.sql
- V2__add_customer_metadata.sql
- V3__create_audit_table.sql
```

---

### 6. Spring Security (Authentication & Authorization)

**Role**: Protect API endpoints, validate API keys, manage access control.

**Security Flow**:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         SECURITY FILTER CHAIN                                │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  HTTP Request                                                               │
│       │                                                                     │
│       ▼                                                                     │
│  ┌─────────────────────────────────────────┐                               │
│  │ 1. DisableEncodeUrlFilter               │  Prevent session in URL       │
│  └─────────────────────────────────────────┘                               │
│       │                                                                     │
│       ▼                                                                     │
│  ┌─────────────────────────────────────────┐                               │
│  │ 2. SecurityContextHolderFilter          │  Initialize security context  │
│  └─────────────────────────────────────────┘                               │
│       │                                                                     │
│       ▼                                                                     │
│  ┌─────────────────────────────────────────┐                               │
│  │ 3. CorsFilter                           │  Handle CORS preflight        │
│  └─────────────────────────────────────────┘                               │
│       │                                                                     │
│       ▼                                                                     │
│  ┌─────────────────────────────────────────┐                               │
│  │ 4. API Key Authentication Filter        │  Validate X-API-Key header    │
│  │    (Custom - ApiKeyAuthFilter)          │                               │
│  └─────────────────────────────────────────┘                               │
│       │                                                                     │
│       ▼                                                                     │
│  ┌─────────────────────────────────────────┐                               │
│  │ 5. AuthorizationFilter                  │  Check permissions            │
│  └─────────────────────────────────────────┘                               │
│       │                                                                     │
│       ▼                                                                     │
│  Controller (Request processed)                                             │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

**API Key Authentication**:

```java
// How API keys are validated
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {
    
    @Override
    protected void doFilterInternal(HttpServletRequest request, 
                                    HttpServletResponse response, 
                                    FilterChain filterChain) {
        
        // 1. Extract API key from header
        String apiKey = request.getHeader("X-API-Key");
        
        if (apiKey != null) {
            // 2. Hash the key (we store hashes, not plain keys)
            String keyHash = hashApiKey(apiKey);
            
            // 3. Look up in database
            ApiKey key = apiKeyRepository.findByKeyHash(keyHash);
            
            if (key != null && key.isValid()) {
                // 4. Create authentication token
                Authentication auth = new ApiKeyAuthentication(key);
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }
        
        filterChain.doFilter(request, response);
    }
}
```

**API Key Storage Security**:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    API KEY SECURITY MODEL                                    │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  1. Key Generation                                                          │
│     ┌───────────────────────────────────────────────────┐                  │
│     │ Raw Key: bm_a1b2c3d4e5f6g7h8i9j0k1l2m3n4o5p6q7r8 │                  │
│     └───────────────────────────────────────────────────┘                  │
│                         │                                                   │
│                         ▼                                                   │
│  2. Hash for Storage (SHA-256)                                             │
│     ┌───────────────────────────────────────────────────┐                  │
│     │ Hash: 8f14e45fceea167a5a36dedd4bea2543...        │                  │
│     └───────────────────────────────────────────────────┘                  │
│                         │                                                   │
│                         ▼                                                   │
│  3. Store in Database                                                       │
│     ┌────────────────────────────────────────────────────────────────┐     │
│     │ api_keys table:                                                │     │
│     │   id: uuid                                                     │     │
│     │   key_hash: "8f14e45fceea167a5a36dedd4bea2543..."             │     │
│     │   key_prefix: "bm_a1b2c3" (for identification)                │     │
│     │   customer_id: uuid                                            │     │
│     └────────────────────────────────────────────────────────────────┘     │
│                                                                             │
│  4. Validation Flow                                                         │
│     Request Key ──▶ Hash ──▶ Compare with stored hash ──▶ Match? ✓/✗      │
│                                                                             │
│  Note: Raw key is ONLY shown once at creation, never stored or logged      │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

### 7. Spring Data JPA & Hibernate (ORM)

**Role**: Object-Relational Mapping - translates between Java objects and database tables.

**How It Works**:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         JPA/HIBERNATE FLOW                                   │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Java Object (Entity)                                                       │
│  ┌───────────────────────────────────────────────────────┐                 │
│  │ @Entity                                               │                 │
│  │ @Table(name = "customers")                            │                 │
│  │ public class Customer {                               │                 │
│  │     @Id                                               │                 │
│  │     private UUID id;                                  │                 │
│  │                                                       │                 │
│  │     @Column(nullable = false)                         │                 │
│  │     private String email;                             │                 │
│  │                                                       │                 │
│  │     @ManyToOne(fetch = FetchType.LAZY)               │                 │
│  │     @JoinColumn(name = "plan_id")                    │                 │
│  │     private Plan plan;                                │                 │
│  │ }                                                     │                 │
│  └───────────────────────────────────────────────────────┘                 │
│                              │                                              │
│                              ▼                                              │
│  Hibernate (ORM Engine)                                                     │
│  ┌───────────────────────────────────────────────────────┐                 │
│  │ - Maps @Entity to table                               │                 │
│  │ - Maps @Column to columns                             │                 │
│  │ - Manages relationships (@ManyToOne, @OneToMany)      │                 │
│  │ - Generates SQL queries                               │                 │
│  │ - Handles transactions                                │                 │
│  │ - Caches entities (1st level cache)                   │                 │
│  └───────────────────────────────────────────────────────┘                 │
│                              │                                              │
│                              ▼                                              │
│  Generated SQL                                                              │
│  ┌───────────────────────────────────────────────────────┐                 │
│  │ SELECT c.id, c.email, c.plan_id                       │                 │
│  │ FROM customers c                                      │                 │
│  │ WHERE c.id = ?                                        │                 │
│  └───────────────────────────────────────────────────────┘                 │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

**Repository Pattern**:

```java
// Spring Data JPA automatically generates implementations
public interface CustomerRepository extends JpaRepository<Customer, UUID> {
    
    // Method name → SQL query (convention over configuration)
    Optional<Customer> findByEmail(String email);
    // → SELECT * FROM customers WHERE email = ?
    
    List<Customer> findByStatus(CustomerStatus status);
    // → SELECT * FROM customers WHERE status = ?
    
    // Custom JPQL for complex queries
    @Query("SELECT c FROM Customer c JOIN FETCH c.plan WHERE c.id = :id")
    Optional<Customer> findByIdWithPlan(@Param("id") UUID id);
}
```

**Batch Processing Configuration**:

```yaml
spring:
  jpa:
    properties:
      hibernate:
        jdbc:
          batch_size: 50        # Batch 50 inserts into single statement
        order_inserts: true     # Group inserts by entity type
        order_updates: true     # Group updates by entity type
```

This transforms:
```sql
-- Without batching (50 round trips)
INSERT INTO usage_events VALUES (...);
INSERT INTO usage_events VALUES (...);
...

-- With batching (1 round trip)
INSERT INTO usage_events VALUES (...), (...), (...), ...;
```

---

## Component Architecture

### Service Layer Components

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         SERVICE COMPONENTS                                   │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  ┌─────────────────┐                                                       │
│  │ CustomerService │ ─── Manages customer lifecycle                        │
│  │                 │     - Create/update customers                         │
│  │                 │     - Plan changes                                    │
│  │                 │     - Account status management                       │
│  └─────────────────┘                                                       │
│           │                                                                 │
│           ▼                                                                 │
│  ┌─────────────────┐                                                       │
│  │  ApiKeyService  │ ─── API key management                                │
│  │                 │     - Generate secure keys                            │
│  │                 │     - Validate and authenticate                       │
│  │                 │     - Rotate/revoke keys                              │
│  └─────────────────┘                                                       │
│           │                                                                 │
│           ▼                                                                 │
│  ┌─────────────────┐                                                       │
│  │  UsageService   │ ─── Usage event handling                              │
│  │                 │     - Ingest events (sync/async)                      │
│  │                 │     - Query usage history                             │
│  │                 │     - Aggregate data                                  │
│  └─────────────────┘                                                       │
│           │                                                                 │
│           ▼                                                                 │
│  ┌─────────────────┐                                                       │
│  │  QuotaService   │ ─── Real-time quota management                        │
│  │                 │     - Check/enforce limits                            │
│  │                 │     - Redis counter operations                        │
│  │                 │     - Soft/hard limit warnings                        │
│  └─────────────────┘                                                       │
│           │                                                                 │
│           ▼                                                                 │
│  ┌─────────────────┐                                                       │
│  │ BillingService  │ ─── Invoice generation                                │
│  │                 │     - Calculate charges                               │
│  │                 │     - Generate invoices                               │
│  │                 │     - Handle payments                                 │
│  └─────────────────┘                                                       │
│           │                                                                 │
│           ▼                                                                 │
│  ┌─────────────────┐                                                       │
│  │AnalyticsService │ ─── Reporting & insights                              │
│  │                 │     - Usage trends                                    │
│  │                 │     - Revenue reports                                 │
│  │                 │     - Top customers                                   │
│  └─────────────────┘                                                       │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## Data Flow Patterns

### Usage Ingestion Flow (Complete)

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    COMPLETE USAGE INGESTION FLOW                             │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  1. API Call Received                                                       │
│     POST /api/v1/usage                                                      │
│     ┌─────────────────────────────────────────────┐                        │
│     │ { "apiKey": "bm_...", "endpoint": "/v1/..." │                        │
│     │   "units": 1, "eventId": "uuid" }           │                        │
│     └─────────────────────────────────────────────┘                        │
│                         │                                                   │
│                         ▼                                                   │
│  2. API Key Validation                                                      │
│     ┌─────────────────────────────────────────────┐                        │
│     │ ApiKeyService.validateKey()                 │                        │
│     │ - Hash incoming key                         │                        │
│     │ - Lookup in DB                              │                        │
│     │ - Check: active? expired? customer active?  │                        │
│     └─────────────────────────────────────────────┘                        │
│                         │                                                   │
│                         ▼                                                   │
│  3. Quota Pre-Check (Optional, for sync endpoint)                          │
│     ┌─────────────────────────────────────────────┐                        │
│     │ QuotaService.checkQuota()                   │                        │
│     │ - GET quota:customer:period from Redis      │                        │
│     │ - Compare with plan limit                   │                        │
│     │ - Return: OK / WARNING / EXCEEDED           │                        │
│     └─────────────────────────────────────────────┘                        │
│                         │                                                   │
│              ┌──────────┴──────────┐                                       │
│              ▼                     ▼                                        │
│  4a. Async Path               4b. Sync Path                                │
│  ┌─────────────────┐         ┌─────────────────┐                          │
│  │ Send to Kafka   │         │ Direct to DB    │                          │
│  │ (non-blocking)  │         │ (blocking)      │                          │
│  └─────────────────┘         └─────────────────┘                          │
│              │                     │                                        │
│              ▼                     │                                        │
│  5. Kafka Consumer                 │                                        │
│  ┌─────────────────────────────────┼───────────────┐                       │
│  │ UsageEventConsumer.consume()    │               │                       │
│  │ - Deserialize message           ▼               │                       │
│  │ - Dedup check (event_id)  ┌──────────────┐     │                       │
│  │ - Validate API key        │              │     │                       │
│  └──────────────────────────▶│  PostgreSQL  │◀────┘                       │
│                              │(usage_events)│                              │
│                              └──────────────┘                              │
│                                    │                                        │
│                                    ▼                                        │
│  6. Redis Counter Update                                                    │
│  ┌─────────────────────────────────────────────┐                           │
│  │ QuotaService.incrementUsage()               │                           │
│  │ INCRBY quota:customer:period {units}        │                           │
│  └─────────────────────────────────────────────┘                           │
│                                    │                                        │
│                                    ▼                                        │
│  7. Response                                                                │
│  ┌─────────────────────────────────────────────┐                           │
│  │ { "success": true, "quotaStatus": "OK" }    │                           │
│  └─────────────────────────────────────────────┘                           │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### Billing Cycle Flow

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         MONTHLY BILLING CYCLE                                │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Day 1 of Month (2:00 AM) - BillingJob.closePreviousMonthBilling()         │
│                                                                             │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ 1. ACQUIRE DISTRIBUTED LOCK                                         │   │
│  │    RedissonClient.getLock("billing:close:2026-01")                  │   │
│  │    (Ensures only one instance processes billing)                    │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ 2. AGGREGATE UNPROCESSED EVENTS                                     │   │
│  │    SELECT SUM(units), customer_id                                   │   │
│  │    FROM usage_events                                                │   │
│  │    WHERE processed = false AND timestamp < end_of_month            │   │
│  │    GROUP BY customer_id                                             │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ 3. UPDATE/CREATE MONTHLY_USAGE RECORDS                              │   │
│  │    ┌────────────────────────────────────────────────────────────┐  │   │
│  │    │ customer_id │ period  │ total_units │ quota_limit │ status │  │   │
│  │    │ cust-123    │ 2026-01 │ 45,000      │ 100,000     │ CLOSED │  │   │
│  │    │ cust-456    │ 2026-01 │ 150,000     │ 100,000     │ CLOSED │  │   │
│  │    └────────────────────────────────────────────────────────────┘  │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ 4. GENERATE INVOICES                                                │   │
│  │                                                                     │   │
│  │    For each customer:                                               │   │
│  │    ┌─────────────────────────────────────────────────────────────┐ │   │
│  │    │ Base Amount = plan.base_price                     = $49.00  │ │   │
│  │    │                                                             │ │   │
│  │    │ Overage Calculation:                                        │ │   │
│  │    │   used_units = 150,000                                      │ │   │
│  │    │   quota = 100,000                                           │ │   │
│  │    │   overage_units = 150,000 - 100,000 = 50,000               │ │   │
│  │    │   overage_cost = 50,000 × $0.001 = $50.00                  │ │   │
│  │    │                                                             │ │   │
│  │    │ Total Amount = $49.00 + $50.00 = $99.00                    │ │   │
│  │    └─────────────────────────────────────────────────────────────┘ │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ 5. CREATE INVOICE RECORDS                                           │   │
│  │    ┌────────────────────────────────────────────────────────────┐  │   │
│  │    │ invoices:                                                   │  │   │
│  │    │   id, customer_id, period, subtotal, tax, total, status    │  │   │
│  │    │                                                             │  │   │
│  │    │ invoice_line_items:                                         │  │   │
│  │    │   invoice_id, description, quantity, unit_price, amount    │  │   │
│  │    │   - "Pro Plan - January 2026", 1, $49.00, $49.00           │  │   │
│  │    │   - "Overage: 50,000 units", 50000, $0.001, $50.00        │  │   │
│  │    └────────────────────────────────────────────────────────────┘  │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ 6. RESET REDIS COUNTERS FOR NEW MONTH                               │   │
│  │    DELETE quota:*:2026-01                                           │   │
│  │    (Old counters expire via TTL anyway)                             │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ 7. RELEASE LOCK                                                     │   │
│  │    lock.unlock()                                                    │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## Caching Strategy

### Multi-Level Caching

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         CACHING LAYERS                                       │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Level 1: JVM Heap (Hibernate L1 Cache)                                     │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ - Per-session entity cache                                          │   │
│  │ - Automatic, no configuration needed                                │   │
│  │ - Cleared when session/transaction ends                             │   │
│  │ - Prevents duplicate DB reads within same request                   │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  Level 2: Redis (Distributed Cache)                                         │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ Cache Type        │ Key Pattern           │ TTL    │ Use Case       │   │
│  │ ─────────────────│──────────────────────│───────│───────────────  │   │
│  │ Quota Counters    │ quota:{cust}:{period} │ 31d    │ Real-time      │   │
│  │ Customer Data     │ customer:{id}         │ 1h     │ Frequent reads │   │
│  │ Plan Data         │ plan:{id}             │ 24h    │ Rarely changes │   │
│  │ API Key Lookup    │ apikey:{hash}         │ 1h     │ Every request  │   │
│  │ Event Dedup       │ event:{id}            │ 7d     │ Idempotency    │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  Level 3: PostgreSQL (Source of Truth)                                      │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │ - Authoritative data store                                          │   │
│  │ - Read on cache miss                                                │   │
│  │ - Write-through for mutations                                       │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### Cache Invalidation Strategies

```java
// Write-through: Update cache on write
@Transactional
public Customer updateCustomer(UUID id, CustomerUpdateRequest request) {
    Customer customer = repository.findById(id).orElseThrow();
    customer.setName(request.getName());
    Customer saved = repository.save(customer);
    
    // Invalidate cache
    redisTemplate.delete("customer:" + id);
    
    return saved;
}

// TTL-based: Let cache expire naturally
// Good for: Plan data, analytics results
@Cacheable(value = "plans", key = "#id", unless = "#result == null")
public Plan getPlanById(UUID id) {
    return planRepository.findById(id).orElse(null);
}
```

---

## Monitoring & Observability

### Prometheus Metrics

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         METRICS COLLECTION                                   │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Application Metrics (via Micrometer)                                       │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                                                                     │   │
│  │  Counter Metrics:                                                   │   │
│  │  - usage_events_total{status="success|failure"}                    │   │
│  │  - api_key_validations_total{result="valid|invalid|expired"}       │   │
│  │  - quota_checks_total{status="ok|warning|exceeded"}                │   │
│  │  - invoices_generated_total{plan="free|pro|enterprise"}            │   │
│  │                                                                     │   │
│  │  Gauge Metrics:                                                     │   │
│  │  - active_customers_count                                          │   │
│  │  - redis_connections_active                                        │   │
│  │  - kafka_consumer_lag                                              │   │
│  │                                                                     │   │
│  │  Histogram Metrics:                                                 │   │
│  │  - http_request_duration_seconds{uri="/api/v1/usage"}              │   │
│  │  - usage_event_processing_duration_seconds                         │   │
│  │  - database_query_duration_seconds{query="findByKeyHash"}          │   │
│  │                                                                     │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  Prometheus Scraping                                                        │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │  GET /api/v1/actuator/prometheus                                    │   │
│  │  Every 15 seconds                                                   │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  Grafana Dashboards                                                         │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │  - Request rate and latency                                         │   │
│  │  - Error rates by endpoint                                          │   │
│  │  - Quota status distribution                                        │   │
│  │  - Kafka consumer lag                                               │   │
│  │  - Database connection pool                                         │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### Health Checks

```yaml
# Actuator exposes health endpoints
management:
  endpoint:
    health:
      show-details: when_authorized
      probes:
        enabled: true  # Kubernetes liveness/readiness

# Health indicators check:
# - Database connectivity (DataSourceHealthIndicator)
# - Redis connectivity (RedisHealthIndicator)  
# - Kafka connectivity (KafkaHealthIndicator)
# - Disk space (DiskSpaceHealthIndicator)
```

---

## Scalability Considerations

### Horizontal Scaling

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    HORIZONTAL SCALING ARCHITECTURE                           │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Load Balancer (Nginx / AWS ALB)                                           │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                         Round Robin                                  │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│         │              │              │              │                      │
│         ▼              ▼              ▼              ▼                      │
│  ┌───────────┐  ┌───────────┐  ┌───────────┐  ┌───────────┐               │
│  │   App 1   │  │   App 2   │  │   App 3   │  │   App N   │               │
│  │ (Stateless│  │ (Stateless│  │ (Stateless│  │ (Stateless│               │
│  │  Instance)│  │  Instance)│  │  Instance)│  │  Instance)│               │
│  └───────────┘  └───────────┘  └───────────┘  └───────────┘               │
│         │              │              │              │                      │
│         └──────────────┴──────────────┴──────────────┘                      │
│                              │                                              │
│         ┌────────────────────┼────────────────────┐                        │
│         ▼                    ▼                    ▼                         │
│  ┌─────────────┐      ┌─────────────┐      ┌─────────────┐                 │
│  │  PostgreSQL │      │    Redis    │      │    Kafka    │                 │
│  │  (Primary + │      │  (Cluster)  │      │  (Cluster)  │                 │
│  │   Replicas) │      │             │      │             │                 │
│  └─────────────┘      └─────────────┘      └─────────────┘                 │
│                                                                             │
│  Why Stateless Works:                                                       │
│  - No session state in app servers                                         │
│  - All state in external stores (Redis, PostgreSQL)                        │
│  - Any instance can handle any request                                     │
│  - Distributed locks prevent job duplication                               │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### Kafka Consumer Scaling

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    KAFKA CONSUMER SCALING                                    │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Topic: usage-events (6 partitions)                                         │
│  ┌─────┐ ┌─────┐ ┌─────┐ ┌─────┐ ┌─────┐ ┌─────┐                          │
│  │ P0  │ │ P1  │ │ P2  │ │ P3  │ │ P4  │ │ P5  │                          │
│  └──┬──┘ └──┬──┘ └──┬──┘ └──┬──┘ └──┬──┘ └──┬──┘                          │
│     │       │       │       │       │       │                              │
│     └───┬───┴───┬───┴───┬───┴───┬───┴───┬───┘                              │
│         │       │       │       │       │                                   │
│         ▼       ▼       ▼       ▼       ▼                                   │
│  ┌───────────────────────────────────────────┐                             │
│  │          Consumer Group: billing-metering │                             │
│  │                                           │                             │
│  │  ┌──────────┐  ┌──────────┐  ┌──────────┐│                             │
│  │  │Consumer 1│  │Consumer 2│  │Consumer 3││                             │
│  │  │ P0, P1   │  │ P2, P3   │  │ P4, P5   ││                             │
│  │  └──────────┘  └──────────┘  └──────────┘│                             │
│  └───────────────────────────────────────────┘                             │
│                                                                             │
│  Scaling Rule: consumers ≤ partitions                                       │
│  - 3 consumers, 6 partitions = 2 partitions each                           │
│  - 6 consumers, 6 partitions = 1 partition each (max parallelism)          │
│  - 9 consumers, 6 partitions = 3 consumers idle (over-provisioned)         │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### Database Read Scaling

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    READ REPLICA PATTERN                                      │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Write Operations                    Read Operations                        │
│  (INSERT, UPDATE, DELETE)            (SELECT)                               │
│         │                                   │                               │
│         ▼                                   ▼                               │
│  ┌─────────────┐                   ┌───────────────┐                       │
│  │   Primary   │──── Replication ──▶│   Replica 1   │                       │
│  │  (Master)   │        │          └───────────────┘                       │
│  └─────────────┘        │                                                   │
│                         │          ┌───────────────┐                       │
│                         └─────────▶│   Replica 2   │                       │
│                                    └───────────────┘                       │
│                                                                             │
│  Use Cases:                                                                 │
│  - Analytics queries → Replica (heavy, doesn't block writes)               │
│  - Usage queries → Replica (read-heavy)                                    │
│  - Invoice generation → Primary (needs consistency)                        │
│  - Event insertion → Primary (writes)                                      │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## Error Handling & Resilience

### Circuit Breaker Pattern

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    CIRCUIT BREAKER STATES                                    │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  ┌─────────────────┐                                                       │
│  │     CLOSED      │◀─────────── Success ───────────┐                      │
│  │  (Normal flow)  │                                │                      │
│  └────────┬────────┘                                │                      │
│           │                                         │                      │
│           │ Failures > Threshold                    │                      │
│           ▼                                         │                      │
│  ┌─────────────────┐                       ┌────────┴────────┐             │
│  │      OPEN       │───── Timeout ────────▶│   HALF-OPEN     │             │
│  │ (Fail fast)     │                       │ (Test request)  │             │
│  └─────────────────┘                       └─────────────────┘             │
│           ▲                                         │                      │
│           │                                         │                      │
│           └──────────── Failure ───────────────────┘                      │
│                                                                             │
│  Implementation Example:                                                    │
│  - Redis unavailable → Circuit opens                                       │
│  - Fall back to database for quota check                                   │
│  - Periodically test Redis connection                                      │
│  - Resume normal operation when Redis recovers                             │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### Retry Strategy

```java
// Exponential backoff with jitter
@Retryable(
    value = {TransientDataAccessException.class},
    maxAttempts = 3,
    backoff = @Backoff(delay = 100, multiplier = 2, maxDelay = 1000)
)
public void processUsageEvent(UsageEventRequest event) {
    // Attempt 1: immediate
    // Attempt 2: wait 100ms
    // Attempt 3: wait 200ms
    // Give up after 3 attempts
}
```

---

## Summary

This API Usage Billing & Metering Service leverages a modern microservices architecture with:

| Component | Purpose | Key Benefit |
|-----------|---------|-------------|
| **Spring Boot** | Application framework | Rapid development, auto-configuration |
| **PostgreSQL** | Persistent storage | ACID compliance, data integrity |
| **Redis** | Hot data & counters | Sub-millisecond quota checks |
| **Kafka** | Event streaming | High throughput, decoupled processing |
| **Flyway** | Schema management | Version-controlled database changes |
| **Spring Security** | Authentication | Secure API key validation |
| **Prometheus/Grafana** | Monitoring | Real-time observability |
| **Docker** | Containerization | Consistent deployments |

The three-path architecture (Hot/Warm/Cold) ensures optimal performance for different use cases while maintaining data consistency and accuracy for billing purposes.
