package au.org.ala.kvs.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import au.org.ala.kvs.client.ALACollectionMatch;
import au.org.ala.kvs.client.ALACollectoryMetadata;
import au.org.ala.kvs.client.ALACollectoryService;
import au.org.ala.kvs.client.EntityReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedList;
import java.util.List;
import org.gbif.pipelines.core.config.model.RetryConfig;
import org.junit.Test;

public class ALAAttributionKVStoreFactoryTest {

  private static final ALACollectoryMetadata DR1 =
      ALACollectoryMetadata.builder().uid("dr1").name("Data resource 1").build();

  /** Answers lookups from a script: a metadata object, or an exception to throw. */
  private static class ScriptedCollectory implements ALACollectoryService {
    private final Deque<Object> answers;
    int calls = 0;

    ScriptedCollectory(Object... answers) {
      this.answers = new LinkedList<>(Arrays.asList(answers));
    }

    @Override
    public ALACollectoryMetadata lookupDataResource(String dataResourceUid) {
      calls++;
      Object answer = answers.isEmpty() ? ALACollectoryMetadata.EMPTY : answers.poll();
      if (answer instanceof RuntimeException) {
        throw (RuntimeException) answer;
      }
      return (ALACollectoryMetadata) answer;
    }

    @Override
    public ALACollectionMatch lookupCodes(String institutionCode, String collectionCode) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<EntityReference> listDataResources() {
      throw new UnsupportedOperationException();
    }

    @Override
    public void close() {}
  }

  private static RetryConfig retry(int maxAttempts, long initial, double multiplier) {
    RetryConfig r = new RetryConfig();
    r.setMaxAttempts(maxAttempts);
    r.setInitialIntervalMillis(initial);
    r.setMultiplier(multiplier);
    r.setRandomizationFactor(0d);
    return r;
  }

  @Test
  public void retriesWhenClientSwallowsTheFailureAndReturnsEmpty() {
    // The real client turns a read timeout into EMPTY: that has to be retried.
    ScriptedCollectory collectory =
        new ScriptedCollectory(ALACollectoryMetadata.EMPTY, ALACollectoryMetadata.EMPTY, DR1);
    List<Long> waits = new ArrayList<>();

    ALACollectoryMetadata m =
        ALAAttributionKVStoreFactory.lookupWithRetry(
            collectory, "dr1", retry(10, 1000, 2), waits::add);

    assertSame(DR1, m);
    assertEquals(3, collectory.calls);
    assertEquals(Arrays.asList(1000L, 2000L), waits);
  }

  @Test
  public void retriesOnExceptionsAndNull() {
    ScriptedCollectory collectory =
        new ScriptedCollectory(new RuntimeException("timeout"), null, DR1);

    ALACollectoryMetadata m =
        ALAAttributionKVStoreFactory.lookupWithRetry(collectory, "dr1", retry(10, 0, 2), w -> {});

    assertSame(DR1, m);
    assertEquals(3, collectory.calls);
  }

  @Test
  public void returnsEmptyAfterAllAttemptsFailAndCapsTheWait() {
    ScriptedCollectory collectory = new ScriptedCollectory();
    List<Long> waits = new ArrayList<>();

    ALACollectoryMetadata m =
        ALAAttributionKVStoreFactory.lookupWithRetry(
            collectory, "drUnknown", retry(10, 2000, 2), waits::add);

    assertSame(ALACollectoryMetadata.EMPTY, m);
    assertEquals(10, collectory.calls);
    // No wait after the last attempt.
    assertEquals(9, waits.size());
    assertEquals(
        Arrays.asList(2000L, 4000L, 8000L, 16000L, 30000L, 30000L, 30000L, 30000L, 30000L), waits);
  }

  @Test
  public void doesNotRetryASuccessfulLookup() {
    ScriptedCollectory collectory = new ScriptedCollectory(DR1);
    List<Long> waits = new ArrayList<>();

    ALACollectoryMetadata m =
        ALAAttributionKVStoreFactory.lookupWithRetry(
            collectory, "dr1", retry(10, 1000, 2), waits::add);

    assertSame(DR1, m);
    assertEquals(1, collectory.calls);
    assertTrue(waits.isEmpty());
  }

  @Test
  public void jitterStaysWithinTheRandomizationFactor() {
    RetryConfig r = retry(2, 1000, 2);
    r.setRandomizationFactor(0.5d);
    for (int i = 0; i < 50; i++) {
      List<Long> waits = new ArrayList<>();
      ALAAttributionKVStoreFactory.lookupWithRetry(new ScriptedCollectory(), "dr1", r, waits::add);
      long w = waits.get(0);
      assertTrue("wait " + w, w >= 500 && w <= 1500);
    }
  }
}
