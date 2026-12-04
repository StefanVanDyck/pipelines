package au.org.ala.kvs.cache;

import au.org.ala.kvs.ALAPipelinesConfig;
import au.org.ala.kvs.client.*;
import au.org.ala.kvs.client.retrofit.ALACollectoryServiceClient;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.LongConsumer;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.gbif.kvs.KeyValueStore;
import org.gbif.kvs.cache.KeyValueCache;
import org.gbif.kvs.hbase.Command;
import org.gbif.pipelines.common.PipelinesException;
import org.gbif.pipelines.core.config.model.RetryConfig;
import org.gbif.pipelines.core.functions.SerializableSupplier;

/** Key value store factory for Attribution */
@Slf4j
public class ALAAttributionKVStoreFactory {

  /** Upper bound for the wait between two collectory attempts. */
  static final long MAX_RETRY_INTERVAL_MS = 30_000L;

  private final KeyValueStore<String, ALACollectoryMetadata> kvStore;
  private static volatile ALAAttributionKVStoreFactory instance;
  private static final Object MUTEX = new Object();

  @SneakyThrows
  private ALAAttributionKVStoreFactory(ALAPipelinesConfig config) {
    this.kvStore = create(config);
  }

  public static KeyValueStore<String, ALACollectoryMetadata> getInstance(
      ALAPipelinesConfig config) {
    if (instance == null) {
      synchronized (MUTEX) {
        if (instance == null) {
          instance = new ALAAttributionKVStoreFactory(config);
        }
      }
    }
    return instance.kvStore;
  }

  /** Retrieve KV Store for Collectory Metadata. */
  public static KeyValueStore<String, ALACollectoryMetadata> create(ALAPipelinesConfig config) {
    ALACollectoryServiceClient wsClient = new ALACollectoryServiceClient(config.getCollectory());
    Command closeHandler =
        () -> {
          try {
            wsClient.close();
          } catch (Exception e) {
            log.error("Unable to close", e);
          }
        };

    return cache2kBackedKVStore(wsClient, closeHandler, config);
  }

  /** Builds a KV Store backed by the rest client. */
  private static KeyValueStore<String, ALACollectoryMetadata> cache2kBackedKVStore(
      ALACollectoryService service, Command closeHandler, ALAPipelinesConfig config) {

    KeyValueStore<String, ALACollectoryMetadata> kvs =
        new KeyValueStore<String, ALACollectoryMetadata>() {
          @Override
          public ALACollectoryMetadata get(String key) {
            return lookupWithRetry(
                service,
                key,
                config.getCollectory().getRetryConfig(),
                ALAAttributionKVStoreFactory::sleep);
          }

          @Override
          public void close() {
            closeHandler.execute();
          }
        };
    return KeyValueCache.cache(
        kvs, config.getCollectory().getCacheSizeMb(), String.class, ALACollectoryMetadata.class);
  }

  /**
   * Looks up a data resource, retrying with exponential backoff.
   *
   * <p>The client returns {@link ALACollectoryMetadata#EMPTY} instead of throwing when the call
   * fails (e.g. a read timeout while the collectory is cold), so an EMPTY or null result counts as
   * a failed attempt, just like an exception. EMPTY is only returned once every attempt failed, so
   * a data resource the collectory does not know still resolves to EMPTY.
   */
  static ALACollectoryMetadata lookupWithRetry(
      ALACollectoryService service, String key, RetryConfig retry, LongConsumer sleeper) {
    int maxAttempts = Math.max(1, retry.getMaxAttempts() == null ? 1 : retry.getMaxAttempts());
    long interval =
        retry.getInitialIntervalMillis() == null ? 0L : retry.getInitialIntervalMillis();
    double multiplier = retry.getMultiplier() == null ? 1d : Math.max(1d, retry.getMultiplier());
    double randomization =
        retry.getRandomizationFactor() == null ? 0d : retry.getRandomizationFactor();

    for (int attempt = 1; attempt <= maxAttempts; attempt++) {
      try {
        ALACollectoryMetadata m = service.lookupDataResource(key);
        if (m != null && !ALACollectoryMetadata.EMPTY.equals(m)) {
          if (attempt > 1) {
            log.info("Collectory metadata for {} retrieved on attempt {}", key, attempt);
          }
          return m;
        }
        log.warn("No collectory metadata for {} on attempt {}/{}", key, attempt, maxAttempts);
      } catch (Exception ex) {
        log.warn(
            "Exception looking up collectory metadata for {} on attempt {}/{}",
            key,
            attempt,
            maxAttempts,
            ex);
      }
      if (attempt < maxAttempts) {
        double jitter = 1 + randomization * (2 * ThreadLocalRandom.current().nextDouble() - 1);
        long wait = Math.min(MAX_RETRY_INTERVAL_MS, Math.round(interval * jitter));
        sleeper.accept(wait);
        interval = Math.min(MAX_RETRY_INTERVAL_MS, Math.round(interval * multiplier));
      }
    }
    log.error("Unable to retrieve collectory metadata for {} after {} attempts", key, maxAttempts);
    return ALACollectoryMetadata.EMPTY;
  }

  private static void sleep(long millis) {
    try {
      TimeUnit.MILLISECONDS.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new PipelinesException("Interrupted while waiting to retry the collectory");
    }
  }

  public static SerializableSupplier<KeyValueStore<String, ALACollectoryMetadata>>
      getInstanceSupplier(ALAPipelinesConfig config) {
    return () -> getInstance(config);
  }
}
