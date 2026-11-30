package com.adolfo.onda;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Size;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Onda: lee la música y los videos del teléfono (memoria interna y SD)
 * usando la biblioteca multimedia de Android, sin copiar archivos.
 */
@CapacitorPlugin(
    name = "OndaMedia",
    permissions = {
        @Permission(alias = "audio", strings = { Manifest.permission.READ_MEDIA_AUDIO }),
        @Permission(alias = "video", strings = { Manifest.permission.READ_MEDIA_VIDEO }),
        @Permission(alias = "storage", strings = { Manifest.permission.READ_EXTERNAL_STORAGE })
    }
)
public class OndaMediaPlugin extends Plugin {

    private static final String[] EXCLUDE = {
        "whatsapp", "telegram", "messenger", "signal", "recordings", "recorder", "grabacion", "grabación",
        "voice", "voz", "call", "llamada", "ringtone", "notification", "alarm", "podcasts"
    };

    private String[] aliases() {
        if (Build.VERSION.SDK_INT >= 33) return new String[] { "audio", "video" };
        return new String[] { "storage" };
    }

    private boolean granted() {
        if (Build.VERSION.SDK_INT >= 33) {
            return getPermissionState("audio") == PermissionState.GRANTED;
        }
        return getPermissionState("storage") == PermissionState.GRANTED;
    }

    private boolean videoGranted() {
        if (Build.VERSION.SDK_INT >= 33) {
            return getPermissionState("video") == PermissionState.GRANTED;
        }
        return getPermissionState("storage") == PermissionState.GRANTED;
    }

    @PluginMethod
    public void checkAccess(PluginCall call) {
        JSObject r = new JSObject();
        r.put("granted", granted());
        r.put("video", videoGranted());
        call.resolve(r);
    }

    @PluginMethod
    public void requestAccess(PluginCall call) {
        if (granted() && videoGranted()) {
            checkAccess(call);
            return;
        }
        requestPermissionForAliases(aliases(), call, "permCallback");
    }

    @PermissionCallback
    private void permCallback(PluginCall call) {
        checkAccess(call);
    }

    private List<Uri> collections(boolean video) {
        List<Uri> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 29) {
            Set<String> vols = MediaStore.getExternalVolumeNames(getContext());
            for (String v : vols) {
                out.add(video ? MediaStore.Video.Media.getContentUri(v) : MediaStore.Audio.Media.getContentUri(v));
            }
        } else {
            out.add(video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
        }
        return out;
    }

    private static String str(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        if (i < 0 || c.isNull(i)) return "";
        String s = c.getString(i);
        return s == null ? "" : s;
    }

    private static long lng(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        if (i < 0 || c.isNull(i)) return 0;
        return c.getLong(i);
    }

    private static boolean excluded(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        for (String e : EXCLUDE) if (p.contains(e)) return true;
        return false;
    }

    @PluginMethod
    public void scanAudio(PluginCall call) {
        if (!granted()) {
            call.reject("sin permiso");
            return;
        }
        JSArray items = new JSArray();
        ContentResolver cr = getContext().getContentResolver();
        String[] proj = {
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATA
        };
        String sel = MediaStore.Audio.Media.IS_MUSIC + " != 0";
        for (Uri col : collections(false)) {
            try (Cursor c = cr.query(col, proj, sel, null, null)) {
                if (c == null) continue;
                while (c.moveToNext()) {
                    String path = str(c, MediaStore.Audio.Media.DATA);
                    String name = str(c, MediaStore.Audio.Media.DISPLAY_NAME);
                    long dur = lng(c, MediaStore.Audio.Media.DURATION);
                    if (excluded(path + "/" + name)) continue;
                    if (dur > 0 && dur < 25000) continue;
                    long id = lng(c, MediaStore.Audio.Media._ID);
                    JSObject o = new JSObject();
                    o.put("id", col.getPathSegments().size() > 0 ? col.getPathSegments().get(0) + ":" + id : String.valueOf(id));
                    o.put("uri", ContentUris.withAppendedId(col, id).toString());
                    o.put("title", str(c, MediaStore.Audio.Media.TITLE));
                    o.put("artist", str(c, MediaStore.Audio.Media.ARTIST));
                    o.put("album", str(c, MediaStore.Audio.Media.ALBUM));
                    o.put("albumId", lng(c, MediaStore.Audio.Media.ALBUM_ID));
                    o.put("duration", dur);
                    o.put("size", lng(c, MediaStore.Audio.Media.SIZE));
                    o.put("mime", str(c, MediaStore.Audio.Media.MIME_TYPE));
                    o.put("added", lng(c, MediaStore.Audio.Media.DATE_ADDED));
                    o.put("track", lng(c, MediaStore.Audio.Media.TRACK));
                    o.put("name", name);
                    o.put("path", path);
                    items.put(o);
                }
            } catch (Exception ignored) {
            }
        }
        JSObject r = new JSObject();
        r.put("items", items);
        call.resolve(r);
    }

    @PluginMethod
    public void scanVideo(PluginCall call) {
        if (!videoGranted()) {
            call.reject("sin permiso");
            return;
        }
        JSArray items = new JSArray();
        ContentResolver cr = getContext().getContentResolver();
        String[] proj = {
            MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE, MediaStore.Video.Media.DATA
        };
        for (Uri col : collections(true)) {
            try (Cursor c = cr.query(col, proj, null, null, null)) {
                if (c == null) continue;
                while (c.moveToNext()) {
                    long id = lng(c, MediaStore.Video.Media._ID);
                    JSObject o = new JSObject();
                    o.put("id", col.getPathSegments().size() > 0 ? col.getPathSegments().get(0) + ":" + id : String.valueOf(id));
                    o.put("uri", ContentUris.withAppendedId(col, id).toString());
                    o.put("title", str(c, MediaStore.Video.Media.TITLE));
                    o.put("name", str(c, MediaStore.Video.Media.DISPLAY_NAME));
                    o.put("duration", lng(c, MediaStore.Video.Media.DURATION));
                    o.put("size", lng(c, MediaStore.Video.Media.SIZE));
                    o.put("width", lng(c, MediaStore.Video.Media.WIDTH));
                    o.put("height", lng(c, MediaStore.Video.Media.HEIGHT));
                    o.put("added", lng(c, MediaStore.Video.Media.DATE_ADDED));
                    o.put("folder", str(c, MediaStore.Video.Media.BUCKET_DISPLAY_NAME));
                    o.put("mime", str(c, MediaStore.Video.Media.MIME_TYPE));
                    o.put("path", str(c, MediaStore.Video.Media.DATA));
                    items.put(o);
                }
            } catch (Exception ignored) {
            }
        }
        JSObject r = new JSObject();
        r.put("items", items);
        call.resolve(r);
    }

    /** Portada del álbum o miniatura del video, como imagen JPEG en base64. */
    @PluginMethod
    public void thumb(PluginCall call) {
        String uri = call.getString("uri");
        int size = call.getInt("size", 512);
        boolean video = Boolean.TRUE.equals(call.getBoolean("video", false));
        long albumId = call.getLong("albumId", 0L);
        if (uri == null) {
            call.reject("sin uri");
            return;
        }
        Bitmap bmp = null;
        ContentResolver cr = getContext().getContentResolver();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                bmp = cr.loadThumbnail(Uri.parse(uri), new Size(size, size), null);
            } else if (video) {
                long id = ContentUris.parseId(Uri.parse(uri));
                bmp = MediaStore.Video.Thumbnails.getThumbnail(cr, id, MediaStore.Video.Thumbnails.MINI_KIND, null);
            } else if (albumId > 0) {
                Uri art = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId);
                try (InputStream in = cr.openInputStream(art)) {
                    bmp = BitmapFactory.decodeStream(in);
                }
            }
        } catch (Exception e) {
            bmp = null;
        }
        if (bmp == null) {
            call.reject("sin imagen");
            return;
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, bos);
        JSObject r = new JSObject();
        r.put("data", "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP));
        call.resolve(r);
    }
}
