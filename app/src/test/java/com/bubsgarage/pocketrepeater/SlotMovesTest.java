package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import org.junit.Test;

public class SlotMovesTest {
    private static TreeSet<Integer> set(Integer... i) {
        return new TreeSet<>(Arrays.asList(i));
    }

    @Test
    public void movesABlock() {
        List<String> l = Arrays.asList("A", "B", "C", "D", "E", "F");
        assertEquals(Arrays.asList("A", "C", "E", "B", "D", "F"), SlotMoves.moveBlock(l, set(2, 4), 1, s -> false));
        assertEquals(Arrays.asList("B", "C", "D", "F", "A", "E"), SlotMoves.moveBlock(l, set(0, 4), 4, s -> false));
        assertEquals(Arrays.asList("E", "F", "A", "B", "C", "D"), SlotMoves.moveBlock(l, set(4, 5), 0, s -> false));
        assertNull(SlotMoves.moveBlock(l, set(0, 1), 5, s -> false));   // doesn't fit
        assertNull(SlotMoves.moveBlock(l, set(), 0, s -> false));
    }

    @Test
    public void lockedSlotsStay() {
        List<String> l = Arrays.asList("L1", "L2", "A", "B", "C", "D");   // like a 5G Mini's locked channels
        assertEquals(Arrays.asList("L1", "L2", "C", "D", "A", "B"), SlotMoves.moveBlock(l, set(4, 5), 2, s -> s.startsWith("L")));
        assertNull(SlotMoves.moveBlock(l, set(4, 5), 0, s -> s.startsWith("L")));   // would push the locked ones
        assertNull(SlotMoves.moveBlock(l, set(0), 3, s -> s.startsWith("L")));      // a locked one picked
    }
}
