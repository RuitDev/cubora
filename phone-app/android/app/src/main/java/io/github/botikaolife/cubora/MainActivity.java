package io.github.botikaolife.cubora;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Shows the page from the app's own files. It opens no other page inside, and the page can reach nothing of the phone. */
public class MainActivity extends Activity {
    // Google keeps this name free for apps' own files; it is never looked up.
    private static final String HOST = "appassets.androidplatform.net";
    private static final String PAGE = "https://" + HOST + "/index.html";
    private static final String UPDATE = "https://" + HOST + "/update";
    private static final Pattern INVITATION = Pattern.compile("[\\w-]{43}\\.[\\w-]{43}");
    private static final Pattern SERVERS = Pattern.compile("/[\\w%.~,!*'()-]{1,8000}");
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html", "js", "text/javascript", "css", "text/css", "json", "application/json", "svg", "image/svg+xml", "png", "image/png");

    private WebView web;
    private Updater updater;

    @Override
    @SuppressLint("SetJavaScriptEnabled") // only the app's own files run, and the launcher's page in a sandbox of theirs
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.ground));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        // The version, so that the page can look for a newer one.
        settings.setUserAgentString(settings.getUserAgentString() + " CuboraApp/" + version());
        updater = new Updater(this, (what, number) -> runOnUiThread(() -> web.evaluateJavascript("updateSaid('" + what + "', " + number + ")", null)));
        web.setWebViewClient(new Files());
        web.setOnApplyWindowInsetsListener(this::besideBars);
        if (Build.VERSION.SDK_INT >= 28) { // else a black strip stays where the status bar was
            WindowManager.LayoutParams window = getWindow().getAttributes();
            window.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(window);
        }
        setContentView(web);
        hideBars();
        // Made again by Android, or opened from the recent apps: the invitation in there was dealt with long ago.
        boolean again = state != null || (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        web.loadUrl(again ? PAGE : address(getIntent()));
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::back);
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException never) {
            return "0";
        }
    }

    /** An invitation that was opened with the app. The page asks before it does anything. */
    private String address(Intent intent) {
        Uri link = intent == null ? null : intent.getData();
        String invitation = link == null ? null : link.getLastPathSegment();
        String servers = link != null && "play".equals(link.getHost()) ? link.getEncodedPath() : null;
        if (servers != null && SERVERS.matcher(servers).matches()) return PAGE + "#play=" + servers.substring(1);
        return invitation != null && INVITATION.matcher(invitation).matches() ? PAGE + "#pair=" + invitation : PAGE;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String address = address(intent);
        if (!address.equals(PAGE)) web.loadUrl(address);
    }

    /** The phone's bars at the top and at the bottom stay out of the way; a swipe from the edge brings them back for a moment. */
    @SuppressWarnings("deprecation") // the old way is for Android 10 and older
    private void hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars == null) return;
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) hideBars();
    }

    /** Keeps the page clear of the camera, the keyboard and a bar that is shown. */
    private WindowInsets besideBars(View view, WindowInsets insets) {
        if (Build.VERSION.SDK_INT < 30) return view.onApplyWindowInsets(insets);
        Insets space = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
        view.setPadding(space.left, space.top, space.right, space.bottom);
        return WindowInsets.CONSUMED;
    }

    private void back() {
        if (web.canGoBack()) web.goBack();
        else moveTaskToBack(true);
    }

    @Override
    @SuppressLint("GestureBackNavigation") // for Android 12 and older
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        back();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updater.back();
    }

    @Override
    protected void onDestroy() {
        updater.close();
        web.destroy();
        super.onDestroy();
    }

    private final class Files extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (!HOST.equals(url.getHost())) return null;
            List<String> parts = url.getPathSegments();
            String name = parts.size() == 1 ? parts.get(0) : "";
            String type = TYPES.get(name.substring(name.lastIndexOf('.') + 1));
            try {
                if (type != null) return new WebResourceResponse(type, "utf-8", getAssets().open(name));
            } catch (IOException missing) {
                // answered below
            }
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", Map.of(), new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            // Only the app's own page may ask for these two, not what a launcher shows inside it.
            if (request.isForMainFrame() && UPDATE.equals(url.toString())) {
                updater.start();
                return true;
            }
            if (request.isForMainFrame() && "minecraft".equals(url.getScheme())) {
                open(url);
                return true;
            }
            if (HOST.equals(url.getHost())) return false;
            // A page for the browser, such as a guide. Anything but https is nothing we would open.
            if ("https".equals(url.getScheme())) open(url);
            return true;
        }

        private void open(Uri url) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, url));
            } catch (ActivityNotFoundException none) {
                // a phone without a browser, or without Minecraft
                if ("minecraft".equals(url.getScheme())) Toast.makeText(MainActivity.this, "Minecraft is not on this phone", Toast.LENGTH_LONG).show();
            }
        }
    }
}
