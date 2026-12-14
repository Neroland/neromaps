package za.co.neroland.neromaps.registry;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.nerolandcore.registry.RegistrationProvider;
import za.co.neroland.nerolandcore.registry.RegistrationProvider.RegistryEntry;

import za.co.neroland.neromaps.NeroMapsCommon;

/**
 * NeroMaps' own creative tab, registered cross-loader through Neroland Core's {@link RegistrationProvider} over
 * the vanilla {@code CREATIVE_MODE_TAB} registry. Every Nero mod owns its tab; nothing is added to Core's
 * "Neroland" tab, which lists Core's own items only.
 *
 * <p>The icon is the filled Atlas.
 */
public final class ModCreativeTab {

    public static final RegistrationProvider<CreativeModeTab> TABS =
            RegistrationProvider.get(Registries.CREATIVE_MODE_TAB, NeroMapsCommon.MOD_ID);

    /** Item suppliers in display order, drained into the tab when it is built. */
    private static final List<Supplier<? extends ItemLike>> CONTENTS = new ArrayList<>();

    // NOTE: vanilla CreativeModeTab.builder takes (Row, column); the no-arg overload and withTabsBefore/After are
    // NeoForge-only extensions, so they are avoided here (common = raw vanilla).
    public static final RegistryEntry<CreativeModeTab> NEROMAPS = TABS.register("neromaps",
            key -> CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0)
                    .title(Component.translatable("itemGroup.neromaps"))
                    .icon(() -> {
                        ItemLike icon = resolve(ModItems.ATLAS::get);
                        return icon != null ? new ItemStack(icon) : ItemStack.EMPTY;
                    })
                    .displayItems((params, output) -> CONTENTS.forEach(s -> {
                        ItemLike item = resolve(s);
                        if (item != null) {
                            output.accept(item);
                        }
                    }))
                    .build());

    private ModCreativeTab() {
    }

    /** Logs the "unbound entry skipped" warning once per session, not once per item. */
    private static final AtomicBoolean UNBOUND_LOGGED = new AtomicBoolean();

    /**
     * Resolves a tab entry, or returns {@code null} when its registry object is not bound. On Forge a client that
     * joins a server without NeroMaps (the minimap runs client-side) has every NeroMaps id removed by registry sync,
     * so {@code RegistryObject.get()} throws when the tab is built. Skip the entry instead of crashing the creative
     * inventory (MC-NEROMAPS-3).
     */
    private static @Nullable ItemLike resolve(Supplier<? extends ItemLike> supplier) {
        try {
            return supplier.get();
        } catch (RuntimeException e) {
            if (UNBOUND_LOGGED.compareAndSet(false, true)) {
                NeroMapsCommon.LOGGER.warn("[NeroMaps] Skipping creative-tab entries that are not registered in this"
                        + " session (is the server running without NeroMaps?)");
            }
            return null;
        }
    }

    /** Append an item to the NeroMaps tab. Call during common init, before tabs are built. */
    public static void add(Supplier<? extends ItemLike> item) {
        CONTENTS.add(item);
    }

    /** Forces the tab registration (common init step 3, last). Items queue themselves with {@link #add}. */
    public static void init() {
        NeroMapsCommon.LOGGER.debug("[NeroMaps] creative tab registered ({} item(s))", CONTENTS.size());
    }
}
