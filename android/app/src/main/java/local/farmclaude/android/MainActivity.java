package local.farmclaude.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.TextUtils;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** farmclaude: banyak akaun claude.ai, setiap satu dalam profil WebView sendiri. */
public class MainActivity extends Activity {
    private static final String HOME = "https://claude.ai/";
    private static final String USAGE = "https://claude.ai/settings/usage";
    private static final int ASK_NOTIFICATIONS = 2;
    private static final int MAX_VIEWS = 4;
    private static final long DONE_DELAY_MS = 1500; // elak "siap" palsu bila butang berkelip
    // Satu-satunya petunjuk "sedang menjawab". BOLEH ROSAK bila claude.ai tukar label atau bahasa;
    // kalau tak jumpa, tiada notifikasi akaun ditunjukkan.
    private static final String STOP_SELECTOR = "button[aria-label=\"Stop response\"]";
    // Hanya semak kewujudan butang. Tak baca teks, tak klik apa-apa. MutationObserver dipakai
    // sebab pemasa JS dilambatkan bila WebView tak nampak.
    // "1" = sedang menjawab, "0" = butang hilang, "2" = hilang sebab tukar halaman (tak pasti).
    private static final String WATCHER = "(function(){"
            + "if(window!==window.top||!window.farmclaudeStatus)return;"
            + "var on=false,path='';"
            + "function check(){"
            + "var now=!!document.querySelector('" + STOP_SELECTOR + "');"
            + "if(now){path=location.pathname;}"
            + "if(now===on)return;"
            + "on=now;"
            + "window.farmclaudeStatus.postMessage(now?'1':(path===location.pathname?'0':'2'));"
            + "}"
            + "new MutationObserver(check).observe(document,"
            + "{childList:true,subtree:true,attributes:true,attributeFilter:['aria-label']});"
            + "check();"
            + "})();";
    private static final String[] DOMAINS = {"claude.ai", "claude.com", "anthropic.com"};
    private static final int SOIL = Color.rgb(26, 16, 15);
    private static final int SOIL_2 = Color.rgb(44, 27, 24);
    private static final int EMBER = Color.rgb(240, 118, 58);
    private static final int BLOOD = Color.rgb(216, 30, 44);
    private static final int PICK_FILE = 1;
    // Palet tag (latar, teks), sama dengan versi Windows.
    private static final int[] TAG_BG = {0xFFF0763A, 0xFFD81E2C, 0xFF4CAF6D, 0xFF4A9DE0,
            0xFFE8B93A, 0xFFA469E0, 0xFF7C8A99, 0xFFE06B9D};
    private static final int[] TAG_FG = {0xFF1A0A05, 0xFFFFF3E6, 0xFF06170C, 0xFF04121F,
            0xFF241A02, 0xFF150A24, 0xFF0C1116, 0xFF240C17};
    private static final String[] TAG_NAMES = {"Oren", "Merah", "Hijau", "Biru",
            "Emas", "Ungu", "Kelabu", "Merah jambu"};

    // Susunan = paling lama digunakan dahulu.
    private final Map<String, WebView> views = new LinkedHashMap<>();
    private final Set<String> busy = new HashSet<>();
    private final Map<String, Runnable> finishing = new HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean resumed;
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
        bar.addView(button("Usage", v -> showUsage()),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)));
        bar.addView(button("Muat semula", v -> {
            WebView view = current();
            if (view != null) unlessAnswering(view::reload);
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

        KeepAliveService.clearStale(this);
        Accounts.Account first = state == null
                ? accounts.find(getIntent().getStringExtra(KeepAliveService.EXTRA_ACCOUNT)) : null;
        if (first == null) first = accounts.find(accounts.last());
        if (first != null) openByUser(first);
        else showPanel();
        if (state == null) UpdateCheck.run(this);
    }

    /** Notifikasi akaun ditekan. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (accounts == null) return;
        Accounts.Account account = accounts.find(intent.getStringExtra(KeepAliveService.EXTRA_ACCOUNT));
        if (account != null) openByUser(account);
    }

    /**
     * Buka akaun atas tindakan pengguna, lalu hidupkan ciri latar. Pemulihan renderer
     * guna open() terus, supaya "Henti" tak dibatalkan dan tiada permulaan dari latar.
     */
    private void openByUser(Accounts.Account account) {
        open(account);
        KeepAliveService.start(this);
        showBusyAgain();
        askNotificationsOnce();
    }

    private void showBusyAgain() {
        for (String id : busy) {
            Accounts.Account account = accounts.find(id);
            if (account != null) KeepAliveService.showBusy(this, account);
        }
    }

    private void askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences prefs = getSharedPreferences("latar", MODE_PRIVATE);
        if (prefs.getBoolean("dahTanyaNotis", false)) return;
        prefs.edit().putBoolean("dahTanyaNotis", true).apply();
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, ASK_NOTIFICATIONS);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        // Hantar semula notifikasi yang tersorok sebelum kebenaran diberi.
        if (request == ASK_NOTIFICATIONS && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            KeepAliveService.start(this);
            showBusyAgain();
        }
    }

    /** Status daripada WATCHER untuk satu akaun. */
    private void onStatus(String id, String status) {
        Accounts.Account account = accounts.find(id);
        if (account == null) return;
        if ("1".equals(status)) {
            Runnable waiting = finishing.remove(id);
            if (waiting != null) main.removeCallbacks(waiting);
            busy.add(id);
            KeepAliveService.showBusy(this, account);
        } else if ("0".equals(status)) {
            if (!busy.contains(id) || finishing.containsKey(id)) return;
            Runnable done = () -> {
                finishing.remove(id);
                busy.remove(id);
                if (resumed && active != null && active.id.equals(id)) KeepAliveService.clear(this, id);
                else KeepAliveService.showDone(this, account);
                trimViews();
            };
            finishing.put(id, done);
            main.postDelayed(done, DONE_DELAY_MS);
        } else {
            forget(id);
        }
    }

    /** Berhenti jejak jawapan yang tak dapat dipastikan siap; jangan dakwa "dah siap". */
    private void forget(String id) {
        Runnable waiting = finishing.remove(id);
        if (waiting != null) main.removeCallbacks(waiting);
        if (busy.remove(id)) KeepAliveService.clear(this, id);
    }

    /** Had WebView hidup: buang yang paling lama tak digunakan, kecuali yang aktif atau sedang menjawab. */
    private void trimViews() {
        for (String id : new ArrayList<>(views.keySet())) {
            if (views.size() <= MAX_VIEWS) return;
            if ((active != null && active.id.equals(id)) || busy.contains(id)) continue;
            WebView view = views.remove(id);
            WebViewCompat.getProfile(view).getCookieManager().flush();
            pages.removeView(view);
            view.destroy();
        }
    }

    /** Navigasi sahaja; app tak baca kandungan laman. */
    private void showUsage() {
        WebView view = current();
        if (view == null) {
            toast("Pilih akaun dulu.");
            return;
        }
        panel.setVisibility(View.GONE);
        unlessAnswering(() -> view.loadUrl(USAGE));
    }

    /** Memuat halaman lain akan memutuskan jawapan yang sedang berjalan, jadi tanya dahulu. */
    private void unlessAnswering(Runnable action) {
        if (active == null || !busy.contains(active.id)) {
            action.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Claude sedang menjawab")
                .setMessage("Teruskan? Paparan jawapan ini akan terputus.")
                .setPositiveButton("Teruskan", (dialog, which) -> action.run())
                .setNegativeButton("Tunggu", null)
                .show();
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
        WebView view = views.remove(account.id);
        if (view == null) {
            view = create(account.id);
            pages.addView(view);
        }
        views.put(account.id, view); // masuk semula di hujung = paling baru digunakan
        for (WebView other : views.values()) other.setVisibility(other == view ? View.VISIBLE : View.GONE);
        active = account;
        accounts.setLast(account.id);
        title.setText(account.name + "  \u25BE");
        panel.setVisibility(View.GONE);
        trimViews();
        if (!busy.contains(account.id)) KeepAliveService.clear(this, account.id);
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
            row.setGravity(Gravity.CENTER_VERTICAL);
            Button name = button(account.name, v -> openByUser(account));
            name.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            name.setTextColor(account == active ? EMBER : Color.WHITE);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            // Tag di bawah nama supaya nama tak terhimpit pada skrin sempit.
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.addView(name, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(account.tag == null ? 56 : 40)));
            if (account.tag != null) column.addView(badge(account), badgeParams());
            row.addView(column, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(icon("#", "Tag " + account.name, v -> askTag(account)), iconParams());
            row.addView(icon("\u270E", "Tukar nama " + account.name, v -> askName("Tukar nama", account.name, text -> {
                accounts.rename(account, text);
                if (busy.contains(account.id)) KeepAliveService.showBusy(this, account);
                else KeepAliveService.clear(this, account.id);
                if (account == active) title.setText(text + "  \u25BE");
                showPanel();
            })), iconParams());
            Button delete = icon("\u2715", "Buang " + account.name, v -> askDelete(account));
            delete.setTextColor(BLOOD);
            row.addView(delete, iconParams());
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
                askName("Akaun baru", "Akaun " + (accounts.list.size() + 1), text -> openByUser(accounts.add(text))));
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

    private static int tagIndex(int color) {
        return color < 0 || color >= TAG_BG.length ? 0 : color;
    }

    private TextView badge(Accounts.Account account) {
        int color = tagIndex(account.tagColor);
        TextView badge = label(account.tag, 11);
        badge.setTextColor(TAG_FG[color]);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setMaxWidth(dp(180));
        badge.setPadding(dp(8), dp(2), dp(8), dp(2));
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(999));
        pill.setColor(TAG_BG[color]);
        badge.setBackground(pill);
        return badge;
    }

    private LinearLayout.LayoutParams badgeParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(14), 0, 0, dp(6));
        return params;
    }

    /** Butang simbol kecil di hujung baris akaun. */
    private Button icon(String symbol, String description, View.OnClickListener click) {
        Button button = button(symbol, click);
        button.setPadding(0, 0, 0, 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setContentDescription(description);
        return button;
    }

    private LinearLayout.LayoutParams iconParams() {
        return new LinearLayout.LayoutParams(dp(44), dp(56));
    }

    private void askTag(Accounts.Account account) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(16)});
        input.setHint("Tag, contohnya Kerja");
        if (account.tag != null) {
            input.setText(account.tag);
            input.selectAll();
        }

        int[] picked = {tagIndex(account.tagColor)};
        View[] dots = new View[TAG_BG.length];
        LinearLayout colors = new LinearLayout(this); // dua baris, 4 warna setiap satu
        colors.setOrientation(LinearLayout.VERTICAL);
        LinearLayout line = null;
        for (int i = 0; i < dots.length; i++) {
            if (i % 4 == 0) {
                line = new LinearLayout(this);
                colors.addView(line);
            }
            final int index = i;
            View dot = new View(this);
            dot.setContentDescription("Warna " + TAG_NAMES[i]);
            dot.setOnClickListener(v -> {
                picked[0] = index;
                paintDots(dots, index);
            });
            dots[i] = dot;
            FrameLayout cell = new FrameLayout(this);
            cell.addView(dot, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
            line.addView(cell, new LinearLayout.LayoutParams(0, dp(44), 1));
        }
        paintDots(dots, picked[0]);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(8), dp(16), 0);
        body.addView(input);
        body.addView(colors);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        new AlertDialog.Builder(this)
                .setTitle("Tag untuk " + account.name)
                .setView(scroll)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", (d, w) -> {
                    // Teks kosong = buang tag.
                    String text = input.getText().toString().trim();
                    accounts.setTag(account, text.isEmpty() ? null : text, picked[0]);
                    showPanel();
                })
                .show();
    }

    private void paintDots(View[] dots, int picked) {
        for (int i = 0; i < dots.length; i++) {
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(TAG_BG[i]);
            if (i == picked) circle.setStroke(dp(2), Color.WHITE);
            dots[i].setBackground(circle);
            dots[i].setSelected(i == picked); // untuk pembaca skrin
        }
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
        forget(account.id);
        KeepAliveService.clear(this, account.id);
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
        if (views.isEmpty()) KeepAliveService.stop(this);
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
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            Set<String> origins = Collections.singleton("https://claude.ai");
            WebViewCompat.addWebMessageListener(view, "farmclaudeStatus", origins,
                    (w, message, origin, mainFrame, reply) -> {
                        // Abaikan mesej lewat daripada WebView yang dah dimusnahkan.
                        if (mainFrame && views.get(profile) == w) onStatus(profile, message.getData());
                    });
            WebViewCompat.addDocumentStartJavaScript(view, WATCHER, origins);
        }
        view.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView w, String url, Bitmap favicon) {
                forget(profile); // muat halaman baru: status lama tak sah lagi
            }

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
                forget(profile);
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
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (active != null && !busy.contains(active.id)) KeepAliveService.clear(this, active.id);
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
        // Sengaja tak panggil WebView.onPause()/pauseTimers(): halaman dibiarkan jalan di latar.
        for (WebView view : views.values()) WebViewCompat.getProfile(view).getCookieManager().flush();
    }

    @Override
    protected void onDestroy() {
        // WebView activity ni tak boleh dipakai lagi, jadi status "sedang menjawab" pun tamat.
        for (String id : new ArrayList<>(busy)) forget(id);
        for (WebView view : views.values()) {
            pages.removeView(view);
            view.destroy();
        }
        views.clear();
        KeepAliveService.stop(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (panel != null && panel.getVisibility() == View.VISIBLE && active != null) {
            panel.setVisibility(View.GONE);
            return;
        }
        WebView view = accounts == null ? null : current();
        if (view != null && view.canGoBack()) view.goBack();
        // Jangan tamatkan Activity: WebView semua akaun akan mati bersamanya.
        else if (!views.isEmpty()) moveTaskToBack(true);
        else super.onBackPressed();
    }
}
