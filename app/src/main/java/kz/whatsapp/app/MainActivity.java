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
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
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
    private File pendingInstallApk;
    private ValueCallback<Uri[]> filePathCallback;
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private boolean reloadScheduled;
    private String trialLayoutCss;
    private String startUrl;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        startUrl = resolveStartUrl(getIntent());

        rootView = new FrameLayout(this);
        rootView.setBackgroundColor(Color.rgb(17, 26, 25));
        setContentView(rootView);

        webView = createWebView(false);
        rootView.addView(webView, fullSizeLayoutParams());
        webView.loadUrl(startUrl);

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

                if (popup && isAllowedSiteUrl(uri)) {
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
                if (url != null && isAllowedSiteUrl(Uri.parse(url))) {
                    applyTrialLayout(view);
                }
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

    private void applyTrialLayout(WebView view) {
        if (trialLayoutCss == null) {
            trialLayoutCss = readTrialLayoutCss();
        }
        if (trialLayoutCss.isEmpty()) {
            return;
        }

        String script = "(function(){"
                + "var old=document.getElementById('jcom-trial-layout-v1');"
                + "if(old)old.remove();"
                + "var style=document.createElement('style');"
                + "style.id='jcom-trial-layout-v1';"
                + "style.textContent=" + JSONObject.quote(trialLayoutCss) + ";"
                + "(document.head||document.documentElement).appendChild(style);"
                + "var media=navigator.mediaDevices;"
                + "if(media&&media.getUserMedia&&!media.__jcomAudioCallFix){"
                + "var nativeGetUserMedia=media.getUserMedia.bind(media);"
                + "media.getUserMedia=function(constraints){"
                + "var overlay=document.querySelector('.voice-call-overlay');"
                + "var videoCall=constraints&&constraints.audio&&overlay&&overlay.classList.contains('video-mode');"
                + "var audioCall=constraints&&constraints.audio&&constraints.video&&overlay&&!overlay.classList.contains('video-mode');"
                + "if(videoCall)constraints=Object.assign({},constraints,{video:true});"
                + "else if(audioCall)constraints=Object.assign({},constraints,{video:false});"
                + "return nativeGetUserMedia(constraints);"
                + "};"
                + "media.__jcomAudioCallFix=true;"
                + "}"
                + "if(!document.__jcomCallControlsFix){"
                + "document.__jcomCallControlsFix=true;"
                + "var jcomCallStartedAt=0;"
                + "function jcomFrameDocument(){"
                + "var frame=document.querySelector('.voice-call-receiver-frame');"
                + "try{return frame&&frame.contentDocument?frame.contentDocument:null;}catch(error){return null;}"
                + "}"
                + "function jcomPatchCallFrame(){"
                + "var frame=document.querySelector('.voice-call-receiver-frame');"
                + "var frameDocument=jcomFrameDocument();"
                + "if(frame)frame.style.pointerEvents='auto';"
                + "if(!frameDocument)return;"
                + "frameDocument.querySelectorAll('button').forEach(function(button){button.style.pointerEvents='auto';button.style.touchAction='manipulation';});"
                + "frameDocument.querySelectorAll('#controlsGrid .ctrl-item').forEach(function(item){"
                + "var labelNode=item.querySelector('.ctrl-label');"
                + "var label=labelNode?(labelNode.textContent||'').toLocaleLowerCase():'';"
                + "if(label.indexOf('қоңырау қосу')>=0||label.indexOf('контакт')>=0){"
                + "var button=item.querySelector('button');"
                + "if(button){button.disabled=true;button.classList.add('disabled-look');button.style.pointerEvents='none';}"
                + "}"
                + "});"
                + "['muteBtn','ftMuteBtn','speakerBtn','ftSpeakerBtn'].forEach(function(id){"
                + "var button=frameDocument.getElementById(id);"
                + "if(button&&!button.__jcomToggleBound){"
                + "button.__jcomToggleBound=true;"
                + "button.addEventListener('click',function(){this.classList.toggle('active');},true);"
                + "}"
                + "});"
                + "frameDocument.querySelectorAll('#ftRemoteVideo,#ftSelfVideo').forEach(function(video){"
                + "video.autoplay=true;video.playsInline=true;"
                + "if(video.srcObject&&!video.hidden)video.play().catch(function(){});"
                + "});"
                + "}"
                + "function jcomAutoAcceptVideoUpgrade(){"
                + "var prompt=document.querySelector('.voice-call-video-confirm.open');"
                + "var accept=prompt&&prompt.querySelector('.voice-call-video-confirm-accept');"
                + "if(accept&&!accept.__jcomAutoAccepted){"
                + "accept.__jcomAutoAccepted=true;"
                + "window.setTimeout(function(){if(document.body.contains(accept))accept.click();},80);"
                + "}"
                + "}"
                + "function jcomEnsureVideoPeerMedia(){"
                + "var call;"
                + "try{call=activeVoiceCall;}catch(error){return;}"
                + "if(!call||call.type!=='video'||!call.localStream||!call.pc)return;"
                + "var videoTrack=call.localStream.getVideoTracks().find(function(track){return track.readyState==='live'&&track.enabled;});"
                + "if(!videoTrack)return;"
                + "var sender=call.pc.getSenders().find(function(item){return item.track&&item.track.kind==='video';});"
                + "if(sender){if(sender.track!==videoTrack)sender.replaceTrack(videoTrack).catch(function(){});return;}"
                + "try{call.pc.addTrack(videoTrack,call.localStream);}catch(error){return;}"
                + "if(call.__jcomVideoRenegotiating)return;"
                + "call.__jcomVideoRenegotiating=true;"
                + "Promise.resolve().then(function(){try{return renegotiateVoiceCall(call);}catch(error){return Promise.reject(error);}}).catch(function(){call.__jcomVideoRenegotiating=false;});"
                + "}"
                + "function jcomUpdateCallDuration(){"
                + "var overlay=document.querySelector('.voice-call-overlay');"
                + "if(!overlay||!overlay.classList.contains('open')){jcomCallStartedAt=0;return;}"
                + "var frameDocument=jcomFrameDocument();"
                + "var statuses=[];"
                + "var mainStatus=document.querySelector('.voice-call-status');"
                + "if(mainStatus)statuses.push(mainStatus);"
                + "if(frameDocument){['callStatus','ftStatusText'].forEach(function(id){var status=frameDocument.getElementById(id);if(status)statuses.push(status);});}"
                + "var connected=statuses.some(function(status){var text=(status.textContent||'').trim();return text.indexOf('Сөйлесу жүріп жатыр')===0||text.indexOf('Бейнеқоңырау қосылды')===0;});"
                + "if(!connected){jcomCallStartedAt=0;return;}"
                + "if(!jcomCallStartedAt)jcomCallStartedAt=Date.now();"
                + "var elapsed=Math.max(0,Math.floor((Date.now()-jcomCallStartedAt)/1000));"
                + "var minutes=String(Math.floor(elapsed/60)).padStart(2,'0');"
                + "var seconds=String(elapsed%60).padStart(2,'0');"
                + "statuses.forEach(function(status){var text=(status.textContent||'').trim();if(text.indexOf('Сөйлесу жүріп жатыр')===0||text.indexOf('Бейнеқоңырау қосылды')===0)status.textContent='Сөйлесу жүріп жатыр · '+minutes+':'+seconds;});"
                + "}"
                + "jcomPatchCallFrame();"
                + "jcomAutoAcceptVideoUpgrade();"
                + "jcomEnsureVideoPeerMedia();"
                + "jcomUpdateCallDuration();"
                + "window.setInterval(jcomPatchCallFrame,250);"
                + "window.setInterval(jcomAutoAcceptVideoUpgrade,250);"
                + "window.setInterval(jcomEnsureVideoPeerMedia,250);"
                + "window.setInterval(jcomUpdateCallDuration,250);"
                + "}"
                + "})();";
        view.evaluateJavascript(script, null);
    }

    private String readTrialLayoutCss() {
        try (InputStream input = getAssets().open("trial-layout.css")) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return "";
        }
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
        return "https".equalsIgnoreCase(uri.getScheme())
                && host != null
                && (host.equals("whatsapp-io.pages.dev")
                || host.endsWith(".whatsapp-io.pages.dev"));
    }

    private boolean isAllowedSiteUrl(Uri uri) {
        if (isSiteUrl(uri)) {
            return true;
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || host == null) {
            return false;
        }

        if (!BuildConfig.DEBUG) {
            return false;
        }

        return host.equalsIgnoreCase("localhost")
                || host.equals("127.0.0.1")
                || host.equals("10.0.2.2")
                || host.equals("10.0.3.2")
                || isPrivateIpv4(host);
    }

    private boolean isPrivateIpv4(String host) {
        String[] parts = host.split("\\.");
        if (parts.length != 4) {
            return false;
        }

        try {
            int first = Integer.parseInt(parts[0]);
            int second = Integer.parseInt(parts[1]);
            return first == 10
                    || (first == 192 && second == 168)
                    || (first == 172 && second >= 16 && second <= 31);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private String resolveStartUrl(Intent intent) {
        String requestedUrl = intent == null ? null : intent.getStringExtra("start_url");
        if (requestedUrl == null || requestedUrl.trim().isEmpty()) {
            return START_URL;
        }

        Uri candidate = Uri.parse(requestedUrl.trim());
        return isAllowedSiteUrl(candidate) ? candidate.toString() : START_URL;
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
                view.loadUrl(startUrl);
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
        webView.loadUrl(lastUrl == null || lastUrl.isEmpty() ? startUrl : lastUrl);
    }

    private void handleWebPermissionRequest(PermissionRequest request) {
        String origin = request.getOrigin() == null ? "" : request.getOrigin().toString();
        if (!isAllowedSiteUrl(Uri.parse(origin))) {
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
            denyPendingPermissionRequest();
            pendingPermissionRequest = request;
            requestPermissions(missing.toArray(new String[0]), MEDIA_PERMISSION_REQUEST);
        }
    }

    private void denyPendingPermissionRequest() {
        if (pendingPermissionRequest != null) {
            pendingPermissionRequest.deny();
            pendingPermissionRequest = null;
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

        PermissionRequest request = pendingPermissionRequest;
        pendingPermissionRequest = null;
        boolean granted = true;
        for (int result : grantResults) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                granted = false;
                break;
            }
        }

        if (granted) {
            request.grant(request.getResources());
        } else {
            request.deny();
        }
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
        if (apk == null || !apk.isFile()) {
            Toast.makeText(this, "Жаңарту файлы табылмады", Toast.LENGTH_LONG).show();
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !getPackageManager().canRequestPackageInstalls()) {
            pendingInstallApk = apk;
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

        pendingInstallApk = null;
        Uri apkUri = FileProvider.getUriForFile(
                this,
                getPackageName() + ".fileprovider",
                apk
        );
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(apkUri, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(install);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "APK орнатқышы табылмады", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingInstallApk != null
                && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || getPackageManager().canRequestPackageInstalls())) {
            File apk = pendingInstallApk;
            pendingInstallApk = null;
            installApk(apk);
        }
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        denyPendingPermissionRequest();
        pendingInstallApk = null;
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
