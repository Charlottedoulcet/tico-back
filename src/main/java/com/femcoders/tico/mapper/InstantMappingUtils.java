package com.femcoders.tico.mapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Converts stored dates (written in UTC) to the instants sent by the API. */
public final class InstantMappingUtils {

    private InstantMappingUtils() {
    }

    public static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.atZone(ZoneOffset.UTC).toInstant();
    }
}
