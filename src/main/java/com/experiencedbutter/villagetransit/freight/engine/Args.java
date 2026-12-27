package com.experiencedbutter.villagetransit.freight.engine;

/** Small argument checks shared by the engine value types. */
final class Args {

    private Args() {
    }

    /** Null is rejected with {@link NullPointerException}; blank text with {@link IllegalArgumentException}. */
    static String requireText(String value, String name) {
        if (value == null) {
            throw new NullPointerException(name + " must not be null");
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return trimmed;
    }
}
