package local.farmclaude.ujian;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

/** Ujian: dua akaun claude.ai, setiap satu dalam profil WebView sendiri. */
public class MainActivity extends Activity {
    private static final int COUNT = 2;
    private static final String HOME = "https://claude.ai/";
    private static final String[] DOMAINS = {"claude.ai", "claude.com", "anthropic.com"};
    private static final int SOIL = Color.rgb(26, 16, 15);
    private static final int EMBER = Color.rgb(240, 118, 58);

    private final WebView[] views = new WebView[COUNT];
    private final Button[] buttons = new Button[COUNT];
    private FrameLayout pages;
    private int active = -1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SOIL);
        setContentView(root);
        applyInsets(root);

        // Tanpa profil berasingan, dua akaun akan berkongsi login. Jangan teruskan.
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            TextView text = new TextView(this);
            text.setText("GAGAL: WebView telefon ini tidak menyokong profil berasingan.\n\n"
                    + "Kemas kini \"Android System WebView\" di Play Store, kemudian buka semula.");
            text.setTextColor(Color.WHITE);
            text.setTextSize(18);
            text.setPadding(48, 48, 48, 48);
            root.addView(text);
            return;
        }

        LinearLayout bar = new LinearLayout(this);
        for (int i = 0; i < COUNT; i++) {
            final int index = i;
            Button button = new Button(this);
            button.setText("Akaun " + (i + 1));
            button.setAllCaps(false);
            button.setOnClickListener(v -> show(index));
            buttons[i] = button;
            bar.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        root.addView(bar);
        pages = new FrameLayout(this);
        root.addView(pages, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        show(0);
    }

    private void show(int index) {
        if (views[index] == null) {
            views[index] = create("akaun-" + (index + 1));
            pages.addView(views[index]);
        }
        active = index;
        for (int i = 0; i < COUNT; i++) {
            if (views[i] != null) views[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            buttons[i].setTextColor(i == index ? EMBER : Color.LTGRAY);
        }
    }

    private WebView create(String profile) {
        ProfileStore.getInstance().getOrCreateProfile(profile);
        WebView view = new WebView(this);
        WebViewCompat.setProfile(view, profile); // mesti sebelum apa-apa lain pada WebView
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest request) {
                if (!request.isForMainFrame() || allowed(request.getUrl())) return false;
                Toast.makeText(MainActivity.this,
                        "Disekat: " + request.getUrl().getHost() + ". Login guna e-mel.",
                        Toast.LENGTH_LONG).show();
                return true;
            }
        });
        view.loadUrl(HOME);
        return view;
    }

    static boolean allowed(Uri uri) {
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null) return false;
        for (String domain : DOMAINS) {
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        }
        return false;
    }

    private void applyInsets(View root) {
        if (Build.VERSION.SDK_INT < 30) return;
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (pages == null) return;
        for (int i = 0; i < COUNT; i++) {
            if (views[i] != null) WebViewCompat.getProfile(views[i]).getCookieManager().flush();
        }
    }

    @Override
    public void onBackPressed() {
        if (active >= 0 && views[active] != null && views[active].canGoBack()) views[active].goBack();
        else super.onBackPressed();
    }
}
