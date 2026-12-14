package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.bubsgarage.pocketrepeater.core.UpdateCheck;

import org.junit.Test;

/** The GitHub update check, ported from PocketPacket's tools/UpdateTest (no network). */
public class UpdateCheckTest {
    @Test
    public void versions() {
        assertTrue(UpdateCheck.isNewer("v0.5.1", "0.5.0"));
        assertTrue(UpdateCheck.isNewer("0.10.0", "0.9.9"));
        assertFalse(UpdateCheck.isNewer("v0.5.0", "0.5.0"));
        assertEquals(0, UpdateCheck.compare("1.0", "1.0.0"));
        assertEquals("0.5.0", UpdateCheck.clean("PocketRepeater-0.5.0"));
    }

    @Test
    public void parsesRelease() throws Exception {
        String json = "{\"tag_name\": \"v0.6.0\", \"name\": \"PocketRepeater 0.6.0\","
                + " \"html_url\": \"https://github.com/BubsGarage/PocketRepeater/releases/tag/v0.6.0\","
                + " \"assets\": [{\"name\": \"notes.txt\", \"browser_download_url\": \"https://github.com/x/notes.txt\"},"
                + " {\"name\": \"PocketRepeater-0.6.0.apk\", \"browser_download_url\":"
                + " \"https://github.com/BubsGarage/PocketRepeater/releases/download/v0.6.0/PocketRepeater-0.6.0.apk\"}],"
                + " \"body\": \"## What's new\\r\\n- Something\"}";
        UpdateCheck.Release r = UpdateCheck.parse(json);
        assertEquals("0.6.0", r.version);
        assertTrue(r.apkUrl.endsWith("PocketRepeater-0.6.0.apk"));
        assertEquals("## What's new\n- Something", r.notes);
    }
}
