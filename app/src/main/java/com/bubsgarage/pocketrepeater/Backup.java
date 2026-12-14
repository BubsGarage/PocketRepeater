package com.bubsgarage.pocketrepeater;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Radio backups. Each backup keeps every channel's exact bytes ("raw") so a later
 * restore can put the radio back precisely as it was, plus readable fields for people.
 */
final class Backup {
    private Backup() {}

    static File dir(Context ctx) {
        File d = new File(ctx.getExternalFilesDir(null), "backups");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static String build(String appVersion, String radioName, Proto.DevInfo info, Proto.HtStatus status,
                        List<Channel> channels) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("app", "PocketRepeater");
        root.put("app_version", appVersion);
        root.put("format", 1);
        root.put("created", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(new Date()));
        JSONObject radio = new JSONObject();
        radio.put("name", radioName);
        if (info != null) {
            radio.put("vendor_id", info.vendorId);
            radio.put("product_id", info.productId);
            radio.put("hw_ver", info.hwVer);
            radio.put("firmware", info.softVersion());
            radio.put("channel_count", info.channelCount);
            radio.put("group_count", info.regionCount);
        }
        if (status != null && status.currentRegion >= 0) radio.put("current_group", status.currentRegion + 1);
        root.put("radio", radio);
        JSONArray arr = new JSONArray();
        for (Channel c : channels) arr.put(c.toJson());
        root.put("channels", arr);
        return root.toString(2);
    }

    static File save(Context ctx, String json) throws IOException {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File f = new File(dir(ctx), "PocketRepeater-backup-" + stamp + ".json");
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return f;
    }

    static File[] list(Context ctx) {
        File[] files = dir(ctx).listFiles((d, n) -> n.endsWith(".json"));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        return files;
    }
}
