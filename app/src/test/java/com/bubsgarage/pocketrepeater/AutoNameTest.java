package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import org.junit.Test;

public class AutoNameTest {
    @Test
    public void names() {
        String[][] cases = {
                {"Escondido", "2M"}, {"San Marcos, CA", "70CM"}, {"Palomar Mountain", "2M"}, {"Poway", "70CM"},
                {"Los Angeles", "2M"}, {"San Luis Obispo", "70CM"}, {"Rancho Bernardo", "2M"}, {"Mt. Woodson", "GMRS"},
                {"Oceanside", "1.25M"}, {"Carlsbad", "2M"}, {"Temecula", "70CM"}, {"Salt Lake City", "2M"},
                {"Lake Havasu City", "70CM"}, {"Big Bear Lake", "2M"}, {"Santee", "GMRS"}, {"", "2M"}};
        for (String[] c : cases) {
            String n = AutoName.name(c[0], c[1]);
            System.out.println(c[0] + " / " + c[1] + " -> \"" + n + "\"");
            assertTrue(n, n.length() <= 10);
            if (!c[0].isEmpty()) assertTrue(n, n.endsWith(" " + AutoName.suffix(c[1])));
            assertTrue(Repeater.validName(n) || c[0].isEmpty());
        }
        assertEquals("POWAY 70", AutoName.name("Poway", "70CM"));
        assertEquals("LA 2M", AutoName.name("Los Angeles", "2M"));
        assertEquals("SMARCOS 70", AutoName.name("San Marcos, CA", "70CM"));
        assertEquals("", AutoName.name("", "2M"));
    }
}
