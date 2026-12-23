package com.flowsuite.service;

import com.flowsuite.entity.MonthlyApiUsage;
import com.flowsuite.entity.Organization;
import com.flowsuite.enums.SubscriptionPlan;
import com.flowsuite.exception.PlanLimitExceededException;
import com.flowsuite.repository.MonthlyApiUsageRepository;
import com.flowsuite.repository.OrganizationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsageTrackingServiceTest {

    @Mock
    private MonthlyApiUsageRepository monthlyApiUsageRepository;

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    private UsageTrackingService usageTrackingService;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        usageTrackingService = new UsageTrackingService(
                monthlyApiUsageRepository,
                organizationRepository,
                transactionManager
        );
        ReflectionTestUtils.setField(usageTrackingService, "flushBatchSize", 5);
        ReflectionTestUtils.setField(usageTrackingService, "planCacheTtlMs", 30_000L);
    }

    @Test
    void trackAndCheckQuotaBatchesDatabaseWritesUntilThresholdAndFlushesOnRead() {
        Organization freeOrg = Organization.builder()
                .id(1L)
                .name("Alpha")
                .slug("alpha")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();
        AtomicLong dbCount = new AtomicLong(0L);

        when(organizationRepository.findById(1L)).thenReturn(Optional.of(freeOrg));
        when(monthlyApiUsageRepository.findByOrganizationIdAndUsageYearMonth(eq(1L), anyString()))
                .thenAnswer(inv -> dbCount.get() == 0L
                        ? Optional.empty()
                        : Optional.of(MonthlyApiUsage.builder()
                                .organizationId(1L)
                                .usageYearMonth(inv.getArgument(1))
                                .requestCount(dbCount.get())
                                .lastRequestAt(Instant.now())
                                .build()));
        when(monthlyApiUsageRepository.incrementUsageCount(eq(1L), anyString(), anyLong(), any(Instant.class)))
                .thenAnswer(inv -> {
                    long delta = inv.getArgument(2);
                    dbCount.addAndGet(delta);
                    return 1;
                });

        // 4 calls stay buffered in memory -> zero DB writes yet
        for (int i = 0; i < 4; i++) {
            usageTrackingService.trackAndCheckQuota(1L, true);
        }
        verify(monthlyApiUsageRepository, never())
                .incrementUsageCount(anyLong(), anyString(), anyLong(), any(Instant.class));

        // 5th call hits batch threshold = 5 and flushes once
        usageTrackingService.trackAndCheckQuota(1L, true);
        verify(monthlyApiUsageRepository, times(1))
                .incrementUsageCount(eq(1L), anyString(), eq(5L), any(Instant.class));

        // 2 more buffered calls, flushed when reading current usage
        usageTrackingService.trackAndCheckQuota(1L, true);
        usageTrackingService.trackAndCheckQuota(1L, true);

        long total = usageTrackingService.getCurrentMonthUsage(1L);
        assertThat(total).isEqualTo(7L);
        verify(monthlyApiUsageRepository, times(1))
                .incrementUsageCount(eq(1L), anyString(), eq(2L), any(Instant.class));
    }

    @Test
    void trackAndCheckQuotaHandlesConcurrentRequestsSafely() throws Exception {
        ReflectionTestUtils.setField(usageTrackingService, "flushBatchSize", 25);
        Organization starterOrg = Organization.builder()
                .id(2L)
                .name("Beta")
                .slug("beta")
                .plan(SubscriptionPlan.STARTER)
                .active(true)
                .build();
        AtomicLong dbCount = new AtomicLong(0L);

        when(organizationRepository.findById(2L)).thenReturn(Optional.of(starterOrg));
        when(monthlyApiUsageRepository.findByOrganizationIdAndUsageYearMonth(eq(2L), anyString()))
                .thenAnswer(inv -> Optional.of(MonthlyApiUsage.builder()
                        .organizationId(2L)
                        .usageYearMonth(inv.getArgument(1))
                        .requestCount(dbCount.get())
                        .lastRequestAt(Instant.now())
                        .build()));
        when(monthlyApiUsageRepository.incrementUsageCount(eq(2L), anyString(), anyLong(), any(Instant.class)))
                .thenAnswer(inv -> {
                    long delta = inv.getArgument(2);
                    dbCount.addAndGet(delta);
                    return 1;
                });

        int threads = 16;
        int requestsPerThread = 20;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        for (int t = 0; t < threads; t++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                for (int r = 0; r < requestsPerThread; r++) {
                    usageTrackingService.trackAndCheckQuota(2L, true);
                }
            });
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        long total = usageTrackingService.getCurrentMonthUsage(2L);
        assertThat(total).isEqualTo(320L);
    }

    @Test
    void trackAndCheckQuotaEnforcesMonthlyLimitAndEvictsPlanCacheOnUpgrade() {
        Organization org = Organization.builder()
                .id(3L)
                .name("Gamma")
                .slug("gamma")
                .plan(SubscriptionPlan.FREE)
                .active(true)
                .build();

        when(organizationRepository.findById(3L)).thenReturn(Optional.of(org));
        when(monthlyApiUsageRepository.findByOrganizationIdAndUsageYearMonth(eq(3L), anyString()))
                .thenReturn(Optional.of(MonthlyApiUsage.builder()
                        .organizationId(3L)
                        .usageYearMonth(usageTrackingService.currentYearMonth())
                        .requestCount(1_000L)
                        .lastRequestAt(Instant.now())
                        .build()));

        // At FREE limit (1000) -> blocked when enforceQuota=true
        assertThatThrownBy(() -> usageTrackingService.trackAndCheckQuota(3L, true))
                .isInstanceOf(PlanLimitExceededException.class);

        // Quota-exempt route still allowed when enforceQuota=false
        usageTrackingService.trackAndCheckQuota(3L, false);

        // Upgrade organization to STARTER (10,000 limit) and evict cache
        org.setPlan(SubscriptionPlan.STARTER);
        usageTrackingService.evictOrganizationPlanCache(3L);

        // Enforced call now succeeds immediately
        usageTrackingService.trackAndCheckQuota(3L, true);
    }
}
