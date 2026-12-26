package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.function.Predicate;

/** Moving several channel slots at once, with slots the radio has locked staying where they are. */
final class SlotMoves {
    private SlotMoves() {
    }

    /**
     * Takes the slots at picked out of list (keeping their order) and puts them back together starting at
     * position to, the others shifting to make room. Returns the new list, or null if the block wouldn't fit
     * or would move a locked slot.
     */
    static <T> List<T> moveBlock(List<T> list, SortedSet<Integer> picked, int to, Predicate<T> locked) {
        if (picked.isEmpty() || to < 0 || to + picked.size() > list.size()) return null;
        List<T> block = new ArrayList<>();
        List<T> rest = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (picked.contains(i)) {
                if (locked.test(list.get(i))) return null;
                block.add(list.get(i));
            } else {
                rest.add(list.get(i));
            }
        }
        List<T> out = new ArrayList<>(rest);
        out.addAll(to, block);
        for (int i = 0; i < list.size(); i++) {
            if (locked.test(list.get(i)) && out.get(i) != list.get(i)) return null;
        }
        return out;
    }
}
