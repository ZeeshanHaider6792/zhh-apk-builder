package com.zhh.webapp;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.RandomAccessFile;
import java.util.Arrays;

public class FilePulseBridge {
    private final Activity activity;

    public FilePulseBridge(Activity activity) {
        this.activity = activity;
    }

    @JavascriptInterface
    public boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    @JavascriptInterface
    public void requestPermissions() {
        activity.runOnUiThread(() -> {
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                        ActivityCompat.requestPermissions(
                                activity,
                                new String[]{ Manifest.permission.POST_NOTIFICATIONS },
                                4102
                        );
                    }
                }
            } catch (Exception ignored) {}

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (!Environment.isExternalStorageManager()) {
                        try {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                            intent.setData(Uri.parse("package:" + activity.getPackageName()));
                            activity.startActivity(intent);
                        } catch (Exception e) {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                            activity.startActivity(intent);
                        }
                    }
                } else {
                    if (ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_EXTERNAL_STORAGE)
                            != PackageManager.PERMISSION_GRANTED) {
                        ActivityCompat.requestPermissions(
                                activity,
                                new String[]{ Manifest.permission.READ_EXTERNAL_STORAGE },
                                4101
                        );
                    }
                }
            } catch (Exception ignored) {}
        });
    }

    @JavascriptInterface
    public void startSharingService() {
        activity.runOnUiThread(() -> {
            try {
                Intent svc = new Intent(activity, KeepAliveService.class);
                svc.putExtra("filepulse_mode", true);
                ContextCompat.startForegroundService(activity, svc);
            } catch (Exception ignored) {}
        });
    }

    @JavascriptInterface
    public void stopSharingService() {
        activity.runOnUiThread(() -> {
            try {
                activity.stopService(new Intent(activity, KeepAliveService.class));
            } catch (Exception ignored) {}
        });
    }

    @JavascriptInterface
    public String listDir(String rawPath) {
        JSONArray out = new JSONArray();
        try {
            String path = (rawPath == null || rawPath.trim().isEmpty()) ? "/sdcard" : rawPath.trim();
            File dir = new File(path);
            if (!dir.exists() || !dir.isDirectory()) {
                dir = Environment.getExternalStorageDirectory();
            }
            File[] files = dir.listFiles();
            if (files != null) {
                Arrays.sort(files, (a, b) -> {
                    if (a.isDirectory() != b.isDirectory()) {
                        return a.isDirectory() ? -1 : 1;
                    }
                    return a.getName().compareToIgnoreCase(b.getName());
                });
                int limit = Math.min(files.length, 600);
                for (int i = 0; i < limit; i++) {
                    File f = files[i];
                    String name = f.getName();
                    if (name == null || name.startsWith(".")) continue;
                    JSONObject obj = new JSONObject();
                    obj.put("name", name);
                    obj.put("path", f.getAbsolutePath());
                    obj.put("isDir", f.isDirectory());
                    obj.put("size", f.isDirectory() ? 0L : f.length());
                    obj.put("modified", f.lastModified());
                    out.put(obj);
                }
            }
        } catch (Exception ignored) {}
        return out.toString();
    }

    @JavascriptInterface
    public String listMedia(String kind) {
        JSONArray out = new JSONArray();
        Cursor cursor = null;
        try {
            boolean isVideo = "videos".equalsIgnoreCase(kind);
            Uri uri = isVideo
                    ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            String[] projection = new String[]{
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATA,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED
            };
            String sortOrder = MediaStore.MediaColumns.DATE_MODIFIED + " DESC";
            cursor = activity.getContentResolver().query(uri, projection, null, null, sortOrder);
            if (cursor != null) {
                int nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
                int dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA);
                int sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE);
                int modCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
                int count = 0;
                while (cursor.moveToNext() && count < 400) {
                    String path = dataCol >= 0 ? cursor.getString(dataCol) : null;
                    if (path == null || path.isEmpty()) continue;
                    File f = new File(path);
                    if (!f.exists() || !f.isFile()) continue;
                    String name = (nameCol >= 0 && cursor.getString(nameCol) != null)
                            ? cursor.getString(nameCol)
                            : f.getName();
                    long size = sizeCol >= 0 ? cursor.getLong(sizeCol) : f.length();
                    long mod = modCol >= 0 ? cursor.getLong(modCol) * 1000L : f.lastModified();
                    JSONObject obj = new JSONObject();
                    obj.put("name", name);
                    obj.put("path", path);
                    obj.put("isDir", false);
                    obj.put("size", size);
                    obj.put("modified", mod);
                    out.put(obj);
                    count++;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                try { cursor.close(); } catch (Exception ignored) {}
            }
        }
        return out.toString();
    }

    @JavascriptInterface
    public String readFileChunk(String path, long offset, int length) {
        if (path == null || path.isEmpty()) return "";
        int safeLen = Math.max(1024, Math.min(length, 512 * 1024));
        try (RandomAccessFile raf = new RandomAccessFile(new File(path), "r")) {
            long fileLen = raf.length();
            if (offset < 0 || offset >= fileLen) return "";
            raf.seek(offset);
            int toRead = (int) Math.min(safeLen, fileLen - offset);
            byte[] buf = new byte[toRead];
            int total = 0;
            while (total < toRead) {
                int n = raf.read(buf, total, toRead - total);
                if (n <= 0) break;
                total += n;
            }
            if (total <= 0) return "";
            return Base64.encodeToString(buf, 0, total, Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }
}
