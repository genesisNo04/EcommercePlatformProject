package com.namnguyen.ecommerce_platform.integration.user;

import com.namnguyen.ecommerce_platform.common.exception.DuplicateResourceException;
import com.namnguyen.ecommerce_platform.integration.BaseIntegrationTest;
import com.namnguyen.ecommerce_platform.user.dto.UserCreateRequest;
import com.namnguyen.ecommerce_platform.user.service.UserService;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.namnguyen.ecommerce_platform.testutil.TestDataFactory.*;
import static org.assertj.core.api.Assertions.assertThat;

public class UserConcurrencyIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private UserService userService;

    @RepeatedTest(5)
    void concurrentCreateUser_sameEmail_onlyOneSucceeds() throws Exception {
        UserCreateRequest userCreateRequest = createDefaultUserCreateRequest();
        int threads = 10;

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger rejectedByDatabase = new AtomicInteger();
        AtomicInteger dataIntegrityFailed = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                startGate.await();
                try {
                    userService.createUser(userCreateRequest);
                    success.incrementAndGet();
                } catch (DuplicateResourceException e) {
                    rejectedByDatabase.incrementAndGet();
                } catch (DataIntegrityViolationException e) {
                    dataIntegrityFailed.incrementAndGet();
                }

                return null;
            }));
        }

        startGate.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        for (Future<?> future : futures) {
            future.get();
        }

        System.out.println("rejectedByCheck=" + rejectedByDatabase.get()
                + " rejectedByDatabase=" + dataIntegrityFailed.get());

        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(success.get()).isEqualTo(1);
            softly.assertThat(rejectedByDatabase.get() + dataIntegrityFailed.get()).isEqualTo(threads - 1);
            softly.assertThat(userRepository.count()).isEqualTo(1);
        });
    }
}
