package org.niis.harmony.migration;

import io.hypersistence.tsid.TSID;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Converts date-prefixed UUID primary keys to TSID (Time-Sorted ID) values.
 */
final class TsidConverter {

  private static final Logger LOG = Logger.getLogger(TsidConverter.class.getName());

  private static final int UUID_MIN_LENGTH = 18;

  private static final Set<String> SPECIAL_IDS = Set.of(
      "19700101", "1", "2", "0", "101000000000000");

  private static final String PARTITION_1970_HIGH_VALUE = "220000000000000000";
  private static final DateTimeFormatter DATETIME_FORMATTER =
      DateTimeFormatter.ofPattern("yyMMddHH", Locale.ENGLISH);

  private final Map<String, Long> collisionOffsetByDate = new HashMap<>();
  private String cachedDatePart;
  private TSID.Factory cachedFactory;

  /**
   * Converts a date-prefixed UUID primary key to a TSID value.
   *
   * @param datePrefixedUuid the original date-prefixed ID
   * @param isCollisionRetry true when retrying due to a TSID collision
   * @return the generated TSID
   */
  public TSID calculateTsid(long datePrefixedUuid, boolean isCollisionRetry) {
    String uuid = String.valueOf(datePrefixedUuid);

    if (isSpecialId(uuid)) {
      LOG.log(Level.WARNING, "Preserving special id [{0}] as-is", datePrefixedUuid);
      return TSID.from(datePrefixedUuid);
    }

    String datePart = extractDatePart(uuid);

    // Fast path: reuse cached factory when datePart hasn't changed
    if (!isCollisionRetry && datePart.equals(cachedDatePart) && cachedFactory != null) {
      return cachedFactory.generate();
    }

    if (isCollisionRetry) {
      LOG.log(Level.INFO, "Recalculating TSID for [{0}]", datePrefixedUuid);
    }

    Clock clock = buildClock(datePart, isCollisionRetry);
    TSID.Factory factory = TSID.Factory.builder()
        .withRandomFunction(TSID.Factory.THREAD_LOCAL_RANDOM_FUNCTION)
        .withClock(clock)
        .build();

    if (!isCollisionRetry) {
      cachedDatePart = datePart;
      cachedFactory = factory;
    }
    return factory.generate();
  }

  private String extractDatePart(String uuid) {
    if (uuid.startsWith("19700101")) {
      LOG.log(Level.FINE, "Normalizing epoch prefix [{0}]", uuid);
      return "70010100";
    }
    return uuid.substring(0, 8);
  }

  private Clock buildClock(String datePart, boolean isCollisionRetry) {
    LocalDateTime dateTime = LocalDateTime.parse(datePart, DATETIME_FORMATTER);
    long offsetSeconds = collisionOffsetByDate.getOrDefault(datePart, 0L);

    if (isCollisionRetry) {
      offsetSeconds++;
      collisionOffsetByDate.put(datePart, offsetSeconds);
    }

    Instant instant = dateTime.atZone(ZoneOffset.UTC)
        .plusSeconds(offsetSeconds)
        .toInstant();

    return Clock.fixed(instant, ZoneOffset.UTC);
  }

  private boolean isSpecialId(String uuid) {
    return SPECIAL_IDS.contains(uuid)
        || uuid.length() < UUID_MIN_LENGTH
        || PARTITION_1970_HIGH_VALUE.equals(uuid);
  }
}
