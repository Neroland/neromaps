package za.co.neroland.neromaps.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
//? if <1.20.5 {
/*import net.minecraft.world.level.Level;
*///?}

import za.co.neroland.neromaps.registry.ModDataComponents;

/**
 * A Chart Fragment: one piece of a chart another mod hands out (loot, rewards). It does nothing on its own; every
 * piece of a set joined at the Cartography Desk's Join tab makes the Chart ({@link ChartJoin}). The tooltip says
 * which piece it is, how much ground the whole chart covers and whether it marks a place, never where.
 */
public final class ChartFragmentItem extends Item {

    public ChartFragmentItem(Properties properties) {
        super(properties);
    }

    /** The fragment on a stack; {@link ChartFragment#UNREADABLE} when it has none. */
    public static ChartFragment data(ItemStack stack) {
        ChartFragment f = stack.get(ModDataComponents.CHART_FRAGMENT.get());
        return f == null ? ChartFragment.UNREADABLE : f;
    }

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
        ChartFragment f = data(stack);
        if (!f.readable()) {
            tooltip.accept(Component.translatable("item.neromaps.chart_fragment.unreadable")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        tooltip.accept(Component.translatable("item.neromaps.chart_fragment.piece", f.index(), f.count())
                .withStyle(ChatFormatting.GOLD));
        ChartData c = f.chart();
        tooltip.accept(Component.translatable("item.neromaps.chart.chunks", c.chunkCount())
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable(c.mark() != null ? "item.neromaps.chart_fragment.marks"
                : "item.neromaps.chart.no_mark").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("item.neromaps.chart.dimension", ChartItem.dimensionName(c.dimension()))
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.accept(Component.translatable("item.neromaps.chart_fragment.tooltip")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
