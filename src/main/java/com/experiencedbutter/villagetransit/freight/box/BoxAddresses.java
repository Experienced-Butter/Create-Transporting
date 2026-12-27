package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;

import java.text.Normalizer;
import java.util.Optional;

/**
 * Canonicalization helper for full receiving-box addresses ({@code market/suffix}).
 *
 * <p>Package target addresses are compared against a box's current full address with
 * the same normalization rules as {@code NameRegistry}/{@code AddressRegistry}:
 * Unicode NFKC (full-width to half-width), trimmed, collapsed whitespace and
 * case-insensitive, applied to each side of the single {@code '/'} separator.
 * The canonical form is therefore identical to {@link AddressRegistry#fullAddress}.</p>
 */
public final class BoxAddresses {

    private BoxAddresses() {
    }

    /**
     * Returns the canonical {@code market/suffix} form.
     *
     * @throws IllegalArgumentException if the input is null, has no single {@code '/'}
     *                                  separator or either part is blank / too long
     */
    public static String normalize(String fullAddress) {
        if (fullAddress == null) {
            throw new IllegalArgumentException("address must not be null");
        }
        String form = Normalizer.normalize(fullAddress, Normalizer.Form.NFKC);
        int slash = form.indexOf('/');
        if (slash <= 0 || slash == form.length() - 1 || form.indexOf('/', slash + 1) >= 0) {
            throw new IllegalArgumentException("address must be market/suffix: " + fullAddress);
        }
        return AddressRegistry.fullAddress(form.substring(0, slash), form.substring(slash + 1));
    }

    public static Optional<String> tryNormalize(String fullAddress) {
        if (fullAddress == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(normalize(fullAddress));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * True when both addresses are valid full addresses with the same canonical
     * {@code market/suffix}. Invalid, blank or null inputs never match.
     */
    public static boolean matches(String packageAddress, String boxFullAddress) {
        Optional<String> left = tryNormalize(packageAddress);
        Optional<String> right = tryNormalize(boxFullAddress);
        return left.isPresent() && right.isPresent() && left.get().equals(right.get());
    }
}
