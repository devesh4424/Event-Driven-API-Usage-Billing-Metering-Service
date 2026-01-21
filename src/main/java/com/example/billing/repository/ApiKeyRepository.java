package com.example.billing.repository;

import com.example.billing.domain.entity.ApiKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {

    Optional<ApiKey> findByKeyHash(String keyHash);

    Optional<ApiKey> findByKeyPrefix(String keyPrefix);

    List<ApiKey> findByCustomerId(UUID customerId);

    List<ApiKey> findByCustomerIdAndStatus(UUID customerId, ApiKey.ApiKeyStatus status);

    @Query("SELECT a FROM ApiKey a JOIN FETCH a.customer c JOIN FETCH c.plan WHERE a.keyHash = :keyHash")
    Optional<ApiKey> findByKeyHashWithCustomerAndPlan(@Param("keyHash") String keyHash);

    @Query("SELECT COUNT(a) FROM ApiKey a WHERE a.customer.id = :customerId AND a.status = 'ACTIVE'")
    long countActiveByCustomerId(@Param("customerId") UUID customerId);

    @Query("SELECT a FROM ApiKey a WHERE a.status = 'ACTIVE' AND a.expiresAt IS NOT NULL AND a.expiresAt < :now")
    List<ApiKey> findExpiredKeys(@Param("now") Instant now);

    @Modifying
    @Query("UPDATE ApiKey a SET a.status = 'EXPIRED' WHERE a.status = 'ACTIVE' AND a.expiresAt IS NOT NULL AND a.expiresAt < :now")
    int expireOldKeys(@Param("now") Instant now);

    @Modifying
    @Query("UPDATE ApiKey a SET a.lastUsedAt = :lastUsedAt, a.usageCount = a.usageCount + 1 WHERE a.id = :id")
    void updateLastUsed(@Param("id") UUID id, @Param("lastUsedAt") Instant lastUsedAt);

    boolean existsByKeyHash(String keyHash);

    @Query("SELECT a FROM ApiKey a WHERE a.rotatedFromId = :originalKeyId")
    Optional<ApiKey> findRotatedKey(@Param("originalKeyId") UUID originalKeyId);
}
