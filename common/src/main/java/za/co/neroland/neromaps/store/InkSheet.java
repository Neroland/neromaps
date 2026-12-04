package za.co.neroland.neromaps.store;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import za.co.neroland.neromaps.text.NameFilter;

/**
 * One named ink sheet: a layer of strokes, zones and notes in one dimension, the player's own content. The name is
 * filtered ({@link NameFilter}, at most 32 characters); {@code colour} is the default colour for new items;
 * {@code visible} is whether the owner's map draws it. Immutable; the compact constructor drops invalid items and
 * truncates to {@link InkLimits#MAX_ITEMS} items and {@link InkLimits#MAX_SHEET_POINTS} points.
 *
 * @param id unique within the owner's record, assigned by the server
 */
public record InkSheet(int id, String name, String dimension, int colour, boolean visible, List<InkItem> items) {

    public static final String DEFAULT_DIMENSION = "minecraft:overworld";

    public static final Codec<InkSheet> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(InkSheet::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(InkSheet::name),
            Codec.STRING.optionalFieldOf("dim", DEFAULT_DIMENSION).forGetter(InkSheet::dimension),
            Codec.INT.optionalFieldOf("colour", 0xE69F00).forGetter(InkSheet::colour),
            Codec.BOOL.optionalFieldOf("visible", true).forGetter(InkSheet::visible),
            InkItem.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(InkSheet::items)
    ).apply(i, InkSheet::new));

    public InkSheet {
        name = NameFilter.clean(name);
        dimension = Waypoint.cleanId(dimension, DEFAULT_DIMENSION);
        colour &= 0xFFFFFF;
        items = capped(items);
    }

    /** Keeps the valid items, in order, until either sheet cap is reached. */
    static List<InkItem> capped(List<InkItem> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<InkItem> out = new ArrayList<>(Math.min(items.size(), InkLimits.MAX_ITEMS));
        int total = 0;
        for (InkItem it : items) {
            if (it == null || !it.valid()) {
                continue;
            }
            if (!InkLimits.itemFits(out.size(), total, it.pointCount())) {
                break;
            }
            out.add(it);
            total += it.pointCount();
        }
        return List.copyOf(out);
    }

    /** All points on the sheet. */
    public int pointTotal() {
        int t = 0;
        for (InkItem it : items) {
            t += it.pointCount();
        }
        return t;
    }

    public InkSheet withName(String value) {
        return new InkSheet(id, value, dimension, colour, visible, items);
    }

    public InkSheet withVisible(boolean value) {
        return new InkSheet(id, name, dimension, colour, value, items);
    }

    public InkSheet withItems(List<InkItem> value) {
        return new InkSheet(id, name, dimension, colour, visible, value);
    }

    @Override
    public String toString() {
        // no name and no coordinates in any log line that formats a sheet
        return "InkSheet[" + id + ", " + items.size() + " items]";
    }
}
