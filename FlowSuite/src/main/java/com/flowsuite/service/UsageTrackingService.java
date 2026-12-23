package com.flowsuite.service;

import com.flowsuite.entity.MonthlyApiUsage;
import com.flowsuite.entity.Organization;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.PlanLimitExceededException;
import com.flowsuite.repository.MonthlyApiUsageRepository;
import com.flowsuite.repository.OrganizationRepository;
import com.flowsuite.util.PlanLimitPolicy;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class UsageTrackingService {

    private final MonthlyApiUsageRepository monthlyApiUsageRepository;
    private final OrganizationRepository organizationRepository;
    private final PlatformTransactionManager transactionManager;

    private final ConcurrentHashMap<UsageKey, UsageBucket> buckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, CachedPlan> planCache = new ConcurrentHashMap<>();

    @Value("${app.usage.flush-batch-size:25}")
    private int flushBatchSize;

    @Value("${app.usage.plan-cache-ttl-ms:30000}")
    private long planCacheTtlMs;

    public void trackAndCheckQuota(Long organizationId, boolean enforceQuota) {
        if (organizationId == null) {
            return;
        }
        String yearMonth = currentYearMonth();
        UsageKey key = new UsageKey(organizationId, yearMonth);
        UsageBucket bucket = getOrLoadBucket(key);

        SubscriptionPlan plan = resolveOrganizationPlan(organizationId);
        long limit = PlanLimitPolicy.getMonthlyApiRequestLimit(plan);

        long deltaToFlush = 0L;
        Instant flushTimestamp = null;

        synchronized (bucket) {
            long currentTotal = bucket.persistedCount + bucket.pendingCount;
            if (enforceQuota && currentTotal >= limit) {
                throw new PlanLimitExceededException(
                        "Monthly API request limit reached for " + plan + " plan (" + limit + " requests/month)"
                );
            }
            bucket.pendingCount++;
            bucket.lastRequestAt = Instant.now();

            if (bucket.pendingCount >= Math.max(1, flushBatchSize)) {
                deltaToFlush = bucket.pendingCount;
                flushTimestamp = bucket.lastRequestAt;
                bucket.pendingCount = 0L;
            }
        }

        if (deltaToFlush > 0L) {
            persistAndReconcile(key, bucket, deltaToFlush, flushTimestamp);
        }
    }

    public long getCurrentMonthUsage(Long organizationId) {
        String yearMonth = currentYearMonth();
        flushOrganizationUsage(organizationId);
        return monthlyApiUsageRepository.findByOrganizationIdAndUsageYearMonth(organizationId, yearMonth)
                .map(MonthlyApiUsage::getRequestCount)
                .orElse(0L);
    }

    public void flushOrganizationUsage(Long organizationId) {
        if (organizationId == null) {
            return;
        }
        for (Map.Entry<UsageKey, UsageBucket> entry : buckets.entrySet()) {
            if (entry.getKey().organizationId().equals(organizationId)) {
                flushEntry(entry.getKey(), entry.getValue());
            }
        }
    }

    @Scheduled(fixedDelayString = "${app.usage.flush-interval-ms:10000}")
    @PreDestroy
    public void flushAllPendingUsage() {
        for (Map.Entry<UsageKey, UsageBucket> entry : buckets.entrySet()) {
            flushEntry(entry.getKey(), entry.getValue());
        }
    }

    public void evictOrganizationPlanCache(Long organizationId) {
        if (organizationId != null) {
            planCache.remove(organizationId);
        }
    }

    public void clearInMemoryState() {
        buckets.clear();
        planCache.clear();
    }

    public String currentYearMonth() {
        return YearMonth.now(ZoneOffset.UTC).toString();
    }

    private void flushEntry(UsageKey key, UsageBucket bucket) {
        long delta;
        Instant lastAt;
        synchronized (bucket) {
            if (bucket.pendingCount <= 0L) {
                return;
            }
            delta = bucket.pendingCount;
            lastAt = bucket.lastRequestAt != null ? bucket.lastRequestAt : Instant.now();
            bucket.pendingCount = 0L;
        }
        persistAndReconcile(key, bucket, delta, lastAt);
    }

    private void persistAndReconcile(UsageKey key, UsageBucket bucket, long delta, Instant lastAt) {
        try {
            long updatedTotal = persistIncrementInNewTransaction(key.organizationId(), key.yearMonth(), delta, lastAt);
            synchronized (bucket) {
                bucket.persistedCount = Math.max(bucket.persistedCount + delta, updatedTotal);
            }
        } catch (RuntimeException ex) {
            synchronized (bucket) {
                bucket.pendingCount += delta;
            }
            log.warn("Deferred API usage flush for orgId={} month={}: {}",
                    key.organizationId(), key.yearMonth(), ex.getMessage());
        }
    }

    private long persistIncrementInNewTransaction(Long organizationId, String yearMonth, long delta, Instant lastAt) {
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Long total = txTemplate.execute(status -> {
            int updated = monthlyApiUsageRepository.incrementUsageCount(organizationId, yearMonth, delta, lastAt);
            if (updated == 0) {
                try {
                    MonthlyApiUsage created = monthlyApiUsageRepository.saveAndFlush(MonthlyApiUsage.builder()
                            .organizationId(organizationId)
                            .usageYearMonth(yearMonth)
                            .requestCount(delta)
                            .lastRequestAt(lastAt)
                            .build());
                    return created.getRequestCount();
                } catch (DataIntegrityViolationException race) {
                    monthlyApiUsageRepository.incrementUsageCount(organizationId, yearMonth, delta, lastAt);
                }
            }
            return monthlyApiUsageRepository.findByOrganizationIdAndUsageYearMonth(organizationId, yearMonth)
                    .map(MonthlyApiUsage::getRequestCount)
                    .orElse(delta);
        });
        return total != null ? total : delta;
    }

    private UsageBucket getOrLoadBucket(UsageKey key) {
        return buckets.computeIfAbsent(key, k -> {
            long persisted = monthlyApiUsageRepository
                    .findByOrganizationIdAndUsageYearMonth(k.organizationId(), k.yearMonth())
                    .map(MonthlyApiUsage::getRequestCount)
                    .orElse(0L);
            return new UsageBucket(persisted);
        });
    }

    private SubscriptionPlan resolveOrganizationPlan(Long organizationId) {
        Instant now = Instant.now();
        CachedPlan cached = planCache.get(organizationId);
        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.plan();
        }
        SubscriptionPlan plan = organizationRepository.findById(organizationId)
                .map(Organization::getPlan)
                .orElse(SubscriptionPlan.FREE);
        planCache.put(organizationId, new CachedPlan(plan, now.plusMillis(Math.max(1000L, planCacheTtlMs))));
        return plan;
    }

    private record UsageKey(Long organizationId, String yearMonth) {
    }

    private record CachedPlan(SubscriptionPlan plan, Instant expiresAt) {
    }

    private static final class UsageBucket {
        private long persistedCount;
        private long pendingCount;
        private Instant lastRequestAt;

        private UsageBucket(long persistedCount) {
            this.persistedCount = persistedCount;
        }
    }
}
