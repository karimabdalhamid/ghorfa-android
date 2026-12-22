package eg.ghorfa.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import androidx.fragment.app.FragmentActivity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.KeyEvent;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;

public class MainActivity extends FragmentActivity {

    private static final String START_URL = "https://ghorfa-eg.pages.dev/";
    private static final int REQ_FILE = 1001;
    private static final int REQ_PERMS = 1002;

    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private Uri cameraOutput;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                Uri u = req.getUrl();
                String host = u.getHost() == null ? "" : u.getHost();
                if (host.endsWith("ghorfa-eg.pages.dev")) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (Exception ignored) { }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        request.grant(request.getResources());
                    }
                });
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;

                Intent picker = params.createIntent();
                Intent chooser = Intent.createChooser(picker, "اختار ملف");
                try {
                    Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    File dir = new File(getCacheDir(), "camera");
                    if (!dir.exists()) dir.mkdirs();
                    File f = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
                    cameraOutput = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                    cam.putExtra(MediaStore.EXTRA_OUTPUT, cameraOutput);
                    cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{ cam });
                } catch (Exception ignored) { }

                try {
                    startActivityForResult(chooser, REQ_FILE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                cb.invoke(origin, false, false);
            }
        });

        web.addJavascriptInterface(new ShareBridge(), "ShareBridge");
        web.addJavascriptInterface(new BioBridge(), "Bio");

        web.loadUrl(START_URL);
        askPermissions();
        askNotifPermission();
        startNotifService();
    }

    /** جسر المشاركة: بتستدعيه الصفحة لما تدوس «مشاركة» */
    public class ShareBridge {
        @JavascriptInterface
        public void share(final String text) {
            if (text == null || text.length() == 0) return;
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        Intent send = new Intent(Intent.ACTION_SEND);
                        send.setType("text/plain");
                        send.putExtra(Intent.EXTRA_TEXT, text);
                        Intent chooser = Intent.createChooser(send, "شارك الرسالة");
                        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(chooser);
                    } catch (Exception ignored) { }
                }
            });
        }
    }


    /** جسر البصمة: الصفحة بتسأل Bio.available() وبعدين Bio.prompt() */
    public class BioBridge {
        @JavascriptInterface
        public boolean available() {
            try {
                androidx.biometric.BiometricManager bm = androidx.biometric.BiometricManager.from(MainActivity.this);
                int ok = bm.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                return ok == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS;
            } catch (Throwable t) {
                return false;
            }
        }

        @JavascriptInterface
        public void prompt() {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        androidx.biometric.BiometricPrompt prompt = new androidx.biometric.BiometricPrompt(
                                MainActivity.this,
                                androidx.core.content.ContextCompat.getMainExecutor(MainActivity.this),
                                new androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                                    @Override
                                    public void onAuthenticationSucceeded(androidx.biometric.BiometricPrompt.AuthenticationResult result) {
                                        callJs("window.__bioOk&&window.__bioOk()");
                                    }

                                    @Override
                                    public void onAuthenticationError(int code, CharSequence msg) {
                                        callJs("window.__bioErr&&window.__bioErr('" + code + "')");
                                    }
                                });
                        androidx.biometric.BiometricPrompt.PromptInfo info =
                                new androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                                        .setTitle("فتح غرفة كريم")
                                        .setSubtitle("استخدم البصمة أو قفل الجهاز")
                                        .setAllowedAuthenticators(
                                                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
                                                        | androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                                        .build();
                        prompt.authenticate(info);
                    } catch (Throwable t) {
                        callJs("window.__bioErr&&window.__bioErr('x')");
                    }
                }
            });
        }
    }

    private void callJs(final String code) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try { web.evaluateJavascript(code, null); } catch (Throwable ignored) { }
            }
        });
    }

    private void askNotifPermission() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED) return;
        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_PERMS + 1);
    }

    private void startNotifService() {
        try {
            Intent svc = new Intent(this, NotifService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
            else startService(svc);
        } catch (Exception ignored) { }
    }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        boolean audio = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED;
        boolean cam = checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED;
        if (audio || cam) {
            requestPermissions(new String[]{
                    android.Manifest.permission.RECORD_AUDIO,
                    android.Manifest.permission.CAMERA
            }, REQ_PERMS);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            Uri[] out = null;
            if (res == Activity.RESULT_OK) {
                if (data != null && data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    out = new Uri[n];
                    for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data != null && data.getData() != null) {
                    out = new Uri[]{ data.getData() };
                } else if (cameraOutput != null) {
                    out = new Uri[]{ cameraOutput };
                }
            }
            if (fileCallback != null) fileCallback.onReceiveValue(out);
            fileCallback = null;
            cameraOutput = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_BACK && web != null && web.canGoBack()) {
            web.goBack();
            return true;
        }
        return super.onKeyDown(code, event);
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
