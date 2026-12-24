package local.farmclaude.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** farmclaude: banyak akaun claude.ai, setiap satu dalam profil WebView sendiri. */
public class MainActivity extends Activity {
    private static final String HOME = "https://claude.ai/";
    private static final String[] DOMAINS = {"claude.ai", "claude.com", "anthropic.com"};
    private static final int SOIL = Color.rgb(26, 16, 15);
    private static final int SOIL_2 = Color.rgb(44, 27, 24);
    private static final int EMBER = Color.rgb(240, 118, 58);
    private static final int BLOOD = Color.rgb(216, 30, 44);
    private static final int PICK_FILE = 1;

    private final Map<String, WebView> views = new HashMap<>();
    private Accounts accounts;
    private Accounts.Account active;
    private FrameLayout pages;
    private Button title;
    private ScrollView panel;
    private LinearLayout rows;
    private ValueCallback<Uri[]> upload;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SOIL);
        setContentView(root);
        applyInsets(root);

        // Tanpa profil berasingan, akaun akan berkongsi login. Jangan teruskan.
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            TextView text = label("GAGAL: WebView telefon ini tidak menyokong profil berasingan.\n\n"
                    + "Kemas kini \"Android System WebView\" di Play Store, kemudian buka semula.", 18);
            text.setPadding(dp(24), dp(24), dp(24), dp(24));
            root.addView(text);
            return;
        }

        accounts = new Accounts(this);
        finishDeletes();

        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(SOIL_2);
        title = button("Akaun", v -> togglePanel());
        title.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        title.setSingleLine(true);
        bar.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1));
        bar.addView(button("Muat semula", v -> {
            WebView view = current();
            if (view != null) view.reload();
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)));
        root.addView(bar);

        FrameLayout stage = new FrameLayout(this);
        pages = new FrameLayout(this);
        stage.addView(pages);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        panel = new ScrollView(this);
        panel.setBackgroundColor(SOIL);
        panel.addView(rows);
        stage.addView(panel);
        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        Accounts.Account last = accounts.find(accounts.last());
        if (last != null) open(last);
        else showPanel();
    }

    /** Profil yang dibuang hanya boleh dipadam sebelum ia dimuatkan semula. */
    private void finishDeletes() {
        Set<String> waiting = accounts.pendingDeletes();
        for (String id : accounts.pendingDeletes()) {
            try {
                ProfileStore.getInstance().deleteProfile(id);
                waiting.remove(id);
            } catch (IllegalStateException e) {
                // Masih dimuatkan; cuba lagi pada pelancaran seterusnya.
            }
        }
        accounts.setPendingDeletes(waiting);
    }

    private void open(Accounts.Account account) {
        WebView view = views.get(account.id);
        if (view == null) {
            view = create(account.id);
            views.put(account.id, view);
            pages.addView(view);
        }
        for (WebView other : views.values()) other.setVisibility(other == view ? View.VISIBLE : View.GONE);
        active = account;
        accounts.setLast(account.id);
        title.setText(account.name + "  \u25BE");
        panel.setVisibility(View.GONE);
    }

    private WebView current() {
        return active == null ? null : views.get(active.id);
    }

    private void togglePanel() {
        if (panel.getVisibility() == View.VISIBLE && active != null) panel.setVisibility(View.GONE);
        else showPanel();
    }

    private void showPanel() {
        rows.removeAllViews();
        for (Accounts.Account account : accounts.list) {
            LinearLayout row = new LinearLayout(this);
            Button name = button(account.name, v -> open(account));
            name.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            name.setTextColor(account == active ? EMBER : Color.WHITE);
            row.addView(name, new LinearLayout.LayoutParams(0, dp(56), 1));
            Button rename = button("\u270E", v -> askName("Tukar nama", account.name, text -> {
                accounts.rename(account, text);
                if (account == active) title.setText(text + "  \u25BE");
                showPanel();
            }));
            rename.setContentDescription("Tukar nama " + account.name);
            row.addView(rename);
            Button delete = button("\u2715", v -> askDelete(account));
            delete.setContentDescription("Buang " + account.name);
            delete.setTextColor(BLOOD);
            row.addView(delete);
            rows.addView(row);
        }
        if (accounts.list.isEmpty()) {
            TextView welcome = label("Selamat datang ke farmclaude", 22);
            welcome.setPadding(dp(20), dp(28), dp(20), dp(4));
            rows.addView(welcome);
            TextView steps = label(
                    "Satu app, banyak akaun Claude.\n\n"
                  + "1.  Tekan \u201C+ Tambah akaun\u201D di bawah\n"
                  + "2.  Beri nama (cth: Kerja, Peribadi)\n"
                  + "3.  Login guna e-mel (bukan Google)",
                    15);
            steps.setTextColor(Color.LTGRAY);
            steps.setLineSpacing(dp(4), 1f);
            steps.setPadding(dp(20), 0, dp(20), dp(20));
            rows.addView(steps);
        }
        Button add = button(accounts.list.isEmpty() ? "+ Tambah akaun pertama" : "+ Tambah akaun", v ->
                askName("Akaun baru", "Akaun " + (accounts.list.size() + 1), text -> open(accounts.add(text))));
        add.setTextColor(EMBER);
        add.setTextSize(accounts.list.isEmpty() ? 17 : 14);
        rows.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(accounts.list.isEmpty() ? 64 : 56)));
        panel.setVisibility(View.VISIBLE);
    }

    private interface NameDone {
        void accept(String name);
    }

    private void askName(String heading, String value, NameDone done) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(40)});
        input.setText(value);
        input.selectAll();
        new AlertDialog.Builder(this)
                .setTitle(heading)
                .setView(input)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) done.accept(name);
                })
                .show();
    }

    private void askDelete(Accounts.Account account) {
        new AlertDialog.Builder(this)
                .setTitle("Buang " + account.name + "?")
                .setMessage("Login akaun ini di telefon akan dipadam.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Buang", (d, w) -> delete(account))
                .show();
    }

    private void delete(Accounts.Account account) {
        // Kosongkan data sekarang; folder profil dipadam pada pelancaran seterusnya.
        Profile profile = ProfileStore.getInstance().getOrCreateProfile(account.id);
        profile.getCookieManager().removeAllCookies(null);
        profile.getCookieManager().flush();
        profile.getWebStorage().deleteAllData();
        WebView view = views.remove(account.id);
        if (view != null) {
            view.clearCache(true);
            pages.removeView(view);
            view.destroy();
        }
        accounts.remove(account);
        if (account == active) {
            active = null;
            title.setText("Akaun");
        }
        showPanel();
    }

    private WebView create(String profile) {
        ProfileStore.getInstance().getOrCreateProfile(profile);
        WebView view = new WebView(this);
        WebViewCompat.setProfile(view, profile); // mesti sebelum apa-apa lain pada WebView
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        view.setDownloadListener((url, agent, disposition, type, length) ->
                toast("Muat turun fail belum disokong dalam versi ini."));
        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest request) {
                if (!request.isForMainFrame() || allowed(request.getUrl())) return false;
                String host = request.getUrl().getHost();
                toast("Disekat: " + host + ("accounts.google.com".equals(host)
                        || "appleid.apple.com".equals(host) ? ". Untuk login, guna e-mel." : ""));
                return true;
            }

            @Override
            public boolean onRenderProcessGone(WebView w, RenderProcessGoneDetail detail) {
                views.remove(profile);
                pages.removeView(w);
                w.destroy();
                if (active != null && active.id.equals(profile)) open(active);
                return true;
            }
        });
        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (upload != null) upload.onReceiveValue(null);
                upload = callback;
                Intent intent = params.createIntent();
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try {
                    startActivityForResult(intent, PICK_FILE);
                } catch (ActivityNotFoundException e) {
                    upload = null;
                    return false;
                }
                return true;
            }
        });
        view.loadUrl(HOME);
        return view;
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FILE || upload == null) return;
        Uri[] files = null;
        if (result == RESULT_OK && data != null) {
            ClipData clip = data.getClipData();
            if (clip != null) {
                files = new Uri[clip.getItemCount()];
                for (int i = 0; i < files.length; i++) files[i] = clip.getItemAt(i).getUri();
            } else if (data.getData() != null) {
                files = new Uri[] {data.getData()};
            }
        }
        upload.onReceiveValue(files);
        upload = null;
    }

    static boolean allowed(Uri uri) {
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null) return false;
        for (String domain : DOMAINS) {
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        }
        return false;
    }

    private Button button(String text, View.OnClickListener click) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(Color.LTGRAY);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setPadding(dp(14), 0, dp(14), 0);
        button.setOnClickListener(click);
        return button;
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.WHITE);
        view.setTextSize(size);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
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
        for (WebView view : views.values()) WebViewCompat.getProfile(view).getCookieManager().flush();
    }

    @Override
    public void onBackPressed() {
        if (panel != null && panel.getVisibility() == View.VISIBLE && active != null) {
            panel.setVisibility(View.GONE);
            return;
        }
        WebView view = accounts == null ? null : current();
        if (view != null && view.canGoBack()) view.goBack();
        else super.onBackPressed();
    }
}
