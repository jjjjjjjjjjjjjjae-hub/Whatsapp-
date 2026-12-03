package kz.whatsapp.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String START_URL = "https://whatsapp-io.pages.dev";
    private static final String RELEASES_API =
            "https://api.github.com/repos/jjjjjjjjjjjjjjae-hub/Whatsapp-/releases/latest";
    private static final String RELEASE_APK_NAME = "whatsapp-release.apk";

    private static final int MEDIA_PERMISSION_REQUEST = 100;
    private static final int FILE_CHOOSER_REQUEST = 101;

    private FrameLayout rootView;
    private WebView webView;
    private WebView popupView;
    private PermissionRequest pendingPermissionRequest;
    private ValueCallback<Uri[]> filePathCallback;
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private boolean reloadScheduled;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootView = new FrameLayout(this);
        rootView.setBackgroundColor(Color.rgb(17, 26, 25));
        setContentView(rootView);

        webView = createWebView(false);
        rootView.addView(webView, fullSizeLayoutParams());
        webView.loadUrl(START_URL);

        checkForUpdates();
    }

    private FrameLayout.LayoutParams fullSizeLayoutParams() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        );
    }

    private WebView createWebView(boolean popup) {
        WebView target = new WebView(this);
        target.setBackgroundColor(Color.rgb(17, 26, 25));
        configureSettings(target);

        target.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();

                if (popup && isSiteUrl(uri)) {
                    closePopup();
                    webView.loadUrl(uri.toString());
                    return true;
                }

                String scheme = uri.getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                    return false;
                }

                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (ActivityNotFoundException ignored) {
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
            }

            @Override
            public void onReceivedError(
                    WebView view,
                    WebResourceRequest request,
                    WebResourceError error) {
                if (!popup && request.isForMainFrame()) {
                    scheduleReload(view);
                }
            }

            @Override
            public boolean onRenderProcessGone(
                    WebView view,
                    RenderProcessGoneDetail detail) {
                if (popup) {
                    closePopup();
                } else {
                    recoverMainWebView(view);
                }
                return true;
            }
        });

        target.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> handleWebPermissionRequest(request));
            }

            @Override
            public boolean onCreateWindow(
                    WebView view,
                    boolean isDialog,
                    boolean isUserGesture,
                    android.os.Message resultMsg) {
                if (popup) {
                    return false;
                }

                closePopup();
                popupView = createWebView(true);
                rootView.addView(popupView, fullSizeLayoutParams());

                WebView.WebViewTransport transport =
                        (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(popupView);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;

                Intent intent = params.createIntent();
                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST);
                } catch (ActivityNotFoundException e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        return target;
    }

    private void configureSettings(WebView target) {
        WebSettings settings = target.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(target, true);
    }

    private boolean isSiteUrl(Uri uri) {
        String host = uri.getHost();
        return host != null
                && (host.equals("whatsapp-io.pages.dev")
                || host.endsWith(".whatsapp-io.pages.dev"));
    }

    private void closePopup() {
        if (popupView != null) {
            rootView.removeView(popupView);
            popupView.stopLoading();
            popupView.destroy();
            popupView = null;
        }
    }

    private void scheduleReload(WebView view) {
        if (reloadScheduled) {
            return;
        }
        reloadScheduled = true;
        view.postDelayed(() -> {
            reloadScheduled = false;
            if (view.getUrl() == null || view.getUrl().isEmpty()) {
                view.loadUrl(START_URL);
            } else {
                view.reload();
            }
        }, 1200);
    }

    private void recoverMainWebView(WebView crashedView) {
        String lastUrl = crashedView.getUrl();
        rootView.removeView(crashedView);
        crashedView.destroy();

        webView = createWebView(false);
        rootView.addView(webView, fullSizeLayoutParams());
        webView.loadUrl(lastUrl == null || lastUrl.isEmpty() ? START_URL : lastUrl);
    }

    private void handleWebPermissionRequest(PermissionRequest request) {
        String origin = request.getOrigin() == null ? "" : request.getOrigin().toString();
        if (!origin.startsWith("https://whatsapp-io.pages.dev")) {
            request.deny();
            return;
        }

        List<String> missing = new ArrayList<>();
        for (String resource : request.getResources()) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)
                    && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                    && !missing.contains(Manifest.permission.RECORD_AUDIO)) {
                missing.add(Manifest.permission.RECORD_AUDIO);
            }
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)
                    && checkSelfPermission(Manifest.permission.CAMERA)
                    != PackageManager.PERMISSION_GRANTED
                    && !missing.contains(Manifest.permission.CAMERA)) {
                missing.add(Manifest.permission.CAMERA);
            }
        }

        if (missing.isEmpty()) {
            request.grant(request.getResources());
        } else {
            pendingPermissionRequest = request;
            requestPermissions(missing.toArray(new String[0]), MEDIA_PERMISSION_REQUEST);
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != MEDIA_PERMISSION_REQUEST || pendingPermissionRequest == null) {
            return;
        }

        boolean granted = true;
        for (int result : grantResults) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                granted = false;
                break;
            }
        }

        if (granted) {
            pendingPermissionRequest.grant(pendingPermissionRequest.getResources());
        } else {
            pendingPermissionRequest.deny();
        }
        pendingPermissionRequest = null;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != FILE_CHOOSER_REQUEST || filePathCallback == null) {
            return;
        }

        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                results = new Uri[count];
                for (int i = 0; i < count; i++) {
                    results[i] = data.getClipData().getItemAt(i).getUri();
                }
            } else if (data.getData() != null) {
                results = new Uri[]{data.getData()};
            }
        }

        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    private void checkForUpdates() {
        background.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(RELEASES_API).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    return;
                }

                try (InputStream input = new BufferedInputStream(connection.getInputStream())) {
                    String json = new String(input.readAllBytes());
                    JSONObject release = new JSONObject(json);
                    int latestVersion = parseVersionCode(release.optString("tag_name"));
                    String downloadUrl = findApkUrl(release.optJSONArray("assets"));

                    if (latestVersion > BuildConfig.APP_VERSION_CODE
                            && downloadUrl != null) {
                        runOnUiThread(() -> showUpdateDialog(latestVersion, downloadUrl));
                    }
                }
            } catch (Exception ignored) {
                // Update checks must never block the site.
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    private int parseVersionCode(String tag) {
        try {
            int dot = tag.lastIndexOf('.');
            return Integer.parseInt(tag.substring(dot + 1));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private String findApkUrl(JSONArray assets) {
        if (assets == null) {
            return null;
        }
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset != null && RELEASE_APK_NAME.equals(asset.optString("name"))) {
                String url = asset.optString("browser_download_url");
                if (url.startsWith("https://")) {
                    return url;
                }
            }
        }
        return null;
    }

    private void showUpdateDialog(int latestVersion, String downloadUrl) {
        new AlertDialog.Builder(this)
                .setTitle("Жаңа нұсқа дайын")
                .setMessage("Whatsapp үшін " + latestVersion + "-нұсқа табылды. Қазір жаңарту керек пе?")
                .setNegativeButton("Кейін", null)
                .setPositiveButton("Жаңарту", (dialog, which) -> downloadAndInstall(downloadUrl))
                .show();
    }

    private void downloadAndInstall(String downloadUrl) {
        Toast.makeText(this, "Жаңарту жүктелуде…", Toast.LENGTH_SHORT).show();
        background.execute(() -> {
            HttpURLConnection connection = null;
            File apk = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    RELEASE_APK_NAME);
            try {
                connection = (HttpURLConnection) new URL(downloadUrl).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.connect();

                try (InputStream input = new BufferedInputStream(connection.getInputStream());
                     FileOutputStream output = new FileOutputStream(apk)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        output.write(buffer, 0, read);
                    }
                }

                runOnUiThread(() -> installApk(apk));
            } catch (Exception e) {
                runOnUiThread(() ->
                        Toast.makeText(this, "Жаңарту жүктелмеді", Toast.LENGTH_LONG).show());
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    private void installApk(File apk) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(
                    this,
                    "Жаңарту үшін осы қолданбаға белгісіз қолданбаларды орнатуға рұқсат беріңіз",
                    Toast.LENGTH_LONG
            ).show();
            Intent settings = new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())
            );
            startActivity(settings);
            return;
        }

        Uri apkUri = FileProvider.getUriForFile(
                this,
                getPackageName() + ".fileprovider",
                apk
        );
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(apkUri, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(install);
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        background.shutdownNow();
        closePopup();
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (popupView != null) {
            closePopup();
        } else if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
