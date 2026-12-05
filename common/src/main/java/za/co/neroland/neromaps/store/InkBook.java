package za.co.neroland.neromaps.store;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * One player's ink sheets (schema 2, optional): at most {@link InkLimits#MAX_SHEETS}, each with an id unique within
 * the record. Mutable; changed only through {@link MapPlayerState}, which marks the store dirty. Reading a stored book
 * drops sheets with a bad or repeated id and truncates past the caps; it never fails.
 */
public final class InkBook {

    public static final Codec<InkBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            InkSheet.CODEC.listOf().optionalFieldOf("sheets", List.of()).forGetter(b -> b.sheets),
            Codec.INT.optionalFieldOf("next", 1).forGetter(b -> b.nextId)
    ).apply(i, InkBook::new));

    private final List<InkSheet> sheets;
    private int nextId;

    public InkBook() {
        this.sheets = new ArrayList<>();
        this.nextId = 1;
    }

    private InkBook(List<InkSheet> stored, int nextId) {
        this.sheets = new ArrayList<>();
        this.nextId = Math.max(1, nextId);
        Set<Integer> seen = new HashSet<>();
        for (InkSheet s : stored) {
            if (sheets.size() >= InkLimits.MAX_SHEETS) {
                break;
            }
            if (s.id() > 0 && seen.add(s.id())) {
                sheets.add(s);
                this.nextId = Math.max(this.nextId, s.id() + 1);
            }
        }
    }

    public boolean isEmpty() {
        return sheets.isEmpty();
    }

    public List<InkSheet> sheets() {
        return Collections.unmodifiableList(sheets);
    }

    public Optional<InkSheet> sheet(int id) {
        for (InkSheet s : sheets) {
            if (s.id() == id) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }

    /** Items on every sheet together (export summary). */
    public int itemCount() {
        int n = 0;
        for (InkSheet s : sheets) {
            n += s.items().size();
        }
        return n;
    }

    /** Adds a new empty sheet and returns its id, or -1 when the sheet cap is reached. */
    int create(String name, String dimension, int colour) {
        if (!InkLimits.sheetFits(sheets.size())) {
            return -1;
        }
        int id = nextId++;
        sheets.add(new InkSheet(id, name, dimension, colour, true, List.of()));
        return id;
    }

    /** Replaces the sheet with {@code s.id()}; false when there is none. */
    boolean replace(InkSheet s) {
        for (int i = 0; i < sheets.size(); i++) {
            if (sheets.get(i).id() == s.id()) {
                sheets.set(i, s);
                return true;
            }
        }
        return false;
    }

    boolean remove(int id) {
        return sheets.removeIf(s -> s.id() == id);
    }
}
