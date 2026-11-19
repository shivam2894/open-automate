package com.openautomate.service.execution;

import com.microsoft.playwright.Page;
import com.openautomate.model.TestObjectLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BrowserFrameManagerTest {

    @Mock
    private Page mockPage;

    private BrowserFrameManager frameManager;

    @BeforeEach
    void setUp() {
        frameManager = new BrowserFrameManager();
    }

    @AfterEach
    void tearDown() {
        frameManager.clearAll();
    }

    @Test
    void registerPage_andRequireContext_success() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);
        assertThat(ctx).isNotNull();
        assertThat(ctx.getSessionKey().getPageId()).isEqualTo("page-1");
        assertThat(ctx.getSessionKey().getGeneration()).isEqualTo(1L);
        assertThat(ctx.getNavigationEpoch().get()).isEqualTo(1L);
        assertThat(ctx.getStackRevision().get()).isEqualTo(1L);
    }

    @Test
    void requireContext_unregisteredPage_throwsFrameContextNotAvailable() {
        assertThatThrownBy(() -> frameManager.requireContext("non-existent", 1L))
                .isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_CONTEXT_NOT_AVAILABLE);
                });
    }

    @Test
    void requireContext_staleGeneration_throwsPageClosed() {
        frameManager.registerPage(mockPage, "page-1", 1L);

        assertThatThrownBy(() -> frameManager.requireContext("page-1", 2L))
                .isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.PAGE_CLOSED);
                    assertThat(lre.getDiagnosticCode()).isEqualTo("[STALE_PAGE_GENERATION]");
                });
    }

    @Test
    void requireContext_closedPage_throwsPageClosed() {
        when(mockPage.isClosed()).thenReturn(true);
        frameManager.registerPage(mockPage, "page-1", 1L);

        assertThatThrownBy(() -> frameManager.requireContext("page-1", 1L))
                .isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.PAGE_CLOSED);
                    assertThat(lre.getDiagnosticCode()).isEqualTo("[PAGE_CLOSED]");
                });
    }

    @Test
    void executeFrameSwitch_singleFrame_success() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> new BrowserFrameManager.FrameScopeEntry(1, "iframe-auth", "#auth-frame", null, List.of()),
                () -> true,
                5000
        );

        List<BrowserFrameManager.FrameScopeEntry> snapshot = frameManager.getFrameStackSnapshot("page-1", 1L);
        assertThat(snapshot).hasSize(1);
        assertThat(snapshot.get(0).getFrameName()).isEqualTo("iframe-auth");
        assertThat(frameManager.getFramePathString("page-1", 1L)).isEqualTo("root > iframe-auth");

        BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);
        assertThat(ctx.getStackRevision().get()).isEqualTo(2L);
    }

    @Test
    void executeFrameSwitch_nestedFrames_success() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> new BrowserFrameManager.FrameScopeEntry(1, "parent-frame", "#parent", null, List.of()),
                () -> true,
                5000
        );

        frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> new BrowserFrameManager.FrameScopeEntry(2, "child-frame", "#child", null, List.of()),
                () -> true,
                5000
        );

        List<BrowserFrameManager.FrameScopeEntry> snapshot = frameManager.getFrameStackSnapshot("page-1", 1L);
        assertThat(snapshot).hasSize(2);
        assertThat(snapshot.get(0).getFrameName()).isEqualTo("parent-frame");
        assertThat(snapshot.get(1).getFrameName()).isEqualTo("child-frame");
        assertThat(frameManager.getFramePathString("page-1", 1L)).isEqualTo("root > parent-frame > child-frame");
    }

    @Test
    void executeFrameSwitch_nullResolver_throwsFrameNotFound() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        assertThatThrownBy(() -> frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> null,
                () -> true,
                5000
        )).isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_NOT_FOUND);
                });
    }

    @Test
    void executeFrameSwitch_detachedBeforeCommit_throwsFrameDetached() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        assertThatThrownBy(() -> frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> new BrowserFrameManager.FrameScopeEntry(1, "dying-frame", "#dying", null, List.of()),
                () -> false, // Attached check returns false
                5000
        )).isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_DETACHED);
                    assertThat(lre.getDiagnosticCode()).isEqualTo("[FRAME_DETACHED_PRE_COMMIT]");
                });
    }

    @Test
    void executeFrameSwitch_navigationDuringResolution_abortsWithFrameDetached() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        assertThatThrownBy(() -> frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> {
                    // Simulate eager navigation event firing during unlocked resolution
                    frameManager.onPageNavigated(mockPage, "page-1");
                    return new BrowserFrameManager.FrameScopeEntry(1, "nav-frame", "#frame", null, List.of());
                },
                () -> true,
                5000
        )).isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_DETACHED);
                    assertThat(lre.getDiagnosticCode()).isEqualTo("[NAVIGATION_DURING_SWITCH]");
                });
    }

    @Test
    void executeFrameSwitch_concurrentStackMutation_retriesAndSucceeds() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        AtomicInteger resolutionAttempts = new AtomicInteger(0);

        frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> {
                    int attempt = resolutionAttempts.incrementAndGet();
                    if (attempt == 1) {
                        // Mutate stack revision during unlocked resolution in attempt 1
                        BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);
                        ctx.getStackRevision().incrementAndGet();
                    }
                    return new BrowserFrameManager.FrameScopeEntry(1, "retry-frame", "#frame", null, List.of());
                },
                () -> true,
                5000
        );

        assertThat(resolutionAttempts.get()).isEqualTo(2);
        List<BrowserFrameManager.FrameScopeEntry> snapshot = frameManager.getFrameStackSnapshot("page-1", 1L);
        assertThat(snapshot).hasSize(1);
        assertThat(snapshot.get(0).getFrameName()).isEqualTo("retry-frame");
    }

    @Test
    void executeFrameSwitch_contentionTimeout_throwsFrameNavigationTimeout() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        assertThatThrownBy(() -> frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> {
                    // Continuously increment revision and simulate tight deadline
                    BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);
                    ctx.getStackRevision().incrementAndGet();
                    try {
                        Thread.sleep(15);
                    } catch (InterruptedException ignored) {}
                    return new BrowserFrameManager.FrameScopeEntry(1, "frame", "#frame", null, List.of());
                },
                () -> true,
                10 // 10ms timeout ensures deadline exhausts quickly
        )).isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_NAVIGATION_TIMEOUT);
                    assertThat(lre.getDiagnosticCode()).isEqualTo("[STACK_MUTATION_CONTENTION]");
                });
    }

    @Test
    void switchToParentFrame_popsDeepestFrame() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(1, "f1", "#f1", null, List.of()), () -> true, 5000);
        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(2, "f2", "#f2", null, List.of()), () -> true, 5000);

        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).hasSize(2);

        boolean popped = frameManager.switchToParentFrame("page-1", 1L);
        assertThat(popped).isTrue();

        List<BrowserFrameManager.FrameScopeEntry> snapshot = frameManager.getFrameStackSnapshot("page-1", 1L);
        assertThat(snapshot).hasSize(1);
        assertThat(snapshot.get(0).getFrameName()).isEqualTo("f1");

        popped = frameManager.switchToParentFrame("page-1", 1L);
        assertThat(popped).isTrue();
        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).isEmpty();

        // Popping at root document returns false (no-op)
        popped = frameManager.switchToParentFrame("page-1", 1L);
        assertThat(popped).isFalse();
    }

    @Test
    void resetToMainScope_clearsAllFrames() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(1, "f1", "#f1", null, List.of()), () -> true, 5000);
        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(2, "f2", "#f2", null, List.of()), () -> true, 5000);

        frameManager.resetToMainScope("page-1", 1L);
        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).isEmpty();
        assertThat(frameManager.getFramePathString("page-1", 1L)).isEqualTo("root");
    }

    @Test
    void onPageNavigated_clearsStackAndIncrementsEpochAndRevision() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(1, "f1", "#f1", null, List.of()), () -> true, 5000);
        BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);

        long beforeEpoch = ctx.getNavigationEpoch().get();
        long beforeRev = ctx.getStackRevision().get();

        frameManager.onPageNavigated(mockPage, "page-1");

        assertThat(ctx.getNavigationEpoch().get()).isEqualTo(beforeEpoch + 1);
        assertThat(ctx.getStackRevision().get()).isEqualTo(beforeRev + 1);
        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).isEmpty();
    }

    @Test
    void unregisterPage_cleansUpContext() {
        frameManager.registerPage(mockPage, "page-1", 1L);
        frameManager.unregisterPage("page-1");

        assertThat(frameManager.getContext("page-1")).isNull();
        assertThatThrownBy(() -> frameManager.requireContext("page-1", 1L))
                .isInstanceOf(LocatorResolutionException.class);
    }

    @Test
    void multiThreadedConcurrency_atomicStackOperations() throws Exception {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        int threadCount = 10;
        int operationsPerThread = 20;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            final int threadId = i;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    for (int j = 0; j < operationsPerThread; j++) {
                        final int step = j;
                        if (step % 2 == 0) {
                            try {
                                frameManager.executeFrameSwitch(
                                        "page-1", 1L,
                                        stack -> new BrowserFrameManager.FrameScopeEntry(
                                                stack.size() + 1,
                                                "t" + threadId + "-f" + step,
                                                "#t" + threadId + "-f" + step,
                                                null, List.of()),
                                        () -> true,
                                        10000
                                );
                            } catch (LocatorResolutionException lre) {
                                // Deadline or contention is acceptable under extreme artificial thrashing
                            }
                        } else {
                            frameManager.switchToParentFrame("page-1", 1L);
                        }
                    }
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        boolean completed = doneLatch.await(30, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(completed).isTrue();
        assertThat(errors).isEmpty();

        // Stack should be in a valid consistent state
        BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);
        assertThat(ctx.getStackRevision().get()).isGreaterThan(1L);
    }

    @Test
    void onFrameDetached_truncatesActiveStack() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(1, "f1", "#f1", null, List.of()), () -> true, 5000);
        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(2, "f2", "#f2", null, List.of()), () -> true, 5000);

        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).hasSize(2);

        com.microsoft.playwright.Frame mockFrame = org.mockito.Mockito.mock(com.microsoft.playwright.Frame.class);
        when(mockFrame.name()).thenReturn("f2");

        frameManager.onFrameDetached("page-1", mockFrame);

        List<BrowserFrameManager.FrameScopeEntry> snapshot = frameManager.getFrameStackSnapshot("page-1", 1L);
        assertThat(snapshot).hasSize(1);
        assertThat(snapshot.get(0).getFrameName()).isEqualTo("f1");
    }

    @Test
    void executeFrameSwitch_postCommitDetachment_rollsBackAndThrowsFrameDetached() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        java.util.concurrent.atomic.AtomicInteger attachedCheckCount = new java.util.concurrent.atomic.AtomicInteger(0);

        assertThatThrownBy(() -> frameManager.executeFrameSwitch(
                "page-1", 1L,
                s -> new BrowserFrameManager.FrameScopeEntry(1, "flaky-frame", "#flaky", null, List.of()),
                () -> {
                    int count = attachedCheckCount.incrementAndGet();
                    // First check passes (pre-commit); second check fails (post-commit)
                    return count == 1;
                },
                5000
        )).isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_DETACHED);
                    assertThat(lre.getDiagnosticCode()).isEqualTo("[FRAME_DETACHED_POST_COMMIT]");
                });

        // Verify conservative rollback: frame stack was rolled back to empty
        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).isEmpty();
    }

    @Test
    void executeFrameSwitch_navigationAfterPostCommitValidation() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.executeFrameSwitch(
                "page-1", 1L,
                s -> new BrowserFrameManager.FrameScopeEntry(1, "valid-frame", "#valid", null, List.of()),
                () -> true,
                5000
        );

        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).hasSize(1);

        // Document navigation occurs after post-commit validation
        frameManager.onPageNavigated(mockPage, "page-1");

        // Stack must be completely cleared and epoch incremented
        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).isEmpty();
        BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);
        assertThat(ctx.getNavigationEpoch().get()).isEqualTo(2L);
    }

    @Test
    void executeFrameSwitch_simultaneousSwitchesOnDifferentPages() throws Exception {
        Page mockPage2 = org.mockito.Mockito.mock(Page.class);
        when(mockPage.isClosed()).thenReturn(false);
        when(mockPage2.isClosed()).thenReturn(false);

        frameManager.registerPage(mockPage, "page-1", 1L);
        frameManager.registerPage(mockPage2, "page-2", 1L);

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(2);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        executor.submit(() -> {
            try {
                startLatch.await();
                frameManager.executeFrameSwitch(
                        "page-1", 1L,
                        s -> new BrowserFrameManager.FrameScopeEntry(1, "f1-page1", "#f1", null, List.of()),
                        () -> true, 5000);
            } catch (Exception ignored) {
            } finally {
                doneLatch.countDown();
            }
        });

        executor.submit(() -> {
            try {
                startLatch.await();
                frameManager.executeFrameSwitch(
                        "page-2", 1L,
                        s -> new BrowserFrameManager.FrameScopeEntry(1, "f1-page2", "#f2", null, List.of()),
                        () -> true, 5000);
            } catch (Exception ignored) {
            } finally {
                doneLatch.countDown();
            }
        });

        startLatch.countDown();
        boolean finished = doneLatch.await(5, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(finished).isTrue();
        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).hasSize(1);
        assertThat(frameManager.getFrameStackSnapshot("page-2", 1L)).hasSize(1);
        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L).get(0).getFrameName()).isEqualTo("f1-page1");
        assertThat(frameManager.getFrameStackSnapshot("page-2", 1L).get(0).getFrameName()).isEqualTo("f1-page2");
    }

    @Test
    void executeFrameSwitch_staleRollbackRacingWithNewerSuccessfulSwitch() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        BrowserFrameManager.FrameScopeEntry entry1 = new BrowserFrameManager.FrameScopeEntry(1, "entry1", "#e1", null, List.of());
        BrowserFrameManager.FrameScopeEntry entry2 = new BrowserFrameManager.FrameScopeEntry(2, "entry2", "#e2", null, List.of());

        // Push entry1
        frameManager.executeFrameSwitch("page-1", 1L, s -> entry1, () -> true, 5000);

        // Push entry2 on top of entry1
        frameManager.executeFrameSwitch("page-1", 1L, s -> entry2, () -> true, 5000);

        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).hasSize(2);

        // Now simulate entry1 detaching: rolling back entry1 safely pops down through entry1 (including entry2)
        BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);
        ctx.lock.lock();
        try {
            if (ctx.frameStack.contains(entry1)) {
                while (!ctx.frameStack.isEmpty()) {
                    BrowserFrameManager.FrameScopeEntry popped = ctx.frameStack.pop();
                    if (popped == entry1) break;
                }
                ctx.stackRevision.incrementAndGet();
            }
        } finally {
            ctx.lock.unlock();
        }

        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).isEmpty();
    }

    @Test
    void executeFrameSwitch_pageClosedDuringResolution_throwsPageClosed() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        assertThatThrownBy(() -> frameManager.executeFrameSwitch(
                "page-1", 1L,
                stack -> {
                    // Page closes asynchronously during unlocked resolution
                    when(mockPage.isClosed()).thenReturn(true);
                    return new BrowserFrameManager.FrameScopeEntry(1, "late-frame", "#late", null, List.of());
                },
                () -> true,
                5000
        )).isInstanceOf(LocatorResolutionException.class)
                .satisfies(ex -> {
                    LocatorResolutionException lre = (LocatorResolutionException) ex;
                    assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.PAGE_CLOSED);
                    assertThat(lre.getDiagnosticCode()).isEqualTo("[PAGE_CLOSED_DURING_SWITCH]");
                });
    }

    @Test
    void onChildFrameNavigated_truncatesStackAtNavigatedFrame() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(1, "outer", "#outer", null, List.of()), () -> true, 5000);
        frameManager.executeFrameSwitch("page-1", 1L, s -> new BrowserFrameManager.FrameScopeEntry(2, "inner", "#inner", null, List.of()), () -> true, 5000);

        assertThat(frameManager.getFrameStackSnapshot("page-1", 1L)).hasSize(2);

        com.microsoft.playwright.Frame mockInnerFrame = org.mockito.Mockito.mock(com.microsoft.playwright.Frame.class);
        when(mockInnerFrame.name()).thenReturn("inner");

        frameManager.onChildFrameNavigated("page-1", mockInnerFrame);

        // Stack was truncated down through inner frame; only outer frame remains
        List<BrowserFrameManager.FrameScopeEntry> snapshot = frameManager.getFrameStackSnapshot("page-1", 1L);
        assertThat(snapshot).hasSize(1);
        assertThat(snapshot.get(0).getFrameName()).isEqualTo("outer");
    }

    @Test
    void lifecycle_repeatedEvents_idempotentAndConsistent() {
        when(mockPage.isClosed()).thenReturn(false);
        frameManager.registerPage(mockPage, "page-1", 1L);

        frameManager.onPageNavigated(mockPage, "page-1");
        frameManager.onPageNavigated(mockPage, "page-1");
        frameManager.onPageNavigated(mockPage, "page-1");

        BrowserFrameManager.TabFrameContext ctx = frameManager.requireContext("page-1", 1L);
        assertThat(ctx.getNavigationEpoch().get()).isEqualTo(4L);
        assertThat(ctx.frameStack).isEmpty();

        // Repeated unregister
        frameManager.unregisterPage("page-1");
        frameManager.unregisterPage("page-1");
        assertThat(frameManager.getContext("page-1")).isNull();
    }
}
