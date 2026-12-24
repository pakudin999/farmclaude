package local.farmclaude.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Semak versi terbaru di GitHub Releases. Sebarang kegagalan diabaikan secara senyap. */
final class UpdateCheck {
    private static final String BASE =
            "https://github.com/pakudin999/farmclaude/releases/latest/download/";
    private static final String VERSION_URL = BASE + "versi.txt";
    private static final String APK_URL = BASE + "farmclaude.apk";
    private static final int TIMEOUT_MS = 5000;
    private static final int MAX_BYTES = 32; // satu nombor sahaja

    private UpdateCheck() {
    }

    static void run(Activity activity) {
        Thread thread = new Thread(() -> {
            try {
                long latest = fetchLatest();
                if (latest <= installedVersion(activity)) return;
                activity.runOnUiThread(() -> showDialog(activity));
            } catch (Exception ignored) {
                // Tiada rangkaian, tiada release, atau isi fail bukan nombor: diam.
            }
        }, "semak-versi");
        thread.setDaemon(true);
        thread.start();
    }

    @SuppressWarnings("deprecation") // getLongVersionCode perlukan API 28, minSdk 26
    private static long installedVersion(Activity activity) throws Exception {
        return activity.getPackageManager()
                .getPackageInfo(activity.getPackageName(), 0)
                .versionCode;
    }

    private static long fetchLatest() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(VERSION_URL).openConnection();
        try {
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setInstanceFollowRedirects(true);
            connection.setUseCaches(false);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Respons bukan 200");
            }
            byte[] buffer = new byte[MAX_BYTES + 1];
            int length = 0;
            try (InputStream in = connection.getInputStream()) {
                int read;
                while (length < buffer.length
                        && (read = in.read(buffer, length, buffer.length - length)) != -1) {
                    length += read;
                }
            }
            if (length > MAX_BYTES) throw new IOException("Fail versi terlalu besar");
            return Long.parseLong(new String(buffer, 0, length, StandardCharsets.UTF_8).trim());
        } finally {
            connection.disconnect();
        }
    }

    private static void showDialog(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new AlertDialog.Builder(activity)
                .setTitle("Versi baru tersedia")
                .setMessage("Muat turun versi terbaru farmclaude sekarang?")
                .setPositiveButton("Muat turun", (dialog, which) -> {
                    try {
                        activity.startActivity(
                                new Intent(Intent.ACTION_VIEW, Uri.parse(APK_URL)));
                    } catch (ActivityNotFoundException ignored) {
                        // Tiada pelayar: diam.
                    }
                })
                .setNegativeButton("Nanti", null)
                .show();
    }
}
