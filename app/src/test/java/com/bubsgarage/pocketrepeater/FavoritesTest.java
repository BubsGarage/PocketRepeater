package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class FavoritesTest {
    private static Repeater gmrs(String call, String city, long hz, double lat, double lon) {
        Repeater r = new Repeater();
        r.gmrs = true;
        r.call = call;
        r.city = city;
        r.access = "Open System";
        r.outHz = hz;
        r.offHz = 5_000_000L;
        r.lat = r.listLat = lat;
        r.lon = r.listLon = lon;
        return r;
    }

    @Test
    public void foundAgainWhenTheKeyChanges() {
        Repeater old = gmrs("WRKA123", "San Marcos", 462_550_000L, 33.14, -117.17);
        String key = old.key(), note = Favorites.note(old);
        Repeater moved = gmrs("WRKA123", "Escondido", 462_550_000L, 33.12, -117.08);   // renamed town, same repeater
        Repeater far = gmrs("WRKA123", "Reno", 462_550_000L, 39.5, -119.8);
        Repeater other = gmrs("WRKA124", "San Marcos", 462_550_000L, 33.14, -117.17);
        List<Repeater> l = new ArrayList<>();
        l.add(far);
        l.add(other);
        l.add(moved);
        assertNotEquals(key, moved.key());
        assertSame(moved, Favorites.find(key, note, k -> null, l));
        assertSame(other, Favorites.find(other.key(), Favorites.note(other), k -> k.equals(other.key()) ? other : null, l));
        l.remove(moved);
        assertNull(Favorites.find(key, note, k -> null, l));          // gone: the favorite is kept, just not found
        assertEquals("WRKA123", Favorites.call(note));
        assertEquals(462_550_000L, Favorites.hz(note));
    }

    @Test
    public void winlinkAndMineKeepTheirKind() {
        Repeater w = new Repeater();
        w.winlink = true;
        w.call = "KO6GVH-10";
        w.outHz = 145_050_000L;
        w.lat = w.listLat = 33.1;
        w.lon = w.listLon = -117.2;
        assertTrue(Favorites.note(w).startsWith("W\t"));
        Repeater h = new Repeater();
        h.call = "KO6GVH-10";
        h.outHz = 145_050_000L;
        h.lat = h.listLat = 33.1;
        h.lon = h.listLon = -117.2;
        List<Repeater> l = new ArrayList<>();
        l.add(h);
        assertNull(Favorites.find(w.key(), Favorites.note(w), k -> null, l));   // a ham repeater isn't the gateway
        Repeater m = new Repeater();
        m.mine = true;
        m.id = "7";
        assertNull(Favorites.find("M|8", Favorites.note(m), k -> null, l));
    }
}
