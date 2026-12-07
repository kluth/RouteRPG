package app.kiloquest.wear;

import java.util.Optional;

/** Local checklist only. No timer, trip or departure decision is derived from these checks. */
final class FamilyPitstop {
    enum Check {
        TOILET(1), WATER(2), EVERYONE_BACK(4);

        final int bit;
        Check(int bit) { this.bit = bit; }
    }

    private static final int ALL_BITS = 7;

    private final long revision;
    private final boolean active;
    private final int checks;

    private FamilyPitstop(long revision, boolean active, int checks) {
        this.revision = revision;
        this.active = active;
        this.checks = checks;
    }

    /** Only for a fresh local installation. Persist the revision even after a stop ends. */
    static FamilyPitstop fresh() { return new FamilyPitstop(0, false, 0); }

    long revision() { return revision; }

    boolean isActive() { return active; }

    boolean isChecked(Check check) { return active && (checks & check.bit) != 0; }

    /** Explicit start of a local stop. Reopening its view never starts or resets a stop. */
    FamilyPitstop begin(long expectedRevision) {
        if (active || !accepts(expectedRevision)) return this;
        return new FamilyPitstop(revision + 1, true, 0);
    }

    /** Pass the revision of the state that produced this action, not the current revision. */
    FamilyPitstop setChecked(long expectedRevision, Check check, boolean checked) {
        if (!active || !accepts(expectedRevision)) return this;
        int next = checked ? checks | check.bit : checks & ~check.bit;
        if (next == checks) return this;
        return new FamilyPitstop(revision + 1, true, next);
    }

    FamilyPitstop end(long expectedRevision) {
        if (!active || !accepts(expectedRevision)) return this;
        return new FamilyPitstop(revision + 1, false, 0);
    }

    private boolean accepts(long expectedRevision) {
        return revision == expectedRevision && revision < Long.MAX_VALUE;
    }

    /** Persist this single value atomically, including inactive snapshots. No timestamps/info. */
    String encode() { return "1:" + revision + ":" + (active ? 1 : 0) + ":" + checks; }

    /** Invalid storage is not equivalent to a fresh session (old revisions must not be reused). */
    static Optional<FamilyPitstop> restore(String encoded) {
        if (encoded == null || encoded.length() < 7 || encoded.length() > 25) return Optional.empty();
        String[] parts = encoded.split(":", -1);
        if (parts.length != 4 || !parts[0].equals("1")) return Optional.empty();
        try {
            long revision = Long.parseLong(parts[1]);
            int active = Integer.parseInt(parts[2]);
            int checks = Integer.parseInt(parts[3]);
            int checkedCount = Integer.bitCount(checks);
            // After begin, every check change flips one bit. One extra mutation over the
            // minimum cannot have the required parity; a prior complete stop costs at least two.
            if (revision < 0 || active < 0 || active > 1 || checks < 0 || checks > ALL_BITS
                    || (active == 0 && (checks != 0 || revision == 1))
                    || (active == 1 && (revision <= checkedCount || revision == checkedCount + 2))) {
                return Optional.empty();
            }
            FamilyPitstop restored = new FamilyPitstop(revision, active == 1, checks);
            return restored.encode().equals(encoded) ? Optional.of(restored) : Optional.empty();
        } catch (NumberFormatException invalid) {
            return Optional.empty();
        }
    }
}
