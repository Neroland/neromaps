package za.co.neroland.neromaps.server;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * The rules for pings, pure so they are tested without a server. A ping is a spot a player marks for the players they
 * share live positions with <b>both ways</b>. It is checked when it arrives and nothing about it is stored: the active
 * count below is memory only and forgets a sender when they leave.
 *
 * <p>Validation is deliberately simple: the spot must be in the sender's current dimension and within
 * {@link #MAX_DISTANCE} blocks (horizontally) of the sender, so a ping can never reveal or probe a place the sender
 * is not near. Spectators may not ping.
 */
public final class PingRules {

    /** Furthest a ping may be from its sender, in blocks, horizontally. */
    public static final int MAX_DISTANCE = 512;
    /** How long a ping shows, in seconds. */
    public static final int TTL_SECONDS = 30;
    /** Most pings one sender may have showing at once. */
    public static final int MAX_ACTIVE = 3;
    /** The block range of the ping keybind's crosshair pick (client side). */
    public static final int PICK_RANGE = 128;

    /** Why a ping was refused, or {@link #OK}. */
    public enum Check {
        OK, POLICY_OFF, SPECTATOR, WRONG_DIMENSION, OUT_OF_WORLD, TOO_FAR, TOO_MANY;

        /** The lang key telling the sender, or null for {@link #OK}. */
        public String key() {
            return this == OK ? null : "neromaps.ping.refused." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private PingRules() {
    }

    /**
     * Checks one ping. {@code senderX}/{@code senderZ} is the sender's block position now; {@code active} is how many of
     * their pings are still showing.
     */
    public static Check check(boolean policyOn, boolean spectator, String senderDimension, int senderX, int senderZ,
            String dimension, int x, int y, int z, int active) {
        if (!policyOn) {
            return Check.POLICY_OFF;
        }
        if (spectator) {
            return Check.SPECTATOR;
        }
        if (senderDimension == null || !senderDimension.equals(dimension)) {
            return Check.WRONG_DIMENSION;
        }
        if (Math.abs((long) x) > ServerHandlers.MAX_COORD || Math.abs((long) z) > ServerHandlers.MAX_COORD
                || Math.abs((long) y) > ServerHandlers.MAX_Y) {
            return Check.OUT_OF_WORLD;
        }
        long dx = (long) x - senderX;
        long dz = (long) z - senderZ;
        if (dx * dx + dz * dz > (long) MAX_DISTANCE * MAX_DISTANCE) {
            return Check.TOO_FAR;
        }
        if (active >= MAX_ACTIVE) {
            return Check.TOO_MANY;
        }
        return Check.OK;
    }

    /**
     * Who receives a ping: every online player other than the sender who shares their live position with the sender
     * <b>and</b> whom the sender shares their live position with, checked now. {@code liveGrant.test(a, b)} is true when
     * {@code a} shares their live position with {@code b}. Nobody while the policy is off.
     */
    public static List<UUID> recipients(UUID sender, Collection<UUID> online, BiPredicate<UUID, UUID> liveGrant,
            boolean policyOn) {
        List<UUID> out = new ArrayList<>();
        if (!policyOn || sender == null || online == null) {
            return out;
        }
        for (UUID other : online) {
            if (other == null || other.equals(sender) || out.contains(other)) {
                continue;
            }
            if (liveGrant.test(sender, other) && liveGrant.test(other, sender)) {
                out.add(other);
            }
        }
        return out;
    }

    /**
     * Each sender's showing pings, by expiry time. Memory only; a sender is forgotten on leave, erasure and server stop.
     */
    public static final class Active {
        private final Map<UUID, long[]> expiries = new HashMap<>();

        /** How many of {@code sender}'s pings are still showing at {@code nowMillis}. */
        public int count(UUID sender, long nowMillis) {
            long[] e = expiries.get(sender);
            if (e == null) {
                return 0;
            }
            int n = 0;
            for (long t : e) {
                if (t > nowMillis) {
                    n++;
                }
            }
            if (n == 0) {
                expiries.remove(sender);
            }
            return n;
        }

        /** Records a ping sent at {@code nowMillis}, replacing an expired slot. */
        public void add(UUID sender, long nowMillis) {
            long[] e = expiries.computeIfAbsent(sender, k -> new long[MAX_ACTIVE]);
            int slot = 0;
            for (int i = 1; i < e.length; i++) {
                if (e[i] < e[slot]) {
                    slot = i;
                }
            }
            e[slot] = nowMillis + TTL_SECONDS * 1000L;
        }

        public void forget(UUID sender) {
            expiries.remove(sender);
        }

        public void clear() {
            expiries.clear();
        }

        /** How many senders are held (for tests). */
        public int size() {
            return expiries.size();
        }
    }
}
