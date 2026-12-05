package za.co.neroland.neromaps.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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

import za.co.neroland.neromaps.compat.PlayerMessages;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.registry.ModSounds;
import za.co.neroland.neromaps.server.layers.FieldService;

/**
 * The Survey Kit: use it to take a reading of every measured-only field (radiation, ore richness, ...) around you. The
 * server marks your chunk and the chunks next to it as measured for each such field in this dimension, in your own
 * record ({@link FieldService#survey}); the values themselves stay with the mod that owns each field and are asked
 * again whenever the map is drawn. The stack holds nothing: no owner, no reading, no time. It only reveals map data and never
 * gates anything.
 */
public final class SurveyKitItem extends Item {

    public SurveyKitItem(Properties properties) {
        super(properties);
    }

    private void act(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide() || !(player instanceof ServerPlayer sp)) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        //? if >=1.21.2 {
        player.getCooldowns().addCooldown(stack, SurveyRules.COOLDOWN_TICKS);
        //?} else {
        /*player.getCooldowns().addCooldown(this, SurveyRules.COOLDOWN_TICKS);
        *///?}
        SurveyRules.Plan plan = FieldService.survey(sp);
        switch (plan.outcome()) {
            case LOCKED -> PlayerMessages.overlay(player,
                    Component.translatable(PolicySnapshot.Feature.FIELDS.lockKey()));
            case NOTHING -> PlayerMessages.overlay(player, Component.translatable("item.neromaps.survey_kit.nothing"));
            case MEASURED -> {
                SoundEvent e = ModSounds.get("survey.ping");
                if (e != null) {
                    sp.level().playSound(null, sp.blockPosition(), e, SoundSource.PLAYERS, 0.8f, 1f);
                }
                PlayerMessages.overlay(player,
                        Component.translatable("item.neromaps.survey_kit.measured", plan.count()));
            }
        }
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
        tooltip.accept(Component.translatable("item.neromaps.survey_kit.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
