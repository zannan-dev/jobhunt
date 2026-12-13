package com.zannan.jobhunt;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * JobHunt, rebuilt fully native. Same design, data model and behaviour as
 * Zannan's HTML app, with native screens, storage, splash and animations.
 */
public class MainActivity extends Activity {

    private static final int IMPORT_REQUEST = 4201;
    private static final long SPLASH_MIN_MS = 1150;

    private Palette p;
    private boolean darkTheme;
    private String themeMode = "system";

    private final List<Job> jobs = new ArrayList<>();
    private final List<String> platforms = new ArrayList<>();
    private final List<Job> filtered = new ArrayList<>();
    private String activeTab = "apply";
    private String searchQuery = "";
    private boolean staleOnly = false;
    private List<Job> undoSnapshot = null;
    private boolean animateCards = true;
    private boolean suppressSearchWatcher;

    private FrameLayout root;
    private LinearLayout mainLayout;
    private LinearLayout headerLayout;
    private TextView staleBadge;
    private LinearLayout staleButton;
    private EditText searchInput;
    private View clearSearchButton;
    private ScrollView listScroll;
    private LinearLayout listContainer;
    private final Map<String, View> cardCache = new HashMap<>();
    private boolean pendingScrollTop;
    private LinearLayout emptyContainer;
    private ScrollView settingsScroll;
    private LinearLayout dock;
    private View fab;
    private LinearLayout toastView;
    private TextView toastMessage;
    private View toastUndo;
    private FrameLayout overlay;
    private LinearLayout splash;
    private boolean splashHidden = false;
    private long splashShownAt;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable toastHideRunnable;

    // ---------- small helpers ----------

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) {
            d.setStroke(Math.max(1, dp(1)), stroke);
        }
        return d;
    }

    private TextView text(String value, float sizeSp, int color, boolean bold,
                          boolean serif) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (serif) {
            view.setTypeface(Typeface.create("serif",
                    bold ? Typeface.BOLD : Typeface.NORMAL));
        } else if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout.LayoutParams weightParams(float weight) {
        return new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** Soft press-scale feedback, like the web app's :active states. */
    private void addPressEffect(final View view) {
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                } else if (event.getAction() == MotionEvent.ACTION_UP
                        || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(130).start();
                }
                return false;
            }
        });
    }

    private LinearLayout iconButton(String icon, int iconColor, int bg, int border,
                                    String description, View.OnClickListener listener) {
        LinearLayout button = new LinearLayout(this);
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(bg, border, 10));
        button.setContentDescription(description);
        IconView iconView = new IconView(this, icon, iconColor, 1.9f);
        button.addView(iconView, new LinearLayout.LayoutParams(dp(17), dp(17)));
        button.setOnClickListener(listener);
        addPressEffect(button);
        return button;
    }

    // ---------- lifecycle ----------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        splashShownAt = System.currentTimeMillis();
        loadTheme();
        loadPlatforms();
        loadJobs();
        buildUi(true);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                hideSplash();
            }
        }, SPLASH_MIN_MS);
    }

    private void loadTheme() {
        themeMode = getSharedPreferences("jobhunt_native", MODE_PRIVATE)
                .getString("theme_mode", "system");
        if (themeMode.equals("dark")) {
            darkTheme = true;
        } else if (themeMode.equals("light")) {
            darkTheme = false;
        } else {
            themeMode = "system";
            int night = getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            darkTheme = night == Configuration.UI_MODE_NIGHT_YES;
        }
        p = new Palette(darkTheme);
    }

    private void setThemeMode(String mode) {
        themeMode = mode;
        getSharedPreferences("jobhunt_native", MODE_PRIVATE)
                .edit().putString("theme_mode", mode).apply();
        loadTheme();
        splashHidden = true;
        // Settings is a nav screen now, so rebuilding for the new palette
        // simply redraws it in place; activeTab is preserved.
        buildUi(false);
    }

    private void loadPlatforms() {
        platforms.clear();
        SharedPreferences prefs =
                getSharedPreferences("jobhunt_native", MODE_PRIVATE);
        if (!prefs.contains("platforms")) {
            for (String platform : Job.DEFAULT_PLATFORMS) {
                platforms.add(platform);
            }
            savePlatforms();
            return;
        }
        try {
            JSONArray array = new JSONArray(prefs.getString("platforms", "[]"));
            for (int i = 0; i < array.length(); i++) {
                String platform = array.optString(i, "").trim();
                if (!platform.isEmpty() && !hasPlatform(platform)) {
                    platforms.add(platform);
                }
            }
        } catch (Exception e) {
            for (String platform : Job.DEFAULT_PLATFORMS) {
                platforms.add(platform);
            }
        }
    }

    private boolean hasPlatform(String name) {
        for (String platform : platforms) {
            if (platform.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private void savePlatforms() {
        JSONArray array = new JSONArray();
        for (String platform : platforms) {
            array.put(platform);
        }
        getSharedPreferences("jobhunt_native", MODE_PRIVATE)
                .edit().putString("platforms", array.toString()).apply();
    }

    private void applySystemBars() {
        Window window = getWindow();
        window.setStatusBarColor(p.paper);
        window.setNavigationBarColor(p.paper);
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (darkTheme) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
    }

    private void buildUi(boolean withSplash) {
        applySystemBars();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
        }
        root = new FrameLayout(this);
        root.setBackgroundColor(p.paper);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = insets.getSystemWindowInsetTop();
                int bottom = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                    bottom = Math.max(bottom, ime);
                }
                v.setPadding(0, top, 0, bottom);
                return insets;
            }
        });

        mainLayout = column();
        mainLayout.setBackgroundColor(p.paper);
        mainLayout.addView(buildContent(),
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(mainLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        fab = buildFab();
        FrameLayout.LayoutParams fabParams = new FrameLayout.LayoutParams(dp(56), dp(56));
        fabParams.gravity = Gravity.BOTTOM | Gravity.END;
        fabParams.setMargins(0, 0, dp(16), dp(92));
        root.addView(fab, fabParams);

        dock = buildDock();
        FrameLayout.LayoutParams dockParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dockParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        dockParams.setMargins(dp(14), 0, dp(14), dp(14));
        root.addView(dock, dockParams);

        toastView = buildToast();
        FrameLayout.LayoutParams toastParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toastParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        toastParams.setMargins(dp(16), 0, dp(16), dp(160));
        root.addView(toastView, toastParams);

        overlay = new FrameLayout(this);
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        if (withSplash) {
            splash = buildSplash();
            root.addView(splash, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            headerLayout.setAlpha(0f);
            dock.setAlpha(0f);
            dock.setTranslationY(dp(24));
            fab.setAlpha(0f);
            fab.setScaleX(0.6f);
            fab.setScaleY(0.6f);
            animateSplashIn();
        }

        setContentView(root);
        root.requestApplyInsets();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    "android.permission.POST_NOTIFICATIONS"}, 7003);
        }
        Reminders.scheduleAll(this, jobs);
        renderAll(true);
    }

    // ---------- splash ----------

    private LinearLayout buildSplash() {
        LinearLayout layout = column();
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(p.paper);
        layout.setPadding(dp(32), dp(32), dp(32), dp(32));

        ImageView icon = new ImageView(this);
        icon.setId(1);
        icon.setImageResource(R.drawable.splash_icon);
        icon.setContentDescription("JobHunt");
        LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(dp(112), dp(112));
        iconParams.gravity = Gravity.CENTER_HORIZONTAL;
        layout.addView(icon, iconParams);

        TextView title = text("JobHunt", 36, p.ink, true, true);
        title.setId(2);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(22), 0, 0);
        layout.addView(title);

        TextView tagline = text("Your Dubai job hunt, beautifully organised.",
                15, p.muted, false, false);
        tagline.setId(3);
        tagline.setGravity(Gravity.CENTER);
        tagline.setPadding(0, dp(8), 0, dp(34));
        layout.addView(tagline);

        ProgressBar progress = new ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setId(4);
        progress.setIndeterminate(true);
        progress.getIndeterminateDrawable().setTint(p.terracotta);
        LinearLayout.LayoutParams progressParams =
                new LinearLayout.LayoutParams(dp(128), dp(4));
        progressParams.gravity = Gravity.CENTER_HORIZONTAL;
        layout.addView(progress, progressParams);
        return layout;
    }

    private void animateSplashIn() {
        View icon = splash.findViewById(1);
        View title = splash.findViewById(2);
        View tagline = splash.findViewById(3);
        View progress = splash.findViewById(4);
        icon.setAlpha(0f);
        icon.setScaleX(0.78f);
        icon.setScaleY(0.78f);
        icon.setTranslationY(dp(14));
        icon.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(620).start();
        title.setAlpha(0f);
        title.setTranslationY(dp(16));
        title.animate().alpha(1f).translationY(0f)
                .setStartDelay(160).setDuration(520).start();
        tagline.setAlpha(0f);
        tagline.setTranslationY(dp(12));
        tagline.animate().alpha(1f).translationY(0f)
                .setStartDelay(280).setDuration(520).start();
        progress.setAlpha(0f);
        progress.animate().alpha(1f).setStartDelay(420).setDuration(420).start();
    }

    private void hideSplash() {
        if (splashHidden || splash == null) return;
        long elapsed = System.currentTimeMillis() - splashShownAt;
        if (elapsed < SPLASH_MIN_MS) {
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    hideSplash();
                }
            }, SPLASH_MIN_MS - elapsed);
            return;
        }
        splashHidden = true;
        headerLayout.setTranslationY(-dp(10));
        headerLayout.animate().alpha(1f).translationY(0f).setDuration(450).start();
        dock.animate().alpha(1f).translationY(0f)
                .setStartDelay(120).setDuration(500).start();
        fab.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(300).setDuration(420).start();
        animateCards = true;
        renderList();
        splash.animate().alpha(0f).scaleX(1.045f).scaleY(1.045f)
                .setDuration(440)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        splash.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    // ---------- header ----------

    private View buildHeader() {
        headerLayout = column();
        headerLayout.setBackground(rounded(
                p.card, p.hairline, 24));
        headerLayout.setPadding(dp(12), dp(10), dp(12), dp(10));
        // Search only: no JobHunt icon or title in the app bar.
        headerLayout.addView(buildSearchRow(), matchWrap());

        return headerLayout;
    }

    private View buildSearchRow() {
        LinearLayout searchRow = row();

        LinearLayout searchBox = row();
        searchBox.setBackground(rounded(p.card, p.hairline, 999));
        searchBox.setPadding(dp(14), 0, dp(6), 0);
        IconView searchIcon = new IconView(this, "search", p.muted, 1.9f);
        searchBox.addView(searchIcon, new LinearLayout.LayoutParams(dp(15), dp(15)));

        searchInput = new EditText(this);
        searchInput.setHint("Search role, company, location, contact...");
        searchInput.setTextSize(12.5f);
        searchInput.setTextColor(p.ink);
        searchInput.setHintTextColor(p.muted);
        searchInput.setBackgroundColor(Color.TRANSPARENT);
        searchInput.setSingleLine(true);
        searchInput.setPadding(dp(8), dp(10), dp(4), dp(10));
        if (!searchQuery.isEmpty()) {
            suppressSearchWatcher = true;
            searchInput.setText(searchQuery);
            searchInput.setSelection(searchQuery.length());
            suppressSearchWatcher = false;
        }
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override
            public void afterTextChanged(Editable s) {
                if (suppressSearchWatcher) return;
                searchQuery = s.toString();
                if (clearSearchButton != null) {
                    clearSearchButton.setVisibility(
                            searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                }
                animateCards = false;
                pendingScrollTop = true;
                renderList();
            }
        });
        searchBox.addView(searchInput, weightParams(1f));

        LinearLayout clear = new LinearLayout(this);
        clear.setGravity(Gravity.CENTER);
        IconView clearIcon = new IconView(this, "x", p.muted, 1.9f);
        clear.addView(clearIcon, new LinearLayout.LayoutParams(dp(15), dp(15)));
        clear.setContentDescription("Clear search");
        clear.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searchQuery = "";
                searchInput.setText("");
                animateCards = false;
                renderList();
            }
        });
        clearSearchButton = clear;
        searchBox.addView(clear, new LinearLayout.LayoutParams(dp(28), dp(32)));
        searchRow.addView(searchBox, weightParams(1f));

        staleButton = row();
        staleButton.setPadding(dp(12), dp(10), dp(12), dp(10));
        staleButton.setContentDescription("Show applications waiting over 3 days");
        IconView clockIcon = new IconView(this, "clock", p.secondary, 1.9f);
        clockIcon.setId(10);
        staleButton.addView(clockIcon, new LinearLayout.LayoutParams(dp(14), dp(14)));
        staleBadge = text("0", 12, p.secondary, true, false);
        staleBadge.setPadding(dp(5), 0, 0, 0);
        staleButton.addView(staleBadge);
        staleButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                staleOnly = !staleOnly;
                if (staleOnly) activeTab = "all";
                pendingScrollTop = true;
                renderAll(true);
            }
        });
        addPressEffect(staleButton);
        LinearLayout.LayoutParams staleParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        staleParams.setMarginStart(dp(8));
        searchRow.addView(staleButton, staleParams);
        return searchRow;
    }

    private void updateStaleButton() {
        if (staleButton == null || staleBadge == null) return;
        int staleCount = 0;
        for (Job job : jobs) {
            if (job.isStale()) staleCount++;
        }
        staleBadge.setText(String.valueOf(staleCount));
        staleButton.setBackground(rounded(
                staleOnly ? p.ochreSoft : p.card,
                staleOnly ? p.ochre : p.hairline, 999));
        staleBadge.setTextColor(staleOnly ? p.ochre : p.secondary);
        IconView clock = (IconView) staleButton.findViewById(10);
        if (clock != null) clock.setIconColor(staleOnly ? p.ochre : p.secondary);
    }

    // ---------- content, dock, fab, toast ----------

    private View buildContent() {
        FrameLayout content = new FrameLayout(this);
        content.setBackgroundColor(p.paper);

        cardCache.clear();
        listScroll = new ScrollView(this);
        listScroll.setVerticalScrollBarEnabled(false);
        listScroll.setClipToPadding(false);
        listContainer = column();
        listContainer.setPadding(dp(16), dp(94), dp(16), dp(172));
        listContainer.setClipToPadding(false);
        listScroll.addView(listContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        listScroll.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_MOVE
                        && searchInput != null && searchInput.hasFocus()) {
                    InputMethodManager imm = (InputMethodManager)
                            getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
                    }
                    searchInput.clearFocus();
                }
                return false;
            }
        });
        content.addView(listScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        emptyContainer = column();
        emptyContainer.setGravity(Gravity.CENTER);
        emptyContainer.setPadding(dp(16), dp(94), dp(16), dp(156));
        emptyContainer.setVisibility(View.GONE);
        content.addView(emptyContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        settingsScroll = new ScrollView(this);
        settingsScroll.setVerticalScrollBarEnabled(false);
        settingsScroll.setClipToPadding(false);
        LinearLayout settingsContainer = column();
        settingsContainer.setPadding(dp(16), dp(22), dp(16), dp(124));
        settingsContainer.setClipToPadding(false);
        settingsContainer.addView(buildSettingsBody());
        settingsScroll.addView(settingsContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        settingsScroll.setVisibility(View.GONE);
        content.addView(settingsScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        View header = buildHeader();
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        headerParams.gravity = Gravity.TOP;
        headerParams.setMargins(dp(12), dp(10), dp(12), 0);
        content.addView(header, headerParams);
        return content;
    }

    private View buildFab() {
        LinearLayout button = new LinearLayout(this);
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(p.terracotta, 0, 16));
        button.setContentDescription("New Lead");
        IconView plus = new IconView(this, "plus", Color.WHITE, 2.6f);
        button.addView(plus, new LinearLayout.LayoutParams(dp(24), dp(24)));
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showJobForm(null);
            }
        });
        addPressEffect(button);
        return button;
    }

    private LinearLayout buildDock() {
        LinearLayout nav = row();
        nav.setBackground(rounded(p.dockBg, p.hairline, 999));
        nav.setPadding(dp(6), dp(6), dp(6), dp(6));
        nav.setClipChildren(false);
        nav.setClipToPadding(false);
        return nav;
    }

    private void renderDock() {
        dock.removeAllViews();
        dock.addView(navButton("apply", "Apply", "edit"));
        dock.addView(navButton("followup", "Follow-Up", "clock"));
        dock.addView(navButton("referrals", "Referrals", "users"));
        dock.addView(navButton("all", "All", "book"));
        dock.addView(navButton("settings", "Settings", "gear"));
    }

    private View navButton(final String tab, String label, String icon) {
        boolean active = activeTab.equals(tab);
        int count = 0;
        for (Job job : jobs) {
            if (tab.equals("all") || job.stage.equals(tab)) count++;
        }
        boolean showBadge = !tab.equals("settings");

        LinearLayout button = column();
        button.setGravity(Gravity.CENTER);
        button.setClipChildren(false);
        button.setClipToPadding(false);
        button.setPadding(dp(2), dp(8), dp(2), dp(8));
        button.setMinimumHeight(dp(56));
        if (active) {
            button.setBackground(rounded(p.terracotta, p.terracotta, 999));
        }

        FrameLayout iconWrap = new FrameLayout(this);
        iconWrap.setClipChildren(false);
        iconWrap.setClipToPadding(false);
        IconView iconView = new IconView(this, icon,
                active ? Color.parseColor("#FAF8F5") : p.secondary, 2f);
        FrameLayout.LayoutParams iconParams =
                new FrameLayout.LayoutParams(dp(17), dp(17));
        iconParams.gravity = Gravity.CENTER;
        iconWrap.addView(iconView, iconParams);

        TextView badge = text(String.valueOf(count), 9.5f,
                active ? Color.parseColor("#FAF8F5") : p.secondary, true, false);
        badge.setBackground(rounded(
                active ? Color.argb(56, 255, 255, 255) : p.card,
                active ? Color.argb(76, 255, 255, 255) : p.hairline, 999));
        badge.setPadding(dp(5), 0, dp(5), 0);
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeParams.gravity = Gravity.TOP | Gravity.END;
        badgeParams.setMargins(0, -dp(4), -dp(10), 0);
        if (showBadge) {
            iconWrap.addView(badge, badgeParams);
        }
        LinearLayout.LayoutParams wrapParams =
                new LinearLayout.LayoutParams(dp(34), dp(22));
        wrapParams.gravity = Gravity.CENTER_HORIZONTAL;
        button.addView(iconWrap, wrapParams);

        TextView labelView = text(label, 10.5f,
                active ? Color.parseColor("#FAF8F5") : p.secondary, true, false);
        labelView.setGravity(Gravity.CENTER);
        labelView.setSingleLine(true);
        labelView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            labelView.setAutoSizeTextTypeUniformWithConfiguration(
                    8, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        button.addView(labelView);

        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setActiveTab(tab);
            }
        });
        addPressEffect(button);
        button.setLayoutParams(weightParams(1f));
        return button;
    }

    private LinearLayout buildToast() {
        LinearLayout toast = row();
        toast.setBackground(rounded(p.toastBg, 0, 16));
        toast.setPadding(dp(12), dp(10), dp(10), dp(10));
        toast.setMinimumHeight(dp(56));
        toast.setGravity(Gravity.CENTER_VERTICAL);
        toast.setVisibility(View.GONE);

        LinearLayout checkCircle = new LinearLayout(this);
        checkCircle.setGravity(Gravity.CENTER);
        checkCircle.setBackground(rounded(
                Color.argb(46, 34, 197, 94), 0, 999));
        IconView check = new IconView(this, "check",
                Color.parseColor("#22C55E"), 2.4f);
        checkCircle.addView(check, new LinearLayout.LayoutParams(dp(15), dp(15)));
        toast.addView(checkCircle, new LinearLayout.LayoutParams(dp(30), dp(30)));

        toastMessage = text("", 13, p.toastText, true, false);
        toastMessage.setMaxLines(2);
        toastMessage.setEllipsize(android.text.TextUtils.TruncateAt.END);
        toastMessage.setLineSpacing(dp(2), 1f);
        toastMessage.setGravity(Gravity.CENTER_VERTICAL);
        toastMessage.setPadding(dp(10), 0, dp(10), 0);
        toast.addView(toastMessage, weightParams(1f));

        LinearLayout undo = row();
        undo.setBackground(rounded(p.toastUndoBg, 0, 9));
        undo.setPadding(dp(13), dp(9), dp(13), dp(9));
        undo.setMinimumHeight(dp(40));
        undo.setGravity(Gravity.CENTER);
        IconView undoIcon = new IconView(this, "undo", p.toastUndoText, 2.2f);
        undo.addView(undoIcon, new LinearLayout.LayoutParams(dp(13), dp(13)));
        TextView undoLabel = text("Undo", 12.5f, p.toastUndoText, true, false);
        undoLabel.setPadding(dp(5), 0, 0, 0);
        undo.addView(undoLabel);
        undo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                undoLastAction();
            }
        });
        addPressEffect(undo);
        toastUndo = undo;
        toast.addView(undo);

        // Slide-to-dismiss, like the original snackbar.
        toast.setOnTouchListener(new View.OnTouchListener() {
            private float startX;
            private float startY;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startX = event.getRawX();
                    startY = event.getRawY();
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    float dx = event.getRawX() - startX;
                    float dy = event.getRawY() - startY;
                    v.setTranslationX(dx);
                    v.setTranslationY(Math.max(0, dy));
                    v.setAlpha(Math.max(0.25f,
                            1f - Math.max(Math.abs(dx), Math.abs(dy)) / dp(220)));
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_UP
                        || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    float dx = event.getRawX() - startX;
                    float dy = event.getRawY() - startY;
                    if (Math.abs(dx) > dp(90) || dy > dp(60)) {
                        hideToast();
                    } else {
                        v.animate().translationX(0).translationY(0).alpha(1f)
                                .setDuration(200).start();
                    }
                    return true;
                }
                return false;
            }
        });
        return toast;
    }

    private void showToast(String message, List<Job> snapshot) {
        toastMessage.setText(message);
        undoSnapshot = snapshot;
        toastUndo.setVisibility(snapshot != null ? View.VISIBLE : View.GONE);
        if (toastHideRunnable != null) handler.removeCallbacks(toastHideRunnable);
        toastView.setVisibility(View.VISIBLE);
        toastView.setAlpha(0f);
        toastView.setTranslationX(0);
        toastView.setTranslationY(dp(24));
        toastView.animate().alpha(1f).translationY(0).setDuration(280).start();
        toastHideRunnable = new Runnable() {
            @Override
            public void run() {
                hideToast();
            }
        };
        handler.postDelayed(toastHideRunnable, 6000);
    }

    private void hideToast() {
        if (toastView.getVisibility() != View.VISIBLE) return;
        toastView.animate().alpha(0f).translationY(dp(24)).setDuration(240)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        toastView.setVisibility(View.GONE);
                        toastView.setTranslationX(0);
                        toastView.setTranslationY(0);
                        toastView.setAlpha(1f);
                    }
                })
                .start();
    }

    private void undoLastAction() {
        if (undoSnapshot == null) return;
        jobs.clear();
        jobs.addAll(Job.cloneList(undoSnapshot));
        undoSnapshot = null;
        saveJobs();
        renderAll(true);
        toastMessage.setText("Action undone");
        toastUndo.setVisibility(View.GONE);
        if (toastHideRunnable != null) handler.removeCallbacks(toastHideRunnable);
        toastHideRunnable = new Runnable() {
            @Override
            public void run() {
                hideToast();
            }
        };
        handler.postDelayed(toastHideRunnable, 2200);
    }

    private void setActiveTab(String tab) {
        activeTab = tab;
        staleOnly = false;
        pendingScrollTop = true;
        renderAll(true);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Reminders.scheduleAll(this, jobs);
    }

    private void renderAll(boolean animate) {
        animateCards = animate;
        updateStaleButton();
        renderDock();
        boolean settings = activeTab.equals("settings");
        if (headerLayout != null) {
            // Settings screen has no app bar at all.
            headerLayout.setVisibility(settings ? View.GONE : View.VISIBLE);
        }
        if (fab != null && !overlayOpen()) {
            fab.setVisibility(settings ? View.GONE : View.VISIBLE);
        }
        if (settings) {
            if (listScroll != null) listScroll.setVisibility(View.GONE);
            if (emptyContainer != null) {
                emptyContainer.setVisibility(View.GONE);
            }
            if (settingsScroll != null) {
                settingsScroll.setVisibility(View.VISIBLE);
            }
        } else {
            if (settingsScroll != null) {
                settingsScroll.setVisibility(View.GONE);
            }
            renderList();
        }
    }

    // ---------- job list ----------

    private void renderList() {
        if (listScroll == null || listContainer == null
                || emptyContainer == null) return;
        final int savedScrollY = pendingScrollTop ? 0 : listScroll.getScrollY();
        pendingScrollTop = false;
        filtered.clear();
        String query = searchQuery.trim().toLowerCase(Locale.US);
        for (Job job : jobs) {
            if (!activeTab.equals("all") && !job.stage.equals(activeTab)) continue;
            if (staleOnly && !job.isStale()) continue;
            if (!query.isEmpty()) {
                String haystack = (job.title + " " + job.company + " " + job.location
                        + " " + job.salary + " " + job.contactName + " " + job.phone
                        + " " + job.status + " " + job.source + " " + job.notes)
                        .toLowerCase(Locale.US);
                if (!haystack.contains(query)) continue;
            }
            filtered.add(job);
        }

        listContainer.removeAllViews();
        for (int i = 0; i < filtered.size(); i++) {
            Job job = filtered.get(i);
            String tag = job.id + "|" + job.updatedAt + "|" + job.status
                    + "|" + job.stage + "|" + job.source + "|" + job.reminderAt
                    + "|" + job.reminderType + "|" + darkTheme;
            View card = cardCache.get(tag);
            if (card == null) {
                card = buildJobCard(job);
                cardCache.put(tag, card);
            }
            card.animate().cancel();
            card.setAlpha(1f);
            card.setTranslationY(0);
            if (animateCards && splashHidden) {
                card.setAlpha(0f);
                card.setTranslationY(dp(14));
                card.animate().alpha(1f).translationY(0)
                        .setStartDelay(Math.min(i, 8) * 45L)
                        .setDuration(380)
                        .start();
            }
            LinearLayout.LayoutParams cardParams = matchWrap();
            cardParams.setMargins(0, 0, 0, dp(12));
            listContainer.addView(card, cardParams);
        }
        animateCards = false;
        listScroll.post(new Runnable() {
            @Override
            public void run() {
                listScroll.scrollTo(0, savedScrollY);
            }
        });

        boolean hasFilters = !query.isEmpty() || staleOnly;
        if (filtered.isEmpty()) {
            listScroll.setVisibility(View.GONE);
            emptyContainer.setVisibility(View.VISIBLE);
            buildEmptyState(hasFilters);
        } else {
            emptyContainer.setVisibility(View.GONE);
            listScroll.setVisibility(View.VISIBLE);
        }
    }

    private void buildEmptyState(boolean hasFilters) {
        emptyContainer.removeAllViews();
        String title;
        String body;
        String icon;
        if (hasFilters) {
            title = "No matching leads";
            body = "Try clearing your search or status filters to see all entries in this section.";
            icon = "search";
        } else if (activeTab.equals("apply")) {
            title = "Nothing queued to apply today";
            body = "Tap the + button below whenever you spot a new role to save and track.";
            icon = "edit";
        } else if (activeTab.equals("followup")) {
            title = "No pending follow-ups";
            body = "Applications you mark as applied or awaiting a reply will appear right here.";
            icon = "clock";
        } else if (activeTab.equals("referrals")) {
            title = "No referrals or contacts yet";
            body = "Log recruiters, hiring managers, and referral leads using the + button below.";
            icon = "users";
        } else {
            title = "Your JobHunt Ledger Is Empty";
            body = "Tap the + button below to log your first application, recruiter contact, or referral lead.";
            icon = "book";
        }

        LinearLayout card = column();
        card.setGravity(Gravity.CENTER);
        GradientDrawable bg = rounded(p.card, p.borderStrong, 16);
        bg.setStroke(Math.max(1, dp(1)), p.borderStrong, dp(6), dp(4));
        card.setBackground(bg);
        card.setPadding(dp(20), dp(44), dp(20), dp(44));

        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(rounded(p.subtle, p.hairline, 12));
        IconView iconView = new IconView(this, icon, p.terracotta, 1.9f);
        iconBox.addView(iconView, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(dp(44), dp(44));
        iconParams.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(iconBox, iconParams);

        TextView titleView = text(title, 18, p.ink, true, true);
        titleView.setGravity(Gravity.CENTER);
        titleView.setPadding(0, dp(12), 0, 0);
        card.addView(titleView);

        TextView bodyView = text(body, 12.5f, p.muted, false, false);
        bodyView.setGravity(Gravity.CENTER);
        bodyView.setLineSpacing(dp(3), 1f);
        bodyView.setPadding(dp(12), dp(6), dp(12), hasFilters ? dp(16) : 0);
        card.addView(bodyView);

        if (hasFilters) {
            TextView reset = text("Reset Active Filters", 13, p.ink, true, false);
            reset.setGravity(Gravity.CENTER);
            reset.setBackground(rounded(p.paper, p.borderStrong, 11));
            reset.setPadding(dp(18), dp(9), dp(18), dp(9));
            reset.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    searchQuery = "";
                    staleOnly = false;
                    if (searchInput != null) searchInput.setText("");
                    renderAll(true);
                }
            });
            addPressEffect(reset);
            LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            resetParams.gravity = Gravity.CENTER_HORIZONTAL;
            card.addView(reset, resetParams);
        }

        card.setAlpha(0f);
        card.setTranslationY(dp(14));
        card.animate().alpha(1f).translationY(0).setDuration(420).start();
        emptyContainer.addView(card, matchWrap());
    }

    private int[] statusColors(String status) {
        if (status.equals("Enquired")) {
            return new int[]{p.ochreSoft, p.ochre, p.ochreBorder};
        } else if (status.equals("Applied")) {
            return new int[]{p.navySoft, p.navy, p.navyBorder};
        } else if (status.equals("Interviewing")) {
            return new int[]{p.sageSoft, p.sage, p.sageBorder};
        } else if (status.equals("Rejected")) {
            return new int[]{p.crimsonSoft, p.crimson, p.crimsonBorder};
        }
        return new int[]{p.subtle, p.secondary, p.borderStrong};
    }

    private View selectorPill(String label, int bg, int fg, int border,
                              View.OnClickListener listener) {
        LinearLayout pill = row();
        pill.setBackground(rounded(bg, border, 8));
        pill.setPadding(dp(8), dp(5), dp(5), dp(5));
        TextView labelView = text(label, 11, fg, true, false);
        labelView.setSingleLine(true);
        pill.addView(labelView);
        IconView chevron = new IconView(this, "chevron", fg, 2f);
        LinearLayout.LayoutParams chevronParams =
                new LinearLayout.LayoutParams(dp(11), dp(11));
        chevronParams.setMarginStart(dp(2));
        pill.addView(chevron, chevronParams);
        pill.setOnClickListener(listener);
        addPressEffect(pill);
        return pill;
    }

    private View metaPill(String icon, String value, int bg, int fg, int border,
                          boolean bold) {
        LinearLayout pill = row();
        pill.setBackground(rounded(bg, border, 7));
        pill.setPadding(dp(8), dp(4), dp(8), dp(4));
        IconView iconView = new IconView(this, icon, fg, 2f);
        pill.addView(iconView, new LinearLayout.LayoutParams(dp(12), dp(12)));
        TextView label = text(value, 11, fg, bold, false);
        label.setPadding(dp(5), 0, 0, 0);
        pill.addView(label);
        return pill;
    }

    private View actionButton(String icon, String label, int bg, int fg, int border,
                              View.OnClickListener listener) {
        LinearLayout button = row();
        button.setBackground(rounded(bg, border, 8));
        button.setPadding(dp(11), dp(8), dp(11), dp(8));
        button.setMinimumHeight(dp(38));
        IconView iconView = new IconView(this, icon, fg, 2.1f);
        button.addView(iconView, new LinearLayout.LayoutParams(dp(13), dp(13)));
        TextView labelView = text(label, 11.5f, fg, true, false);
        labelView.setPadding(dp(5), 0, 0, 0);
        button.addView(labelView);
        button.setOnClickListener(listener);
        addPressEffect(button);
        return button;
    }

    private View buildJobCard(final Job job) {
        boolean stale = job.isStale();
        Job.PhoneInfo phone = Job.analyzePhone(job.phone);

        FrameLayout card = new FrameLayout(this);
        card.setBackground(rounded(p.card, stale ? p.ochre : p.hairline, 16));

        LinearLayout content = column();
        content.setPadding(dp(stale ? 21 : 14), dp(14), dp(14), dp(14));
        card.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (stale) {
            View accent = new View(this);
            accent.setBackground(rounded(p.ochreSoft, 0, 3));
            FrameLayout.LayoutParams accentParams = new FrameLayout.LayoutParams(
                    dp(5), ViewGroup.LayoutParams.MATCH_PARENT);
            accentParams.gravity = Gravity.START;
            accentParams.setMargins(dp(1), dp(10), 0, dp(10));
            card.addView(accent, accentParams);
        }

        // Top row: stage + time + overdue | status
        LinearLayout top = row();
        top.setGravity(Gravity.TOP);
        LinearLayout left = column();
        FlowLayout metaTop = new FlowLayout(this, dp(6), dp(4));
        TextView time = text(job.relativeTime(), 11, p.muted, false, false);
        time.setPadding(0, dp(2), 0, dp(2));
        metaTop.addView(time);
        if (stale) {
            LinearLayout overdue = row();
            overdue.setBackground(rounded(p.ochreSoft, p.ochreBorder, 6));
            overdue.setPadding(dp(8), dp(2), dp(8), dp(2));
            IconView clock = new IconView(this, "clock", p.ochre, 2.2f);
            overdue.addView(clock, new LinearLayout.LayoutParams(dp(11), dp(11)));
            TextView overdueLabel = text(">3d · Log Nudge", 10.5f, p.ochre, true, false);
            overdueLabel.setPadding(dp(4), 0, 0, 0);
            overdue.addView(overdueLabel);
            overdue.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nudgeJob(job.id);
                }
            });
            addPressEffect(overdue);
            metaTop.addView(overdue);
        }
        left.addView(metaTop);

        TextView title = text(job.title, 17, p.ink, true, true);
        title.setLineSpacing(dp(2), 1f);
        title.setPadding(0, dp(5), 0, 0);
        left.addView(title);
        if (!job.company.isEmpty()) {
            TextView company = text(job.company, 12.5f, p.secondary, true, false);
            company.setPadding(0, dp(2), 0, 0);
            left.addView(company);
        }
        top.addView(left, weightParams(1f));

        int[] colors = statusColors(job.status);
        View statusPill = selectorPill(job.status, colors[0], colors[1], colors[2],
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showPicker("Update status", Job.STATUSES, job.status,
                                new PickerCallback() {
                                    @Override
                                    public void onPick(int index) {
                                        quickUpdateStatus(job.id, Job.STATUSES[index]);
                                    }
                                });
                    }
                });
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.setMarginStart(dp(10));
        top.addView(statusPill, statusParams);
        content.addView(top);

        // Meta chips
        FlowLayout chips = new FlowLayout(this, dp(6), dp(6));
        chips.setPadding(0, dp(10), 0, 0);
        boolean hasChips = false;
        if (!job.source.isEmpty()) {
            chips.addView(metaPill("link", job.source,
                    p.terracottaSoft, p.terracotta, p.terracottaBorder, true));
            hasChips = true;
        }
        if (!job.salary.isEmpty()) {
            chips.addView(metaPill("money", job.salary,
                    p.sageSoft, p.sage, p.sageBorder, true));
            hasChips = true;
        }
        if (!job.location.isEmpty()) {
            chips.addView(metaPill("pin", job.location,
                    p.subtle, p.secondary, p.hairline, false));
            hasChips = true;
        }
        if (!job.contactName.isEmpty()) {
            chips.addView(metaPill("user", job.contactName,
                    p.plumSoft, p.plum, p.plumBorder, true));
            hasChips = true;
        }
        if (job.reminderAt > System.currentTimeMillis()) {
            String when = new SimpleDateFormat("d MMM, h:mm a", Locale.US)
                    .format(new Date(job.reminderAt));
            chips.addView(metaPill("clock",
                    ("alarm".equals(job.reminderType) ? "Alarm " : "Reminder ")
                            + when,
                    p.terracottaSoft, p.terracotta, p.terracottaBorder, true));
            hasChips = true;
        }
        if (phone.incomplete) {
            chips.addView(metaPill("alert", "Incomplete: " + phone.display,
                    p.ochreSoft, p.ochre, p.ochreBorder, true));
            hasChips = true;
        }
        if (hasChips) content.addView(chips);

        // Notes
        if (!job.notes.isEmpty()) {
            FrameLayout note = new FrameLayout(this);
            note.setBackground(rounded(p.paper, p.hairline, 9));
            LinearLayout noteInner = row();
            noteInner.setGravity(Gravity.TOP);
            noteInner.setPadding(dp(3), 0, 0, 0);
            IconView noteIcon = new IconView(this, "note", p.secondary, 1.9f);
            LinearLayout.LayoutParams noteIconParams =
                    new LinearLayout.LayoutParams(dp(13), dp(13));
            noteIconParams.setMargins(dp(9), dp(9), 0, 0);
            noteInner.addView(noteIcon, noteIconParams);
            TextView noteText = text(job.notes, 12, p.secondary, false, false);
            noteText.setLineSpacing(dp(2), 1f);
            noteText.setPadding(dp(7), dp(8), dp(10), dp(8));
            noteInner.addView(noteText, weightParams(1f));
            note.addView(noteInner, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            View bar = new View(this);
            bar.setBackgroundColor(p.terracotta);
            FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                    dp(3), ViewGroup.LayoutParams.MATCH_PARENT);
            barParams.gravity = Gravity.START;
            note.addView(bar, barParams);
            LinearLayout.LayoutParams noteParams = matchWrap();
            noteParams.setMargins(0, dp(10), 0, 0);
            content.addView(note, noteParams);
        }

        // Footer
        View divider = new View(this);
        divider.setBackgroundColor(p.hairline);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dividerParams.setMargins(0, dp(12), 0, dp(10));
        content.addView(divider, dividerParams);

        LinearLayout footer = row();
        FlowLayout actions = new FlowLayout(this, dp(6), dp(6));
        if (phone.valid) {
            final String digits = phone.digits;
            actions.addView(actionButton("chat", "WhatsApp", p.sage, Color.WHITE, 0,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            recordContactTouch(job.id);
                            String message = "Hello"
                                    + (job.contactName.isEmpty()
                                            ? "" : " " + job.contactName)
                                    + ", I am following up regarding my application for the "
                                    + job.title + " position"
                                    + (job.company.isEmpty()
                                            ? "" : " at " + job.company) + ".";
                            openExternal("https://wa.me/" + digits
                                    + "?text=" + Uri.encode(message));
                        }
                    }));
            actions.addView(actionButton("phone", "Call", p.subtle, p.ink, p.hairline,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            recordContactTouch(job.id);
                            openExternal("tel:+" + digits);
                        }
                    }));
        }
        if (!job.link.isEmpty()) {
            actions.addView(actionButton("link", "Link", p.subtle, p.secondary,
                    p.hairline, new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            String url = job.link;
                            if (!url.startsWith("http://")
                                    && !url.startsWith("https://")) {
                                url = "https://" + url;
                            }
                            openExternal(url);
                        }
                    }));
        }
        if (job.stage.equals("apply")) {
            actions.addView(actionButton("check", "Mark Applied",
                    p.terracottaSoft, p.terracotta, p.terracottaBorder,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showMarkAppliedDialog(job);
                        }
                    }));
        }
        footer.addView(actions, weightParams(1f));

        LinearLayout editButton = new LinearLayout(this);
        editButton.setGravity(Gravity.CENTER);
        editButton.setContentDescription("Edit entry");
        IconView editIcon = new IconView(this, "edit", p.muted, 1.9f);
        editButton.addView(editIcon, new LinearLayout.LayoutParams(dp(14), dp(14)));
        editButton.setMinimumHeight(dp(40));
        editButton.setMinimumWidth(dp(40));
        editButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showJobForm(job);
            }
        });
        addPressEffect(editButton);
        footer.addView(editButton, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout deleteButton = new LinearLayout(this);
        deleteButton.setGravity(Gravity.CENTER);
        deleteButton.setContentDescription("Delete entry");
        IconView deleteIcon = new IconView(this, "trash", p.muted, 1.9f);
        deleteButton.addView(deleteIcon, new LinearLayout.LayoutParams(dp(14), dp(14)));
        deleteButton.setMinimumHeight(dp(40));
        deleteButton.setMinimumWidth(dp(40));
        deleteButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDeleteDialog(job);
            }
        });
        addPressEffect(deleteButton);
        footer.addView(deleteButton, new LinearLayout.LayoutParams(dp(40), dp(40)));

        content.addView(footer);
        return card;
    }

    private void openExternal(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "No app found to open that link",
                    Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- data operations (ported logic) ----------

    private Job findJob(String id) {
        for (Job job : jobs) {
            if (job.id.equals(id)) return job;
        }
        return null;
    }

    private void quickUpdateStatus(String id, String newStatus) {
        Job job = findJob(id);
        if (job == null) return;
        List<Job> previous = Job.cloneList(jobs);
        String prevStage = job.stage;
        job.status = newStatus;
        job.stage = Job.deriveStage(job.source, newStatus);
        job.updatedAt = System.currentTimeMillis();
        String note = "";
        if (!job.stage.equals(prevStage)) {
            note = " · Moved to " + job.stageLabel();
        }
        saveJobs();
        renderAll(false);
        showToast("Status → " + newStatus + note, previous);
    }

    private void markAsApplied(String id) {
        Job job = findJob(id);
        if (job == null) return;
        List<Job> previous = Job.cloneList(jobs);
        if (job.status.equals("To Apply")) {
            job.status = "Applied";
        }
        job.stage = Job.deriveStage(job.source, job.status);
        job.updatedAt = System.currentTimeMillis();
        saveJobs();
        renderAll(false);
        showToast("Applied · Moved \"" + job.title + "\" to "
                + job.stageLabel(), previous);
    }

    private void nudgeJob(String id) {
        Job job = findJob(id);
        if (job == null) return;
        List<Job> previous = Job.cloneList(jobs);
        job.updatedAt = System.currentTimeMillis();
        saveJobs();
        renderAll(false);
        showToast("Follow-up nudge logged · Timer reset", previous);
    }

    private void recordContactTouch(String id) {
        Job job = findJob(id);
        if (job == null) return;
        job.updatedAt = System.currentTimeMillis();
        saveJobs();
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                renderAll(false);
            }
        }, 350);
    }

    // ---------- storage ----------

    private void loadJobs() {
        SharedPreferences prefs = getSharedPreferences("jobhunt_native", MODE_PRIVATE);
        String raw = prefs.getString("jobs", "");
        jobs.clear();
        if (raw == null || raw.isEmpty()) {
            return;
        }
        try {
            JSONArray array = new JSONArray(raw);
            boolean removedSamples = false;
            boolean migrated = false;
            for (int i = 0; i < array.length(); i++) {
                org.json.JSONObject item = array.optJSONObject(i);
                Job job = Job.fromJson(item);
                if (item != null
                        && (!job.status.equals(item.optString("status", ""))
                        || !job.stage.equals(Job.normalizeStage(
                                item.optString("stage", "")))
                        || !job.source.equals(item.optString("source", "")))) {
                    migrated = true;
                }
                // Sample/demo leads from earlier versions are not real leads.
                if (job.id.startsWith("sample-dubai-")) {
                    removedSamples = true;
                    continue;
                }
                jobs.add(job);
            }
            if (removedSamples || migrated) {
                saveJobs();
            }
        } catch (Exception e) {
            jobs.clear();
        }
    }

    private void saveJobs() {
        JSONArray array = new JSONArray();
        for (Job job : jobs) {
            array.put(job.toJson());
        }
        getSharedPreferences("jobhunt_native", MODE_PRIVATE)
                .edit().putString("jobs", array.toString()).apply();
        Reminders.scheduleAll(this, jobs);
    }

    // ---------- overlays / sheets ----------

    private interface PickerCallback {
        void onPick(int index);
    }

    private void showOverlay(View sheet, boolean center) {
        showOverlay(sheet, center, true);
    }

    private void showOverlay(View sheet, boolean center, boolean animate) {
        if (dock != null) dock.setVisibility(View.INVISIBLE);
        if (fab != null) fab.setVisibility(View.INVISIBLE);
        overlay.removeAllViews();
        overlay.setBackgroundColor(Color.argb(158, 20, 18, 16));
        overlay.setVisibility(View.VISIBLE);
        if (animate) {
            overlay.setAlpha(0f);
            overlay.animate().alpha(1f).setDuration(220).start();
        } else {
            overlay.setAlpha(1f);
        }
        overlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
            }
        });
        sheet.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // consume taps inside the sheet
            }
        });
        int sheetHeight = ViewGroup.LayoutParams.WRAP_CONTENT;
        if (sheet.getLayoutParams() != null
                && sheet.getLayoutParams().height > 0) {
            sheetHeight = sheet.getLayoutParams().height;
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, sheetHeight);
        if (center) {
            params.gravity = Gravity.CENTER;
            params.setMargins(dp(16), dp(16), dp(16), dp(16));
            if (animate) {
                sheet.setAlpha(0f);
                sheet.setScaleX(0.94f);
                sheet.setScaleY(0.94f);
            }
            overlay.addView(sheet, params);
            if (animate) {
                sheet.animate().alpha(1f).scaleX(1f).scaleY(1f)
                        .setDuration(260).start();
            }
        } else {
            params.gravity = Gravity.BOTTOM;
            // Keep a small gap below the status bar when a sheet is
            // stretched to the top.
            params.setMargins(0, dp(16), 0, 0);
            sheet.setTranslationY(animate ? dp(560) : 0);
            overlay.addView(sheet, params);
            if (animate) {
                sheet.animate().translationY(0).setDuration(340).start();
            }
        }
    }

    private void closeOverlay() {
        if (overlay.getVisibility() != View.VISIBLE) return;
        hideKeyboard();
        final View sheet = overlay.getChildCount() > 0 ? overlay.getChildAt(0) : null;
        overlay.animate().alpha(0f).setDuration(200).start();
        if (sheet != null) {
            sheet.animate().translationY(dp(480)).setDuration(260).start();
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                overlay.setVisibility(View.GONE);
                overlay.removeAllViews();
                overlay.setAlpha(1f);
                if (dock != null) dock.setVisibility(View.VISIBLE);
                if (fab != null) {
                    fab.setVisibility(activeTab.equals("settings")
                            ? View.GONE : View.VISIBLE);
                }
            }
        }, 270);
    }

    private boolean overlayOpen() {
        return overlay != null && overlay.getVisibility() == View.VISIBLE;
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            }
            focus.clearFocus();
        }
    }

    private LinearLayout sheetContainer(boolean topRoundedOnly) {
        LinearLayout sheet = column();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.paper);
        float r = dp(22);
        if (topRoundedOnly) {
            bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        } else {
            bg.setCornerRadius(dp(18));
        }
        bg.setStroke(Math.max(1, dp(1)), p.hairline);
        sheet.setBackground(bg);
        return sheet;
    }

    private View sheetHeader(String title, View.OnClickListener closeListener) {
        LinearLayout header = row();
        header.setBackgroundColor(p.card);
        header.setPadding(dp(18), dp(16), dp(18), dp(16));
        TextView titleView = text(title, 18, p.ink, true, true);
        header.addView(titleView, weightParams(1f));
        LinearLayout close = iconButton("x", p.secondary, p.card, p.hairline,
                "Close", closeListener);
        header.addView(close, new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout wrapper = column();
        wrapper.addView(header);
        View divider = new View(this);
        divider.setBackgroundColor(p.hairline);
        wrapper.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return wrapper;
    }

    private void addSheetBody(LinearLayout sheet, LinearLayout body) {
        ScrollView scroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec,
                                     int heightMeasureSpec) {
                int cap = (int) (getResources().getDisplayMetrics()
                        .heightPixels * 0.72f);
                int available = MeasureSpec.getSize(heightMeasureSpec);
                if (available > 0) cap = Math.min(cap, available);
                super.onMeasure(widthMeasureSpec,
                        MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void showPicker(String title, final String[] options, String selected,
                            final PickerCallback callback) {
        LinearLayout sheet = sheetContainer(true);
        sheet.addView(sheetHeader(title, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
            }
        }));
        LinearLayout body = column();
        body.setPadding(dp(18), dp(12), dp(18), dp(22));
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            boolean isSelected = options[i].equals(selected);
            LinearLayout item = row();
            item.setPadding(dp(14), dp(12), dp(14), dp(12));
            item.setBackground(rounded(
                    isSelected ? p.terracottaSoft : p.card,
                    isSelected ? p.terracottaBorder : p.hairline, 11));
            TextView label = text(options[i], 14,
                    isSelected ? p.terracotta : p.ink, isSelected, false);
            item.addView(label, weightParams(1f));
            if (isSelected) {
                IconView check = new IconView(this, "check", p.terracotta, 2.3f);
                item.addView(check, new LinearLayout.LayoutParams(dp(16), dp(16)));
            }
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeOverlay();
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            callback.onPick(index);
                        }
                    }, 120);
                }
            });
            addPressEffect(item);
            LinearLayout.LayoutParams params = matchWrap();
            params.setMargins(0, 0, 0, dp(8));
            body.addView(item, params);
        }
        addSheetBody(sheet, body);
        showOverlay(sheet, false);
    }

    // ---------- add / edit form ----------

    private LinearLayout labeledField(String label, EditText input) {
        LinearLayout container = column();
        TextView labelView = text(label, 12, p.secondary, true, false);
        labelView.setLetterSpacing(0.03f);
        labelView.setPadding(dp(2), 0, 0, dp(6));
        container.addView(labelView);
        container.addView(input);
        return container;
    }

    private EditText formInput(String hint, String value, int inputType,
                               boolean multiline, int imeOptions) {
        final EditText input = new EditText(this);
        input.setHint(hint);
        input.setText(value);
        input.setTextSize(15);
        input.setTextColor(p.ink);
        input.setHintTextColor(p.muted);
        input.setBackground(rounded(p.card, p.hairline, 12));
        input.setPadding(dp(14), dp(13), dp(14), dp(13));
        input.setMinHeight(dp(multiline ? 84 : 52));
        input.setInputType(inputType);
        input.setImeOptions(imeOptions);
        if (multiline) {
            input.setGravity(Gravity.TOP);
        } else {
            input.setSingleLine(true);
        }
        input.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                input.setBackground(rounded(p.card,
                        hasFocus ? p.terracotta : p.hairline, 12));
            }
        });
        return input;
    }

    private void addField(LinearLayout body, View field) {
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(16), 0, 0);
        body.addView(field, params);
    }

    private void showJobForm(final Job existing) {
        final String[] selectedSource = new String[]{""};
        if (existing != null && !existing.source.isEmpty()) {
            selectedSource[0] = existing.source;
        } else if (existing != null && existing.stage.equals("referrals")) {
            selectedSource[0] = "Referral";
        } else if (existing == null && activeTab.equals("referrals")) {
            selectedSource[0] = "Referral";
        } else if (existing == null && !platforms.isEmpty()) {
            selectedSource[0] = platforms.get(0);
        }
        final String[] selectedStatus = new String[]{
                existing != null ? existing.status
                        : (activeTab.equals("followup") ? "Applied" : "To Apply")};
        boolean hasDetails = existing != null
                && (!existing.contactName.isEmpty() || !existing.phone.isEmpty()
                || !existing.location.isEmpty() || !existing.salary.isEmpty()
                || !existing.link.isEmpty() || !existing.notes.isEmpty());

        final LinearLayout sheet = sheetContainer(true);
        final boolean[] sheetExpanded = new boolean[]{false};
        final int[] collapsedHeight = new int[]{0};

        // Drag handle + title. The visible bar stays small, but its grab
        // area is a full-height strip so the finger can actually hold it.
        LinearLayout handle = new LinearLayout(this);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription("Tap or drag to expand sheet");
        View handleBar = new View(this);
        handleBar.setBackground(rounded(p.muted, 0, 999));
        handle.addView(handleBar, new LinearLayout.LayoutParams(dp(48), dp(5)));
        sheet.addView(handle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(24)));

        LinearLayout header = row();
        header.setPadding(dp(20), dp(8), dp(16), dp(4));
        LinearLayout headerText = column();
        headerText.addView(text(existing == null ? "New Job Lead" : "Edit Job Lead",
                21, p.ink, true, true));
        TextView subtitle = text(existing == null
                        ? "Add the essentials now. Details can wait."
                        : "Update this lead.",
                12.5f, p.muted, false, false);
        subtitle.setPadding(0, dp(2), 0, 0);
        headerText.addView(subtitle);
        header.addView(headerText, weightParams(1f));
        LinearLayout close = iconButton("x", p.secondary, p.card, p.hairline,
                "Close", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        closeOverlay();
                    }
                });
        header.addView(close, new LinearLayout.LayoutParams(dp(38), dp(38)));
        sheet.addView(header);

        // Scrollable body, capped so the sheet stays a sheet
        final ScrollView scroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int available = MeasureSpec.getSize(heightMeasureSpec);
                int cap;
                ViewGroup.LayoutParams lp = getLayoutParams();
                boolean weighted = lp instanceof LinearLayout.LayoutParams
                        && ((LinearLayout.LayoutParams) lp).weight > 0;
                if (sheetExpanded[0] || weighted) {
                    cap = Math.max(dp(180), available);
                } else {
                    int screenCap = (int) (getResources().getDisplayMetrics()
                            .heightPixels * 0.60f);
                    cap = Math.max(dp(140),
                            Math.min(screenCap, available - dp(196)));
                }
                super.onMeasure(widthMeasureSpec,
                        MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        final LinearLayout body = column();
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(dp(20), dp(10), dp(20), dp(18));
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        View.OnTouchListener expandTouch = new View.OnTouchListener() {
            private float startY;
            private long startTime;
            private int startHeight;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startY = event.getRawY();
                    startTime = System.currentTimeMillis();
                    sheet.animate().cancel();
                    sheet.setTranslationY(0);
                    if (!sheetExpanded[0] && collapsedHeight[0] == 0
                            && sheet.getHeight() > 0) {
                        collapsedHeight[0] = sheet.getHeight();
                    }
                    startHeight = sheet.getHeight();
                    // Weighted scroll keeps the footer pinned to the bottom
                    // while the sheet height follows the finger.
                    scroll.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    if (startHeight <= 0) return true;
                    float dy = event.getRawY() - startY;
                    int maxHeight = (overlay.getHeight() > 0
                            ? overlay.getHeight()
                            : getResources().getDisplayMetrics().heightPixels)
                            - dp(16);
                    int height = Math.round(startHeight - dy);
                    height = Math.max(dp(180), Math.min(maxHeight, height));
                    ViewGroup.LayoutParams params = sheet.getLayoutParams();
                    if (params != null && params.height != height) {
                        params.height = height;
                        sheet.setLayoutParams(params);
                    }
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_UP
                        || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    float dy = event.getRawY() - startY;
                    long dt = System.currentTimeMillis() - startTime;
                    if (event.getAction() == MotionEvent.ACTION_UP
                            && dy > dp(sheetExpanded[0] ? 150 : 120)) {
                        // Dragged down a lot: close entirely.
                        closeOverlay();
                    } else if (event.getAction() == MotionEvent.ACTION_UP
                            && dy > dp(36)) {
                        // Dragged down a little: return to the default
                        // (collapsed) position instead of closing.
                        setSheetExpanded(sheet, scroll, sheetExpanded,
                                collapsedHeight, false);
                    } else if (event.getAction() == MotionEvent.ACTION_UP
                            && dy < -dp(36)) {
                        setSheetExpanded(sheet, scroll, sheetExpanded,
                                collapsedHeight, true);
                    } else if (event.getAction() == MotionEvent.ACTION_UP
                            && Math.abs(dy) < dp(14) && dt < 350) {
                        setSheetExpanded(sheet, scroll, sheetExpanded,
                                collapsedHeight, !sheetExpanded[0]);
                    } else {
                        // Snap back to the state the drag started from.
                        setSheetExpanded(sheet, scroll, sheetExpanded,
                                collapsedHeight, sheetExpanded[0]);
                    }
                    return true;
                }
                return true;
            }
        };
        handle.setOnTouchListener(expandTouch);
        header.setOnTouchListener(expandTouch);


        // Source selector: where the lead came from. The tab is derived from
        // source + status on save, so there is no section picker anymore.
        TextView sourceLabel = text("Source", 13, p.ink, true, false);
        sourceLabel.setPadding(dp(2), 0, 0, dp(8));
        body.addView(sourceLabel);
        final List<String> sourceValues = new ArrayList<>(platforms);
        if (!selectedSource[0].isEmpty()) {
            boolean listed = false;
            for (String value : sourceValues) {
                if (value.equalsIgnoreCase(selectedSource[0])) listed = true;
            }
            // A platform deleted in Settings still shows on leads using it,
            // so editing never silently changes their source.
            if (!listed) sourceValues.add(selectedSource[0]);
        }
        final List<LinearLayout> statusPills = new ArrayList<>();
        final List<LinearLayout> sourcePills = new ArrayList<>();
        if (sourceValues.isEmpty()) {
            TextView noPlatforms = text(
                    "No platforms yet. Add them in Settings.",
                    12.5f, p.muted, false, false);
            noPlatforms.setPadding(dp(2), dp(2), 0, dp(2));
            body.addView(noPlatforms);
        } else {
            FlowLayout sourceFlow = new FlowLayout(this, dp(8), dp(8));
            sourceFlow.setClipChildren(false);
            sourceFlow.setClipToPadding(false);
            for (int i = 0; i < sourceValues.size(); i++) {
                final String value = sourceValues.get(i);
                LinearLayout chip = row();
                chip.setGravity(Gravity.CENTER);
                chip.setMinimumHeight(dp(48));
                chip.setPadding(dp(16), dp(10), dp(16), dp(10));
                TextView label = text(value, 13.5f, p.secondary, true, false);
                label.setId(2);
                label.setSingleLine(true);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                chip.addView(label);
                chip.setContentDescription("Source " + value);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        selectedSource[0] = value;
                        styleSourcePills(sourcePills, sourceValues,
                                selectedSource[0]);
                    }
                });
                addPressEffect(chip);
                sourcePills.add(chip);
                sourceFlow.addView(chip, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            styleSourcePills(sourcePills, sourceValues, selectedSource[0]);
            body.addView(sourceFlow);
        }

        // Essentials
        final EditText titleInput = formInput("e.g. Frontend Software Engineer",
                existing == null ? "" : existing.title,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                false, android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        addField(body, labeledField("Role *", titleInput));
        final TextView titleError = text("Please add the role title.",
                12, p.crimson, true, false);
        titleError.setPadding(dp(2), dp(6), 0, 0);
        titleError.setVisibility(View.GONE);
        body.addView(titleError);
        titleInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override
            public void afterTextChanged(Editable s) {
                if (!s.toString().trim().isEmpty()) {
                    titleError.setVisibility(View.GONE);
                    titleInput.setBackground(rounded(p.card,
                            titleInput.hasFocus() ? p.terracotta : p.hairline,
                            12));
                }
            }
        });

        final EditText companyInput = formInput("e.g. Careem, Emirates Group",
                existing == null ? "" : existing.company,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                false, android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        addField(body, labeledField("Company", companyInput));

        // Status selector: clear chips with a colour dot per status
        TextView statusLabel = text("Status", 13, p.ink, true, false);
        statusLabel.setPadding(dp(2), dp(18), 0, dp(8));
        body.addView(statusLabel);
        final int[] statusRowCounts = {3, 2};
        int statusIndex = 0;
        for (int rowIndex = 0; rowIndex < statusRowCounts.length; rowIndex++) {
            LinearLayout statusRow = row();
            statusRow.setClipChildren(false);
            statusRow.setClipToPadding(false);
            for (int col = 0; col < statusRowCounts[rowIndex]; col++) {
                final String status = Job.STATUSES[statusIndex++];
                LinearLayout chip = row();
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(8), dp(10), dp(8), dp(10));
                View dot = new View(this);
                dot.setId(1);
                chip.addView(dot, new LinearLayout.LayoutParams(dp(8), dp(8)));
                TextView label = text(status, 12.5f, p.secondary, true, false);
                label.setId(2);
                label.setSingleLine(true);
                label.setPadding(dp(6), 0, 0, 0);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    label.setAutoSizeTextTypeUniformWithConfiguration(
                            9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                }
                chip.addView(label);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        selectedStatus[0] = status;
                        stylePills(statusPills, Job.STATUSES, selectedStatus[0]);
                    }
                });
                addPressEffect(chip);
                statusPills.add(chip);
                LinearLayout.LayoutParams chipParams = weightParams(1f);
                chipParams.height = dp(54);
                chipParams.setMargins(col == 0 ? 0 : dp(4), 0,
                        col == statusRowCounts[rowIndex] - 1 ? 0 : dp(4), 0);
                statusRow.addView(chip, chipParams);
            }
            LinearLayout.LayoutParams rowParams = matchWrap();
            rowParams.setMargins(0, rowIndex == 0 ? 0 : dp(8), 0, dp(2));
            body.addView(statusRow, rowParams);
        }
        stylePills(statusPills, Job.STATUSES, selectedStatus[0]);

        // Per-application reminder
        final long[] reminderAt = new long[]{
                existing != null ? existing.reminderAt : 0};
        final String[] reminderType = new String[]{
                existing != null ? existing.reminderType : "notification"};
        TextView reminderLabel = text("Reminder for this application",
                13, p.ink, true, false);
        reminderLabel.setPadding(dp(2), dp(18), 0, dp(8));
        body.addView(reminderLabel);

        LinearLayout reminderRow = row();
        reminderRow.setBackground(rounded(p.card, p.hairline, 13));
        reminderRow.setPadding(dp(14), dp(12), dp(10), dp(12));
        IconView reminderIcon = new IconView(this, "clock", p.terracotta, 2f);
        reminderRow.addView(reminderIcon,
                new LinearLayout.LayoutParams(dp(18), dp(18)));
        LinearLayout reminderText = column();
        reminderText.setPadding(dp(10), 0, 0, 0);
        final TextView reminderValue = text("No reminder", 14, p.ink, true, false);
        reminderText.addView(reminderValue);
        final TextView reminderHint = text("Tap to set date and time",
                12, p.muted, false, false);
        reminderHint.setPadding(0, dp(2), 0, 0);
        reminderText.addView(reminderHint);
        reminderRow.addView(reminderText, weightParams(1f));
        final LinearLayout reminderClear = iconButton("x", p.secondary,
                p.card, p.hairline, "Clear reminder",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        reminderAt[0] = 0;
                    }
                });
        reminderRow.addView(reminderClear,
                new LinearLayout.LayoutParams(dp(36), dp(36)));
        body.addView(reminderRow, matchWrap());

        LinearLayout reminderTypeRow = row();
        reminderTypeRow.setBackground(rounded(p.subtle, p.hairline, 13));
        reminderTypeRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        final List<TextView> reminderTypeOptions = new ArrayList<>();
        final String[] reminderTypes = {"notification", "alarm"};
        final String[] reminderTypeLabels = {"Notification", "Alarm"};
        for (int i = 0; i < reminderTypes.length; i++) {
            final String type = reminderTypes[i];
            TextView option = text(reminderTypeLabels[i], 13, p.secondary, true, false);
            option.setGravity(Gravity.CENTER);
            option.setMinHeight(dp(44));
            option.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    reminderType[0] = type;
                }
            });
            addPressEffect(option);
            reminderTypeOptions.add(option);
            reminderTypeRow.addView(option, weightParams(1f));
        }
        LinearLayout.LayoutParams reminderTypeParams = matchWrap();
        reminderTypeParams.setMargins(0, dp(10), 0, 0);
        body.addView(reminderTypeRow, reminderTypeParams);

        final Runnable refreshReminderUi = new Runnable() {
            @Override
            public void run() {
                boolean set = reminderAt[0] > System.currentTimeMillis();
                if (set) {
                    String when = new SimpleDateFormat(
                            "EEE, d MMM yyyy, h:mm a", Locale.US)
                            .format(new Date(reminderAt[0]));
                    reminderValue.setText(when);
                    reminderHint.setText("alarm".equals(reminderType[0])
                            ? "Alarm - rings and opens JobHunt"
                            : "Notification - tap to open JobHunt");
                } else {
                    reminderValue.setText("No reminder");
                    reminderHint.setText("Tap to set date and time");
                }
                reminderClear.setVisibility(set ? View.VISIBLE : View.GONE);
                reminderTypeRow.setVisibility(set ? View.VISIBLE : View.GONE);
                for (int i = 0; i < reminderTypeOptions.size(); i++) {
                    boolean selected = reminderTypes[i].equals(reminderType[0]);
                    TextView option = reminderTypeOptions.get(i);
                    option.setTextColor(selected ? Color.WHITE : p.secondary);
                    option.setBackground(selected
                            ? rounded(p.terracotta, 0, 10) : null);
                }
            }
        };
        // Wire clicks after refresh exists
        reminderRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final java.util.Calendar calendar = java.util.Calendar.getInstance();
                if (reminderAt[0] > System.currentTimeMillis()) {
                    calendar.setTimeInMillis(reminderAt[0]);
                } else {
                    calendar.add(java.util.Calendar.DAY_OF_YEAR, 1);
                    calendar.set(java.util.Calendar.HOUR_OF_DAY, 9);
                    calendar.set(java.util.Calendar.MINUTE, 0);
                }
                new DatePickerDialog(MainActivity.this,
                        new DatePickerDialog.OnDateSetListener() {
                            @Override
                            public void onDateSet(android.widget.DatePicker view,
                                                  int year, int month, int day) {
                                calendar.set(java.util.Calendar.YEAR, year);
                                calendar.set(java.util.Calendar.MONTH, month);
                                calendar.set(java.util.Calendar.DAY_OF_MONTH, day);
                                new TimePickerDialog(MainActivity.this,
                                        new TimePickerDialog.OnTimeSetListener() {
                                            @Override
                                            public void onTimeSet(
                                                    android.widget.TimePicker timeView,
                                                    int hourOfDay, int minute) {
                                                calendar.set(
                                                        java.util.Calendar.HOUR_OF_DAY,
                                                        hourOfDay);
                                                calendar.set(
                                                        java.util.Calendar.MINUTE, minute);
                                                calendar.set(
                                                        java.util.Calendar.SECOND, 0);
                                                calendar.set(
                                                        java.util.Calendar.MILLISECOND, 0);
                                                if (calendar.getTimeInMillis()
                                                        <= System.currentTimeMillis()) {
                                                    Toast.makeText(MainActivity.this,
                                                            "Choose a future time",
                                                            Toast.LENGTH_SHORT).show();
                                                    return;
                                                }
                                                reminderAt[0] =
                                                        calendar.getTimeInMillis();
                                                if (Build.VERSION.SDK_INT >= 33
                                                        && checkSelfPermission(
                                                                "android.permission.POST_NOTIFICATIONS")
                                                                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                                    requestPermissions(new String[]{
                                                            "android.permission.POST_NOTIFICATIONS"},
                                                            7003);
                                                }
                                                refreshReminderUi.run();
                                            }
                                        },
                                        calendar.get(java.util.Calendar.HOUR_OF_DAY),
                                        calendar.get(java.util.Calendar.MINUTE),
                                        false).show();
                            }
                        },
                        calendar.get(java.util.Calendar.YEAR),
                        calendar.get(java.util.Calendar.MONTH),
                        calendar.get(java.util.Calendar.DAY_OF_MONTH)).show();
            }
        });
        addPressEffect(reminderRow);
        // Clear/type clicks also refresh
        reminderClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                reminderAt[0] = 0;
                refreshReminderUi.run();
            }
        });
        for (int i = 0; i < reminderTypeOptions.size(); i++) {
            final String type = reminderTypes[i];
            reminderTypeOptions.get(i).setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            reminderType[0] = type;
                            refreshReminderUi.run();
                        }
                    });
        }
        refreshReminderUi.run();

        // Optional details, collapsed by default for fast capture
        final LinearLayout details = column();
        details.setId(100);
        details.setVisibility(hasDetails ? View.VISIBLE : View.GONE);

        final EditText contactInput = formInput("e.g. Tariq Al Mansoori, HR",
                existing == null ? "" : existing.contactName,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                false, android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        addField(details, labeledField("Contact person", contactInput));

        final EditText phoneInput = formInput("+971 50 123 4567",
                existing == null ? "" : existing.phone,
                InputType.TYPE_CLASS_PHONE, false,
                android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        addField(details, labeledField("Phone / WhatsApp", phoneInput));
        final TextView phoneHelper = text(
                "WhatsApp and call buttons appear when the number is complete.",
                12, p.muted, false, false);
        phoneHelper.setPadding(dp(2), dp(6), 0, 0);
        details.addView(phoneHelper);
        phoneInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override
            public void afterTextChanged(Editable s) {
                Job.PhoneInfo info = Job.analyzePhone(s.toString());
                if (s.toString().trim().isEmpty()) {
                    phoneHelper.setText("WhatsApp and call buttons appear "
                            + "when the number is complete.");
                    phoneHelper.setTextColor(p.muted);
                } else if (info.valid) {
                    phoneHelper.setText("WhatsApp ready: " + info.display);
                    phoneHelper.setTextColor(p.sage);
                } else {
                    phoneHelper.setText("This number looks incomplete for WhatsApp.");
                    phoneHelper.setTextColor(p.ochre);
                }
            }
        });

        final EditText locationInput = formInput("e.g. Dubai Internet City, DIFC",
                existing == null ? "" : existing.location,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                false, android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        addField(details, labeledField("Location", locationInput));

        final EditText salaryInput = formInput("e.g. AED 14,000 - 17,000/mo",
                existing == null ? "" : existing.salary,
                InputType.TYPE_CLASS_TEXT, false,
                android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        addField(details, labeledField("Salary / package", salaryInput));

        final EditText linkInput = formInput("https://careers.company.ae/role",
                existing == null ? "" : existing.link,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                false, android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        addField(details, labeledField("Job link", linkInput));

        final EditText notesInput = formInput(
                "e.g. Attach portfolio before 5 PM, follow up Thursday...",
                existing == null ? "" : existing.notes,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, true,
                android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        addField(details, labeledField("Notes", notesInput));

        final LinearLayout detailsToggle = row();
        detailsToggle.setId(103);
        detailsToggle.setBackground(rounded(p.card, p.hairline, 13));
        detailsToggle.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout toggleText = column();
        final TextView toggleTitle = text(
                hasDetails ? "Contact & job details" : "Add contact & job details",
                13.5f, p.ink, true, false);
        toggleTitle.setId(101);
        toggleText.addView(toggleTitle);
        TextView toggleSubtitle = text("Contact, phone, location, salary, link, notes",
                12, p.muted, false, false);
        toggleSubtitle.setPadding(0, dp(2), 0, 0);
        toggleText.addView(toggleSubtitle);
        detailsToggle.addView(toggleText, weightParams(1f));
        final IconView toggleChevron = new IconView(this, "chevron", p.muted, 2f);
        toggleChevron.setId(102);
        toggleChevron.setRotation(hasDetails ? 180f : 0f);
        detailsToggle.addView(toggleChevron,
                new LinearLayout.LayoutParams(dp(18), dp(18)));
        detailsToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean expanding = details.getVisibility() != View.VISIBLE;
                details.setVisibility(expanding ? View.VISIBLE : View.GONE);
                toggleTitle.setText(expanding
                        ? "Contact & job details" : "Add contact & job details");
                toggleChevron.animate().rotation(expanding ? 180f : 0f)
                        .setDuration(220).start();
                if (expanding) {
                    details.setAlpha(0f);
                    details.setTranslationY(dp(10));
                    details.animate().alpha(1f).translationY(0)
                            .setDuration(280).start();
                    scroll.post(new Runnable() {
                        @Override
                        public void run() {
                            scroll.smoothScrollTo(0, body.getHeight());
                        }
                    });
                }
            }
        });
        addPressEffect(detailsToggle);
        LinearLayout.LayoutParams toggleParams = matchWrap();
        toggleParams.setMargins(0, dp(18), 0, 0);
        body.addView(detailsToggle, toggleParams);
        body.addView(details);

        // Footer
        LinearLayout footer = row();
        footer.setPadding(dp(20), dp(12), dp(20), dp(20));
        TextView cancel = text("Cancel", 14, p.ink, true, false);
        cancel.setGravity(Gravity.CENTER);
        cancel.setMinHeight(dp(56));
        cancel.setBackground(rounded(p.card, p.borderStrong, 14));
        cancel.setPadding(dp(18), dp(12), dp(18), dp(12));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
            }
        });
        addPressEffect(cancel);
        footer.addView(cancel);

        TextView save = text(existing == null ? "Save Lead" : "Save Changes",
                15, Color.WHITE, true, false);
        save.setGravity(Gravity.CENTER);
        save.setMinHeight(dp(56));
        save.setBackground(rounded(p.terracotta, 0, 14));
        save.setPadding(dp(16), dp(12), dp(16), dp(12));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String title = titleInput.getText().toString().trim();
                if (title.isEmpty()) {
                    titleInput.setBackground(rounded(p.card, p.crimson, 12));
                    titleError.setVisibility(View.VISIBLE);
                    android.animation.ObjectAnimator.ofFloat(titleInput,
                            "translationX", 0f, dp(8), -dp(8), dp(5), -dp(5), 0f)
                            .setDuration(320).start();
                    titleInput.requestFocus();
                    // Scroll to the first error on every attempt, not just
                    // the first: if the user scrolled away and taps Save
                    // again, bring the Role field back into view. Delayed
                    // so the keyboard resize settles before scrolling.
                    final Runnable scrollToError = new Runnable() {
                        @Override
                        public void run() {
                            View titleField = (View) titleInput.getParent();
                            int y = titleField != null
                                    ? Math.max(0, titleField.getTop() - dp(12))
                                    : 0;
                            scroll.smoothScrollTo(0, y);
                        }
                    };
                    scroll.post(scrollToError);
                    handler.postDelayed(scrollToError, 180);
                    return;
                }
                String status = selectedStatus[0];
                String stage = Job.deriveStage(selectedSource[0], status);
                List<Job> previous = Job.cloneList(jobs);
                Job job = existing != null ? existing : new Job();
                if (existing == null) {
                    job.id = "job-" + System.currentTimeMillis();
                }
                job.stage = stage;
                job.title = title;
                job.company = companyInput.getText().toString().trim();
                job.status = status;
                job.source = selectedSource[0];
                job.location = locationInput.getText().toString().trim();
                job.salary = salaryInput.getText().toString().trim();
                job.contactName = contactInput.getText().toString().trim();
                job.phone = phoneInput.getText().toString().trim();
                job.link = linkInput.getText().toString().trim();
                job.notes = notesInput.getText().toString().trim();
                job.reminderAt = reminderAt[0] > System.currentTimeMillis()
                        ? reminderAt[0] : 0;
                job.reminderType = reminderType[0];
                job.updatedAt = System.currentTimeMillis();
                if (existing == null) {
                    jobs.add(0, job);
                }
                saveJobs();
                closeOverlay();
                renderAll(false);
                showToast(existing == null
                        ? "New job lead saved" : "Lead updated", previous);
            }
        });
        addPressEffect(save);
        LinearLayout.LayoutParams saveParams = weightParams(1f);
        saveParams.setMarginStart(dp(10));
        footer.addView(save, saveParams);

        LinearLayout footerWrapper = column();
        footerWrapper.setBackgroundColor(p.paper);
        View footerDivider = new View(this);
        footerDivider.setBackgroundColor(p.hairline);
        footerWrapper.addView(footerDivider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        footerWrapper.addView(footer);
        sheet.addView(footerWrapper);

        showOverlay(sheet, false);
    }

    private void setSheetExpanded(final LinearLayout sheet, final ScrollView scroll,
                                  final boolean[] expanded,
                                  final int[] collapsedHeight,
                                  final boolean expand) {
        // Also runs when expand == current state: after a finger drag the
        // sheet height is wherever the finger left it and must snap back.
        final int startHeight = sheet.getHeight();
        if (!expand && collapsedHeight[0] == 0 && !expanded[0]) {
            collapsedHeight[0] = startHeight;
        }
        expanded[0] = expand;
        // Keep the scroll weighted during the animation so the footer stays
        // pinned and no blank gap opens under it; unweight on collapse end.
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (expand) {
            final View details = sheet.findViewById(100);
            if (details != null && details.getVisibility() != View.VISIBLE) {
                details.setVisibility(View.VISIBLE);
                details.setAlpha(0f);
                details.setTranslationY(dp(10));
                details.animate().alpha(1f).translationY(0)
                        .setDuration(300).start();
                TextView toggleTitle = (TextView) sheet.findViewById(101);
                if (toggleTitle != null) {
                    toggleTitle.setText("Contact & job details");
                }
                View chevron = sheet.findViewById(102);
                if (chevron != null) {
                    chevron.animate().rotation(180f).setDuration(220).start();
                }
                final View toggle = sheet.findViewById(103);
                scroll.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (toggle != null) {
                            scroll.smoothScrollTo(0, Math.max(0, toggle.getTop() - dp(8)));
                        }
                    }
                }, 340);
            }
        }
        int targetHeight;
        if (expand) {
            targetHeight = overlay.getHeight() - dp(16);
        } else {
            targetHeight = collapsedHeight[0] > 0
                    ? collapsedHeight[0] : startHeight;
        }
        if (targetHeight <= 0 || startHeight <= 0) {
            ViewGroup.LayoutParams params = sheet.getLayoutParams();
            params.height = expand ? ViewGroup.LayoutParams.MATCH_PARENT
                    : ViewGroup.LayoutParams.WRAP_CONTENT;
            sheet.setLayoutParams(params);
            if (!expand) {
                scroll.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            scroll.requestLayout();
            return;
        }
        android.animation.ValueAnimator animator =
                android.animation.ValueAnimator.ofInt(startHeight, targetHeight);
        animator.setDuration(320);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        animator.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator animation) {
                ViewGroup.LayoutParams params = sheet.getLayoutParams();
                params.height = (Integer) animation.getAnimatedValue();
                sheet.setLayoutParams(params);
            }
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                ViewGroup.LayoutParams params = sheet.getLayoutParams();
                params.height = expanded[0]
                        ? ViewGroup.LayoutParams.MATCH_PARENT
                        : ViewGroup.LayoutParams.WRAP_CONTENT;
                sheet.setLayoutParams(params);
                if (!expanded[0]) {
                    scroll.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                scroll.requestLayout();
            }
        });
        animator.start();
        scroll.requestLayout();
    }

    private void styleSourcePills(List<LinearLayout> chips,
                                  List<String> values, String selected) {
        for (int i = 0; i < chips.size(); i++) {
            boolean isSelected = values.get(i).equalsIgnoreCase(selected);
            LinearLayout chip = chips.get(i);
            chip.setBackground(rounded(
                    isSelected ? p.terracottaSoft : p.card,
                    isSelected ? p.terracotta : p.hairline, 999));
            chip.setElevation(0);
            TextView label = (TextView) chip.findViewById(2);
            if (label != null) {
                label.setTextColor(isSelected ? p.terracotta : p.secondary);
            }
        }
    }

    private void stylePills(List<LinearLayout> chips, String[] values,
                            String selected) {
        for (int i = 0; i < chips.size(); i++) {
            boolean isSelected = values[i].equals(selected);
            LinearLayout chip = chips.get(i);
            int[] colors = statusColors(values[i]);
            chip.setBackground(rounded(
                    isSelected ? colors[0] : p.card,
                    isSelected ? colors[1] : p.hairline, 12));
            chip.setElevation(0);
            View dot = chip.findViewById(1);
            if (dot != null) {
                dot.setBackground(rounded(colors[1], 0, 999));
            }
            TextView label = (TextView) chip.findViewById(2);
            if (label != null) {
                label.setTextColor(isSelected ? colors[1] : p.secondary);
            }
        }
    }

    private View backupCard(String icon, String label, int color,
                            View.OnClickListener listener) {
        LinearLayout card = row();
        card.setGravity(Gravity.CENTER);
        card.setBackground(rounded(p.card, p.hairline, 12));
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        IconView iconView = new IconView(this, icon, color, 1.9f);
        card.addView(iconView, new LinearLayout.LayoutParams(dp(16), dp(16)));
        TextView labelView = text(label, 13, color, true, false);
        labelView.setPadding(dp(8), 0, 0, 0);
        card.addView(labelView);
        card.setOnClickListener(listener);
        addPressEffect(card);
        return card;
    }

    /** Settings as a full nav-bar screen, not a bottom sheet. */
    private LinearLayout buildSettingsBody() {
        LinearLayout body = column();
        body.setPadding(dp(2), 0, dp(2), dp(8));

        TextView heading = text("Settings", 27, p.ink, true, true);
        body.addView(heading);
        TextView subheading = text("Appearance, platforms and backup.",
                13, p.muted, false, false);
        subheading.setPadding(0, dp(3), 0, 0);
        body.addView(subheading);

        // Appearance / theme switcher
        TextView appearanceLabel = text("Appearance", 13, p.ink, true, false);
        appearanceLabel.setPadding(dp(2), dp(24), 0, dp(8));
        body.addView(appearanceLabel);

        LinearLayout themeRow = row();
        themeRow.setBackground(rounded(p.subtle, p.hairline, 13));
        themeRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        final String[] modes = {"system", "light", "dark"};
        final String[] modeLabels = {"System", "Light", "Dark"};
        for (int i = 0; i < modes.length; i++) {
            final String mode = modes[i];
            boolean selected = themeMode.equals(mode);
            TextView option = text(modeLabels[i], 13,
                    selected ? Color.WHITE : p.secondary, true, false);
            option.setGravity(Gravity.CENTER);
            option.setMinHeight(dp(44));
            option.setBackground(selected
                    ? rounded(p.terracotta, 0, 10) : null);
            option.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!themeMode.equals(mode)) {
                        setThemeMode(mode);
                    }
                }
            });
            addPressEffect(option);
            themeRow.addView(option, weightParams(1f));
        }
        body.addView(themeRow);

        TextView themeHint = text("System follows your phone's light/dark setting.",
                12, p.muted, false, false);
        themeHint.setPadding(dp(2), dp(8), 0, 0);
        body.addView(themeHint);

        // Platforms / sources for the add-lead Source selector. Add and
        // delete update this list in place; the sheet never reopens.
        TextView platformsLabel = text("Platforms", 13, p.ink, true, false);
        platformsLabel.setPadding(dp(2), dp(22), 0, dp(8));
        body.addView(platformsLabel);

        TextView platformsHint = text("Shown as Source when you add a lead. "
                + "Choosing Referral puts the lead in the Referrals tab.",
                12, p.muted, false, false);
        platformsHint.setLineSpacing(dp(3), 1f);
        platformsHint.setPadding(dp(2), 0, 0, dp(10));
        body.addView(platformsHint);

        final LinearLayout platformList = column();
        body.addView(platformList);

        final Runnable[] refreshPlatforms = new Runnable[1];
        refreshPlatforms[0] = new Runnable() {
            @Override
            public void run() {
                platformList.removeAllViews();
                if (platforms.isEmpty()) {
                    TextView empty = text("No platforms yet. Add one below.",
                            12.5f, p.muted, false, false);
                    empty.setPadding(dp(2), dp(4), 0, dp(4));
                    platformList.addView(empty);
                    return;
                }
                for (int i = 0; i < platforms.size(); i++) {
                    final String platform = platforms.get(i);
                    LinearLayout item = row();
                    item.setBackground(rounded(p.card, p.hairline, 12));
                    item.setPadding(dp(14), dp(6), dp(6), dp(6));
                    item.setMinimumHeight(dp(52));
                    TextView label = text(platform, 14, p.ink, true, false);
                    label.setSingleLine(true);
                    label.setEllipsize(
                            android.text.TextUtils.TruncateAt.END);
                    item.addView(label, weightParams(1f));
                    LinearLayout delete = iconButton("trash", p.crimson,
                            p.card, p.hairline, "Delete " + platform,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    platforms.remove(platform);
                                    savePlatforms();
                                    refreshPlatforms[0].run();
                                }
                            });
                    item.addView(delete,
                            new LinearLayout.LayoutParams(dp(40), dp(40)));
                    LinearLayout.LayoutParams itemParams = matchWrap();
                    itemParams.setMargins(0, i == 0 ? 0 : dp(8), 0, 0);
                    platformList.addView(item, itemParams);
                }
            }
        };
        refreshPlatforms[0].run();

        LinearLayout addPlatformRow = row();
        addPlatformRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText platformInput = formInput("New platform name", "",
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false,
                android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        addPlatformRow.addView(platformInput, weightParams(1f));
        TextView addPlatform = text("Add", 14, Color.WHITE, true, false);
        addPlatform.setGravity(Gravity.CENTER);
        addPlatform.setMinHeight(dp(52));
        addPlatform.setBackground(rounded(p.terracotta, 0, 12));
        addPlatform.setPadding(dp(20), dp(12), dp(20), dp(12));
        addPlatform.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = platformInput.getText().toString().trim();
                if (name.isEmpty()) {
                    Toast.makeText(MainActivity.this,
                            "Type a platform name first",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (name.length() > 32) {
                    Toast.makeText(MainActivity.this,
                            "Keep platform names under 32 characters",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (hasPlatform(name)) {
                    Toast.makeText(MainActivity.this,
                            name + " is already in the list",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                platforms.add(name);
                savePlatforms();
                platformInput.setText("");
                refreshPlatforms[0].run();
            }
        });
        addPressEffect(addPlatform);
        LinearLayout.LayoutParams addParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        addParams.setMarginStart(dp(10));
        addPlatformRow.addView(addPlatform, addParams);
        LinearLayout.LayoutParams addRowParams = matchWrap();
        addRowParams.setMargins(0, dp(12), 0, 0);
        body.addView(addPlatformRow, addRowParams);

        // Backup
        TextView backupLabel = text("Backup", 13, p.ink, true, false);
        backupLabel.setPadding(dp(2), dp(22), 0, dp(8));
        body.addView(backupLabel);

        TextView intro = text("Your leads are stored offline on this phone. "
                + "Export a backup file to keep them safe or move to another phone.",
                13, p.secondary, false, false);
        intro.setLineSpacing(dp(3), 1f);
        body.addView(intro);

        View exportCard = backupCard("download", "Export Backup", p.terracotta,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        exportJson();
                    }
                });
        LinearLayout.LayoutParams exportParams = matchWrap();
        exportParams.setMargins(0, dp(14), 0, 0);
        body.addView(exportCard, exportParams);

        View importCard = backupCard("upload", "Import Backup", p.ink,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("*/*");
                        intent.putExtra(Intent.EXTRA_MIME_TYPES,
                                new String[]{"application/json", "text/plain"});
                        try {
                            startActivityForResult(intent, IMPORT_REQUEST);
                        } catch (ActivityNotFoundException e) {
                            Toast.makeText(MainActivity.this,
                                    "No file picker found", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
        LinearLayout.LayoutParams importParams = matchWrap();
        importParams.setMargins(0, dp(10), 0, 0);
        body.addView(importCard, importParams);

        TextView note = text("Exports save to Downloads/JobHunt. "
                + "Importing replaces the leads currently in the app.",
                12, p.muted, false, false);
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(0, dp(14), 0, 0);
        body.addView(note);
        return body;
    }

    private void showMarkAppliedDialog(final Job job) {
        LinearLayout sheet = sheetContainer(false);
        sheet.setPadding(dp(20), dp(20), dp(20), dp(20));

        LinearLayout iconCircle = new LinearLayout(this);
        iconCircle.setGravity(Gravity.CENTER);
        iconCircle.setBackground(rounded(p.terracottaSoft, p.terracottaBorder, 999));
        IconView check = new IconView(this, "check", p.terracotta, 2.4f);
        iconCircle.addView(check, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(dp(46), dp(46));
        iconParams.gravity = Gravity.CENTER_HORIZONTAL;
        sheet.addView(iconCircle, iconParams);

        TextView title = text("Mark as applied?", 18, p.ink, true, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(14), 0, 0);
        sheet.addView(title);

        TextView body = text("\"" + job.title + "\""
                + (job.company.isEmpty() ? "" : " at " + job.company)
                + " will move to Follow-Up"
                + (job.status.equals("To Apply")
                        ? " and its status will change to Applied." : "."),
                13, p.secondary, false, false);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(dp(3), 1f);
        body.setPadding(dp(6), dp(8), dp(6), 0);
        sheet.addView(body);

        LinearLayout actions = row();
        TextView cancel = text("Cancel", 14, p.ink, true, false);
        cancel.setGravity(Gravity.CENTER);
        cancel.setMinHeight(dp(52));
        cancel.setBackground(rounded(p.paper, p.borderStrong, 12));
        cancel.setPadding(dp(14), dp(12), dp(14), dp(12));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
            }
        });
        addPressEffect(cancel);
        actions.addView(cancel, weightParams(1f));

        TextView confirm = text("Mark Applied", 14, Color.WHITE, true, false);
        confirm.setGravity(Gravity.CENTER);
        confirm.setMinHeight(dp(52));
        confirm.setBackground(rounded(p.terracotta, 0, 12));
        confirm.setPadding(dp(14), dp(12), dp(14), dp(12));
        confirm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        markAsApplied(job.id);
                    }
                }, 160);
            }
        });
        addPressEffect(confirm);
        LinearLayout.LayoutParams confirmParams = weightParams(1.4f);
        confirmParams.setMarginStart(dp(10));
        actions.addView(confirm, confirmParams);

        LinearLayout.LayoutParams actionsParams = matchWrap();
        actionsParams.setMargins(0, dp(20), 0, 0);
        sheet.addView(actions, actionsParams);
        showOverlay(sheet, true);
    }

    private void showDeleteDialog(final Job job) {
        LinearLayout sheet = sheetContainer(false);
        sheet.setPadding(dp(18), dp(18), dp(18), dp(18));
        TextView title = text("Remove this entry?", 17, p.ink, true, true);
        sheet.addView(title);
        TextView body = text("Remove \"" + job.title + "\""
                + (job.company.isEmpty() ? "" : " at " + job.company)
                + " from your ledger?", 12.5f, p.secondary, false, false);
        body.setPadding(0, dp(4), 0, 0);
        sheet.addView(body);

        LinearLayout actions = row();
        TextView keep = text("Keep", 13, p.ink, true, false);
        keep.setGravity(Gravity.CENTER);
        keep.setBackground(rounded(p.paper, p.borderStrong, 11));
        keep.setPadding(dp(12), dp(10), dp(12), dp(10));
        keep.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOverlay();
            }
        });
        addPressEffect(keep);
        actions.addView(keep, weightParams(1f));

        TextView remove = text("Remove", 13, Color.WHITE, true, false);
        remove.setGravity(Gravity.CENTER);
        remove.setBackground(rounded(p.crimson, 0, 11));
        remove.setPadding(dp(12), dp(10), dp(12), dp(10));
        remove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<Job> previous = Job.cloneList(jobs);
                jobs.remove(job);
                saveJobs();
                closeOverlay();
                renderAll(false);
                showToast("Entry removed", previous);
            }
        });
        addPressEffect(remove);
        LinearLayout.LayoutParams removeParams = weightParams(1f);
        removeParams.setMarginStart(dp(8));
        actions.addView(remove, removeParams);

        LinearLayout.LayoutParams actionsParams = matchWrap();
        actionsParams.setMargins(0, dp(14), 0, 0);
        sheet.addView(actions, actionsParams);
        showOverlay(sheet, true);
    }

    // ---------- export / import ----------

    private String todayStamp() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private void exportJson() {
        JSONArray array = new JSONArray();
        for (Job job : jobs) {
            array.put(job.toJson());
        }
        String content;
        try {
            content = array.toString(2);
        } catch (Exception e) {
            content = array.toString();
        }
        saveExportFile("jobhunt-backup-" + todayStamp() + ".json",
                "application/json", content, "Backup exported");
    }

    private void saveExportFile(final String filename, final String mimeType,
                                final String content, final String successMessage) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean saved = false;
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
                        values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
                        values.put(MediaStore.Downloads.RELATIVE_PATH,
                                Environment.DIRECTORY_DOWNLOADS + "/JobHunt");
                        Uri uri = getContentResolver().insert(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                        if (uri != null) {
                            OutputStream out = getContentResolver().openOutputStream(uri);
                            if (out != null) {
                                out.write(content.getBytes(StandardCharsets.UTF_8));
                                out.close();
                                saved = true;
                            }
                        }
                    } else {
                        File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                        if (dir != null) {
                            FileOutputStream out = new FileOutputStream(
                                    new File(dir, filename));
                            out.write(content.getBytes(StandardCharsets.UTF_8));
                            out.close();
                            saved = true;
                        }
                    }
                } catch (Exception ignored) {
                }
                final boolean result = saved;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (result) {
                            closeOverlay();
                            showToast(successMessage
                                    + " · Downloads/JobHunt/" + filename, null);
                        } else {
                            Toast.makeText(MainActivity.this,
                                    "Could not save the export",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != IMPORT_REQUEST || resultCode != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String content = null;
                try {
                    InputStream stream = getContentResolver().openInputStream(uri);
                    if (stream != null) {
                        BufferedReader reader = new BufferedReader(
                                new InputStreamReader(stream, StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) {
                            sb.append(line).append('\n');
                        }
                        reader.close();
                        content = sb.toString();
                    }
                } catch (Exception ignored) {
                }
                final String result = content;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        importJson(result);
                    }
                });
            }
        }).start();
    }

    private void importJson(String content) {
        try {
            if (content == null) throw new Exception("empty");
            JSONArray array = new JSONArray(content);
            List<Job> previous = Job.cloneList(jobs);
            jobs.clear();
            for (int i = 0; i < array.length(); i++) {
                jobs.add(Job.fromJson(array.optJSONObject(i)));
            }
            saveJobs();
            closeOverlay();
            renderAll(true);
            showToast("Imported " + jobs.size() + " entries", previous);
        } catch (Exception e) {
            showToast("Invalid JSON backup file", null);
        }
    }

    @Override
    public void onBackPressed() {
        if (overlayOpen()) {
            closeOverlay();
        } else if (activeTab.equals("settings")) {
            setActiveTab("apply");
        } else {
            super.onBackPressed();
        }
    }
}
