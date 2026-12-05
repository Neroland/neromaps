package za.co.neroland.neromaps.item;

import java.util.List;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
//? if >=1.21.2 {
import net.minecraft.world.InteractionResult;
//?} else {
/*import net.minecraft.world.InteractionResultHolder;
*///?}
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import za.co.neroland.neromaps.compat.PlayerMessages;
import za.co.neroland.neromaps.config.NeroMapsConfig;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.registry.ModDataComponents;
import za.co.neroland.neromaps.registry.ModSounds;
import za.co.neroland.neromaps.server.MapServer;
import za.co.neroland.neromaps.server.ServerHandlers;
import za.co.neroland.neromaps.server.tiles.CaptureService;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.store.PlayerStore;
import za.co.neroland.neromaps.store.Waypoint;

/**
 * The Chart: use it to read it. Reading marks every chunk it covers as explored in the reader's own map and adds its
 * mark, if any, as an ordinary waypoint ({@link ChartRules}). The chart is not used up, so it can be passed on; the
 * stack carries no owner, author or time ({@link ChartData}). A 2 second cooldown keeps it from being spammed. All of
 * it resolves on the server; while the {@code charts} policy is off a chart does nothing.
 */
public final class ChartItem extends Item {

    /** The colour a chart mark's waypoint gets (parchment ochre). */
    public static final int MARK_COLOUR = 0xD8A24A;

    public ChartItem(Properties properties) {
        super(properties);
    }

    /** The chart on a stack; {@link ChartData#UNREADABLE} when it has none. */
    public static ChartData data(ItemStack stack) {
        ChartData d = stack.get(ModDataComponents.CHART.get());
        return d == null ? ChartData.UNREADABLE : d;
    }

    private void act(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide() || !(player instanceof ServerPlayer sp)) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        //? if >=1.21.2 {
        player.getCooldowns().addCooldown(stack, ChartRules.COOLDOWN_TICKS);
        //?} else {
        /*player.getCooldowns().addCooldown(this, ChartRules.COOLDOWN_TICKS);
        *///?}
        if (!MapServer.policy().charts()) {
            PlayerMessages.overlay(player, Component.translatable(PolicySnapshot.Feature.CHARTS.lockKey()));
            return;
        }
        ChartData chart = data(stack);
        if (!chart.readable()) {
            PlayerMessages.overlay(player, Component.translatable("item.neromaps.chart.unreadable_use"));
            return;
        }
        MinecraftServer server = sp.level().getServer();
        ServerLevel target = levelOf(server, chart.dimension());
        if (target == null) {
            PlayerMessages.overlay(player, Component.translatable("item.neromaps.chart.unknown_dimension"));
            return;
        }
        read(server, sp, target, chart);
    }

    /** Reads {@code chart} for {@code sp}: coverage first, then the mark. Idempotent. */
    static void read(MinecraftServer server, ServerPlayer sp, ServerLevel target, ChartData chart) {
        MapPlayerState state = PlayerStore.get(server);
        int maxRegions = NeroMapsConfig.maxExploredRegions();
        int fresh = ChartRules.applyCoverage(chart, (cx, cz) -> {
            if (state.markExplored(sp.getUUID(), chart.dimension(), cx, cz, maxRegions)) {
                CaptureService.explored(target, cx, cz);
                return true;
            }
            return false;
        });
        List<Waypoint> own = state.record(sp.getUUID()).waypoints();
        ChartRules.MarkOutcome mark = ChartRules.markPlan(chart, own, NeroMapsConfig.waypointLimit());
        if (mark == ChartRules.MarkOutcome.ADDED) {
            ChartData.Mark m = chart.mark();
            String resolved = m.translated() ? Language.getInstance().getOrDefault(m.label()) : null;
            String name = ChartRules.waypointName(m, resolved);
            int y = m.y().isPresent() ? m.y().getAsInt() : groundY(target, m.x(), m.z(), sp.getBlockY());
            Waypoint w = new Waypoint(0, Waypoint.DEFAULT_SET, name, MARK_COLOUR, Waypoint.DEFAULT_ICON,
                    chart.dimension(), m.x(), y, m.z(), false, true, true);
            if (ServerHandlers.create(server, sp, w) < 0) {
                mark = ChartRules.MarkOutcome.REFUSED;
            }
        }
        sound(sp, fresh > 0 || mark == ChartRules.MarkOutcome.ADDED ? "atlas.merge" : "ui.click");
        Component msg = fresh > 0 ? Component.translatable("item.neromaps.chart.read", fresh)
                : Component.translatable("item.neromaps.chart.nothing_new");
        switch (mark) {
            case ADDED -> msg = Component.translatable("item.neromaps.chart.read_marked", msg);
            case LIMIT -> msg = Component.translatable("item.neromaps.chart.read_mark_full", msg,
                    NeroMapsConfig.waypointLimit());
            default -> { }
        }
        PlayerMessages.overlay(sp, msg);
    }

    /** The level with this dimension id, or null when the server has none. */
    static @Nullable ServerLevel levelOf(MinecraftServer server, String dimension) {
        for (ServerLevel l : server.getAllLevels()) {
            if (l.dimension().identifier().toString().equals(dimension)) {
                return l;
            }
        }
        return null;
    }

    /** The surface height at a column when its chunk is already loaded; otherwise the reader's own height. */
    private static int groundY(ServerLevel level, int x, int z, int fallback) {
        if (level.hasChunk(x >> 4, z >> 4)) {
            return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        }
        return fallback;
    }

    private static void sound(ServerPlayer p, String key) {
        SoundEvent e = ModSounds.get(key);
        if (e != null) {
            p.level().playSound(null, p.blockPosition(), e, SoundSource.PLAYERS, 0.8f, 1f);
        }
    }

    // --- tooltip --------------------------------------------------------------------------------------------------

    /** The chart's tooltip lines: chunk count, whether it marks a place, the dimension. Never coordinates. */
    public static void describe(ChartData chart, Consumer<Component> tooltip) {
        if (!chart.readable()) {
            tooltip.accept(Component.translatable("item.neromaps.chart.unreadable").withStyle(ChatFormatting.RED));
            return;
        }
        tooltip.accept(Component.translatable("item.neromaps.chart.chunks", chart.chunkCount())
                .withStyle(ChatFormatting.GRAY));
        ChartData.Mark m = chart.mark();
        if (m == null) {
            tooltip.accept(Component.translatable("item.neromaps.chart.no_mark").withStyle(ChatFormatting.GRAY));
        } else {
            Component label = m.translated() ? Component.translatable(m.label()) : Component.literal(m.label());
            tooltip.accept(Component.translatable("item.neromaps.chart.mark", label).withStyle(ChatFormatting.GRAY));
        }
        tooltip.accept(Component.translatable("item.neromaps.chart.dimension", dimensionName(chart.dimension()))
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    public static Component dimensionName(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        return Component.translatableWithFallback("gui.neromaps.dimension." + id.replace(':', '.'), path);
    }

    /**
     * Used on a Wall Map: the chart is pinned to the wall's pooled coverage instead of being read (the chart is kept).
     * Anywhere else the chart is read as usual.
     */
    @Override
    public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context) {
        Level level = context.getLevel();
        net.minecraft.core.BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof za.co.neroland.neromaps.block.WallMapBlockEntity be)) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        if (!level.isClientSide() && context.getPlayer() instanceof ServerPlayer sp) {
            za.co.neroland.neromaps.survival.SurvivalHandlers.poolChart(sp, pos, be, data(context.getItemInHand()));
        }
        //? if >=1.21.2 {
        return net.minecraft.world.InteractionResult.SUCCESS;
        //?} else {
        /*return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide());
        *///?}
    }

    //? if >=1.21.2 {
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        act(level, player, hand);
        return InteractionResult.SUCCESS;
    }
    //?} else {
    /*@Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        act(level, player, hand);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
    }
    *///?}

    //? if >=1.21.5 {
    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context,
            net.minecraft.world.item.component.TooltipDisplay display,
            java.util.function.Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
    //?} else if >=1.20.5 {
    /*@Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, java.util.List<Component> lines,
            TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        java.util.function.Consumer<Component> tooltip = lines::add;
    *///?} else {
    /*@Override
    public void appendHoverText(ItemStack stack, @org.jetbrains.annotations.Nullable Level level,
            java.util.List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        java.util.function.Consumer<Component> tooltip = lines::add;
    *///?}
        describe(data(stack), tooltip);
        tooltip.accept(Component.translatable("item.neromaps.chart.tooltip").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.accept(Component.translatable("item.neromaps.chart.tooltip_wall").withStyle(ChatFormatting.DARK_GRAY));
    }
}
