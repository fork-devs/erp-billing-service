@US23 @EP09 @erp-billing-service
# User Story: US23 - Operate offline and synchronize quotes/billing changes upon network recovery
Feature: Offline-First Billing Synchronization, Delta Sync, and Idempotency Contract
  As a service advisor or mobile client operating with intermittent connectivity
  I want queued quote and payment mutations to replay idempotently and support delta sync and optimistic ETags
  So that billing records are never duplicated or overwritten during reconnection

  Background:
    Given the "erp-billing-service" REST API is available at "/api/v1"

  @US23 @happy-path @CA1
  # User Story: US23 CA1 - Incremental delta sync for quotes
  Scenario: Mobile client performs incremental delta sync for quotes using updatedSince
    Given an authenticated customer with local quote cache synced at "2026-12-01T10:00:00Z"
    When the mobile client sends a "GET" request to "/api/v1/quotes/me?updatedSince=2026-12-01T10:00:00Z"
    Then the response status code should be 200
    And the response header "X-Server-Time" should be a valid ISO-8601 UTC timestamp

  @US23 @happy-path @CA2
  # User Story: US23 CA2 - Replay offline-queued quote approval idempotently
  Scenario: Replaying an offline-queued quote approval with Idempotency-Key succeeds without duplication
    Given an authenticated customer approving quote "quote-offline-01" with key "billing-approve-key-001"
    When the mobile client sends a "POST" request to "/api/v1/quotes/quote-offline-01/approvals" with header "Idempotency-Key: billing-approve-key-001"
    Then the response status code should be 200
    When the mobile client retries the exact same request with header "Idempotency-Key: billing-approve-key-001"
    Then the response status code should be 200
    And the response header "X-Idempotency-Replayed" should equal "true"

  @US23 @negative @CA3
  # User Story: US23 CA3 - Detect version conflict via ETag / If-Match on quote update
  Scenario: Updating a quote discount with a stale ETag via If-Match returns HTTP 412 Precondition Failed
    Given an existing draft quote "quote-offline-01" whose ETag changed on the server
    When the mobile client sends a "PUT" request to "/api/v1/quotes/quote-offline-01" with a stale "If-Match" header
    Then the response status code should be 412
