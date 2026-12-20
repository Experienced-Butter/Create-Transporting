package com.experiencedbutter.villagetransit.freight.persist;

/**
 * Constants shared by the freight persistence layer.
 *
 * <p>Every JSON document written by {@link FreightStateCodec} carries a top-level
 * {@value #FIELD_SCHEMA_VERSION} field. Loading rejects documents whose version is
 * missing, non-integral or different from {@link #SCHEMA_VERSION} with an
 * {@link IllegalArgumentException} instead of silently guessing.</p>
 */
public final class FreightPersistence {

    /** Current persistence schema version written by the codec. */
    public static final int SCHEMA_VERSION = 1;

    /** Top-level JSON field holding the schema version. */
    public static final String FIELD_SCHEMA_VERSION = "schemaVersion";

    private FreightPersistence() {
    }
}
