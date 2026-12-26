package com.branrod.crossednomad.entity.ai;

import java.util.Objects;
import net.minecraft.util.math.BlockPos;

/**
 * A one-use preference for a real denied terrain request. It cannot grant a slot,
 * prove a route, or authorize world modification; it only prevents optional work
 * from consuming the same actor's next eligible terrain opportunity.
 */
final class CrossedTerrainAdmissionPreference {
    private final long maxAge;
    private Object authority;
    private BlockPos source;
    private long deniedAt;

    CrossedTerrainAdmissionPreference(long maxAge) {
        if (maxAge < 1) throw new IllegalArgumentException("maxAge");
        this.maxAge = maxAge;
    }

    void noteDenied(Object authority, BlockPos source, long now) {
        if (authority == null || source == null) { clear(); return; }
        this.authority = authority;
        this.source = source.toImmutable();
        this.deniedAt = now;
    }

    boolean consume(Object authority, BlockPos source, long now) {
        boolean eligible = this.source != null && Objects.equals(this.authority, authority)
                && this.source.equals(source) && now >= deniedAt && now - deniedAt <= maxAge;
        clear();
        return eligible;
    }

    void clear() {
        authority = null;
        source = null;
        deniedAt = Long.MIN_VALUE;
    }
}
