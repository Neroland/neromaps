package za.co.neroland.neromaps.network;

/**
 * Where clientbound payloads land. Common code only sees this interface; the client installs its implementation at
 * client init, so no client class loads on a dedicated server. Until then every payload is ignored.
 */
public interface ClientSink {

    ClientSink NONE = new ClientSink() { };

    default void hello(Payloads.Hello p) { }

    default void waypoints(Payloads.Waypoints p) { }

    default void shares(Payloads.Shares p) { }

    default void positions(Payloads.Positions p) { }

    default void notice(Payloads.Notice p) { }

    default void spawnPoints(Payloads.SpawnPoints p) { }

    default void layerCatalogue(Payloads.LayerCatalogue p) { }

    default void layerDelta(Payloads.LayerDelta p) { }

    default void dimensionBadges(Payloads.DimensionBadges p) { }

    default void tile(Payloads.TileData p) { }

    default void perf(Payloads.Perf p) { }

    default void signpostOpen(Payloads.SignpostOpen p) { }

    default void export(Payloads.Export p) { }

    // --- protocol 2 ---------------------------------------------------------------------------------------------

    default void fieldCatalogue(Payloads.FieldCatalogue p) { }

    default void fieldData(Payloads.FieldData p) { }

    default void ranges(Payloads.Ranges p) { }

    default void systemChart(Payloads.SystemChart p) { }

    default void locatedAlert(Payloads.LocatedAlert p) { }

    default void cardAnswer(Payloads.CardAnswer p) { }

    default void cardResult(Payloads.CardResult p) { }

    default void pinged(Payloads.Pinged p) { }

    // --- map ink ------------------------------------------------------------------------------------------------

    default void inkIndex(Payloads.InkIndex p) { }

    default void inkSheet(Payloads.InkSheetData p) { }

    default void inkPrintOpen(Payloads.InkPrintOpen p) { }

    // --- time-lapse ---------------------------------------------------------------------------------------------

    default void historyDates(Payloads.HistoryDates p) { }

    default void historyTile(Payloads.HistoryTile p) { }

    // --- wall maps with pooled charts, and the Planet Globe ----------------------------------------------------

    default void wallTile(Payloads.WallTileData p) { }

    /**
     * Opens the world map on {@code dimension} when it can show it (a sneak-use on a Planet Globe, called on the
     * client thread by the block itself); does nothing otherwise.
     */
    default void openWorldMap(String dimension) { }

    /** The installed sink. */
    final class Holder {
        static volatile ClientSink sink = NONE;

        private Holder() {
        }

        public static void install(ClientSink s) {
            sink = s == null ? NONE : s;
        }

        public static ClientSink get() {
            return sink;
        }
    }
}
