package za.co.neroland.neromaps.network;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import za.co.neroland.neromaps.platform.Services;
import za.co.neroland.neromaps.server.ServerHandlers;

/**
 * NeroMaps' own payload channel, {@code neromaps:main} (Forge channel name; NeoForge and Fabric register each payload
 * type under {@code neromaps:<name>}). Every payload is declared in {@link #init()} (common init step 6), before any
 * loader builds its channel. Core's network is never reused. Serverbound handlers receive the sending
 * {@link ServerPlayer}, run on the server thread, and validate everything against that sender.
 */
public final class MapNetwork {

    public record Clientbound<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
            StreamCodec<? super FriendlyByteBuf, T> codec, Consumer<T> handler) { }

    public record Serverbound<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
            StreamCodec<? super FriendlyByteBuf, T> codec, BiConsumer<T, ServerPlayer> handler) { }

    public static final String CHANNEL = "main";
    public static final String PROTOCOL_VERSION = "1";
    private static final List<Clientbound<?>> CLIENTBOUND = new ArrayList<>();
    private static final List<Serverbound<?>> SERVERBOUND = new ArrayList<>();
    private static final AtomicBoolean DECLARED = new AtomicBoolean();

    private MapNetwork() {
    }

    private static <T extends CustomPacketPayload> void clientbound(CustomPacketPayload.Type<T> type,
            StreamCodec<? super FriendlyByteBuf, T> codec, Consumer<T> handler) {
        CLIENTBOUND.add(new Clientbound<>(type, codec, handler));
    }

    private static <T extends CustomPacketPayload> void serverbound(CustomPacketPayload.Type<T> type,
            StreamCodec<? super FriendlyByteBuf, T> codec, BiConsumer<T, ServerPlayer> handler) {
        SERVERBOUND.add(new Serverbound<>(type, codec, handler));
    }

    public static List<Clientbound<?>> clientbound() {
        return Collections.unmodifiableList(CLIENTBOUND);
    }

    public static List<Serverbound<?>> serverbound() {
        return Collections.unmodifiableList(SERVERBOUND);
    }

    public static boolean hasPayloads() {
        return !CLIENTBOUND.isEmpty() || !SERVERBOUND.isEmpty();
    }

    public static void init() {
        if (!DECLARED.compareAndSet(false, true)) {
            return;
        }
        serverbound(Payloads.WaypointEdit.TYPE, Payloads.WaypointEdit.STREAM_CODEC, ServerHandlers::waypointEdit);
        serverbound(Payloads.ShareAction.TYPE, Payloads.ShareAction.STREAM_CODEC, ServerHandlers::shareAction);
        serverbound(Payloads.PrivacySet.TYPE, Payloads.PrivacySet.STREAM_CODEC, ServerHandlers::privacy);
        serverbound(Payloads.LayerView.TYPE, Payloads.LayerView.STREAM_CODEC, ServerHandlers::layerView);
        serverbound(Payloads.TileRequest.TYPE, Payloads.TileRequest.STREAM_CODEC, ServerHandlers::tileRequest);
        serverbound(Payloads.DeskLabel.TYPE, Payloads.DeskLabel.STREAM_CODEC,
                za.co.neroland.neromaps.survival.SurvivalHandlers::deskLabel);
        serverbound(Payloads.SignpostEdit.TYPE, Payloads.SignpostEdit.STREAM_CODEC,
                za.co.neroland.neromaps.survival.SurvivalHandlers::signpostEdit);
        serverbound(Payloads.DeskChartMark.TYPE, Payloads.DeskChartMark.STREAM_CODEC,
                za.co.neroland.neromaps.survival.SurvivalHandlers::deskChartMark);
        // protocol 2 (NeroMaps 1.0); a client sends these only to a server whose hello said 2
        serverbound(Payloads.ClientHello.TYPE, Payloads.ClientHello.STREAM_CODEC, ServerHandlers::clientHello);
        serverbound(Payloads.FieldRequest.TYPE, Payloads.FieldRequest.STREAM_CODEC, ServerHandlers::fieldRequest);
        serverbound(Payloads.SystemRequest.TYPE, Payloads.SystemRequest.STREAM_CODEC, ServerHandlers::systemRequest);
        serverbound(Payloads.CardRequest.TYPE, Payloads.CardRequest.STREAM_CODEC, ServerHandlers::cardRequest);
        serverbound(Payloads.CardAction.TYPE, Payloads.CardAction.STREAM_CODEC, ServerHandlers::cardAction);
        serverbound(Payloads.Ping.TYPE, Payloads.Ping.STREAM_CODEC, ServerHandlers::ping);
        // map ink (protocol 2; refused, and nothing sent, while the mapInk policy is off)
        serverbound(Payloads.InkEdit.TYPE, Payloads.InkEdit.STREAM_CODEC, ServerHandlers::inkEdit);
        serverbound(Payloads.InkAdd.TYPE, Payloads.InkAdd.STREAM_CODEC, ServerHandlers::inkAdd);
        serverbound(Payloads.InkPrint.TYPE, Payloads.InkPrint.STREAM_CODEC,
                za.co.neroland.neromaps.survival.SurvivalHandlers::inkPrint);
        // time-lapse (protocol 2; nothing answered while the timelapse policy is off)
        serverbound(Payloads.HistoryDatesRequest.TYPE, Payloads.HistoryDatesRequest.STREAM_CODEC,
                ServerHandlers::historyDates);
        serverbound(Payloads.HistoryTileRequest.TYPE, Payloads.HistoryTileRequest.STREAM_CODEC,
                ServerHandlers::historyTiles);
        // wall maps with pooled charts (protocol 2; nothing answered while the charts policy is off)
        serverbound(Payloads.WallTileRequest.TYPE, Payloads.WallTileRequest.STREAM_CODEC,
                ServerHandlers::wallTileRequest);

        clientbound(Payloads.Hello.TYPE, Payloads.Hello.STREAM_CODEC, p -> ClientSink.Holder.get().hello(p));
        clientbound(Payloads.Waypoints.TYPE, Payloads.Waypoints.STREAM_CODEC,
                p -> ClientSink.Holder.get().waypoints(p));
        clientbound(Payloads.Shares.TYPE, Payloads.Shares.STREAM_CODEC, p -> ClientSink.Holder.get().shares(p));
        clientbound(Payloads.Positions.TYPE, Payloads.Positions.STREAM_CODEC,
                p -> ClientSink.Holder.get().positions(p));
        clientbound(Payloads.Notice.TYPE, Payloads.Notice.STREAM_CODEC, p -> ClientSink.Holder.get().notice(p));
        clientbound(Payloads.LayerCatalogue.TYPE, Payloads.LayerCatalogue.STREAM_CODEC,
                p -> ClientSink.Holder.get().layerCatalogue(p));
        clientbound(Payloads.LayerDelta.TYPE, Payloads.LayerDelta.STREAM_CODEC,
                p -> ClientSink.Holder.get().layerDelta(p));
        clientbound(Payloads.DimensionBadges.TYPE, Payloads.DimensionBadges.STREAM_CODEC,
                p -> ClientSink.Holder.get().dimensionBadges(p));
        clientbound(Payloads.TileData.TYPE, Payloads.TileData.STREAM_CODEC, p -> ClientSink.Holder.get().tile(p));
        clientbound(Payloads.Perf.TYPE, Payloads.Perf.STREAM_CODEC, p -> ClientSink.Holder.get().perf(p));
        clientbound(Payloads.SignpostOpen.TYPE, Payloads.SignpostOpen.STREAM_CODEC,
                p -> ClientSink.Holder.get().signpostOpen(p));
        clientbound(Payloads.Export.TYPE, Payloads.Export.STREAM_CODEC, p -> ClientSink.Holder.get().export(p));
        // protocol 2 (NeroMaps 1.0); the server sends these only to a client that announced 2
        clientbound(Payloads.LayerDeltaV2.TYPE, Payloads.LayerDeltaV2.STREAM_CODEC,
                p -> ClientSink.Holder.get().layerDelta(p.asDelta()));
        clientbound(Payloads.FieldCatalogue.TYPE, Payloads.FieldCatalogue.STREAM_CODEC,
                p -> ClientSink.Holder.get().fieldCatalogue(p));
        clientbound(Payloads.FieldData.TYPE, Payloads.FieldData.STREAM_CODEC,
                p -> ClientSink.Holder.get().fieldData(p));
        clientbound(Payloads.Ranges.TYPE, Payloads.Ranges.STREAM_CODEC, p -> ClientSink.Holder.get().ranges(p));
        clientbound(Payloads.SystemChart.TYPE, Payloads.SystemChart.STREAM_CODEC,
                p -> ClientSink.Holder.get().systemChart(p));
        clientbound(Payloads.LocatedAlert.TYPE, Payloads.LocatedAlert.STREAM_CODEC,
                p -> ClientSink.Holder.get().locatedAlert(p));
        clientbound(Payloads.CardAnswer.TYPE, Payloads.CardAnswer.STREAM_CODEC,
                p -> ClientSink.Holder.get().cardAnswer(p));
        clientbound(Payloads.CardResult.TYPE, Payloads.CardResult.STREAM_CODEC,
                p -> ClientSink.Holder.get().cardResult(p));
        clientbound(Payloads.Pinged.TYPE, Payloads.Pinged.STREAM_CODEC, p -> ClientSink.Holder.get().pinged(p));
        clientbound(Payloads.InkIndex.TYPE, Payloads.InkIndex.STREAM_CODEC, p -> ClientSink.Holder.get().inkIndex(p));
        clientbound(Payloads.InkSheetData.TYPE, Payloads.InkSheetData.STREAM_CODEC,
                p -> ClientSink.Holder.get().inkSheet(p));
        clientbound(Payloads.InkPrintOpen.TYPE, Payloads.InkPrintOpen.STREAM_CODEC,
                p -> ClientSink.Holder.get().inkPrintOpen(p));
        clientbound(Payloads.HistoryDates.TYPE, Payloads.HistoryDates.STREAM_CODEC,
                p -> ClientSink.Holder.get().historyDates(p));
        clientbound(Payloads.HistoryTile.TYPE, Payloads.HistoryTile.STREAM_CODEC,
                p -> ClientSink.Holder.get().historyTile(p));
        clientbound(Payloads.WallTileData.TYPE, Payloads.WallTileData.STREAM_CODEC,
                p -> ClientSink.Holder.get().wallTile(p));
        // protocol 3 (NeroMaps 1.3): sent only to a client that announced protocol 3; declared last so the
        // Forge discriminators of every earlier payload stay the same
        clientbound(Payloads.SpawnPoints.TYPE, Payloads.SpawnPoints.STREAM_CODEC,
                p -> ClientSink.Holder.get().spawnPoints(p));
    }

    /** Sends to one player; false when the client has no NeroMaps channel. Never throws. */
    public static boolean send(ServerPlayer player, CustomPacketPayload payload) {
        try {
            return Services.NETWORK.sendToPlayer(player, payload);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
