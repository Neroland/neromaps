package za.co.neroland.neromaps.server.tiles;

/**
 * Why server capture runs or rests this tick, pure. Capture runs only while the {@code serverCapture} policy is on and
 * something needs server tiles: a loaded wall map, a recent tile request (the app, a shared map), or time-lapse. Time-lapse
 * counts while its policy and {@code timelapseCapture} are on and at least one player is online, so a world builds its
 * own history in singleplayer and on servers where nobody uses the app. The budgets are the same whatever the reason.
 */
public final class CaptureDemand {

    /** The reason, in the order it is decided. Numbers and words only: never a player. */
    public enum Reason {
        /** {@code serverCapture} is off: nothing is captured. */
        OFF(false, "off"),
        /** A wall map or map table is loaded. */
        WALL_MAP(true, "wall_map"),
        /** Server tiles were asked for within {@code captureDemandMinutes}. */
        REQUEST(true, "request"),
        /** Time-lapse is on and someone is online. */
        TIMELAPSE(true, "timelapse"),
        /** Time-lapse would capture, but nobody is online. */
        NOBODY_ONLINE(false, "nobody_online"),
        /** Nothing needs server tiles (time-lapse or {@code timelapseCapture} off, no request, no wall map). */
        NO_DEMAND(false, "no_demand");

        private final boolean capturing;
        private final String key;

        Reason(boolean capturing, String key) {
            this.capturing = capturing;
            this.key = key;
        }

        public boolean capturing() {
            return capturing;
        }

        /** The suffix of its lang key, {@code neromaps.command.timelapse.reason.<key>}. */
        public String key() {
            return key;
        }
    }

    private CaptureDemand() {
    }

    /** Whether time-lapse by itself keeps capture running (policy on, {@code timelapseCapture} on). */
    public static boolean timelapseWants(boolean timelapse, boolean timelapseCapture) {
        return timelapse && timelapseCapture;
    }

    /**
     * The reason capture runs or rests.
     *
     * @param serverCapture    the {@code serverCapture} policy
     * @param timelapse        the {@code timelapse} policy
     * @param timelapseCapture the {@code timelapseCapture} server setting
     * @param playersOnline    how many players are online (a count, nothing else)
     * @param wallMaps         loaded wall maps and map tables
     * @param recentRequest    server tiles were asked for within {@code captureDemandMinutes}
     */
    public static Reason reason(boolean serverCapture, boolean timelapse, boolean timelapseCapture, int playersOnline,
            int wallMaps, boolean recentRequest) {
        if (!serverCapture) {
            return Reason.OFF;
        }
        if (wallMaps > 0) {
            return Reason.WALL_MAP;
        }
        if (recentRequest) {
            return Reason.REQUEST;
        }
        if (timelapseWants(timelapse, timelapseCapture)) {
            return playersOnline > 0 ? Reason.TIMELAPSE : Reason.NOBODY_ONLINE;
        }
        return Reason.NO_DEMAND;
    }

    /**
     * Whether chunks around players are queued once per server session for a first capture, so already explored
     * terrain gets a baseline that later changes can be compared with. Only for time-lapse: the other reasons capture
     * what changes or what is asked for.
     */
    public static boolean baseline(boolean serverCapture, boolean timelapse, boolean timelapseCapture) {
        return serverCapture && timelapseWants(timelapse, timelapseCapture);
    }
}
