# API Usage Billing & Metering Service - Integration Guide

## Table of Contents

1. [Overview](#overview)
2. [Architecture Patterns](#architecture-patterns)
3. [Quick Start](#quick-start)
4. [Detailed Integration Steps](#detailed-integration-steps)
5. [Integration by Technology](#integration-by-technology)
6. [Advanced Patterns](#advanced-patterns)
7. [Error Handling](#error-handling)
8. [Testing Your Integration](#testing-your-integration)
9. [Production Checklist](#production-checklist)
10. [Troubleshooting](#troubleshooting)

---

## Overview

### What This Service Does

The API Usage Billing & Metering Service is a **backend system that tracks, meters, and bills API usage**. It does NOT host your APIs - instead, your APIs **report their usage** to this service.

### Integration Concept

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                                                                             │
│   YOUR CUSTOMER                                                             │
│        │                                                                    │
│        │ API Request (with API Key)                                         │
│        ▼                                                                    │
│   ┌─────────────────────────────────────────────────────────────────────┐  │
│   │                         YOUR API                                     │  │
│   │                                                                      │  │
│   │   1. Receive request with X-API-Key header                          │  │
│   │   2. (Optional) Pre-check quota with Billing Service                │  │
│   │   3. Process the actual API request                                 │  │
│   │   4. Report usage to Billing Service                                │  │
│   │   5. Return response to customer                                    │  │
│   │                                                                      │  │
│   └──────────────────────────────┬──────────────────────────────────────┘  │
│                                  │                                          │
│                                  │ Report Usage                             │
│                                  ▼                                          │
│   ┌─────────────────────────────────────────────────────────────────────┐  │
│   │              BILLING & METERING SERVICE (This Project)               │  │
│   │                                                                      │  │
│   │   • Validates API keys                                              │  │
│   │   • Tracks usage in real-time (Redis)                               │  │
│   │   • Enforces quotas                                                 │  │
│   │   • Stores usage events (PostgreSQL)                                │  │
│   │   • Generates invoices                                              │  │
│   │                                                                      │  │
│   └─────────────────────────────────────────────────────────────────────┘  │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### Key Endpoints You'll Use

| Endpoint | Method | Purpose |
|----------|--------|---------|
| `/api/v1/usage` | POST | Report usage events (async via Kafka) |
| `/api/v1/usage/sync` | POST | Report usage events (synchronous) |
| `/api/v1/quota/status/{customerId}` | GET | Check customer's quota status |
| `/api/v1/quota/check` | POST | Pre-flight quota check before processing |

---

## Architecture Patterns

### Pattern 1: Fire-and-Forget (Recommended for High Throughput)

Best for: High-volume APIs where billing latency shouldn't affect response time.

```
Customer Request ──▶ Your API ──▶ Process ──▶ Response
                         │
                         └──▶ POST /usage (async, non-blocking)
                              └──▶ Kafka ──▶ Processing
```

**Pros:**
- Zero latency impact on your API
- Handles billing service downtime gracefully
- Scales independently

**Cons:**
- No immediate quota enforcement
- Usage reported after the fact

---

### Pattern 2: Pre-Check Quota (Recommended for Strict Limits)

Best for: APIs where you must enforce hard limits before processing.

```
Customer Request ──▶ Your API ──▶ Check Quota ──▶ Process ──▶ Response
                                      │               │
                                      │               └──▶ POST /usage
                                      │
                                      └──▶ If exceeded: 429 Too Many Requests
```

**Pros:**
- Strict quota enforcement
- Prevents overage abuse

**Cons:**
- Adds latency (~1-5ms for Redis check)
- Requires billing service availability

---

### Pattern 3: Hybrid (Best of Both Worlds)

Best for: Production systems that need both speed and control.

```
                                    ┌─── Cache quota status locally (TTL: 1min)
                                    │
Customer Request ──▶ Your API ──▶ Check Local Cache
                         │              │
                         │              ├─── If OK: Process ──▶ Response
                         │              │                          │
                         │              │                          └──▶ POST /usage
                         │              │
                         │              └─── If near limit: Check Billing Service
                         │                        │
                         │                        └─── If exceeded: 429
                         │
                         └──▶ Periodic: Sync quota status from Billing Service
```

---

## Quick Start

### Step 1: Start the Billing Service

```bash
# Start infrastructure
docker-compose -f docker-compose.dev.yml up -d

# Start the application
mvn spring-boot:run
```

### Step 2: Create a Customer

```bash
curl -X POST http://localhost:8080/api/v1/customers \
  -H "Content-Type: application/json" \
  -d '{
    "email": "developer@acme.com",
    "name": "Acme Corp",
    "companyName": "Acme Corporation",
    "planId": null
  }'
```

**Response:**
```json
{
  "success": true,
  "data": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "email": "developer@acme.com",
    "name": "Acme Corp",
    "companyName": "Acme Corporation",
    "status": "ACTIVE",
    "plan": {
      "id": "...",
      "name": "Free",
      "monthlyQuota": 1000
    }
  }
}
```

### Step 3: Generate an API Key

```bash
curl -X POST http://localhost:8080/api/v1/api-keys \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "550e8400-e29b-41d4-a716-446655440000",
    "name": "Production Key"
  }'
```

**Response:**
```json
{
  "success": true,
  "data": {
    "id": "key-uuid-here",
    "apiKey": "bm_k7x9m2p4q8r1s5t3u6v0w2y4z7a9b1c3d5e7f8",
    "keyPrefix": "bm_k7x9m2",
    "name": "Production Key",
    "message": "Store this API key securely. It will not be shown again."
  }
}
```

> ⚠️ **Important**: Save the `apiKey` value! It's only shown once.

### Step 4: Report Usage from Your API

```bash
curl -X POST http://localhost:8080/api/v1/usage \
  -H "Content-Type: application/json" \
  -d '{
    "apiKey": "bm_k7x9m2p4q8r1s5t3u6v0w2y4z7a9b1c3d5e7f8",
    "endpoint": "/v1/search",
    "units": 1,
    "timestamp": "2026-01-18T10:30:00Z",
    "eventId": "req-12345-unique-id"
  }'
```

### Step 5: Check Quota Status

```bash
curl http://localhost:8080/api/v1/quota/status/550e8400-e29b-41d4-a716-446655440000
```

**Response:**
```json
{
  "success": true,
  "data": {
    "customerId": "550e8400-e29b-41d4-a716-446655440000",
    "billingPeriod": "2026-01",
    "usedUnits": 1,
    "quotaLimit": 1000,
    "remainingUnits": 999,
    "usagePercentage": 0.1,
    "softLimitReached": false,
    "hardLimitReached": false,
    "status": "OK",
    "planName": "Free"
  }
}
```

---

## Detailed Integration Steps

### Step-by-Step Integration Checklist

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         INTEGRATION CHECKLIST                                │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  □ 1. SETUP PHASE                                                          │
│     □ Deploy Billing Service                                               │
│     □ Configure network access from your APIs                              │
│     □ Set up monitoring/alerting                                           │
│                                                                             │
│  □ 2. CUSTOMER ONBOARDING FLOW                                             │
│     □ Create customer via API or admin UI                                  │
│     □ Assign appropriate pricing plan                                      │
│     □ Generate API key(s)                                                  │
│     □ Securely deliver API key to customer                                 │
│                                                                             │
│  □ 3. API INTEGRATION                                                      │
│     □ Add X-API-Key header extraction                                      │
│     □ Implement usage reporting (async recommended)                        │
│     □ Add quota pre-check (optional)                                       │
│     □ Handle billing service errors gracefully                             │
│                                                                             │
│  □ 4. TESTING                                                              │
│     □ Test happy path (usage reported correctly)                           │
│     □ Test quota limits (soft and hard)                                    │
│     □ Test error scenarios (invalid key, service down)                     │
│     □ Load test integration                                                │
│                                                                             │
│  □ 5. MONITORING                                                           │
│     □ Set up alerts for quota approaching limits                           │
│     □ Monitor billing service health                                       │
│     □ Track usage reporting success rate                                   │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## Integration by Technology

### Node.js / Express

#### Installation

```bash
npm install axios uuid
```

#### Complete Integration Module

```javascript
// billing/billingClient.js
const axios = require('axios');
const { v4: uuidv4 } = require('uuid');

class BillingClient {
    constructor(options = {}) {
        this.baseUrl = options.baseUrl || 'http://localhost:8080/api/v1';
        this.timeout = options.timeout || 5000;
        this.retries = options.retries || 3;
        
        this.client = axios.create({
            baseURL: this.baseUrl,
            timeout: this.timeout,
            headers: {
                'Content-Type': 'application/json'
            }
        });
    }

    /**
     * Report API usage (async - recommended)
     */
    async reportUsage(apiKey, endpoint, units = 1, metadata = {}) {
        const payload = {
            apiKey,
            endpoint,
            units,
            timestamp: new Date().toISOString(),
            eventId: metadata.eventId || uuidv4(),
            metadata: metadata.extra || {}
        };

        try {
            const response = await this.client.post('/usage', payload);
            return { success: true, data: response.data };
        } catch (error) {
            console.error('Failed to report usage:', error.message);
            return { success: false, error: error.message };
        }
    }

    /**
     * Report API usage (sync - for strict tracking)
     */
    async reportUsageSync(apiKey, endpoint, units = 1, metadata = {}) {
        const payload = {
            apiKey,
            endpoint,
            units,
            timestamp: new Date().toISOString(),
            eventId: metadata.eventId || uuidv4()
        };

        const response = await this.client.post('/usage/sync', payload);
        return response.data;
    }

    /**
     * Check quota status before processing
     */
    async checkQuota(customerId) {
        try {
            const response = await this.client.get(`/quota/status/${customerId}`);
            return response.data.data;
        } catch (error) {
            console.error('Failed to check quota:', error.message);
            // Fail open - allow request if billing service is down
            return { status: 'UNKNOWN', hardLimitReached: false };
        }
    }

    /**
     * Validate API key and get customer info
     */
    async validateApiKey(apiKey) {
        try {
            // Hash the key client-side if needed, or let server handle it
            const response = await this.client.post('/api-keys/validate', { apiKey });
            return response.data;
        } catch (error) {
            if (error.response?.status === 401) {
                return { valid: false, reason: 'Invalid API key' };
            }
            throw error;
        }
    }
}

module.exports = BillingClient;
```

#### Express Middleware

```javascript
// middleware/usageTracking.js
const BillingClient = require('../billing/billingClient');

const billingClient = new BillingClient({
    baseUrl: process.env.BILLING_SERVICE_URL || 'http://localhost:8080/api/v1'
});

/**
 * Middleware to track API usage
 * Extracts API key from header and reports usage after response
 */
function usageTrackingMiddleware(options = {}) {
    const {
        apiKeyHeader = 'X-API-Key',
        excludePaths = ['/health', '/metrics'],
        calculateUnits = () => 1,  // Override to customize unit calculation
        shouldTrack = (req, res) => res.statusCode >= 200 && res.statusCode < 300
    } = options;

    return (req, res, next) => {
        // Skip excluded paths
        if (excludePaths.some(path => req.path.startsWith(path))) {
            return next();
        }

        const apiKey = req.headers[apiKeyHeader.toLowerCase()];
        
        if (!apiKey) {
            return next();  // No API key, skip tracking (or return 401)
        }

        // Store start time for duration tracking
        const startTime = Date.now();

        // Hook into response finish
        res.on('finish', async () => {
            if (shouldTrack(req, res)) {
                const duration = Date.now() - startTime;
                const units = calculateUnits(req, res, duration);

                // Fire and forget - don't await
                billingClient.reportUsage(apiKey, req.path, units, {
                    eventId: req.headers['x-request-id'],
                    extra: {
                        method: req.method,
                        statusCode: res.statusCode,
                        duration
                    }
                }).catch(err => {
                    console.error('Usage reporting failed:', err);
                });
            }
        });

        next();
    };
}

/**
 * Middleware to enforce quota before processing
 */
function quotaEnforcementMiddleware(options = {}) {
    const {
        apiKeyHeader = 'X-API-Key',
        getCustomerId = async (apiKey) => {
            // You need to map API key to customer ID
            // Option 1: Cache this mapping
            // Option 2: Call billing service to validate and get customer
            const result = await billingClient.validateApiKey(apiKey);
            return result.customerId;
        }
    } = options;

    return async (req, res, next) => {
        const apiKey = req.headers[apiKeyHeader.toLowerCase()];

        if (!apiKey) {
            return res.status(401).json({ error: 'API key required' });
        }

        try {
            const customerId = await getCustomerId(apiKey);
            const quotaStatus = await billingClient.checkQuota(customerId);

            if (quotaStatus.hardLimitReached) {
                return res.status(429).json({
                    error: 'Quota exceeded',
                    quotaLimit: quotaStatus.quotaLimit,
                    usedUnits: quotaStatus.usedUnits,
                    resetDate: getNextMonthStart()
                });
            }

            // Attach quota info to request for later use
            req.quotaStatus = quotaStatus;
            req.customerId = customerId;

            // Add warning header if approaching limit
            if (quotaStatus.softLimitReached) {
                res.setHeader('X-Quota-Warning', 'Approaching quota limit');
                res.setHeader('X-Quota-Remaining', quotaStatus.remainingUnits);
            }

            next();
        } catch (error) {
            console.error('Quota check failed:', error);
            // Fail open - allow request but log the issue
            next();
        }
    };
}

function getNextMonthStart() {
    const now = new Date();
    return new Date(now.getFullYear(), now.getMonth() + 1, 1).toISOString();
}

module.exports = {
    usageTrackingMiddleware,
    quotaEnforcementMiddleware,
    billingClient
};
```

#### Usage in Express App

```javascript
// app.js
const express = require('express');
const { usageTrackingMiddleware, quotaEnforcementMiddleware } = require('./middleware/usageTracking');

const app = express();
app.use(express.json());

// Apply usage tracking to all routes
app.use(usageTrackingMiddleware({
    excludePaths: ['/health', '/docs'],
    calculateUnits: (req, res, duration) => {
        // Example: charge more for expensive operations
        if (req.path.includes('/generate')) return 10;
        if (req.path.includes('/search')) return 1;
        return 1;
    }
}));

// Apply quota enforcement only to specific routes
app.use('/api/v1/generate', quotaEnforcementMiddleware());

// Your API routes
app.get('/api/v1/search', (req, res) => {
    // Your search logic
    res.json({ results: [] });
});

app.post('/api/v1/generate', (req, res) => {
    // Quota already checked by middleware
    // Your generation logic
    res.json({ output: 'generated content' });
});

app.listen(3000, () => console.log('API running on port 3000'));
```

---

### Python / FastAPI

#### Installation

```bash
pip install httpx python-dotenv
```

#### Complete Integration Module

```python
# billing/client.py
import httpx
import uuid
from datetime import datetime
from typing import Optional, Dict, Any
import asyncio
import logging

logger = logging.getLogger(__name__)

class BillingClient:
    """Async client for the Billing & Metering Service"""
    
    def __init__(
        self,
        base_url: str = "http://localhost:8080/api/v1",
        timeout: float = 5.0,
        max_retries: int = 3
    ):
        self.base_url = base_url.rstrip('/')
        self.timeout = timeout
        self.max_retries = max_retries
        self._client: Optional[httpx.AsyncClient] = None
    
    async def _get_client(self) -> httpx.AsyncClient:
        if self._client is None or self._client.is_closed:
            self._client = httpx.AsyncClient(
                base_url=self.base_url,
                timeout=self.timeout,
                headers={"Content-Type": "application/json"}
            )
        return self._client
    
    async def close(self):
        if self._client:
            await self._client.aclose()
    
    async def report_usage(
        self,
        api_key: str,
        endpoint: str,
        units: int = 1,
        event_id: Optional[str] = None,
        metadata: Optional[Dict[str, Any]] = None
    ) -> Dict[str, Any]:
        """
        Report API usage asynchronously (fire-and-forget safe)
        """
        client = await self._get_client()
        
        payload = {
            "apiKey": api_key,
            "endpoint": endpoint,
            "units": units,
            "timestamp": datetime.utcnow().isoformat() + "Z",
            "eventId": event_id or str(uuid.uuid4()),
            "metadata": metadata or {}
        }
        
        for attempt in range(self.max_retries):
            try:
                response = await client.post("/usage", json=payload)
                response.raise_for_status()
                return {"success": True, "data": response.json()}
            except httpx.HTTPError as e:
                logger.warning(f"Usage report attempt {attempt + 1} failed: {e}")
                if attempt == self.max_retries - 1:
                    return {"success": False, "error": str(e)}
                await asyncio.sleep(0.1 * (attempt + 1))  # Exponential backoff
        
        return {"success": False, "error": "Max retries exceeded"}
    
    async def report_usage_sync(
        self,
        api_key: str,
        endpoint: str,
        units: int = 1,
        event_id: Optional[str] = None
    ) -> Dict[str, Any]:
        """
        Report API usage synchronously (waits for confirmation)
        """
        client = await self._get_client()
        
        payload = {
            "apiKey": api_key,
            "endpoint": endpoint,
            "units": units,
            "timestamp": datetime.utcnow().isoformat() + "Z",
            "eventId": event_id or str(uuid.uuid4())
        }
        
        response = await client.post("/usage/sync", json=payload)
        response.raise_for_status()
        return response.json()
    
    async def check_quota(self, customer_id: str) -> Dict[str, Any]:
        """
        Check customer's current quota status
        """
        client = await self._get_client()
        
        try:
            response = await client.get(f"/quota/status/{customer_id}")
            response.raise_for_status()
            return response.json().get("data", {})
        except httpx.HTTPError as e:
            logger.error(f"Quota check failed: {e}")
            # Fail open - return unknown status
            return {
                "status": "UNKNOWN",
                "hardLimitReached": False,
                "softLimitReached": False
            }
    
    async def validate_api_key(self, api_key: str) -> Dict[str, Any]:
        """
        Validate an API key and get associated customer info
        """
        client = await self._get_client()
        
        try:
            response = await client.post("/api-keys/validate", json={"apiKey": api_key})
            if response.status_code == 401:
                return {"valid": False, "reason": "Invalid API key"}
            response.raise_for_status()
            return {"valid": True, **response.json().get("data", {})}
        except httpx.HTTPError as e:
            logger.error(f"API key validation failed: {e}")
            raise


# Singleton instance
billing_client = BillingClient()
```

#### FastAPI Middleware

```python
# middleware/usage_tracking.py
from fastapi import Request, Response, HTTPException
from starlette.middleware.base import BaseHTTPMiddleware
from typing import Callable, List, Optional
import asyncio
import time
import logging

from billing.client import billing_client

logger = logging.getLogger(__name__)


class UsageTrackingMiddleware(BaseHTTPMiddleware):
    """
    Middleware to automatically track API usage
    """
    
    def __init__(
        self,
        app,
        api_key_header: str = "X-API-Key",
        exclude_paths: List[str] = None,
        calculate_units: Callable = None
    ):
        super().__init__(app)
        self.api_key_header = api_key_header
        self.exclude_paths = exclude_paths or ["/health", "/docs", "/openapi.json"]
        self.calculate_units = calculate_units or (lambda req, res, duration: 1)
    
    async def dispatch(self, request: Request, call_next) -> Response:
        # Skip excluded paths
        if any(request.url.path.startswith(path) for path in self.exclude_paths):
            return await call_next(request)
        
        api_key = request.headers.get(self.api_key_header)
        start_time = time.time()
        
        # Process request
        response = await call_next(request)
        
        # Track usage for successful requests with API key
        if api_key and 200 <= response.status_code < 300:
            duration = time.time() - start_time
            units = self.calculate_units(request, response, duration)
            
            # Fire and forget - don't block response
            asyncio.create_task(
                self._report_usage(api_key, request, response, units, duration)
            )
        
        return response
    
    async def _report_usage(
        self,
        api_key: str,
        request: Request,
        response: Response,
        units: int,
        duration: float
    ):
        try:
            await billing_client.report_usage(
                api_key=api_key,
                endpoint=request.url.path,
                units=units,
                event_id=request.headers.get("X-Request-ID"),
                metadata={
                    "method": request.method,
                    "status_code": response.status_code,
                    "duration_ms": round(duration * 1000, 2)
                }
            )
        except Exception as e:
            logger.error(f"Failed to report usage: {e}")


class QuotaEnforcementMiddleware(BaseHTTPMiddleware):
    """
    Middleware to enforce quota limits before processing requests
    """
    
    def __init__(
        self,
        app,
        api_key_header: str = "X-API-Key",
        enforce_paths: List[str] = None,  # Only enforce on these paths (None = all)
        customer_id_resolver: Callable = None
    ):
        super().__init__(app)
        self.api_key_header = api_key_header
        self.enforce_paths = enforce_paths
        self.customer_id_resolver = customer_id_resolver
        self._customer_cache = {}  # Simple cache for API key -> customer ID
    
    async def dispatch(self, request: Request, call_next) -> Response:
        # Check if we should enforce on this path
        if self.enforce_paths:
            if not any(request.url.path.startswith(path) for path in self.enforce_paths):
                return await call_next(request)
        
        api_key = request.headers.get(self.api_key_header)
        
        if not api_key:
            return Response(
                content='{"error": "API key required"}',
                status_code=401,
                media_type="application/json"
            )
        
        try:
            # Get customer ID from API key
            customer_id = await self._get_customer_id(api_key)
            
            # Check quota
            quota_status = await billing_client.check_quota(customer_id)
            
            if quota_status.get("hardLimitReached", False):
                return Response(
                    content=f'{{"error": "Quota exceeded", "limit": {quota_status.get("quotaLimit", 0)}, "used": {quota_status.get("usedUnits", 0)}}}',
                    status_code=429,
                    media_type="application/json",
                    headers={
                        "X-Quota-Limit": str(quota_status.get("quotaLimit", 0)),
                        "X-Quota-Used": str(quota_status.get("usedUnits", 0)),
                        "X-Quota-Remaining": str(quota_status.get("remainingUnits", 0))
                    }
                )
            
            # Store quota status in request state for later use
            request.state.quota_status = quota_status
            request.state.customer_id = customer_id
            
            response = await call_next(request)
            
            # Add quota headers to response
            if quota_status.get("softLimitReached", False):
                response.headers["X-Quota-Warning"] = "Approaching limit"
            response.headers["X-Quota-Remaining"] = str(quota_status.get("remainingUnits", 0))
            
            return response
            
        except Exception as e:
            logger.error(f"Quota enforcement error: {e}")
            # Fail open - allow request if there's an error
            return await call_next(request)
    
    async def _get_customer_id(self, api_key: str) -> str:
        # Check cache first
        if api_key in self._customer_cache:
            return self._customer_cache[api_key]
        
        # Validate API key and get customer ID
        if self.customer_id_resolver:
            customer_id = await self.customer_id_resolver(api_key)
        else:
            result = await billing_client.validate_api_key(api_key)
            if not result.get("valid"):
                raise HTTPException(status_code=401, detail="Invalid API key")
            customer_id = result.get("customerId")
        
        # Cache the mapping
        self._customer_cache[api_key] = customer_id
        return customer_id
```

#### Usage in FastAPI App

```python
# main.py
from fastapi import FastAPI, Request, Depends
from contextlib import asynccontextmanager

from middleware.usage_tracking import UsageTrackingMiddleware, QuotaEnforcementMiddleware
from billing.client import billing_client

@asynccontextmanager
async def lifespan(app: FastAPI):
    # Startup
    yield
    # Shutdown
    await billing_client.close()

app = FastAPI(lifespan=lifespan)

# Custom unit calculation based on endpoint
def calculate_units(request: Request, response, duration: float) -> int:
    if "/generate" in request.url.path:
        return 10  # Generation costs more
    if "/search" in request.url.path:
        return 1
    return 1

# Add usage tracking middleware
app.add_middleware(
    UsageTrackingMiddleware,
    api_key_header="X-API-Key",
    exclude_paths=["/health", "/docs", "/openapi.json"],
    calculate_units=calculate_units
)

# Add quota enforcement only for expensive endpoints
app.add_middleware(
    QuotaEnforcementMiddleware,
    api_key_header="X-API-Key",
    enforce_paths=["/api/v1/generate"]
)


@app.get("/health")
async def health():
    return {"status": "healthy"}


@app.get("/api/v1/search")
async def search(q: str, request: Request):
    # Usage automatically tracked by middleware
    return {"query": q, "results": []}


@app.post("/api/v1/generate")
async def generate(request: Request):
    # Quota already enforced by middleware
    # Access quota status if needed
    quota_status = getattr(request.state, 'quota_status', None)
    
    return {
        "output": "generated content",
        "remaining_quota": quota_status.get("remainingUnits") if quota_status else None
    }


if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=3000)
```

---

### Java / Spring Boot

#### Maven Dependencies

```xml
<!-- Add to your pom.xml -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webflux</artifactId>
</dependency>
```

#### Complete Integration Module

```java
// billing/BillingClient.java
package com.yourcompany.api.billing;

import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class BillingClient {
    
    private final WebClient webClient;
    private final Map<String, String> apiKeyToCustomerCache = new ConcurrentHashMap<>();
    
    public BillingClient() {
        this.webClient = WebClient.builder()
            .baseUrl(System.getenv().getOrDefault("BILLING_SERVICE_URL", "http://localhost:8080/api/v1"))
            .defaultHeader("Content-Type", "application/json")
            .build();
    }
    
    /**
     * Report usage asynchronously (fire-and-forget)
     */
    public void reportUsageAsync(String apiKey, String endpoint, int units, String eventId) {
        reportUsage(apiKey, endpoint, units, eventId)
            .subscribe(
                result -> {},  // Success - do nothing
                error -> System.err.println("Failed to report usage: " + error.getMessage())
            );
    }
    
    /**
     * Report usage and wait for confirmation
     */
    public Mono<UsageResponse> reportUsage(String apiKey, String endpoint, int units, String eventId) {
        UsageRequest request = new UsageRequest(
            apiKey,
            endpoint,
            units,
            Instant.now().toString(),
            eventId != null ? eventId : UUID.randomUUID().toString()
        );
        
        return webClient.post()
            .uri("/usage")
            .bodyValue(request)
            .retrieve()
            .bodyToMono(UsageResponse.class)
            .onErrorResume(e -> {
                System.err.println("Usage report failed: " + e.getMessage());
                return Mono.just(new UsageResponse(false, "Error: " + e.getMessage()));
            });
    }
    
    /**
     * Check quota status for a customer
     */
    public Mono<QuotaStatus> checkQuota(String customerId) {
        return webClient.get()
            .uri("/quota/status/{customerId}", customerId)
            .retrieve()
            .bodyToMono(QuotaStatusResponse.class)
            .map(QuotaStatusResponse::getData)
            .onErrorResume(e -> {
                System.err.println("Quota check failed: " + e.getMessage());
                // Fail open
                return Mono.just(QuotaStatus.unknown());
            });
    }
    
    /**
     * Validate API key and get customer info
     */
    public Mono<ApiKeyValidation> validateApiKey(String apiKey) {
        // Check cache first
        String cachedCustomerId = apiKeyToCustomerCache.get(apiKey);
        if (cachedCustomerId != null) {
            return Mono.just(new ApiKeyValidation(true, cachedCustomerId));
        }
        
        return webClient.post()
            .uri("/api-keys/validate")
            .bodyValue(Map.of("apiKey", apiKey))
            .retrieve()
            .bodyToMono(ApiKeyValidationResponse.class)
            .map(response -> {
                if (response.isValid()) {
                    apiKeyToCustomerCache.put(apiKey, response.getCustomerId());
                }
                return new ApiKeyValidation(response.isValid(), response.getCustomerId());
            })
            .onErrorResume(e -> Mono.just(new ApiKeyValidation(false, null)));
    }
    
    // DTOs
    public record UsageRequest(String apiKey, String endpoint, int units, String timestamp, String eventId) {}
    public record UsageResponse(boolean success, String message) {}
    public record QuotaStatusResponse(boolean success, QuotaStatus data) {}
    public record QuotaStatus(
        String customerId,
        String billingPeriod,
        long usedUnits,
        long quotaLimit,
        long remainingUnits,
        double usagePercentage,
        boolean softLimitReached,
        boolean hardLimitReached,
        String status
    ) {
        public static QuotaStatus unknown() {
            return new QuotaStatus(null, null, 0, 0, 0, 0, false, false, "UNKNOWN");
        }
    }
    public record ApiKeyValidation(boolean valid, String customerId) {}
    public record ApiKeyValidationResponse(boolean valid, String customerId) {
        public boolean isValid() { return valid; }
        public String getCustomerId() { return customerId; }
    }
}
```

#### Spring Interceptor

```java
// interceptor/UsageTrackingInterceptor.java
package com.yourcompany.api.interceptor;

import com.yourcompany.api.billing.BillingClient;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;
import java.util.UUID;

@Component
public class UsageTrackingInterceptor implements HandlerInterceptor {
    
    private final BillingClient billingClient;
    private final Set<String> excludePaths = Set.of("/health", "/actuator", "/docs");
    
    public UsageTrackingInterceptor(BillingClient billingClient) {
        this.billingClient = billingClient;
    }
    
    @Override
    public void afterCompletion(
        HttpServletRequest request,
        HttpServletResponse response,
        Object handler,
        Exception ex
    ) {
        // Skip excluded paths
        String path = request.getRequestURI();
        if (excludePaths.stream().anyMatch(path::startsWith)) {
            return;
        }
        
        // Skip if not successful
        int status = response.getStatus();
        if (status < 200 || status >= 300) {
            return;
        }
        
        // Get API key
        String apiKey = request.getHeader("X-API-Key");
        if (apiKey == null || apiKey.isEmpty()) {
            return;
        }
        
        // Calculate units based on endpoint
        int units = calculateUnits(request);
        
        // Get or generate event ID
        String eventId = request.getHeader("X-Request-ID");
        if (eventId == null) {
            eventId = UUID.randomUUID().toString();
        }
        
        // Report usage asynchronously
        billingClient.reportUsageAsync(apiKey, path, units, eventId);
    }
    
    private int calculateUnits(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.contains("/generate")) return 10;
        if (path.contains("/search")) return 1;
        return 1;
    }
}
```

#### Quota Enforcement Interceptor

```java
// interceptor/QuotaEnforcementInterceptor.java
package com.yourcompany.api.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourcompany.api.billing.BillingClient;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

@Component
public class QuotaEnforcementInterceptor implements HandlerInterceptor {
    
    private final BillingClient billingClient;
    private final ObjectMapper objectMapper;
    private final Set<String> enforcePaths = Set.of("/api/v1/generate");
    
    public QuotaEnforcementInterceptor(BillingClient billingClient, ObjectMapper objectMapper) {
        this.billingClient = billingClient;
        this.objectMapper = objectMapper;
    }
    
    @Override
    public boolean preHandle(
        HttpServletRequest request,
        HttpServletResponse response,
        Object handler
    ) throws IOException {
        String path = request.getRequestURI();
        
        // Only enforce on specific paths
        if (enforcePaths.stream().noneMatch(path::startsWith)) {
            return true;
        }
        
        String apiKey = request.getHeader("X-API-Key");
        
        if (apiKey == null || apiKey.isEmpty()) {
            sendError(response, 401, "API key required");
            return false;
        }
        
        try {
            // Validate API key and get customer ID
            var validation = billingClient.validateApiKey(apiKey).block();
            
            if (validation == null || !validation.valid()) {
                sendError(response, 401, "Invalid API key");
                return false;
            }
            
            // Check quota
            var quotaStatus = billingClient.checkQuota(validation.customerId()).block();
            
            if (quotaStatus != null && quotaStatus.hardLimitReached()) {
                response.setHeader("X-Quota-Limit", String.valueOf(quotaStatus.quotaLimit()));
                response.setHeader("X-Quota-Used", String.valueOf(quotaStatus.usedUnits()));
                sendError(response, 429, "Quota exceeded");
                return false;
            }
            
            // Store for later use
            request.setAttribute("quotaStatus", quotaStatus);
            request.setAttribute("customerId", validation.customerId());
            
            // Add warning header if approaching limit
            if (quotaStatus != null && quotaStatus.softLimitReached()) {
                response.setHeader("X-Quota-Warning", "Approaching limit");
            }
            
            return true;
            
        } catch (Exception e) {
            // Fail open - allow request if billing service is down
            System.err.println("Quota check failed: " + e.getMessage());
            return true;
        }
    }
    
    private void sendError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write(
            objectMapper.writeValueAsString(Map.of("error", message))
        );
    }
}
```

#### Register Interceptors

```java
// config/WebConfig.java
package com.yourcompany.api.config;

import com.yourcompany.api.interceptor.QuotaEnforcementInterceptor;
import com.yourcompany.api.interceptor.UsageTrackingInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    
    private final UsageTrackingInterceptor usageTrackingInterceptor;
    private final QuotaEnforcementInterceptor quotaEnforcementInterceptor;
    
    public WebConfig(
        UsageTrackingInterceptor usageTrackingInterceptor,
        QuotaEnforcementInterceptor quotaEnforcementInterceptor
    ) {
        this.usageTrackingInterceptor = usageTrackingInterceptor;
        this.quotaEnforcementInterceptor = quotaEnforcementInterceptor;
    }
    
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Quota enforcement runs first (preHandle)
        registry.addInterceptor(quotaEnforcementInterceptor)
            .addPathPatterns("/api/**")
            .order(1);
        
        // Usage tracking runs after response (afterCompletion)
        registry.addInterceptor(usageTrackingInterceptor)
            .addPathPatterns("/api/**")
            .order(2);
    }
}
```

---

### Go

```go
// billing/client.go
package billing

import (
    "bytes"
    "context"
    "encoding/json"
    "fmt"
    "net/http"
    "sync"
    "time"

    "github.com/google/uuid"
)

type Client struct {
    baseURL    string
    httpClient *http.Client
    cache      sync.Map // API key -> customer ID cache
}

type UsageRequest struct {
    APIKey    string `json:"apiKey"`
    Endpoint  string `json:"endpoint"`
    Units     int    `json:"units"`
    Timestamp string `json:"timestamp"`
    EventID   string `json:"eventId"`
}

type QuotaStatus struct {
    CustomerID       string  `json:"customerId"`
    BillingPeriod    string  `json:"billingPeriod"`
    UsedUnits        int64   `json:"usedUnits"`
    QuotaLimit       int64   `json:"quotaLimit"`
    RemainingUnits   int64   `json:"remainingUnits"`
    UsagePercentage  float64 `json:"usagePercentage"`
    SoftLimitReached bool    `json:"softLimitReached"`
    HardLimitReached bool    `json:"hardLimitReached"`
    Status           string  `json:"status"`
}

func NewClient(baseURL string) *Client {
    return &Client{
        baseURL: baseURL,
        httpClient: &http.Client{
            Timeout: 5 * time.Second,
        },
    }
}

// ReportUsageAsync reports usage without blocking
func (c *Client) ReportUsageAsync(apiKey, endpoint string, units int, eventID string) {
    go func() {
        if err := c.ReportUsage(context.Background(), apiKey, endpoint, units, eventID); err != nil {
            fmt.Printf("Failed to report usage: %v\n", err)
        }
    }()
}

// ReportUsage reports usage and waits for confirmation
func (c *Client) ReportUsage(ctx context.Context, apiKey, endpoint string, units int, eventID string) error {
    if eventID == "" {
        eventID = uuid.New().String()
    }

    req := UsageRequest{
        APIKey:    apiKey,
        Endpoint:  endpoint,
        Units:     units,
        Timestamp: time.Now().UTC().Format(time.RFC3339),
        EventID:   eventID,
    }

    body, _ := json.Marshal(req)
    httpReq, err := http.NewRequestWithContext(ctx, "POST", c.baseURL+"/usage", bytes.NewReader(body))
    if err != nil {
        return err
    }
    httpReq.Header.Set("Content-Type", "application/json")

    resp, err := c.httpClient.Do(httpReq)
    if err != nil {
        return err
    }
    defer resp.Body.Close()

    if resp.StatusCode >= 400 {
        return fmt.Errorf("usage report failed with status: %d", resp.StatusCode)
    }

    return nil
}

// CheckQuota checks quota status for a customer
func (c *Client) CheckQuota(ctx context.Context, customerID string) (*QuotaStatus, error) {
    httpReq, err := http.NewRequestWithContext(ctx, "GET", c.baseURL+"/quota/status/"+customerID, nil)
    if err != nil {
        return nil, err
    }

    resp, err := c.httpClient.Do(httpReq)
    if err != nil {
        // Fail open
        return &QuotaStatus{Status: "UNKNOWN"}, nil
    }
    defer resp.Body.Close()

    var result struct {
        Data QuotaStatus `json:"data"`
    }
    if err := json.NewDecoder(resp.Body).Decode(&result); err != nil {
        return &QuotaStatus{Status: "UNKNOWN"}, nil
    }

    return &result.Data, nil
}
```

#### Go HTTP Middleware

```go
// middleware/usage.go
package middleware

import (
    "net/http"
    "strings"
    "time"

    "github.com/google/uuid"
    "yourcompany.com/api/billing"
)

func UsageTracking(client *billing.Client, excludePaths []string) func(http.Handler) http.Handler {
    return func(next http.Handler) http.Handler {
        return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
            // Skip excluded paths
            for _, path := range excludePaths {
                if strings.HasPrefix(r.URL.Path, path) {
                    next.ServeHTTP(w, r)
                    return
                }
            }

            apiKey := r.Header.Get("X-API-Key")
            startTime := time.Now()

            // Wrap response writer to capture status code
            wrapped := &responseWriter{ResponseWriter: w, statusCode: 200}
            next.ServeHTTP(wrapped, r)

            // Report usage for successful requests
            if apiKey != "" && wrapped.statusCode >= 200 && wrapped.statusCode < 300 {
                eventID := r.Header.Get("X-Request-ID")
                if eventID == "" {
                    eventID = uuid.New().String()
                }

                units := calculateUnits(r.URL.Path)
                client.ReportUsageAsync(apiKey, r.URL.Path, units, eventID)

                _ = time.Since(startTime) // Duration available if needed
            }
        })
    }
}

func calculateUnits(path string) int {
    if strings.Contains(path, "/generate") {
        return 10
    }
    return 1
}

type responseWriter struct {
    http.ResponseWriter
    statusCode int
}

func (rw *responseWriter) WriteHeader(code int) {
    rw.statusCode = code
    rw.ResponseWriter.WriteHeader(code)
}
```

---

## Advanced Patterns

### Batch Usage Reporting

For very high throughput, batch multiple events:

```javascript
// Node.js batch reporter
class BatchUsageReporter {
    constructor(billingClient, options = {}) {
        this.client = billingClient;
        this.batchSize = options.batchSize || 100;
        this.flushInterval = options.flushInterval || 5000;
        this.buffer = [];
        
        setInterval(() => this.flush(), this.flushInterval);
    }
    
    add(apiKey, endpoint, units, eventId) {
        this.buffer.push({ apiKey, endpoint, units, eventId, timestamp: new Date().toISOString() });
        
        if (this.buffer.length >= this.batchSize) {
            this.flush();
        }
    }
    
    async flush() {
        if (this.buffer.length === 0) return;
        
        const batch = this.buffer.splice(0, this.batchSize);
        
        try {
            await this.client.post('/usage/batch', { events: batch });
        } catch (error) {
            // Re-queue failed events
            this.buffer.unshift(...batch);
            console.error('Batch report failed:', error);
        }
    }
}
```

### Local Quota Cache

Reduce latency by caching quota locally:

```python
# Python local quota cache
from datetime import datetime, timedelta
from typing import Optional
import asyncio

class QuotaCache:
    def __init__(self, billing_client, ttl_seconds: int = 60):
        self.client = billing_client
        self.ttl = timedelta(seconds=ttl_seconds)
        self.cache = {}  # customer_id -> (quota_status, expires_at)
        self._local_increments = {}  # customer_id -> local_count
    
    async def check_and_increment(self, customer_id: str, units: int = 1) -> dict:
        # Get cached quota or fetch fresh
        quota = await self._get_quota(customer_id)
        
        # Add local increments to get accurate count
        local_used = self._local_increments.get(customer_id, 0)
        effective_used = quota["usedUnits"] + local_used + units
        
        if effective_used > quota["quotaLimit"]:
            return {"allowed": False, "reason": "quota_exceeded", "quota": quota}
        
        # Track local increment
        self._local_increments[customer_id] = local_used + units
        
        return {"allowed": True, "quota": quota}
    
    async def _get_quota(self, customer_id: str) -> dict:
        cached = self.cache.get(customer_id)
        
        if cached and cached[1] > datetime.now():
            return cached[0]
        
        # Fetch fresh quota
        quota = await self.client.check_quota(customer_id)
        self.cache[customer_id] = (quota, datetime.now() + self.ttl)
        
        # Reset local increment on refresh
        self._local_increments[customer_id] = 0
        
        return quota
```

---

## Error Handling

### Handling Billing Service Failures

```javascript
// Resilient usage reporting with retry and fallback
class ResilientBillingClient {
    constructor(options = {}) {
        this.primaryUrl = options.primaryUrl;
        this.fallbackQueue = [];  // Local queue for when service is down
        this.maxQueueSize = options.maxQueueSize || 10000;
        this.retryInterval = options.retryInterval || 60000;
        this.isHealthy = true;
        
        // Periodically retry queued events
        setInterval(() => this.processQueue(), this.retryInterval);
    }
    
    async reportUsage(event) {
        if (!this.isHealthy) {
            return this.queueEvent(event);
        }
        
        try {
            await this.sendEvent(event);
            this.isHealthy = true;
        } catch (error) {
            this.isHealthy = false;
            this.queueEvent(event);
            
            // Log for monitoring
            console.error('Billing service unhealthy, queuing events');
        }
    }
    
    queueEvent(event) {
        if (this.fallbackQueue.length < this.maxQueueSize) {
            this.fallbackQueue.push(event);
        } else {
            // Queue full - write to disk or dead letter queue
            console.error('Billing queue full, dropping event:', event.eventId);
        }
    }
    
    async processQueue() {
        if (this.fallbackQueue.length === 0) return;
        
        // Try to send one event to check health
        const testEvent = this.fallbackQueue[0];
        
        try {
            await this.sendEvent(testEvent);
            this.fallbackQueue.shift();  // Remove successful event
            this.isHealthy = true;
            
            // Process remaining queue
            while (this.fallbackQueue.length > 0 && this.isHealthy) {
                const event = this.fallbackQueue.shift();
                try {
                    await this.sendEvent(event);
                } catch (e) {
                    this.fallbackQueue.unshift(event);
                    this.isHealthy = false;
                    break;
                }
            }
        } catch (error) {
            this.isHealthy = false;
        }
    }
}
```

---

## Testing Your Integration

### Integration Test Script

```bash
#!/bin/bash
# test_integration.sh

BASE_URL="${BILLING_URL:-http://localhost:8080/api/v1}"

echo "=== Testing Billing Integration ==="

# 1. Create customer
echo -e "\n1. Creating customer..."
CUSTOMER_RESPONSE=$(curl -s -X POST "$BASE_URL/customers" \
  -H "Content-Type: application/json" \
  -d '{"email": "test@example.com", "name": "Test Customer"}')

CUSTOMER_ID=$(echo $CUSTOMER_RESPONSE | jq -r '.data.id')
echo "Customer ID: $CUSTOMER_ID"

# 2. Create API key
echo -e "\n2. Creating API key..."
KEY_RESPONSE=$(curl -s -X POST "$BASE_URL/api-keys" \
  -H "Content-Type: application/json" \
  -d "{\"customerId\": \"$CUSTOMER_ID\", \"name\": \"Test Key\"}")

API_KEY=$(echo $KEY_RESPONSE | jq -r '.data.apiKey')
echo "API Key: ${API_KEY:0:20}..."

# 3. Check initial quota
echo -e "\n3. Checking initial quota..."
curl -s "$BASE_URL/quota/status/$CUSTOMER_ID" | jq '.data'

# 4. Report usage
echo -e "\n4. Reporting usage (5 events)..."
for i in {1..5}; do
  curl -s -X POST "$BASE_URL/usage" \
    -H "Content-Type: application/json" \
    -d "{
      \"apiKey\": \"$API_KEY\",
      \"endpoint\": \"/v1/test\",
      \"units\": 1,
      \"eventId\": \"test-event-$i\"
    }" > /dev/null
  echo "  Event $i reported"
done

# Wait for async processing
sleep 2

# 5. Check updated quota
echo -e "\n5. Checking updated quota..."
curl -s "$BASE_URL/quota/status/$CUSTOMER_ID" | jq '.data'

echo -e "\n=== Integration Test Complete ==="
```

### Load Testing

```javascript
// loadtest.js - using autocannon
const autocannon = require('autocannon');

const instance = autocannon({
    url: 'http://localhost:8080/api/v1/usage',
    method: 'POST',
    headers: {
        'Content-Type': 'application/json'
    },
    body: JSON.stringify({
        apiKey: 'your-test-api-key',
        endpoint: '/v1/search',
        units: 1,
        eventId: 'load-test-' + Date.now()
    }),
    connections: 100,
    duration: 30,
    pipelining: 10
}, (err, result) => {
    console.log('Requests/sec:', result.requests.average);
    console.log('Latency p99:', result.latency.p99);
});
```

---

## Production Checklist

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    PRODUCTION READINESS CHECKLIST                            │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  RELIABILITY                                                                │
│  □ Billing service has health checks configured                            │
│  □ Circuit breaker implemented for billing calls                           │
│  □ Fallback queue for when billing service is down                         │
│  □ Retry logic with exponential backoff                                    │
│  □ Dead letter queue for failed events                                     │
│                                                                             │
│  PERFORMANCE                                                                │
│  □ Usage reporting is asynchronous (non-blocking)                          │
│  □ Connection pooling configured                                           │
│  □ Batch reporting for high-volume APIs (if needed)                        │
│  □ Local quota cache to reduce latency                                     │
│                                                                             │
│  SECURITY                                                                   │
│  □ Billing service is on private network                                   │
│  □ TLS enabled for billing service communication                           │
│  □ API keys are never logged                                               │
│  □ Request IDs are propagated for tracing                                  │
│                                                                             │
│  MONITORING                                                                 │
│  □ Metrics for usage reporting success/failure rate                        │
│  □ Alerts for billing service connectivity issues                          │
│  □ Dashboard for quota status across customers                             │
│  □ Logs include correlation IDs                                            │
│                                                                             │
│  TESTING                                                                    │
│  □ Integration tests cover happy path                                      │
│  □ Tests for quota exceeded scenarios                                      │
│  □ Tests for billing service failure scenarios                             │
│  □ Load tests completed                                                    │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## Troubleshooting

### Common Issues

| Issue | Cause | Solution |
|-------|-------|----------|
| 401 Unauthorized | Invalid or expired API key | Verify key is correct and active |
| 429 Too Many Requests | Quota exceeded | Upgrade plan or wait for reset |
| Connection refused | Billing service down | Check service health, use fallback |
| Duplicate events | Same eventId sent twice | This is normal - events are deduplicated |
| Usage not appearing | Async processing delay | Wait a few seconds, check Kafka |
| Quota not updating | Redis sync delay | Check Redis connectivity |

### Debug Mode

Enable detailed logging in your integration:

```javascript
// Node.js debug mode
const billingClient = new BillingClient({
    debug: true,
    onRequest: (method, url, body) => {
        console.log(`[Billing] ${method} ${url}`, body);
    },
    onResponse: (status, body) => {
        console.log(`[Billing] Response ${status}`, body);
    },
    onError: (error) => {
        console.error(`[Billing] Error:`, error);
    }
});
```

### Health Check Endpoint

Add this to your API for monitoring:

```javascript
app.get('/health/billing', async (req, res) => {
    try {
        const start = Date.now();
        await billingClient.healthCheck();
        const latency = Date.now() - start;
        
        res.json({
            status: 'healthy',
            latency_ms: latency,
            timestamp: new Date().toISOString()
        });
    } catch (error) {
        res.status(503).json({
            status: 'unhealthy',
            error: error.message,
            timestamp: new Date().toISOString()
        });
    }
});
```

---

## Summary

1. **Your APIs call this billing service** - not the other way around
2. **Use async reporting** for best performance (fire-and-forget pattern)
3. **Add quota enforcement** only where needed (expensive endpoints)
4. **Handle failures gracefully** - don't let billing issues break your API
5. **Monitor everything** - track reporting success rates and latencies

For questions or issues, check the main [README.md](./README.md) or open an issue in the repository.
