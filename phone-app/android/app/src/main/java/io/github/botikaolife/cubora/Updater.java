package io.github.botikaolife.cubora;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Fetches the newest app from its releases and hands it to Android, which asks the user and only takes it when it is
 * signed with the same key as this one. Nobody has to find the right file among earlier downloads.
 */
final class Updater {
    private static final String APK = "https://github.com/RuitDev/cubora/releases/latest/download/Cubora-Phone.apk";
    private static final int PATIENCE_MS = 30_000;
    /** The one whose installation Android tells about. */
    private static volatile Updater current;

    /** What happens, for the page: loading (with a percentage), allow, asking, same, stopped or failed. */
    interface Listener {
        void said(String what, int number);
    }

    private final Activity app;
    private final Listener listener;
    private volatile boolean busy;
    private volatile boolean closed;
    private boolean waiting; // for the switch in Android's settings

    Updater(Activity app, Listener listener) {
        this.app = app;
        this.listener = listener;
        current = this;
    }

    void start() {
        if (busy) return;
        if (!app.getPackageManager().canRequestPackageInstalls()) {
            waiting = true;
            say("allow", 0);
            app.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.getPackageName())));
            return;
        }
        busy = true;
        new Thread(this::run, "update").start();
    }

    /** The app is in front again, maybe with the switch on. */
    void back() {
        if (!waiting || !app.getPackageManager().canRequestPackageInstalls()) return;
        waiting = false;
        start();
    }

    void close() {
        closed = true;
        if (current == this) current = null;
    }

    private void say(String what, int number) {
        if (!closed) listener.said(what, number);
    }

    private void run() {
        File file = new File(app.getCacheDir(), "update.apk");
        try {
            download(file);
            PackageManager packages = app.getPackageManager();
            PackageInfo fresh = packages.getPackageArchiveInfo(file.getPath(), 0);
            if (fresh == null || !app.getPackageName().equals(fresh.packageName)) throw new IOException("Not this app");
            if (number(fresh) <= number(packages.getPackageInfo(app.getPackageName(), 0))) say("same", 0);
            else install(file);
        } catch (IOException | PackageManager.NameNotFoundException | RuntimeException problem) {
            say("failed", 0);
        } finally {
            busy = false;
            file.delete();
        }
    }

    @SuppressWarnings("deprecation") // the old way is for Android 8
    private static long number(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private void download(File file) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(APK).openConnection();
        connection.setConnectTimeout(PATIENCE_MS);
        connection.setReadTimeout(PATIENCE_MS);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Answer " + connection.getResponseCode());
            long total = connection.getContentLengthLong();
            long done = 0;
            int told = -1;
            byte[] part = new byte[64 * 1024];
            try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(file)) {
                for (int read = in.read(part); read > 0; read = in.read(part)) {
                    out.write(part, 0, read);
                    done += read;
                    int now = total > 0 ? (int) (done * 100 / total) : 0;
                    if (now != told) say("loading", told = now);
                }
            }
            if (total > 0 && done != total) throw new IOException("Not complete");
        } finally {
            connection.disconnect();
        }
    }

    private void install(File file) throws IOException {
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams wanted = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        wanted.setAppPackageName(app.getPackageName());
        int id = installer.createSession(wanted);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(file); OutputStream out = session.openWrite("app", 0, file.length())) {
                byte[] part = new byte[64 * 1024];
                for (int read = in.read(part); read > 0; read = in.read(part)) out.write(part, 0, read);
                session.fsync(out);
            }
            // Android writes its answer into it, so it has to be changeable. It goes only to the class below.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(app, id, new Intent(app, Answer.class), flags).getIntentSender());
        } catch (IOException | RuntimeException problem) {
            installer.abandonSession(id);
            throw problem;
        }
    }

    /** What Android says about the installation. Not reachable for other apps. */
    public static final class Answer extends BroadcastReceiver {
        @Override
        @SuppressWarnings("deprecation") // the new way is only for Android 13 and newer
        public void onReceive(Context context, Intent intent) {
            Updater updater = current;
            if (updater == null) return;
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent question = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (question == null) return;
                updater.say("asking", 0);
                updater.app.startActivity(question);
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                updater.say("stopped", 0);
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                updater.say("failed", 0);
            }
        }
    }
}
