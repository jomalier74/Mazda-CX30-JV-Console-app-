package com.jv.cx30console;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.speech.tts.TextToSpeech;
import android.widget.FrameLayout;
import android.graphics.Matrix;
import android.graphics.drawable.BitmapDrawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.tileprovider.tilesource.ITileSource;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.TilesOverlay;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity implements LocationListener, NavListenerService.Listener, CarData.Listener, MediaHelper.Listener {

    private static final int BLUE = Color.parseColor("#1565FF");
    private static final int DEEP = Color.parseColor("#061A44");
    private static final int MID = Color.parseColor("#0A2A66");
    private static final int SOFT = Color.parseColor("#9DB8E8");
    private static final int RED = Color.parseColor("#FF4D5E");
    private static final Pattern DIST = Pattern.compile("([\\d][\\d.,]*)\\s*(mi|ft|km|m|yd)\\b", Pattern.CASE_INSENSITIVE);

    // Easy-read direction colors: left = blue, right = orange, straight = teal
    private static final int LEFT_BG = Color.parseColor("#2563EB");
    private static final int RIGHT_BG = Color.parseColor("#FF8A3D");
    private static final int STRAIGHT_BG = Color.parseColor("#2DD4BF");
    private static final int DARK_INK = Color.parseColor("#1A0B02");
    private static final int SOFT_WHITE = Color.parseColor("#F2F5F9");

    // Natural day / night palette (switches at sunset)
    private boolean night;
    private int cBg, cCard, cLine, cInk, cMuted, cAccent, cTileOff, cSign;

    private int colorTheme;
    private static final String[] COLOR_THEMES = {"Natural", "Ocean", "Soul red", "Forest", "Sunset", "Purple", "Graphite"};
    // per theme: accent day, accent night, sign day, sign night, background day, background night
    private static final String[][] THEME_COLORS = {
            {"#1F6FD1", "#6EA8FE", "#1E6B3A", "#17502C", "#EEF1F4", "#0F1115"},
            {"#0E7C9E", "#5CC8E8", "#0B5D7A", "#0A4A60", "#EAF4F7", "#0C1418"},
            {"#B3202A", "#FF6B73", "#8E1B22", "#6E1519", "#F6EFEF", "#140F10"},
            {"#2E7D32", "#7BD99A", "#1B5E20", "#154A19", "#EEF4EE", "#0E130F"},
            {"#D9622B", "#FFA066", "#A3461A", "#7A3413", "#FBF1EA", "#16110E"},
            {"#6A4BC4", "#B39DFF", "#4A348F", "#3A2A70", "#F1EFF8", "#111019"},
            {"#3A4250", "#C7CFDB", "#2B313B", "#232830", "#EDEEF0", "#0F1012"}};

    private void pickColorStyle() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Color style")
                .setSingleChoiceItems(COLOR_THEMES, colorTheme, (d, which) -> {
                    colorTheme = which;
                    prefs.edit().putInt("colorTheme", colorTheme).apply();
                    d.dismiss();
                    rebuild();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void loadPalette() {
        if (night) {
            cBg = Color.parseColor("#0F1115"); cCard = Color.parseColor("#181B21"); cLine = Color.parseColor("#262A32");
            cInk = Color.parseColor("#E8EBF0"); cMuted = Color.parseColor("#8C95A3"); cAccent = Color.parseColor("#6EA8FE");
            cTileOff = Color.parseColor("#1F232A"); cSign = Color.parseColor("#17502C");
        } else {
            cBg = Color.parseColor("#EEF1F4"); cCard = Color.WHITE; cLine = Color.parseColor("#DDE2E8");
            cInk = Color.parseColor("#14181F"); cMuted = Color.parseColor("#5B6573"); cAccent = Color.parseColor("#1F6FD1");
            cTileOff = Color.parseColor("#E4E8ED"); cSign = Color.parseColor("#1E6B3A");
        }
        String[] th = THEME_COLORS[Math.max(0, Math.min(THEME_COLORS.length - 1, colorTheme))];
        cAccent = Color.parseColor(night ? th[1] : th[0]);
        cSign = Color.parseColor(night ? th[3] : th[2]);
        cBg = Color.parseColor(night ? th[5] : th[4]);
    }

    private boolean computeNight() {
        if (nightMode == 1) return true;
        if (nightMode == 2) return false;
        if (nightMode == 3) {
            int ui = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return ui == Configuration.UI_MODE_NIGHT_YES;
        }
        return Double.isNaN(lastLat) ? SunTimes.isNightByClock() : SunTimes.isNight(lastLat, lastLon);
    }

    // Pages, car data and media
    private FrameLayout pages;
    // 0 Drive, 1 Road, 2 Map, 3 Car, 4 Media, 5 Settings, 6 Cluster, 7 Antique, 8 Weather, 9 Compass, 10 Alerts
    private View[] pageViews = new View[11];
    private final Button[] tabs = new Button[11];
    private static final int[] ORDER = {0, 1, 2, 6, 7, 3, 4, 8, 9, 10};
    private static final String[] ORDER_NAMES = {"Drive", "Road", "Map", "Cluster", "Antique", "Car", "Media", "Weather", "Compass", "Alerts"};
    private int style;                         // 0 Modern, 1 Classic, 2 Easy read
    private DialView classicDial;
    private RoadView roadView, roadMini;
    private TextView roadDistTv, roadStreetTv, roadSpeedTv, roadLimitTv, mapDistTv, mapStreetTv, mapSpeedTv;
    private ImageView roadArrowIv, mapArrowIv;
    private LinearLayout mapSplit;
    private MapView mapView;
    private Marker carMarker;
    private float lastBearing;
    private GestureDetector swipe;
    // Split screen: two pages at once (stacked upright, side by side sideways)
    private boolean split;
    private int paneAPage = 1, paneBPage = 2, activePane;
    private LinearLayout paneHost;
    private FrameLayout paneA, paneB;
    private Button splitBtn, themeBtn;
    private static final String[] THEME_NAMES = {"Auto at sunset", "Dark", "Light", "Follow phone"};
    private android.widget.HorizontalScrollView tabScroll;
    private int page;
    private TextView modeChip;
    private DialView speedDial, rpmDial;
    private TextView carStateTv, coolTv, fuelTv, voltTv, loadTv, intakeTv, codesTv, carSpeedTv;
    private Button connectBtn;
    private TextView mediaAppTv, mediaTitleTv, mediaArtistTv, mediaHintTv;
    private ProgressBar mediaProgress;
    private Button playBtn;
    private ObdManager obd;
    private MediaHelper media;
    private float gpsKmh;

    private FrameLayout frame;
    private View leftGlow, rightGlow;
    private LinearLayout barsBox;
    private final View[] bars = new View[3];
    private GradientDrawable turnBg;
    private Typeface fontRegular = Typeface.DEFAULT, fontBold = Typeface.DEFAULT_BOLD;
    private boolean easyRead, voiceOn;
    private Button easyBtn, voiceBtn;
    private TextToSpeech tts;
    private boolean ttsReady;
    private int turnDir; // -1 left, 0 straight, 1 right

    private LinearLayout root, content, speedCol, turnBox, limitBox;
    private TextView speedTv, unitTv, distTv, streetTv, etaTv, statusTv, alertTv, clockTv, limitTv;
    private ImageView arrowIv;
    private ProgressBar progress;
    private Button unitsBtn, hudBtn, nightBtn;

    private SharedPreferences prefs;
    private boolean mph, hud;
    private int alert, nightMode; // nightMode: 0 auto, 1 on, 2 off
    private boolean alerted;
    private int limitKmh = -1;
    private int roadLanes = -1;
    private String[] roadMarks = new String[0];
    private LinearLayout laneBar, laneTiles;
    private TextView laneCountTv, laneHintTv;
    private ToneGenerator tone;
    private LocationManager lm;
    private Location prev;
    private long lastFix, lastNightCheck;
    private double lastLat = Double.NaN, lastLon = Double.NaN;
    private final SpeedLimitFetcher limits = new SpeedLimitFetcher();
    private final Handler handler = new Handler(Looper.getMainLooper());

    // turn chime / progress state
    private String maneuverKey = "";
    private float startDist = -1, lastDist = -1;
    private boolean chimedFar, chimedNear;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            clockTv.setText(android.text.format.DateFormat.getTimeFormat(MainActivity.this).format(new java.util.Date()));
            showSpeed();
            if (isShown(4)) onMedia();
            if (page == 5) updateCheck();
            if (isShown(7) && antique != null) updateAntique();
            if (System.currentTimeMillis() - lastNightCheck > 60000) applyNight();
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("cx30", MODE_PRIVATE);
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                String tr = sw.toString();
                if (tr.length() > 1500) tr = tr.substring(0, 1500);
                prefs.edit().putString("lastCrash", new java.util.Date() + "\n" + tr).commit();
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
        });
        mph = prefs.getBoolean("mph", true);
        alert = prefs.getInt("alert", 70);
        hud = prefs.getBoolean("hud", false);
        nightMode = prefs.getInt("night", 0);
        style = prefs.getInt("style", prefs.getBoolean("easy", true) ? 2 : 0);
        headingUp = prefs.getBoolean("headingUp", true);
        colorTheme = prefs.getInt("colorTheme", 0);
        split = prefs.getBoolean("split", false);
        paneAPage = prefs.getInt("paneA", 1);
        paneBPage = prefs.getInt("paneB", 2);
        mapType = prefs.getInt("mapStyle", 1);
        easyRead = style == 2;
        try {
            org.osmdroid.config.Configuration.getInstance().load(this, getSharedPreferences("osmdroid", MODE_PRIVATE));
            org.osmdroid.config.Configuration.getInstance().setUserAgentValue(getPackageName());
            org.osmdroid.config.Configuration.getInstance().setOsmdroidBasePath(new java.io.File(getFilesDir(), "osmdroid"));
            org.osmdroid.config.Configuration.getInstance().setOsmdroidTileCache(new java.io.File(getCacheDir(), "osmdroid-tiles"));
        } catch (Exception ignored) {
        }
        swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX(), dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > dp(90) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    int dirSign = (dx < 0 ? 1 : -1) * (hud ? -1 : 1);
                    int at = 0;
                    for (int q = 0; q < ORDER.length; q++) if (ORDER[q] == page) at = q;
                    int nx = Math.max(0, Math.min(ORDER.length - 1, at + dirSign));
                    if (ORDER[nx] != page) showPage(ORDER[nx]);
                    return true;
                }
                return false;
            }
        });
        voiceOn = prefs.getBoolean("voice", true);
        loadFonts();
        try {
            tts = new TextToSpeech(this, status -> {
                if (status == TextToSpeech.SUCCESS && tts != null) {
                    tts.setLanguage(Locale.US);
                    tts.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build());
                    ttsReady = true;
                }
            });
        } catch (Exception e) {
            tts = null;
        }
        try {
            tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90);
        } catch (Exception e) {
            tone = null;
        }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        obd = new ObdManager(this);
        media = new MediaHelper(this, this);
        page = prefs.getInt("page", 0);
        night = computeNight();
        loadPalette();
        buildUi();
        applyOrientation(getResources().getConfiguration().orientation);
        applyHud();
        applyNight();
    }

    // ---------- UI helpers ----------

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    /** Lexend (a font designed for easier reading) is bundled at build time; falls back to the system font. */
    private void loadFonts() {
        try {
            Typeface r = new Typeface.Builder(getAssets(), "fonts/Lexend.ttf").setFontVariationSettings("'wght' 450").build();
            Typeface b = new Typeface.Builder(getAssets(), "fonts/Lexend.ttf").setFontVariationSettings("'wght' 650").build();
            if (r != null && b != null) {
                fontRegular = r;
                fontBold = b;
            }
        } catch (Exception ignored) {
        }
    }

    private void styleText(TextView t, boolean bold) {
        if (easyRead) {
            t.setTypeface(bold ? fontBold : fontRegular);
            t.setLetterSpacing(0.04f);
        } else {
            t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            t.setLetterSpacing(0f);
        }
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTag(bold ? "bold" : "regular");
        styleText(t, bold);
        return t;
    }

    /** Re-applies the font to every text on screen after Easy read is switched. */
    private void restyleAll(View v) {
        if (v instanceof TextView) {
            styleText((TextView) v, "bold".equals(v.getTag()));
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) restyleAll(g.getChildAt(i));
        }
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(cInk);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTag("bold");
        styleText(b, true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cCard);
        bg.setStroke(dp(1), cLine);
        bg.setCornerRadius(dp(14));
        b.setBackground(bg);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        lp.setMargins(dp(4), dp(3), dp(4), dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(10));

        LinearLayout header = row();
        boolean narrow = getResources().getConfiguration().screenWidthDp < 600;
        TextView title = text(narrow ? "CX-30 JV" : "Mazda CX-30 JV Console", narrow ? 18 : 19, cInk, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        modeChip = text("GPS only", 13, cMuted, true);
        modeChip.setPadding(dp(12), dp(5), dp(12), dp(5));
        clockTv = text("--:--", 18, cMuted, false);
        clockTv.setPadding(dp(12), 0, 0, 0);
        header.addView(title);
        header.addView(modeChip);
        header.addView(clockTv);
        themeBtn = button(night ? "Light" : "Dark", v -> {
            nightMode = night ? 2 : 1;   // switch to the other one, and keep it
            prefs.edit().putInt("night", nightMode).apply();
            applyNight();
        });
        themeBtn.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)));
        themeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        header.addView(themeBtn);
        splitBtn = button(split ? "Split: on" : "Split", v -> toggleSplit());
        splitBtn.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)));
        splitBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        header.addView(splitBtn);
        mirrorBtn = button("HUD off", v -> toggleHud());
        mirrorBtn.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)));
        mirrorBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        mirrorBtn.setVisibility(hud ? View.VISIBLE : View.GONE);
        header.addView(mirrorBtn);
        Button gear = button("\u2699", v -> showPage(5));
        gear.setMinWidth(0);
        gear.setMinimumWidth(0);
        gear.setPadding(dp(12), 0, dp(12), 0);
        if (narrow) clockTv.setVisibility(View.GONE);   // phone already shows the time
        gear.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)));
        gear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        header.addView(gear);
        root.addView(header);

        // Lane bar: lanes on the road ahead, lanes to use lit up
        laneBar = row();
        laneBar.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable lb = new GradientDrawable();
        lb.setColor(cCard);
        lb.setStroke(dp(1), cLine);
        lb.setCornerRadius(dp(16));
        laneBar.setBackground(lb);
        laneCountTv = text("", 14, cMuted, false);
        laneCountTv.setMinWidth(dp(64));
        laneTiles = row();
        laneHintTv = text("", 15, cInk, true);
        laneHintTv.setGravity(Gravity.END);
        laneHintTv.setMinWidth(dp(84));
        laneBar.addView(laneCountTv);
        laneBar.addView(laneTiles, new LinearLayout.LayoutParams(0, dp(46), 1f));
        laneBar.addView(laneHintTv);
        LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lbp.setMargins(0, dp(8), 0, dp(4));
        root.addView(laneBar, lbp);
        laneBar.setVisibility(View.GONE);

        paneHost = new LinearLayout(this);
        paneA = new FrameLayout(this);
        paneB = new FrameLayout(this);
        paneHost.addView(paneA, new LinearLayout.LayoutParams(0, 0, 1f));
        paneHost.addView(paneB, new LinearLayout.LayoutParams(0, 0, 1f));
        root.addView(paneHost, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        pages = paneA;
        content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER);
        pages.addView(content, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        pageViews[0] = content;

        // Speed column with speed-limit sign
        speedCol = new LinearLayout(this);
        speedCol.setOrientation(LinearLayout.HORIZONTAL);
        speedCol.setGravity(Gravity.CENTER);

        LinearLayout speedStack = new LinearLayout(this);
        speedStack.setOrientation(LinearLayout.VERTICAL);
        speedStack.setGravity(Gravity.CENTER);
        speedTv = text("--", 120, cInk, true);
        speedTv.setGravity(Gravity.CENTER);
        speedTv.setIncludeFontPadding(false);
        unitTv = text(mph ? "mph" : "km/h", 22, cMuted, false);
        unitTv.setGravity(Gravity.CENTER);
        speedStack.addView(speedTv);
        classicDial = new DialView(this);
        classicDial.setScale(mph ? 120 : 200, mph ? 20 : 40, mph ? 5 : 10, -1, 1, mph ? "MPH" : "KM/H");
        classicDial.setFont(fontBold);
        classicDial.setNight(night);
        speedStack.addView(classicDial, new LinearLayout.LayoutParams(dp(300), dp(170)));
        classicDial.setVisibility(style == 1 ? View.VISIBLE : View.GONE);
        if (style == 1) speedTv.setVisibility(View.GONE);
        speedStack.addView(unitTv);
        speedCol.addView(speedStack);

        limitBox = new LinearLayout(this);
        limitBox.setOrientation(LinearLayout.VERTICAL);
        limitBox.setGravity(Gravity.CENTER);
        limitBox.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable sign = new GradientDrawable();
        sign.setColor(Color.WHITE);
        sign.setStroke(dp(3), Color.BLACK);
        sign.setCornerRadius(dp(10));
        limitBox.setBackground(sign);
        TextView signLbl = text("SPEED\nLIMIT", 11, Color.BLACK, true);
        signLbl.setGravity(Gravity.CENTER);
        limitTv = text("--", 34, Color.BLACK, true);
        limitTv.setGravity(Gravity.CENTER);
        limitTv.setIncludeFontPadding(false);
        limitBox.addView(signLbl);
        limitBox.addView(limitTv);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(78), LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(14), 0, 0, 0);
        speedCol.addView(limitBox, slp);
        limitBox.setVisibility(View.GONE);
        content.addView(speedCol);

        // Turn card
        turnBox = new LinearLayout(this);
        turnBox.setOrientation(LinearLayout.HORIZONTAL);
        turnBox.setGravity(Gravity.CENTER_VERTICAL);
        turnBox.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable tb = new GradientDrawable();
        tb.setColor(cSign);
        tb.setStroke(dp(3), Color.WHITE);
        tb.setCornerRadius(dp(22));
        turnBox.setBackground(tb);
        turnBg = tb;

        arrowIv = new ImageView(this);
        arrowIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        turnBox.addView(arrowIv, new LinearLayout.LayoutParams(dp(140), dp(140)));

        LinearLayout turnText = new LinearLayout(this);
        turnText.setOrientation(LinearLayout.VERTICAL);
        turnText.setPadding(dp(14), 0, 0, 0);
        distTv = text("No route", 40, Color.WHITE, true);
        streetTv = text("Start navigation in Google Maps", 19, Color.WHITE, false);
        streetTv.setMaxLines(2);
        etaTv = text("", 15, Color.parseColor("#DDE8FF"), false);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#55FFFFFF")));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10));
        plp.setMargins(0, dp(8), 0, 0);
        turnText.addView(distTv);
        barsBox = new LinearLayout(this);
        barsBox.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            View bar = new View(this);
            GradientDrawable bd = new GradientDrawable();
            bd.setColor(Color.WHITE);
            bd.setCornerRadius(dp(4));
            bar.setBackground(bd);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(34), dp(12));
            blp.setMargins(0, dp(6), dp(8), dp(4));
            barsBox.addView(bar, blp);
            bars[i] = bar;
        }
        barsBox.setVisibility(View.GONE);
        turnText.addView(barsBox);
        turnText.addView(streetTv);
        turnText.addView(etaTv);
        turnText.addView(progress, plp);
        turnBox.addView(turnText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(turnBox);

        // Controls row 1: units and alert
        LinearLayout r1 = row();
        unitsBtn = button(mph ? "Units: mph" : "Units: km/h", v -> toggleUnits());
        Button minus = button("Alert −5", v -> changeAlert(-5));
        alertTv = text("", 14, cInk, true);
        alertTv.setGravity(Gravity.CENTER);
        alertTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button plus = button("Alert +5", v -> changeAlert(5));
        r1.addView(unitsBtn);
        r1.addView(minus);
        r1.addView(alertTv);
        r1.addView(plus);
        LinearLayout settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.setPadding(0, dp(8), 0, 0);
        settings.addView(sectionLabel("Speed and alarm"));
        settings.addView(r1);

        // Controls row 2: HUD, night, arrow access
        LinearLayout r2 = row();
        hudBtn = button("", v -> toggleHud());
        nightBtn = button("", v -> pickTheme());
        Button access = button("Arrows", v -> openNotificationAccess());
        easyBtn = button("", v -> cycleStyle());
        voiceBtn = button("", v -> toggleVoice());
        LinearLayout r2b = row();
        r2.addView(easyBtn);
        r2.addView(voiceBtn);
        r2b.addView(hudBtn);
        r2b.addView(nightBtn);
        settings.addView(sectionLabel("Display and sound"));
        settings.addView(r2);
        settings.addView(r2b);
        settings.addView(sectionLabel("Arrow check (Google Maps connection)"));
        access.setText("Turn on arrow access (Notification access)");
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        ap.setMargins(dp(4), dp(3), dp(4), dp(6));
        settings.addView(access, ap);
        checkTv = text("", 14, cInk, false);
        checkTv.setPadding(dp(14), dp(12), dp(14), dp(12));
        checkTv.setBackground(cardBg(cCard, 16));
        checkTv.setTextIsSelectable(true);
        LinearLayout.LayoutParams ck = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ck.setMargins(dp(4), dp(2), dp(4), dp(4));
        settings.addView(checkTv, ck);
        LinearLayout rChk = row();
        rChk.addView(button("Reconnect arrows", v -> {
            try {
                android.service.notification.NotificationListenerService.requestRebind(new android.content.ComponentName(this, NavListenerService.class));
                Toast.makeText(this, "Reconnecting… if it stays off, switch arrow access off and on", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                openNotificationAccess();
            }
            handler.postDelayed(this::updateCheck, 1500);
        }));
        rChk.addView(button("Copy report", v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("CX-30 arrow check", checkTv.getText()));
            Toast.makeText(this, "Copied: paste it in the chat with Claude", Toast.LENGTH_LONG).show();
        }));
        settings.addView(rChk);
        settings.addView(sectionLabel("Colors and map"));
        LinearLayout rMap = row();
        rMap.addView(button("Color style: " + COLOR_THEMES[colorTheme], v -> pickColorStyle()));
        rMap.addView(button("Map style", v -> pickMapStyle()));
        settings.addView(rMap);
        settings.addView(sectionLabel("Car adapter"));
        LinearLayout r3 = row();
        r3.addView(button("Choose adapter", v -> chooseAdapter()));
        r3.addView(button("Read codes", v -> {
            obd.readCodes();
            Toast.makeText(this, CarData.connected ? "Reading codes…" : "Connect the car first", Toast.LENGTH_SHORT).show();
        }));
        settings.addView(r3);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(settings);
        pages.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        pageViews[5] = sv;
        pageViews[1] = buildRoadPage();
        pageViews[2] = buildMapPage();
        pageViews[3] = buildCarPage();
        pageViews[4] = buildMediaPage();
        pageViews[6] = buildClusterPage();
        pageViews[7] = buildAntiquePage();
        pageViews[8] = buildWeatherPage();
        pageViews[9] = buildCompassPage();
        pageViews[10] = buildAlertsPage();

        statusTv = text("", 12, cMuted, false);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, dp(4), 0, dp(4));
        root.addView(statusTv);

        // Bottom tabs
        LinearLayout tabBar = row();
        tabBar.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable tbb = new GradientDrawable();
        tbb.setColor(cCard);
        tbb.setStroke(dp(1), cLine);
        tbb.setCornerRadius(dp(999));
        tabBar.setBackground(tbb);
        for (int oi = 0; oi < ORDER.length; oi++) {
            final int idx = ORDER[oi];
            Button b = new Button(this);
            b.setText(ORDER_NAMES[oi]);
            b.setAllCaps(false);
            b.setSingleLine(true);
            b.setPadding(0, 0, 0, 0);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            b.setTag("bold");
            styleText(b, true);
            b.setOnClickListener(v -> showPage(idx));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(98), dp(48));
            tlp.setMargins(dp(2), 0, dp(2), 0);
            tabBar.addView(b, tlp);
            tabs[idx] = b;
        }
        tabScroll = new android.widget.HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setFillViewport(true);
        tabScroll.addView(tabBar);
        root.addView(tabScroll);

        frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        leftGlow = new View(this);
        rightGlow = new View(this);
        frame.addView(leftGlow, new FrameLayout.LayoutParams(dp(26), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START));
        frame.addView(rightGlow, new FrameLayout.LayoutParams(dp(26), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END));
        leftGlow.setVisibility(View.GONE);
        rightGlow.setVisibility(View.GONE);
        setContentView(frame);
        updateAlertLabel();
        updateModeLabels();
        showNav(null);
        showPage(split ? (activePane == 0 ? paneAPage : paneBPage) : page);
        onCarData();
        onMedia();
    }

    private TextView sectionLabel(String s) {
        TextView t = text(s, 13, cMuted, true);
        t.setPadding(dp(6), dp(12), 0, dp(4));
        return t;
    }

    private GradientDrawable cardBg(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (color == cCard) g.setStroke(dp(1), cLine);
        return g;
    }

    private void showPage(int i) {
        if (split && i != 5) {
            if (activePane == 0) {
                if (i == paneBPage) paneBPage = paneAPage;
                paneAPage = i;
            } else {
                if (i == paneAPage) paneAPage = paneBPage;
                paneBPage = i;
            }
            prefs.edit().putInt("paneA", paneAPage).putInt("paneB", paneBPage).apply();
        }
        page = split ? (activePane == 0 ? paneAPage : paneBPage) : i;
        if (split && i == 5) page = 5;
        applyHud();
        if (!split) prefs.edit().putInt("page", i).apply();
        arrangePanes();
        if (isShown(1) || isShown(2)) updateRoad();
        if (isShown(4)) {
            media.refresh();
            onMedia();
        }
    }

    /** True when that page is on screen (in either half when split). */
    private boolean isShown(int k) {
        if (!split || page == 5) return page == k;
        return k == paneAPage || k == paneBPage;
    }

    private void toggleSplit() {
        split = !split;
        prefs.edit().putBoolean("split", split).apply();
        if (split) {
            if (page != 5) paneAPage = page;
            if (paneBPage == paneAPage) paneBPage = paneAPage == 2 ? 1 : 2;
            activePane = 1;
            Toast.makeText(this, "Split screen: tap a half, then pick a tab for it", Toast.LENGTH_LONG).show();
        }
        if (splitBtn != null) splitBtn.setText(split ? "Split: on" : "Split");
        showPage(split ? paneBPage : page);
    }

    /** Puts each page into the right half and shows/hides the halves. */
    private void arrangePanes() {
        if (paneHost == null) return;
        boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean twoUp = split && page != 5;
        paneHost.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams la = land
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        LinearLayout.LayoutParams lb = land
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        if (twoUp) {
            if (land) la.setMargins(0, 0, dp(5), 0); else la.setMargins(0, 0, 0, dp(5));
            if (land) lb.setMargins(dp(5), 0, 0, 0); else lb.setMargins(0, dp(5), 0, 0);
        }
        paneA.setLayoutParams(la);
        paneB.setLayoutParams(lb);
        paneB.setVisibility(twoUp ? View.VISIBLE : View.GONE);
        int showA = twoUp ? paneAPage : page;
        for (int k = 0; k < pageViews.length; k++) {
            View v = pageViews[k];
            if (v == null) continue;
            boolean inB = twoUp && k == paneBPage;
            FrameLayout target = inB ? paneB : paneA;
            if (v.getParent() != target) {
                if (v.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) v.getParent()).removeView(v);
                target.addView(v, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }
            v.setVisibility(inB || k == showA ? View.VISIBLE : View.GONE);
        }
        // outline the half the tabs control
        paneA.setForeground(twoUp && activePane == 0 ? outline() : null);
        paneB.setForeground(twoUp && activePane == 1 ? outline() : null);
        if (roadMini != null) roadMini.setVisibility(land && !twoUp ? View.VISIBLE : View.GONE);
        // Map next to Road or Drive: the turn is already shown there, so no second sign on the map
        if (mapSignView != null) {
            boolean other = twoUp && (paneAPage == 2 || paneBPage == 2)
                    && (paneAPage == 1 || paneBPage == 1 || paneAPage == 0 || paneBPage == 0);
            mapSignView.setVisibility(other ? View.GONE : View.VISIBLE);
        }
        int hi = twoUp ? (activePane == 0 ? paneAPage : paneBPage) : page;
        for (int k = 0; k < tabs.length; k++) {
            Button b = tabs[k];
            if (b == null) continue;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(999));
            g.setColor(k == hi ? cAccent : Color.TRANSPARENT);
            b.setBackground(g);
            b.setTextColor(k == hi ? (night ? Color.parseColor("#0B1730") : Color.WHITE) : cMuted);
        }
        if (tabScroll != null && hi >= 0 && hi < tabs.length && tabs[hi] != null) {
            final Button tb = tabs[hi];
            tabScroll.post(() -> tabScroll.smoothScrollTo(Math.max(0, tb.getLeft() - dp(80)), 0));
        }
        if (isShown(7) && antique != null) updateAntique();
        if (isShown(8)) updateWeatherUi();
        if (isShown(10)) updateAlertsUi();
    }

    private GradientDrawable outline() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setStroke(dp(3), cAccent);
        g.setCornerRadius(dp(18));
        return g;
    }

    // ---------- Car page ----------

    private TextView tileValue(LinearLayout rowView, String label) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setBackground(cardBg(cCard, 18));
        t.addView(text(label, 12, cMuted, false));
        TextView v = text("--", 24, cInk, true);
        t.addView(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        rowView.addView(t, lp);
        return v;
    }

    private View buildCarPage() {
        LinearLayout pageL = new LinearLayout(this);
        pageL.setOrientation(LinearLayout.VERTICAL);
        pageL.setPadding(0, dp(6), 0, dp(6));

        LinearLayout dials = row();
        speedDial = new DialView(this);
        speedDial.setScale(mph ? 120 : 200, mph ? 20 : 40, mph ? 5 : 10, -1, 1, mph ? "MPH" : "KM/H");
        speedDial.setFont(fontBold);
        speedDial.setNight(night);
        rpmDial = new DialView(this);
        rpmDial.setScale(8000, 1000, 250, 6500, 1000, "x1000 R/MIN");
        rpmDial.setFont(fontBold);
        rpmDial.setNight(night);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(190), 1f);
        dlp.setMargins(dp(4), 0, dp(4), 0);
        dials.addView(speedDial, dlp);
        LinearLayout.LayoutParams dlp2 = new LinearLayout.LayoutParams(0, dp(190), 1f);
        dlp2.setMargins(dp(4), 0, dp(4), 0);
        dials.addView(rpmDial, dlp2);
        pageL.addView(dials);

        carSpeedTv = text("", 14, cMuted, false);
        carSpeedTv.setGravity(Gravity.CENTER);
        pageL.addView(carSpeedTv);

        LinearLayout banner = row();
        banner.setPadding(dp(14), dp(10), dp(10), dp(10));
        banner.setBackground(cardBg(cCard, 18));
        carStateTv = text("", 15, cInk, true);
        carStateTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        banner.addView(carStateTv);
        connectBtn = button("Connect car", v -> onConnectTap());
        connectBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(150), dp(48)));
        connectBtn.setOnLongClickListener(v -> {
            chooseAdapter();
            return true;
        });
        banner.addView(connectBtn);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(4), dp(8), dp(4), dp(4));
        pageL.addView(banner, blp);

        LinearLayout ra = row(), rb = row();
        coolTv = tileValue(ra, "Engine temp");
        fuelTv = tileValue(ra, "Fuel");
        voltTv = tileValue(ra, "Battery");
        loadTv = tileValue(rb, "Engine load");
        intakeTv = tileValue(rb, "Intake air");
        TextView rpmTile = tileValue(rb, "Speed source");
        rpmTile.setTag("bold");
        sourceTv = rpmTile;
        pageL.addView(ra);
        pageL.addView(rb);

        codesTv = text("", 15, cInk, false);
        codesTv.setPadding(dp(14), dp(12), dp(14), dp(12));
        codesTv.setBackground(cardBg(cCard, 18));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(dp(4), dp(4), dp(4), dp(4));
        pageL.addView(codesTv, clp);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(pageL);
        pages.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return sv;
    }

    private TextView sourceTv;

    private String temp(int c) {
        if (c == Integer.MIN_VALUE) return "--";
        return mph ? Math.round(c * 9f / 5f + 32) + "°F" : c + "°C";
    }

    @Override
    public void onCarData() {
        if (modeChip == null) return;
        GradientDrawable chip = new GradientDrawable();
        chip.setCornerRadius(dp(999));
        String state;
        if (CarData.connected) {
            state = "Car connected";
            chip.setColor(night ? Color.parseColor("#163322") : Color.parseColor("#E3F1E7"));
            modeChip.setTextColor(night ? Color.parseColor("#7BD99A") : Color.parseColor("#23643A"));
        } else if (obd.isWanted()) {
            state = CarData.state;
            chip.setColor(night ? Color.parseColor("#3A2E12") : Color.parseColor("#FBF1DC"));
            modeChip.setTextColor(night ? Color.parseColor("#F2C46B") : Color.parseColor("#8A5A12"));
        } else {
            state = "GPS only";
            chip.setColor(cTileOff);
            modeChip.setTextColor(cMuted);
        }
        modeChip.setBackground(chip);
        modeChip.setText(state);
        if (carStateTv == null) return;
        carStateTv.setText(CarData.connected ? "Car connected · live engine data"
                : obd.isWanted() ? CarData.state
                : "GPS-only mode · plug in the iCar Pro and tap Connect");
        connectBtn.setText(CarData.connected ? "Disconnect" : obd.isWanted() ? "Stop" : "Connect car");
        coolTv.setText(temp(CarData.coolantC));
        coolTv.setTextColor(CarData.coolantC != Integer.MIN_VALUE && CarData.coolantC >= 110 ? RED : cInk);
        fuelTv.setText(CarData.fuelPct >= 0 ? CarData.fuelPct + "%" : "--");
        voltTv.setText(CarData.volts > 0 ? String.format(Locale.US, "%.1f V", CarData.volts) : "--");
        voltTv.setTextColor(CarData.volts > 0 && (CarData.volts < 11.8f || CarData.volts > 15.2f) ? RED : cInk);
        loadTv.setText(CarData.loadPct >= 0 ? CarData.loadPct + "%" : "--");
        intakeTv.setText(temp(CarData.intakeC));
        sourceTv.setText(CarData.freshSpeedKmh() >= 0 ? "Car" : "GPS");
        rpmDial.setValue(CarData.connected && CarData.rpm >= 0 ? CarData.rpm : Float.NaN);
        if (isShown(7)) updateAntique();
        if (CarData.codes == null) {
            codesTv.setText(CarData.connected ? "Check engine: reading…" : "Check engine: connect the car to read codes");
            codesTv.setTextColor(cMuted);
        } else if (CarData.codes.isEmpty()) {
            codesTv.setText("Check engine: no codes");
            codesTv.setTextColor(night ? Color.parseColor("#7BD99A") : Color.parseColor("#23643A"));
        } else {
            StringBuilder sb = new StringBuilder("Check engine: " + CarData.codes.size() + (CarData.codes.size() == 1 ? " code" : " codes"));
            for (String code : CarData.codes) sb.append("\n").append(code).append(" · ").append(DtcInfo.describe(code));
            codesTv.setText(sb.toString());
            codesTv.setTextColor(cInk);
        }
        showSpeed();
    }

    private String[] btPerms() {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            return new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
        }
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private boolean hasBtPerms() {
        for (String perm : btPerms()) if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    private boolean pendingChoose;

    private void onConnectTap() {
        if (obd.isWanted()) {
            obd.disconnect();
            prefs.edit().putBoolean("obdAuto", false).apply();
            onCarData();
            return;
        }
        if (!hasBtPerms()) {
            pendingChoose = false;
            requestPermissions(btPerms(), 2);
            return;
        }
        if (!obd.bluetoothOn()) {
            Toast.makeText(this, "Turn on Bluetooth first", Toast.LENGTH_LONG).show();
            return;
        }
        String addr = prefs.getString("obdAddr", null);
        if (addr == null) {
            chooseAdapter();
            return;
        }
        prefs.edit().putBoolean("obdAuto", true).apply();
        obd.connect(addr);
        onCarData();
    }

    private void chooseAdapter() {
        if (!hasBtPerms()) {
            pendingChoose = true;
            requestPermissions(btPerms(), 2);
            return;
        }
        if (!obd.bluetoothOn()) {
            Toast.makeText(this, "Turn on Bluetooth first", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "Looking for the car adapter…", Toast.LENGTH_LONG).show();
        obd.scan((devices, labels) -> {
            if (isFinishing()) return;
            if (devices.isEmpty()) {
                Toast.makeText(this, "No adapter found. Is the car on and the adapter plugged in?", Toast.LENGTH_LONG).show();
                return;
            }
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Choose your car adapter")
                    .setItems(labels.toArray(new String[0]), (d, which) -> {
                        String addr = devices.get(which).getAddress();
                        prefs.edit().putString("obdAddr", addr).putBoolean("obdAuto", true).apply();
                        obd.disconnect();
                        obd.connect(addr);
                        onCarData();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    // ---------- Media page ----------

    private Button pill(String label, int bg, int fg, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(fg);
        b.setTag("bold");
        styleText(b, true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(18));
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    private void addWeighted(LinearLayout r, View v, int hDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(hDp), 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        r.addView(v, lp);
    }

    private View buildMediaPage() {
        LinearLayout pageL = new LinearLayout(this);
        pageL.setOrientation(LinearLayout.VERTICAL);
        pageL.setPadding(0, dp(6), 0, dp(6));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.setBackground(cardBg(cCard, 22));
        mediaAppTv = text("", 13, cMuted, true);
        mediaTitleTv = text("Nothing playing", 24, cInk, true);
        mediaTitleTv.setMaxLines(2);
        mediaArtistTv = text("", 16, cMuted, false);
        mediaProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        mediaProgress.setMax(1000);
        mediaProgress.setProgressTintList(ColorStateList.valueOf(cInk));
        mediaProgress.setProgressBackgroundTintList(ColorStateList.valueOf(cTileOff));
        card.addView(mediaAppTv);
        card.addView(mediaTitleTv);
        card.addView(mediaArtistTv);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10));
        mp.setMargins(0, dp(10), 0, dp(6));
        card.addView(mediaProgress, mp);

        LinearLayout controls = row();
        addWeighted(controls, pill("Prev", cTileOff, cInk, v -> media.previous()), 60);
        addWeighted(controls, pill("−15", cTileOff, cInk, v -> media.jump(-15)), 60);
        playBtn = pill("Play", cAccent, night ? Color.parseColor("#0B1730") : Color.WHITE, v -> {
            media.playPause();
            handler.postDelayed(this::onMedia, 300);
        });
        addWeighted(controls, playBtn, 72);
        addWeighted(controls, pill("+15", cTileOff, cInk, v -> media.jump(15)), 60);
        addWeighted(controls, pill("Next", cTileOff, cInk, v -> media.next()), 60);
        card.addView(controls);
        pageL.addView(card);

        mediaHintTv = text("", 13, cMuted, false);
        mediaHintTv.setPadding(dp(8), dp(6), dp(8), dp(2));
        pageL.addView(mediaHintTv);

        LinearLayout apps = row();
        addWeighted(apps, pill("Radio", night ? Color.parseColor("#3A2E12") : Color.parseColor("#FBF1DC"), night ? Color.parseColor("#F2C46B") : Color.parseColor("#8A5A12"), v -> openApp(MediaHelper.RADIO, "radio")), 64);
        addWeighted(apps, pill("YouTube", night ? Color.parseColor("#3A1A1A") : Color.parseColor("#FDECEC"), night ? Color.parseColor("#FF8A8A") : Color.parseColor("#9A3030"), v -> openApp(MediaHelper.YOUTUBE, "youtube")), 64);
        addWeighted(apps, pill("YT Music", night ? Color.parseColor("#3A1A2A") : Color.parseColor("#FBE8F1"), night ? Color.parseColor("#FF8AC0") : Color.parseColor("#9A2F62"), v -> openApp(MediaHelper.YT_MUSIC, "youtube music")), 64);
        LinearLayout apps2 = row();
        addWeighted(apps2, pill("Spotify", night ? Color.parseColor("#163322") : Color.parseColor("#E3F1E7"), night ? Color.parseColor("#7BD99A") : Color.parseColor("#23643A"), v -> openApp(MediaHelper.SPOTIFY, "spotify")), 64);
        addWeighted(apps2, pill("Podcasts", night ? Color.parseColor("#24203F") : Color.parseColor("#ECEAFB"), night ? Color.parseColor("#B9A8FF") : Color.parseColor("#4A3FA0"), v -> openApp(MediaHelper.PODCASTS, "podcasts")), 64);
        addWeighted(apps2, pill("Back to Drive", cTileOff, cInk, v -> showPage(0)), 64);
        pageL.addView(apps);
        pageL.addView(apps2);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(pageL);
        pages.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return sv;
    }

    private void openApp(String[] pkgs, String search) {
        String msg = media.open(pkgs, search);
        if (msg != null) Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onMedia() {
        if (mediaTitleTv == null) return;
        if (!hasNotificationAccess()) {
            mediaTitleTv.setText("Media controls need access");
            mediaArtistTv.setText("Settings › Arrows: turn on CX-30 JV Console");
            mediaAppTv.setText("");
            mediaHintTv.setText("");
            return;
        }
        if (!media.hasSession()) {
            mediaAppTv.setText("");
            mediaTitleTv.setText("Nothing playing");
            mediaArtistTv.setText("Open an app below and start a podcast or song");
            mediaProgress.setProgress(0);
            playBtn.setText("Play");
        } else {
            mediaAppTv.setText("Playing from " + media.appName());
            String tt = media.title();
            mediaTitleTv.setText(tt.isEmpty() ? media.appName() : tt);
            mediaArtistTv.setText(media.artist());
            float pr = media.progress();
            mediaProgress.setProgress(pr < 0 ? 0 : Math.round(pr * 1000));
            playBtn.setText(media.isPlaying() ? "Pause" : "Play");
        }
        mediaHintTv.setText("YouTube keeps playing in the background only with YouTube Premium. The Radio button opens a radio app; the Mazda's own FM radio can't be controlled by other apps.");
    }

    /** Rebuilds the whole screen (used when day/night changes). */
    private void rebuild() {
        if (mapView != null) {
            try {
                mapView.onPause();
                mapView.onDetach();
            } catch (Exception ignored) {
            }
            mapView = null;
        }
        if (clusterMap != null) {
            try {
                clusterMap.onPause();
                clusterMap.onDetach();
            } catch (Exception ignored) {
            }
            clusterMap = null;
        }
        NavListenerService.NavInfo keep = lastInfo;
        String keyKeep = maneuverKey;
        float sKeep = startDist, lKeep = lastDist;
        boolean fKeep = chimedFar, nKeep = chimedNear;
        int dirKeep = turnDir;
        loadPalette();
        buildUi();
        applyOrientation(getResources().getConfiguration().orientation);
        applyHud();
        maneuverKey = keyKeep;
        startDist = sKeep;
        lastDist = lKeep;
        chimedFar = fKeep;
        chimedNear = nKeep;
        turnDir = dirKeep;
        updateLimitUi();
        if (keep != null) showNav(keep);
        updateLaneBar();
        if (mapView != null) mapView.onResume();
        if (clusterMap != null) clusterMap.onResume();
        updateRoad();
    }


    // ---------- Cluster, Antique, Weather, Compass, Alerts pages ----------

    private SideDialView clSpeed, clRpm;
    private MapView clusterMap;
    private Marker clusterMarker;
    private TextView clDistTv, clStreetTv, clInfoTv;
    private ImageView clArrowIv;
    private AntiqueView antique;
    private double tripMeters;
    private Location tripPrev;

    private Marker addCarMarker(MapView mv) {
        Marker m = new Marker(mv);
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
        m.setInfoWindow(null);
        m.setIcon(new BitmapDrawable(getResources(), carIcon(0)));
        m.setPosition(new GeoPoint(Double.isNaN(lastLat) ? 40.7128 : lastLat, Double.isNaN(lastLon) ? -74.006 : lastLon));
        mv.getOverlays().add(m);
        return m;
    }

    private View buildClusterPage() {
        LinearLayout rowL = new LinearLayout(this);
        rowL.setOrientation(LinearLayout.HORIZONTAL);
        clSpeed = new SideDialView(this, true);
        clSpeed.setScale(mph ? 120 : 200, mph ? 20 : 40, mph ? 5 : 10, -1, 1);
        clSpeed.setNight(night);
        clSpeed.setFont(fontBold);
        clRpm = new SideDialView(this, false);
        clRpm.setScale(8000, 1000, 250, 6500, 1000);
        clRpm.setNight(night);
        clRpm.setFont(fontBold);
        FrameLayout mid = new FrameLayout(this);
        try {
            clusterMap = new MapView(this);
            clusterMap.setDestroyMode(false);
            clusterMap.setMultiTouchControls(true);
            clusterMap.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
            clusterMap.getController().setZoom((double) prefs.getFloat("mapZoom", 17f));
            clusterMap.getController().setCenter(new GeoPoint(Double.isNaN(lastLat) ? 40.7128 : lastLat, Double.isNaN(lastLon) ? -74.006 : lastLon));
            clusterMarker = addCarMarker(clusterMap);
            mid.addView(clusterMap, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        } catch (Exception e) {
            clusterMap = null;
        }
        LinearLayout sgn = greenSign(false);
        clArrowIv = new ImageView(this);
        clArrowIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sgn.addView(clArrowIv, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, 0, 0);
        clDistTv = text("", 24, Color.WHITE, true);
        clStreetTv = text("", 14, Color.WHITE, false);
        clStreetTv.setMaxLines(1);
        tx.addView(clDistTv);
        tx.addView(clStreetTv);
        sgn.addView(tx, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        slp.setMargins(dp(8), dp(8), dp(8), 0);
        mid.addView(sgn, slp);
        clInfoTv = text("", 14, cInk, true);
        clInfoTv.setGravity(Gravity.CENTER);
        clInfoTv.setPadding(dp(10), dp(8), dp(10), dp(8));
        clInfoTv.setBackground(cardBg(cCard, 14));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        ilp.setMargins(dp(8), 0, dp(8), dp(8));
        mid.addView(clInfoTv, ilp);
        rowL.addView(clSpeed, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.5f);
        mlp.setMargins(dp(6), 0, dp(6), 0);
        rowL.addView(mid, mlp);
        rowL.addView(clRpm, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        pages.addView(rowL, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        applyMapType();
        return rowL;
    }

    private void updateCluster(float shownSpeed, boolean hasSpeed) {
        if (clSpeed == null) return;
        clSpeed.setValue(hasSpeed ? shownSpeed : Float.NaN, hasSpeed ? String.valueOf(Math.round(shownSpeed)) : "--", mph ? "MPH" : "KM/H");
        boolean rpmOk = CarData.connected && CarData.rpm >= 0;
        clRpm.setValue(rpmOk ? CarData.rpm : Float.NaN, rpmOk ? String.format(Locale.US, "%.1f", CarData.rpm / 1000f) : "--", "x1000 RPM");
        fillSign(clDistTv, clStreetTv, clArrowIv);
        String info = "Engine " + temp(CarData.coolantC) + "  ·  Fuel " + (CarData.fuelPct >= 0 ? CarData.fuelPct + "%" : "--")
                + "  ·  " + (CarData.volts > 0 ? String.format(Locale.US, "%.1f V", CarData.volts) : "-- V");
        if (!CarData.connected) info = "GPS only · connect the car for engine data";
        clInfoTv.setText(info);
    }

    private View buildAntiquePage() {
        antique = new AntiqueView(this);
        antique.setUnits(mph);
        pages.addView(antique, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return antique;
    }

    private void updateAntique() {
        if (antique == null) return;
        int car = CarData.freshSpeedKmh();
        float kmh = car >= 0 ? car : (lastFix > 0 && System.currentTimeMillis() - lastFix < 5000 ? gpsKmh : Float.NaN);
        float shown = Float.isNaN(kmh) ? Float.NaN : (mph ? kmh / 1.60934f : kmh);
        float tempFrac = CarData.coolantC == Integer.MIN_VALUE ? -1 : Math.max(0, Math.min(1, (CarData.coolantC - 40) / 80f));
        int lim = limitInUnits();
        antique.setValues(shown, CarData.fuelPct, tempFrac, mph ? tripMeters / 1609.34 : tripMeters / 1000.0,
                prefs.getString("oilText", "--"),
                CarData.volts > 0 ? String.format(Locale.US, "%.1f", CarData.volts) : "--",
                lim > 0 ? (mph ? Math.round(lim / 5f) * 5 : lim) + (mph ? " mph" : " km/h") : "--");
    }

    // ----- Weather -----
    private final WeatherFetcher weather = new WeatherFetcher();
    private WeatherFetcher.Icon wxIcon;
    private TextView wxTemp, wxCond, wxFeels, wxWind, wxHum, wxVis, wxRise, wxSet, wxWarnT, wxWarnS, wxNote;
    private LinearLayout wxWarn, wxHours;

    private TextView wxTile(LinearLayout r, String label) {
        return tileValue(r, label);
    }

    private View buildWeatherPage() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(6), 0, dp(6));
        LinearLayout now = row();
        now.setPadding(dp(16), dp(14), dp(16), dp(14));
        now.setBackground(cardBg(cCard, 22));
        wxIcon = new WeatherFetcher.Icon(this);
        now.addView(wxIcon, new LinearLayout.LayoutParams(dp(110), dp(110)));
        LinearLayout tcol = new LinearLayout(this);
        tcol.setOrientation(LinearLayout.VERTICAL);
        tcol.setPadding(dp(16), 0, 0, 0);
        wxTemp = text("--°", 64, cInk, true);
        wxCond = text("Waiting for location…", 20, cInk, true);
        tcol.addView(wxTemp);
        tcol.addView(wxCond);
        now.addView(tcol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.setMargins(dp(4), dp(4), dp(4), dp(4));
        col.addView(now, nlp);
        LinearLayout ra = row(), rb = row();
        wxFeels = wxTile(ra, "Feels like");
        wxWind = wxTile(ra, "Wind");
        wxHum = wxTile(ra, "Humidity");
        wxVis = wxTile(rb, "Visibility");
        wxRise = wxTile(rb, "Sunrise");
        wxSet = wxTile(rb, "Sunset");
        col.addView(ra);
        col.addView(rb);
        wxWarn = new LinearLayout(this);
        wxWarn.setOrientation(LinearLayout.VERTICAL);
        wxWarn.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable wb = new GradientDrawable();
        wb.setColor(night ? Color.parseColor("#3A2E12") : Color.parseColor("#FBF1DC"));
        wb.setStroke(dp(2), Color.parseColor("#E0B354"));
        wb.setCornerRadius(dp(20));
        wxWarn.setBackground(wb);
        wxWarnT = text("", 20, night ? Color.parseColor("#F2C46B") : Color.parseColor("#6B430C"), true);
        wxWarnS = text("", 15, night ? Color.parseColor("#E8D3A6") : Color.parseColor("#8A5A12"), false);
        wxWarn.addView(wxWarnT);
        wxWarn.addView(wxWarnS);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wlp.setMargins(dp(4), dp(8), dp(4), dp(4));
        col.addView(wxWarn, wlp);
        wxWarn.setVisibility(View.GONE);
        col.addView(sectionLabel("Next hours"));
        wxHours = row();
        col.addView(wxHours);
        wxNote = text("", 12, cMuted, false);
        wxNote.setPadding(dp(8), dp(8), dp(8), 0);
        col.addView(wxNote);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(col);
        pages.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return sv;
    }

    private void updateWeatherUi() {
        if (wxTemp == null) return;
        WeatherFetcher.Data d = weather.last;
        if (d == null || !d.ok) {
            wxCond.setText(Double.isNaN(lastLat) ? "Needs your location (GPS)" : "Loading weather…");
            return;
        }
        wxIcon.set(d.code, d.day);
        wxTemp.setText(d.temp + "°");
        wxCond.setText(WeatherFetcher.describe(d.code));
        wxFeels.setText(d.feels + "°");
        wxWind.setText(Math.round(d.wind) + (mph ? " mph " : " km/h ") + WeatherFetcher.compassWord(d.windDir));
        wxHum.setText(d.humidity + "%");
        wxVis.setText(d.visibilityMi > 0 ? String.format(Locale.US, "%.0f %s", d.visibilityMi, mph ? "mi" : "km") : "--");
        wxRise.setText(d.sunrise);
        wxSet.setText(d.sunset);
        wxWarn.setVisibility(d.warning.isEmpty() ? View.GONE : View.VISIBLE);
        wxWarnT.setText(d.warning);
        wxWarnS.setText(d.warningSub);
        wxHours.removeAllViews();
        for (WeatherFetcher.Hour h : d.hours) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dp(4), dp(10), dp(4), dp(10));
            cell.setBackground(cardBg(cCard, 16));
            TextView t1 = text(h.label, 13, cMuted, false);
            t1.setGravity(Gravity.CENTER);
            WeatherFetcher.Icon ic = new WeatherFetcher.Icon(this);
            ic.set(h.code, h.day);
            TextView t2 = text(h.temp + "°", 20, cInk, true);
            t2.setGravity(Gravity.CENTER);
            TextView t3 = text(h.rain + "% rain", 12, night ? Color.parseColor("#8FB8F2") : Color.parseColor("#1F5FB0"), true);
            t3.setGravity(Gravity.CENTER);
            cell.addView(t1);
            cell.addView(ic, new LinearLayout.LayoutParams(dp(40), dp(40)));
            cell.addView(t2);
            cell.addView(t3);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.setMargins(dp(3), dp(3), dp(3), dp(3));
            wxHours.addView(cell, clp);
        }
        wxNote.setText("Updated " + android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(d.time)) + " · weather from Open-Meteo.com");
    }

    // ----- Compass -----
    private CompassView compass;
    private CompassView.TiltCar tiltSide, tiltRear;
    private TextView altTv, altSubTv, gradeTv, pitchTv, rollTv, posTv, accTv;
    private LinearLayout compassWrap;
    private double altPrevM = Double.NaN, altPrevDist, altMileM = Double.NaN, altMileDist;
    private float gradePct = Float.NaN;
    private android.hardware.SensorManager sensors;
    private final float[] grav = new float[3];
    private float pitchDeg = Float.NaN, rollDeg = Float.NaN;
    private long lastTiltUi;
    private final android.hardware.SensorEventListener tiltListener = new android.hardware.SensorEventListener() {
        @Override
        public void onSensorChanged(android.hardware.SensorEvent e) {
            if (grav[0] == 0 && grav[1] == 0 && grav[2] == 0) System.arraycopy(e.values, 0, grav, 0, 3);
            else for (int i = 0; i < 3; i++) grav[i] = grav[i] * 0.94f + e.values[i] * 0.06f;
            float[] g = screenGravity();
            float n = (float) Math.sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]);
            if (n < 5) return;
            // First reading after install: treat the mount position as level.
            if (!prefs.getBoolean("levelSet", false) && System.currentTimeMillis() - tiltStart > 3000) saveLevel(false);
            if (!prefs.getBoolean("levelSet", false)) return;
            float g0x = prefs.getFloat("g0x", 0f), g0y = prefs.getFloat("g0y", 9.8f), g0z = prefs.getFloat("g0z", 0f);
            float n0 = (float) Math.sqrt(g0x * g0x + g0y * g0y + g0z * g0z);
            // Pitch: turn around the screen's left-right axis (works for any mount angle).
            float p = (float) Math.toDegrees(Math.atan2(g[2], g[1]) - Math.atan2(g0z, g0y));
            if (p > 180) p -= 360;
            if (p < -180) p += 360;
            // Roll: how much "up" moved sideways; positive = right side lower.
            float r = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, g0x / n0))) - Math.asin(Math.max(-1, Math.min(1, g[0] / n))));
            pitchDeg = Math.max(-45, Math.min(45, p));
            rollDeg = Math.max(-45, Math.min(45, r));
            long now = System.currentTimeMillis();
            if (now - lastTiltUi > 250 && isShown(9)) {
                lastTiltUi = now;
                updateTiltUi();
            }
        }

        @Override
        public void onAccuracyChanged(android.hardware.Sensor s, int a) {
        }
    };

    private View buildCompassPage() {
        compassWrap = new LinearLayout(this);
        compass = new CompassView(this);
        compassWrap.addView(compass);
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout r1 = row();
        altTv = tileValue(r1, "Altitude");
        gradeTv = tileValue(r1, "Grade");
        info.addView(r1);
        altSubTv = text("", 14, cMuted, false);
        altSubTv.setPadding(dp(10), 0, dp(10), dp(4));
        info.addView(altSubTv);
        LinearLayout tilt = new LinearLayout(this);
        tilt.setOrientation(LinearLayout.VERTICAL);
        tilt.setPadding(dp(14), dp(10), dp(14), dp(10));
        tilt.setBackground(cardBg(cCard, 18));
        tilt.addView(text("Tilt of the car", 13, cMuted, false));
        LinearLayout cars = row();
        LinearLayout c1 = new LinearLayout(this), c2 = new LinearLayout(this);
        c1.setOrientation(LinearLayout.VERTICAL);
        c2.setOrientation(LinearLayout.VERTICAL);
        c1.setGravity(Gravity.CENTER_HORIZONTAL);
        c2.setGravity(Gravity.CENTER_HORIZONTAL);
        tiltSide = new CompassView.TiltCar(this, true);
        tiltRear = new CompassView.TiltCar(this, false);
        c1.addView(tiltSide, new LinearLayout.LayoutParams(dp(170), dp(90)));
        c2.addView(tiltRear, new LinearLayout.LayoutParams(dp(130), dp(90)));
        pitchTv = text("--", 16, cInk, true);
        rollTv = text("--", 16, cInk, true);
        c1.addView(pitchTv);
        c2.addView(rollTv);
        cars.addView(c1, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cars.addView(c2, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tilt.addView(cars);
        Button level = button("Set level (park on flat ground first)", v -> saveLevel(true));
        level.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)));
        tilt.addView(level);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(dp(4), dp(4), dp(4), dp(4));
        info.addView(tilt, tlp);
        LinearLayout r3 = row();
        posTv = tileValue(r3, "Position");
        accTv = tileValue(r3, "GPS accuracy");
        posTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        info.addView(r3);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(info);
        compassWrap.addView(sv);
        layoutCompass();
        pages.addView(compassWrap, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return compassWrap;
    }

    private void layoutCompass() {
        if (compassWrap == null) return;
        boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        compassWrap.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        View a = compassWrap.getChildAt(0), b = compassWrap.getChildAt(1);
        if (land) {
            a.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
            b.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        } else {
            a.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            b.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.1f));
        }
    }

    private long tiltStart = System.currentTimeMillis();

    /** Gravity in screen directions: x to the right, y up the screen, z toward the driver. */
    private float[] screenGravity() {
        float x = grav[0], y = grav[1], z = grav[2], sx, sy;
        @SuppressWarnings("deprecation")
        int rot = getWindowManager().getDefaultDisplay().getRotation();
        switch (rot) {
            case android.view.Surface.ROTATION_90: sx = -y; sy = x; break;
            case android.view.Surface.ROTATION_180: sx = -x; sy = -y; break;
            case android.view.Surface.ROTATION_270: sx = y; sy = -x; break;
            default: sx = x; sy = y; break;
        }
        return new float[]{sx, sy, z};
    }

    private void saveLevel(boolean announce) {
        float[] g = screenGravity();
        prefs.edit().putFloat("g0x", g[0]).putFloat("g0y", g[1]).putFloat("g0z", g[2]).putBoolean("levelSet", true).apply();
        pitchDeg = 0;
        rollDeg = 0;
        updateTiltUi();
        if (announce) Toast.makeText(this, "Level saved for this mount position", Toast.LENGTH_SHORT).show();
    }

    private void updateTiltUi() {
        if (tiltSide == null) return;
        tiltSide.set(pitchDeg, cAccent, cInk);
        tiltRear.set(rollDeg, cAccent, cInk);
        pitchTv.setText(Float.isNaN(pitchDeg) ? "--" : (Math.abs(pitchDeg) < 1 ? "Level" : (pitchDeg > 0 ? "Nose up " : "Nose down ") + Math.round(Math.abs(pitchDeg)) + "°"));
        rollTv.setText(Float.isNaN(rollDeg) ? "--" : (Math.abs(rollDeg) < 1 ? "Level" : (rollDeg > 0 ? "Leaning right " : "Leaning left ") + Math.round(Math.abs(rollDeg)) + "°"));
    }

    private void updateCompass(Location l) {
        if (compass == null) return;
        compass.setHeading(l.hasBearing() && l.getSpeed() > 2 ? l.getBearing() : (lastBearing != 0 ? lastBearing : Float.NaN), night, cAccent);
        if (l.hasAltitude()) {
            double alt = l.getAltitude();
            if (Double.isNaN(altPrevM) || tripMeters - altPrevDist > 150) {
                if (!Double.isNaN(altPrevM) && tripMeters - altPrevDist > 0) gradePct = (float) ((alt - altPrevM) / (tripMeters - altPrevDist) * 100);
                altPrevM = alt;
                altPrevDist = tripMeters;
            }
            if (Double.isNaN(altMileM)) {
                altMileM = alt;
                altMileDist = tripMeters;
            }
            double climb = alt - altMileM;
            if (tripMeters - altMileDist > 1609) {
                altMileM = alt;
                altMileDist = tripMeters;
            }
            altTv.setText(mph ? Math.round(alt * 3.28084) + " ft" : Math.round(alt) + " m");
            altSubTv.setText((climb > 3 ? "Climbing " : climb < -3 ? "Descending " : "Flat ") + (mph ? Math.round(Math.abs(climb) * 3.28084) + " ft" : Math.round(Math.abs(climb)) + " m") + " in the last mile · GPS altitude is approximate");
        } else {
            altTv.setText("--");
        }
        gradeTv.setText(Float.isNaN(gradePct) ? "--" : (gradePct >= 0 ? "+" : "") + Math.round(gradePct) + "%");
        posTv.setText(String.format(Locale.US, "%.4f, %.4f", l.getLatitude(), l.getLongitude()));
        accTv.setText(l.hasAccuracy() ? "± " + (mph ? Math.round(l.getAccuracy() * 3.28084) + " ft" : Math.round(l.getAccuracy()) + " m") : "--");
    }

    // ----- Alerts -----
    private final AlertsFetcher alerts = new AlertsFetcher();
    private LinearLayout alertBig, alertList;
    private TextView alertTitle, alertSub, alertDist;
    private final java.util.HashSet<Long> alertedIds = new java.util.HashSet<>();
    private static final String[] ALERT_KEYS = {"alSpeed", "alRed", "alSchool", "alRail"};

    private boolean[] alertEnabled() {
        boolean[] e = new boolean[4];
        for (int i = 0; i < 4; i++) e[i] = prefs.getBoolean(ALERT_KEYS[i], true);
        return e;
    }

    private String distText(float m) {
        if (mph) {
            float ft = m * 3.28084f;
            return ft < 1000 ? Math.round(ft / 50f) * 50 + " ft" : String.format(Locale.US, "%.1f mi", m / 1609.34f);
        }
        return m < 1000 ? Math.round(m / 10f) * 10 + " m" : String.format(Locale.US, "%.1f km", m / 1000f);
    }

    private View buildAlertsPage() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(6), 0, dp(6));
        alertBig = row();
        alertBig.setPadding(dp(18), dp(16), dp(18), dp(16));
        alertTitle = text("No alerts ahead", 26, cInk, true);
        alertSub = text("", 16, cMuted, false);
        LinearLayout tcol = new LinearLayout(this);
        tcol.setOrientation(LinearLayout.VERTICAL);
        tcol.addView(alertTitle);
        tcol.addView(alertSub);
        alertBig.addView(tcol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        alertDist = text("", 36, cInk, true);
        alertBig.addView(alertDist);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(4), dp(4), dp(4), dp(8));
        col.addView(alertBig, blp);
        col.addView(sectionLabel("Coming up on your road"));
        alertList = new LinearLayout(this);
        alertList.setOrientation(LinearLayout.VERTICAL);
        alertList.setPadding(dp(14), dp(6), dp(14), dp(6));
        alertList.setBackground(cardBg(cCard, 18));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.setMargins(dp(4), 0, dp(4), dp(8));
        col.addView(alertList, llp);
        col.addView(sectionLabel("Warn me about"));
        LinearLayout toggles = new LinearLayout(this);
        toggles.setOrientation(LinearLayout.VERTICAL);
        toggles.setPadding(dp(14), dp(4), dp(14), dp(4));
        toggles.setBackground(cardBg(cCard, 18));
        String[] names = {"Speed cameras", "Red-light cameras", "Schools (school zones)", "Railroad crossings"};
        for (int i = 0; i < 4; i++) {
            final String key = ALERT_KEYS[i];
            android.widget.Switch sw = new android.widget.Switch(this);
            sw.setText(names[i]);
            sw.setTextColor(cInk);
            sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            sw.setChecked(prefs.getBoolean(key, true));
            sw.setMinHeight(dp(52));
            sw.setOnCheckedChangeListener((b, on) -> {
                prefs.edit().putBoolean(key, on).apply();
                updateAlertsUi();
            });
            toggles.addView(sw);
        }
        col.addView(toggles, llp);
        TextView note = text("Locations come from free OpenStreetMap data, which can be incomplete. A beep (and voice, if on) plays once about 500 ft before each alert. Your speed alarm still works as set in Settings.", 12, cMuted, false);
        note.setPadding(dp(8), 0, dp(8), 0);
        col.addView(note);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(col);
        pages.addView(sv, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return sv;
    }

    private void updateAlertsUi() {
        if (alertList == null) return;
        if (Double.isNaN(lastLat)) {
            alertTitle.setText("Needs your location (GPS)");
            alertSub.setText("");
            alertDist.setText("");
            alertBig.setBackground(cardBg(cCard, 22));
            return;
        }
        float hd = lastBearing != 0 ? lastBearing : Float.NaN;
        java.util.List<AlertsFetcher.Item> list = alerts.ahead(lastLat, lastLon, hd, alertEnabled());
        alertList.removeAllViews();
        if (list.isEmpty()) {
            TextView none = text("Nothing found on your road right now", 16, cMuted, false);
            none.setPadding(0, dp(10), 0, dp(10));
            alertList.addView(none);
        }
        for (AlertsFetcher.Item it : list) {
            LinearLayout r = row();
            r.setPadding(0, dp(10), 0, dp(10));
            LinearLayout tc = new LinearLayout(this);
            tc.setOrientation(LinearLayout.VERTICAL);
            tc.addView(text(AlertsFetcher.title(it.type), 18, cInk, true));
            tc.addView(text((it.name.isEmpty() ? "" : it.name + " · ") + it.detail, 14, cMuted, false));
            r.addView(tc, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(text(distText(it.dist), 20, cInk, true));
            alertList.addView(r);
        }
        AlertsFetcher.Item near = list.isEmpty() ? null : list.get(0);
        if (near != null && near.dist < 800) {
            boolean urgent = near.type == AlertsFetcher.SPEED_CAM || near.type == AlertsFetcher.RED_LIGHT;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(22));
            g.setColor(urgent ? (night ? Color.parseColor("#3A1A1A") : Color.parseColor("#FDECEC")) : (night ? Color.parseColor("#3A2E12") : Color.parseColor("#FBF1DC")));
            g.setStroke(dp(3), urgent ? Color.parseColor("#C93A3A") : Color.parseColor("#E0B354"));
            alertBig.setBackground(g);
            alertTitle.setText(AlertsFetcher.title(near.type));
            alertSub.setText((near.name.isEmpty() ? "" : near.name + " · ") + near.detail);
            alertDist.setText(distText(near.dist));
            if (near.dist < 160 && !alertedIds.contains(near.id)) {
                alertedIds.add(near.id);
                beep(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 400);
                say(AlertsFetcher.title(near.type) + " ahead");
            }
        } else {
            alertBig.setBackground(cardBg(cCard, 22));
            alertTitle.setText("No alerts close by");
            alertSub.setText(alerts.items.isEmpty() ? "Looking for cameras and crossings near you…" : list.size() + " further ahead");
            alertDist.setText("");
        }
    }

    /** Extra work on each GPS fix: trip meter, cluster map, weather, compass and alerts. */
    private void onExtraLocation(Location l) {
        if (tripPrev != null) {
            float d = tripPrev.distanceTo(l);
            if (d < 300 && l.getSpeed() > 1) tripMeters += d;
        }
        tripPrev = l;
        if (clusterMap != null && clusterMarker != null) {
            GeoPoint gp = new GeoPoint(l.getLatitude(), l.getLongitude());
            clusterMarker.setPosition(gp);
            if (headingUp) {
                clusterMap.setMapOrientation(-lastBearing);
                clusterMarker.setIcon(new BitmapDrawable(getResources(), carIcon(0)));
            } else {
                clusterMap.setMapOrientation(0);
                clusterMarker.setIcon(new BitmapDrawable(getResources(), carIcon(lastBearing)));
            }
            clusterMap.getController().setCenter(gp);
            clusterMap.invalidate();
        }
        weather.maybeFetch(l.getLatitude(), l.getLongitude(), mph, d -> updateWeatherUi());
        alerts.maybeFetch(l.getLatitude(), l.getLongitude(), items -> updateAlertsUi());
        updateCompass(l);
        updateAlertsUi();
        if (isShown(7)) updateAntique();
    }

    // ---------- Road (street view style) and Map pages ----------

    private LinearLayout greenSign(boolean big) {
        LinearLayout sgn = row();
        sgn.setPadding(dp(14), dp(10), dp(16), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(cSign);
        g.setStroke(dp(3), Color.WHITE);
        g.setCornerRadius(dp(16));
        sgn.setBackground(g);
        return sgn;
    }

    private LinearLayout speedBadge(boolean forMap) {
        LinearLayout b = row();
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setBackground(cardBg(cCard, 16));
        TextView sp = text("--", 30, cInk, true);
        TextView un = text(mph ? " mph" : " km/h", 13, cMuted, false);
        TextView lim = text("", 18, Color.BLACK, true);
        lim.setPadding(dp(8), dp(2), dp(8), dp(2));
        GradientDrawable lg = new GradientDrawable();
        lg.setColor(Color.WHITE);
        lg.setStroke(dp(3), Color.BLACK);
        lg.setCornerRadius(dp(8));
        lim.setBackground(lg);
        b.addView(sp);
        b.addView(un);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.setMargins(dp(10), 0, 0, 0);
        b.addView(lim, llp);
        if (forMap) {
            mapSpeedTv = sp;
        } else {
            roadSpeedTv = sp;
            roadLimitTv = lim;
        }
        lim.setTag("limit");
        if (forMap) mapLimitTv = lim;
        return b;
    }

    private TextView mapLimitTv;
    private View mapSignView;

    private View buildRoadPage() {
        FrameLayout f = new FrameLayout(this);
        roadView = new RoadView(this);
        f.addView(roadView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout sgn = greenSign(true);
        roadArrowIv = new ImageView(this);
        roadArrowIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sgn.setPadding(dp(12), dp(6), dp(14), dp(6));
        sgn.addView(roadArrowIv, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, 0, 0);
        roadDistTv = text("", 26, Color.WHITE, true);
        roadDistTv.setSingleLine(true);
        roadDistTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        roadStreetTv = text("", 15, Color.WHITE, false);
        roadStreetTv.setMaxLines(1);
        roadStreetTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(roadDistTv);
        tx.addView(roadStreetTv);
        sgn.addView(tx, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        slp.setMargins(dp(10), dp(10), dp(10), 0);
        f.addView(sgn, slp);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        blp.setMargins(dp(10), 0, 0, dp(10));
        f.addView(speedBadge(false), blp);
        pages.addView(f, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return f;
    }

    private View buildMapPage() {
        mapSplit = new LinearLayout(this);
        roadMini = new RoadView(this);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        rlp.setMargins(0, 0, dp(8), 0);
        mapSplit.addView(roadMini, rlp);

        FrameLayout mf = new FrameLayout(this);
        try {
            mapView = new MapView(this);
            mapView.setDestroyMode(false);
            applyMapType();
            mapView.setMultiTouchControls(true);
            mapView.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
            mapView.getController().setZoom((double) prefs.getFloat("mapZoom", 17f));
            mapView.getController().setCenter(new GeoPoint(Double.isNaN(lastLat) ? 40.7128 : lastLat, Double.isNaN(lastLon) ? -74.006 : lastLon));

            trailLine = new Polyline(mapView);
            trailLine.getOutlinePaint().setColor(Color.parseColor("#F5C400"));   // yellow: where you have already driven
            trailLine.getOutlinePaint().setStrokeWidth(dp(7));
            trailLine.getOutlinePaint().setStrokeCap(Paint.Cap.ROUND);
            trailLine.getOutlinePaint().setStrokeJoin(Paint.Join.ROUND);
            trailLine.setPoints(new java.util.ArrayList<>(trail));
            trailLine.setInfoWindow(null);
            routeEdge = new Polyline(mapView);
            routeEdge.getOutlinePaint().setColor(night ? Color.parseColor("#0B2A5C") : Color.WHITE);
            routeEdge.getOutlinePaint().setStrokeWidth(dp(11));
            routeEdge.getOutlinePaint().setStrokeCap(Paint.Cap.ROUND);
            routeEdge.getOutlinePaint().setStrokeJoin(Paint.Join.ROUND);
            routeEdge.setInfoWindow(null);
            routeLine = new Polyline(mapView);
            routeLine.getOutlinePaint().setColor(Color.parseColor("#1A73E8"));   // blue: where you have to go
            routeLine.getOutlinePaint().setStrokeWidth(dp(7));
            routeLine.getOutlinePaint().setStrokeCap(Paint.Cap.ROUND);
            routeLine.getOutlinePaint().setStrokeJoin(Paint.Join.ROUND);
            routeLine.setInfoWindow(null);
            mapView.getOverlays().add(routeEdge);
            mapView.getOverlays().add(routeLine);
            mapView.getOverlays().add(trailLine);
            destMarker = new Marker(mapView);
            destMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            destMarker.setInfoWindow(null);
            destMarker.setIcon(new BitmapDrawable(getResources(), pinIcon()));
            destMarker.setEnabled(false);
            mapView.getOverlays().add(destMarker);
            showRoute();
            carMarker = new Marker(mapView);
            carMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            carMarker.setInfoWindow(null);
            carMarker.setIcon(new BitmapDrawable(getResources(), carIcon(0)));
            carMarker.setPosition(new GeoPoint(Double.isNaN(lastLat) ? 40.7128 : lastLat, Double.isNaN(lastLon) ? -74.006 : lastLon));
            mapView.getOverlays().add(carMarker);
            mf.addView(mapView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        } catch (Exception e) {
            mapView = null;
            TextView err = text("Map couldn't start on this device", 16, cMuted, false);
            err.setGravity(Gravity.CENTER);
            mf.addView(err, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        LinearLayout sgn = greenSign(false);
        mapArrowIv = new ImageView(this);
        mapArrowIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sgn.addView(mapArrowIv, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, 0, 0);
        mapDistTv = text("", 26, Color.WHITE, true);
        mapStreetTv = text("", 15, Color.WHITE, false);
        mapStreetTv.setMaxLines(1);
        tx.addView(mapDistTv);
        tx.addView(mapStreetTv);
        sgn.addView(tx, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        slp.setMargins(dp(10), dp(10), dp(10), 0);
        mf.addView(sgn, slp);
        mapSignView = sgn;
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        blp.setMargins(dp(10), 0, 0, dp(10));
        mf.addView(speedBadge(true), blp);
        // Zoom and view controls on the right side of the map
        LinearLayout ctl = new LinearLayout(this);
        ctl.setOrientation(LinearLayout.VERTICAL);
        ctl.addView(mapButton("+", v -> zoomMap(1)));
        ctl.addView(mapButton("−", v -> zoomMap(-1)));
        viewBtn = mapButton(headingUp ? "Heading\nup" : "North\nup", v -> {
            headingUp = !headingUp;
            prefs.edit().putBoolean("headingUp", headingUp).apply();
            viewBtn.setText(headingUp ? "Heading\nup" : "North\nup");
            applyMapView();
        });
        viewBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        ctl.addView(viewBtn);
        typeBtn = mapButton(shortStyle(), v -> pickMapStyle());
        typeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        ctl.addView(typeBtn);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL);
        clp.setMargins(0, dp(70), dp(10), 0);
        mf.addView(ctl, clp);
        routeBtn = mapButton(prefs.contains("destLat") ? "Route \u2713" : "Route", v -> routeDialog());
        routeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        FrameLayout.LayoutParams rbl = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(48), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        rbl.setMargins(0, 0, 0, dp(26));
        mf.addView(routeBtn, rbl);

        TextView credit = text("© OpenStreetMap contributors · USGS", 11, Color.parseColor("#444444"), false);
        credit.setBackgroundColor(Color.parseColor("#CCFFFFFF"));
        credit.setPadding(dp(4), dp(1), dp(4), dp(1));
        mf.addView(credit, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END));
        mapSplit.addView(mf, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        pages.addView(mapSplit, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return mapSplit;
    }

    private boolean headingUp;
    private Button viewBtn, typeBtn;
    private int mapType;
    private static final String[] MAP_TYPES = {"Standard", "Clean", "Mono", "Vintage", "High contrast",
            "Dark", "Night blue", "Humanitarian", "Terrain", "Satellite (US)", "US Topo"};

    private static ITileSource tileSource(int type) {
        switch (type) {
            case 7:
                return new XYTileSource("OSM-HOT", 1, 19, 256, ".png",
                        new String[]{"https://a.tile.openstreetmap.fr/hot/", "https://b.tile.openstreetmap.fr/hot/", "https://c.tile.openstreetmap.fr/hot/"},
                        "© OpenStreetMap contributors, tiles OSM France");
            case 8:
                return TileSourceFactory.OpenTopo;
            case 9:
                return TileSourceFactory.USGS_SAT;
            case 10:
                return TileSourceFactory.USGS_TOPO;
            default:
                return TileSourceFactory.MAPNIK;   // the free OpenStreetMap map, restyled below
        }
    }

    private static android.graphics.ColorMatrix darkMatrix(float r, float g, float b) {
        android.graphics.ColorMatrix cm = new android.graphics.ColorMatrix(new float[]{
                -0.85f * r, 0, 0, 0, 230 * r, 0, -0.85f * g, 0, 0, 230 * g, 0, 0, -0.80f * b, 0, 235 * b, 0, 0, 0, 1, 0});
        android.graphics.ColorMatrix sat = new android.graphics.ColorMatrix();
        sat.setSaturation(0.35f);
        cm.postConcat(sat);
        return cm;
    }

    /** Color treatment for each style (null = the map's own colors). */
    private android.graphics.ColorMatrix styleMatrix(int type) {
        boolean dimAtNight = night && type != 5 && type != 6 && type != 9 && type != 10;
        if (type == 5 || dimAtNight) return darkMatrix(1f, 1f, 1f);
        android.graphics.ColorMatrix cm = new android.graphics.ColorMatrix();
        switch (type) {
            case 1: { // Clean
                cm.setSaturation(0.55f);
                cm.postConcat(new android.graphics.ColorMatrix(new float[]{
                        0.92f, 0, 0, 0, 18, 0, 0.92f, 0, 0, 18, 0, 0, 0.92f, 0, 20, 0, 0, 0, 1, 0}));
                return cm;
            }
            case 2: { // Mono
                cm.setSaturation(0f);
                cm.postConcat(new android.graphics.ColorMatrix(new float[]{
                        1.05f, 0, 0, 0, 6, 0, 1.05f, 0, 0, 6, 0, 0, 1.05f, 0, 6, 0, 0, 0, 1, 0}));
                return cm;
            }
            case 3: // Vintage sepia
                return new android.graphics.ColorMatrix(new float[]{
                        0.393f, 0.769f, 0.189f, 0, 0, 0.349f, 0.686f, 0.168f, 0, 0, 0.272f, 0.534f, 0.131f, 0, 0, 0, 0, 0, 1, 0});
            case 4: { // High contrast
                cm.setSaturation(1.35f);
                cm.postConcat(new android.graphics.ColorMatrix(new float[]{
                        1.3f, 0, 0, 0, -40, 0, 1.3f, 0, 0, -40, 0, 0, 1.3f, 0, -40, 0, 0, 0, 1, 0}));
                return cm;
            }
            case 6: // Night blue
                return darkMatrix(0.55f, 0.72f, 1.0f);
            default:
                return null;
        }
    }

    private void pickMapStyle() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Map style")
                .setSingleChoiceItems(MAP_TYPES, mapType, (d, which) -> {
                    mapType = which;
                    prefs.edit().putInt("mapStyle", mapType).apply();
                    if (typeBtn != null) typeBtn.setText(shortStyle());
                    applyMapType();
                    d.dismiss();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private String shortStyle() {
        String n = MAP_TYPES[mapType];
        return n.length() > 9 ? n.split(" ")[0] : n;
    }

    /** Sets the chosen map type; Standard and Clean are dimmed at night. */
    private void applyMapType() {
        if (mapView == null) return;
        if (mapType < 0 || mapType >= MAP_TYPES.length) mapType = 1;
        mapView.setTileSource(tileSource(mapType));
        android.graphics.ColorMatrix cm = styleMatrix(mapType);
        mapView.getOverlayManager().getTilesOverlay().setColorFilter(cm == null ? null : new android.graphics.ColorMatrixColorFilter(cm));
        mapView.invalidate();
        if (clusterMap != null) {
            clusterMap.setTileSource(tileSource(mapType));
            clusterMap.getOverlayManager().getTilesOverlay().setColorFilter(cm == null ? null : new android.graphics.ColorMatrixColorFilter(cm));
            clusterMap.invalidate();
        }
    }
    private Polyline trailLine, routeLine, routeEdge;
    private Marker destMarker;
    private List<double[]> routePts = new ArrayList<>();
    private long lastRouteFetch;
    private boolean routing;

    private Bitmap pinIcon() {
        int w = dp(30), h = dp(42);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path pp = new Path();
        pp.moveTo(w / 2f, h);
        pp.cubicTo(w * 0.1f, h * 0.55f, 0, h * 0.42f, 0, w / 2f);
        pp.arcTo(new android.graphics.RectF(0, 0, w, w), 180, 180);
        pp.cubicTo(w, h * 0.42f, w * 0.9f, h * 0.55f, w / 2f, h);
        pp.close();
        pt.setColor(Color.parseColor("#D93025"));
        c.drawPath(pp, pt);
        pt.setColor(Color.WHITE);
        c.drawCircle(w / 2f, w / 2f, w * 0.18f, pt);
        return b;
    }

    /** Puts the saved route and destination on the map. */
    private void showRoute() {
        if (routeLine == null) return;
        List<GeoPoint> g = new ArrayList<>();
        for (double[] p : routePts) g.add(new GeoPoint(p[0], p[1]));
        routeLine.setPoints(g);
        routeEdge.setPoints(new ArrayList<>(g));
        boolean has = prefs.contains("destLat");
        if (has) destMarker.setPosition(new GeoPoint((double) prefs.getFloat("destLat", 0), (double) prefs.getFloat("destLon", 0)));
        destMarker.setEnabled(has);
        if (routeBtn != null) routeBtn.setText(has ? "Route \u2713" : "Route");
        mapView.invalidate();
    }

    private void fetchRoute(boolean zoomToFit) {
        if (!prefs.contains("destLat") || Double.isNaN(lastLat) || routing) return;
        routing = true;
        lastRouteFetch = System.currentTimeMillis();
        double dLat = prefs.getFloat("destLat", 0), dLon = prefs.getFloat("destLon", 0);
        RouteFetcher.route(lastLat, lastLon, dLat, dLon, r -> {
            routing = false;
            if (r == null || r.points.isEmpty()) {
                Toast.makeText(this, "Couldn't get a route right now", Toast.LENGTH_SHORT).show();
                return;
            }
            routePts = r.points;
            routeInfo = (mph ? String.format(Locale.US, "%.1f mi", r.meters / 1609.34) : String.format(Locale.US, "%.1f km", r.meters / 1000))
                    + " · " + Math.max(1, Math.round(r.seconds / 60)) + " min";
            showRoute();
            if (zoomToFit && mapView != null) {
                double n = -90, so = 90, e = -180, w = 180;
                for (double[] p : routePts) { n = Math.max(n, p[0]); so = Math.min(so, p[0]); e = Math.max(e, p[1]); w = Math.min(w, p[1]); }
                final org.osmdroid.util.BoundingBox bb = new org.osmdroid.util.BoundingBox(n, e, so, w);
                mapView.post(() -> { try { mapView.zoomToBoundingBox(bb.increaseByScale(1.3f), true); } catch (Exception ignored) { } });
                Toast.makeText(this, routeInfo, Toast.LENGTH_LONG).show();
            }
        });
    }

    private String routeInfo = "";

    /** Meters from (lat,lon) to the nearest point of the route line. */
    private double offRoute(double lat, double lon) {
        double best = Double.MAX_VALUE;
        double kx = Math.cos(Math.toRadians(lat)) * 111320, ky = 110540;
        for (int i = 1; i < routePts.size(); i++) {
            double[] a = routePts.get(i - 1), b = routePts.get(i);
            double ax = (a[1] - lon) * kx, ay = (a[0] - lat) * ky, bx = (b[1] - lon) * kx, by = (b[0] - lat) * ky;
            double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
            double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / l2));
            double px = ax + t * dx, py = ay + t * dy;
            best = Math.min(best, Math.hypot(px, py));
        }
        return best;
    }

    /** Called on every position: arrive, or get a new route when you leave the line. */
    private void checkRoute() {
        if (!prefs.contains("destLat") || Double.isNaN(lastLat)) return;
        float[] r = new float[1];
        Location.distanceBetween(lastLat, lastLon, prefs.getFloat("destLat", 0), prefs.getFloat("destLon", 0), r);
        if (r[0] < 40) {
            clearRoute();
            Toast.makeText(this, "You have arrived", Toast.LENGTH_LONG).show();
            return;
        }
        long now = System.currentTimeMillis();
        if (routePts.isEmpty() ? now - lastRouteFetch > 15000 : (offRoute(lastLat, lastLon) > 70 && now - lastRouteFetch > 20000)) fetchRoute(false);
    }

    private void clearRoute() {
        prefs.edit().remove("destLat").remove("destLon").remove("destName").apply();
        routePts = new ArrayList<>();
        routeInfo = "";
        showRoute();
    }

    private Button routeBtn;

    private void routeDialog() {
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setHint("Address or place");
        in.setSingleLine(true);
        in.setText(prefs.getString("destName", ""));
        in.selectAll();
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(in, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this)
                .setTitle(prefs.contains("destLat") ? "Route: " + routeInfo : "Where to?")
                .setView(box)
                .setPositiveButton("Search", (d, w) -> {
                    String q = in.getText().toString().trim();
                    if (q.isEmpty()) return;
                    Toast.makeText(this, "Searching…", Toast.LENGTH_SHORT).show();
                    RouteFetcher.search(q, lastLat, lastLon, places -> {
                        if (places.isEmpty()) {
                            Toast.makeText(this, "Nothing found for \"" + q + "\"", Toast.LENGTH_LONG).show();
                            return;
                        }
                        String[] names = new String[places.size()];
                        for (int i = 0; i < names.length; i++) names[i] = places.get(i).name;
                        new android.app.AlertDialog.Builder(this).setTitle("Pick the place")
                                .setItems(names, (d2, i) -> {
                                    RouteFetcher.Place p = places.get(i);
                                    prefs.edit().putFloat("destLat", (float) p.lat).putFloat("destLon", (float) p.lon)
                                            .putString("destName", q).apply();
                                    routePts = new ArrayList<>();
                                    showRoute();
                                    if (Double.isNaN(lastLat)) Toast.makeText(this, "Waiting for GPS to draw the route", Toast.LENGTH_LONG).show();
                                    else fetchRoute(true);
                                }).show();
                    });
                })
                .setNegativeButton("Cancel", null);
        if (prefs.contains("destLat")) b.setNeutralButton("Clear route", (d, w) -> clearRoute());
        b.show();
    }

    private final java.util.ArrayList<GeoPoint> trail = new java.util.ArrayList<>();

    private Button mapButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        b.setTextColor(cInk);
        b.setTag("bold");
        styleText(b, true);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(cardBg(cCard, 16));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(60));
        lp.setMargins(0, dp(4), 0, dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private void zoomMap(int step) {
        if (mapView == null) return;
        double z = Math.max(4, Math.min(19, mapView.getZoomLevelDouble() + step));
        mapView.getController().zoomTo(z);
        prefs.edit().putFloat("mapZoom", (float) z).apply();
    }

    // ---- Compass heading when stopped or slow (GPS gives no direction below walking speed) ----
    private long lastMoveTime;
    private float declination;
    private float compassHeading = Float.NaN;
    private long lastCompassApply;
    private final float[] rotM = new float[9];

    private final android.hardware.SensorEventListener compassListener = new android.hardware.SensorEventListener() {
        @Override
        public void onSensorChanged(android.hardware.SensorEvent e) {
            try {
                android.hardware.SensorManager.getRotationMatrixFromVector(rotM, e.values);
                float ex, ny;
                if (Math.abs(rotM[8]) > 0.7f) {
                    // lying flat: use the top of the screen
                    int rot = getWindowManager().getDefaultDisplay().getRotation();
                    float ux = 0, uy = 1;
                    if (rot == android.view.Surface.ROTATION_90) { ux = 1; uy = 0; }
                    else if (rot == android.view.Surface.ROTATION_180) { ux = 0; uy = -1; }
                    else if (rot == android.view.Surface.ROTATION_270) { ux = -1; uy = 0; }
                    ex = rotM[0] * ux + rotM[1] * uy;
                    ny = rotM[3] * ux + rotM[4] * uy;
                } else {
                    // standing in a mount: use the direction the back of the device faces (the road ahead)
                    ex = -rotM[2];
                    ny = -rotM[5];
                }
                float h = (float) Math.toDegrees(Math.atan2(ex, ny)) + declination;
                h = (h + 360f) % 360f;
                if (Float.isNaN(compassHeading)) compassHeading = h;
                else {
                    float diff = ((h - compassHeading + 540f) % 360f) - 180f;
                    compassHeading = (compassHeading + diff * 0.15f + 360f) % 360f;
                }
                long now = System.currentTimeMillis();
                if (now - lastMoveTime > 3000 && now - lastCompassApply > 150) {
                    float d = ((compassHeading - lastBearing + 540f) % 360f) - 180f;
                    if (Math.abs(d) > 2f) {
                        lastBearing = compassHeading;
                        lastCompassApply = now;
                        applyMapView();
                        if (clusterMap != null && clusterMarker != null) {
                            if (headingUp) clusterMap.setMapOrientation(-lastBearing);
                            else clusterMarker.setIcon(new BitmapDrawable(getResources(), carIcon(lastBearing)));
                            clusterMap.invalidate();
                        }
                    }
                }
            } catch (Exception ignored) { }
        }

        @Override
        public void onAccuracyChanged(android.hardware.Sensor sensor, int accuracy) { }
    };

    /** North up, or heading up (the map turns so the road ahead points up). */
    private void applyMapView() {
        if (mapView == null || carMarker == null) return;
        if (headingUp) {
            mapView.setMapOrientation(-lastBearing);
            carMarker.setIcon(new BitmapDrawable(getResources(), carIcon(0)));
        } else {
            mapView.setMapOrientation(0);
            carMarker.setIcon(new BitmapDrawable(getResources(), carIcon(lastBearing)));
        }
        mapView.invalidate();
    }

    /** Blue dot with a white arrow pointing the way you drive. */
    private Bitmap carIcon(float bearing) {
        int s = dp(44);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setColor(Color.parseColor("#331F6FD1"));
        c.drawCircle(s / 2f, s / 2f, s / 2f, pt);
        pt.setColor(Color.parseColor("#1F6FD1"));
        c.drawCircle(s / 2f, s / 2f, s * 0.32f, pt);
        pt.setColor(Color.WHITE);
        pt.setStyle(Paint.Style.STROKE);
        pt.setStrokeWidth(dp(2));
        c.drawCircle(s / 2f, s / 2f, s * 0.32f, pt);
        pt.setStyle(Paint.Style.FILL);
        Matrix m = new Matrix();
        m.setRotate(bearing, s / 2f, s / 2f);
        Path ap = new Path();
        ap.moveTo(s / 2f, s * 0.24f);
        ap.lineTo(s * 0.66f, s * 0.64f);
        ap.lineTo(s / 2f, s * 0.56f);
        ap.lineTo(s * 0.34f, s * 0.64f);
        ap.close();
        ap.transform(m);
        c.drawPath(ap, pt);
        return b;
    }

    private void fillSign(TextView distV, TextView streetV, ImageView arrowV) {
        if (distV == null) return;
        NavListenerService.NavInfo info = lastInfo;
        if (info == null) {
            distV.setText("No route");
            streetV.setText("Start navigation in Google Maps");
            arrowV.setImageBitmap(drawArrow(0));
            arrowV.setColorFilter(Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
            return;
        }
        distV.setText(info.title.isEmpty() ? "Navigating" : info.title);
        streetV.setText(info.text);
        if (info.icon != null) arrowV.setImageBitmap(info.icon);
        else arrowV.setImageBitmap(drawArrow(guessAngle(info.title + " " + info.text)));
        arrowV.setColorFilter(Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
    }

    /** Refreshes the road drawing, signs and speed badges on the Road and Map pages. */
    private void updateRoad() {
        if (roadView == null) return;
        boolean navigating = lastInfo != null && lastDist >= 0;
        int dir = lastInfo != null ? turnDir : 0;
        boolean[] use = roadLanes > 0 && roadMarks.length == roadLanes ? LaneLogic.recommend(roadMarks, navigating && lastDist < 1600 ? dir : 0) : null;
        float d = navigating ? lastDist : -1;
        roadView.setState(roadLanes, use, dir, d, night);
        if (roadMini != null) roadMini.setState(roadLanes, use, dir, d, night);
        fillSign(roadDistTv, roadStreetTv, roadArrowIv);
        fillSign(mapDistTv, mapStreetTv, mapArrowIv);
        String sp = speedTv != null ? speedTv.getText().toString() : "--";
        if (roadSpeedTv != null) roadSpeedTv.setText(sp);
        if (mapSpeedTv != null) mapSpeedTv.setText(sp);
        int lim = limitInUnits();
        String limS = lim > 0 ? "LIMIT " + (mph ? Math.round(lim / 5f) * 5 : lim) : "";
        if (roadLimitTv != null) {
            roadLimitTv.setText(limS);
            roadLimitTv.setVisibility(lim > 0 ? View.VISIBLE : View.GONE);
        }
        if (mapLimitTv != null) {
            mapLimitTv.setText(limS);
            mapLimitTv.setVisibility(lim > 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void updateMap(Location l) {
        if (mapView == null || carMarker == null) return;
        GeoPoint gp = new GeoPoint(l.getLatitude(), l.getLongitude());
        carMarker.setPosition(gp);
        // yellow trail of where you've driven
        GeoPoint lastPt = trail.isEmpty() ? null : trail.get(trail.size() - 1);
        if (lastPt == null || lastPt.distanceToAsDouble(gp) > 8) {
            trail.add(gp);
            if (trail.size() > 3000) trail.remove(0);
            if (trailLine != null) trailLine.addPoint(gp);
        }
        checkRoute();
        if (l.hasBearing() && l.getSpeed() > 2) {
            lastBearing = l.getBearing();
            lastMoveTime = System.currentTimeMillis();
        }
        try {
            declination = new android.hardware.GeomagneticField((float) l.getLatitude(), (float) l.getLongitude(),
                    (float) l.getAltitude(), System.currentTimeMillis()).getDeclination();
        } catch (Exception ignored) { }
        applyMapView();
        if (isShown(2)) mapView.getController().animateTo(gp);
        else mapView.getController().setCenter(gp);
        mapView.invalidate();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (split && ev.getActionMasked() == MotionEvent.ACTION_DOWN && paneB != null && paneB.getVisibility() == View.VISIBLE) {
            android.graphics.Rect rb = new android.graphics.Rect(), ra = new android.graphics.Rect();
            paneB.getGlobalVisibleRect(rb);
            paneA.getGlobalVisibleRect(ra);
            int x = (int) ev.getRawX(), y = (int) ev.getRawY();
            int was = activePane;
            if (rb.contains(x, y)) activePane = 1;
            else if (ra.contains(x, y)) activePane = 0;
            if (was != activePane) {
                page = activePane == 0 ? paneAPage : paneBPage;
                arrangePanes();
            }
        }
        if (swipe != null && !split && page != 2) swipe.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    private void applyOrientation(int orientation) {
        boolean land = orientation == Configuration.ORIENTATION_LANDSCAPE;
        content.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams sp, tp;
        if (land) {
            sp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f);
            tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f);
            tp.setMargins(dp(12), 0, 0, 0);
        } else {
            sp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tp.setMargins(0, dp(20), 0, 0);
        }
        speedCol.setLayoutParams(sp);
        turnBox.setLayoutParams(tp);
        if (mapSplit != null) {
            mapSplit.setOrientation(LinearLayout.HORIZONTAL);
            if (roadMini != null) roadMini.setVisibility(land && !split ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyOrientation(newConfig.orientation);
        arrangePanes();
        layoutCompass();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        NavListenerService.setListener(this);
        CarData.setListener(this);
        media.start();
        if (mapView != null) mapView.onResume();
        if (clusterMap != null) clusterMap.onResume();
        try {
            sensors = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
            android.hardware.Sensor acc = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
            tiltStart = System.currentTimeMillis();
            if (acc != null) sensors.registerListener(tiltListener, acc, android.hardware.SensorManager.SENSOR_DELAY_UI);
            android.hardware.Sensor rv = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR);
            if (rv != null) sensors.registerListener(compassListener, rv, android.hardware.SensorManager.SENSOR_DELAY_UI);
        } catch (Exception ignored) {
        }
        startGps();
        handler.post(ticker);
        String addr = prefs.getString("obdAddr", null);
        if (addr != null && prefs.getBoolean("obdAuto", false) && !obd.isWanted() && hasBtPerms() && obd.bluetoothOn()) {
            obd.connect(addr);
        }
        onCarData();
    }

    @Override
    protected void onPause() {
        super.onPause();
        NavListenerService.setListener(null);
        CarData.setListener(null);
        media.stop();
        if (mapView != null) mapView.onPause();
        if (clusterMap != null) clusterMap.onPause();
        try {
            if (sensors != null) sensors.unregisterListener(tiltListener);
            if (sensors != null) sensors.unregisterListener(compassListener);
        } catch (Exception ignored) {
        }
        handler.removeCallbacks(ticker);
        try {
            lm.removeUpdates(this);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tone != null) tone.release();
        if (obd != null) obd.disconnect();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    private void beep(int toneType, int ms) {
        if (tone != null) {
            try {
                tone.startTone(toneType, ms);
            } catch (Exception ignored) {
            }
        }
    }

    // ---------- HUD and night mode ----------

    private void toggleHud() {
        hud = !hud;
        prefs.edit().putBoolean("hud", hud).apply();
        applyHud();
        if (hud) Toast.makeText(this, "HUD mode: lay the phone flat under the windshield", Toast.LENGTH_LONG).show();
    }

    private Button mirrorBtn;

    /** HUD: only the driving screens are mirrored; header, tabs, status and Settings stay readable. */
    private void applyHud() {
        boolean m = hud && page != 5;
        frame.setScaleX(1f);
        if (paneHost != null) paneHost.setScaleX(m ? -1f : 1f);
        if (laneBar != null) laneBar.setScaleX(m ? -1f : 1f);
        frame.setBackgroundColor(hud ? Color.BLACK : cBg);
        if (mirrorBtn != null) {
            mirrorBtn.setVisibility(hud ? View.VISIBLE : View.GONE);
            mirrorBtn.setText("HUD off");
        }
        updateModeLabels();
    }

    private TextView checkTv;

    /** Plain-language status of the Google Maps connection. */
    private void updateCheck() {
        if (checkTv == null) return;
        StringBuilder sb = new StringBuilder();
        boolean access = hasNotificationAccess();
        sb.append(access ? "1. Arrow access: ON" : "1. Arrow access: OFF  → tap \"Turn on arrow access\" below. This is NOT the \"Allow notifications\" switch").append("\n");
        sb.append(NavListenerService.isConnected() ? "2. Connected to notifications: YES" : "2. Connected to notifications: NO  → tap Reconnect arrows, or switch access off and on").append("\n");
        if (NavListenerService.mapsCount == 0) {
            sb.append("3. Google Maps messages seen: none yet\n   → start navigation in Google Maps (phone or Android Auto), wait 10 seconds, then come back here");
        } else {
            long ago = (System.currentTimeMillis() - NavListenerService.lastSeenTime) / 1000;
            sb.append("3. Google Maps messages seen: ").append(NavListenerService.mapsCount)
                    .append(" (last ").append(ago < 60 ? ago + " s" : (ago / 60) + " min").append(" ago)\n   ")
                    .append(NavListenerService.lastSeen);
        }
        sb.append("\n4. Turn on screen now: ").append(lastInfo == null ? "none" : "\"" + lastInfo.title + "\" " + lastInfo.text);
        String crash = prefs.getString("lastCrash", "");
        if (!crash.isEmpty()) sb.append("\nLast crash: ").append(crash).append("\n");
        sb.append("\nPhone: ").append(android.os.Build.MANUFACTURER).append(" ").append(android.os.Build.MODEL)
                .append(" · Android ").append(android.os.Build.VERSION.RELEASE).append(" · app 3.3");
        checkTv.setText(sb.toString());
    }

    private void pickTheme() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Theme")
                .setSingleChoiceItems(new String[]{"Auto at sunset", "Dark", "Light", "Follow phone setting"}, nightMode, (d, which) -> {
                    nightMode = which;
                    prefs.edit().putInt("night", nightMode).apply();
                    d.dismiss();
                    applyNight();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void cycleNight() {
        nightMode = nightMode == 0 ? 3 : nightMode == 3 ? 1 : nightMode == 1 ? 2 : 0;
        prefs.edit().putInt("night", nightMode).apply();
        applyNight();
    }

    private void applyNight() {
        lastNightCheck = System.currentTimeMillis();
        boolean n = computeNight();
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = n && nightMode == 0 ? 0.3f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        if (n != night) {
            night = n;
            rebuild();
        }
        updateModeLabels();
    }

    private void updateModeLabels() {
        if (hudBtn != null) hudBtn.setText(hud ? "HUD: on" : "HUD: off");
        if (nightBtn != null) nightBtn.setText("Theme: " + THEME_NAMES[nightMode]);
        if (themeBtn != null) themeBtn.setText(night ? "Light" : "Dark");
        if (easyBtn != null) easyBtn.setText(style == 0 ? "Style: Modern" : style == 1 ? "Style: Classic" : "Style: Easy read");
        if (voiceBtn != null) voiceBtn.setText(voiceOn ? "Voice: on" : "Voice: off");
    }

    private void cycleStyle() {
        style = (style + 1) % 3;
        easyRead = style == 2;
        prefs.edit().putInt("style", style).putBoolean("easy", easyRead).apply();
        Toast.makeText(this, style == 0 ? "Modern style" : style == 1 ? "Classic style" : "Easy-read style", Toast.LENGTH_SHORT).show();
        rebuild();
    }

    private void toggleEasy() {
        easyRead = !easyRead;
        prefs.edit().putBoolean("easy", easyRead).apply();
        restyleAll(frame);
        updateModeLabels();
        showNav(lastInfo);
    }

    private void toggleVoice() {
        voiceOn = !voiceOn;
        prefs.edit().putBoolean("voice", voiceOn).apply();
        updateModeLabels();
        if (voiceOn) say("Voice directions on");
        else if (tts != null) tts.stop();
    }

    private void say(String s) {
        if (!voiceOn || !ttsReady || tts == null) return;
        try {
            tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "cx30-turn");
        } catch (Exception ignored) {
        }
    }

    /** Two quick tones: low for left, high for right, middle for straight. */
    private void directionTone(int dir, boolean twice) {
        final int t = dir < 0 ? ToneGenerator.TONE_CDMA_LOW_L : dir > 0 ? ToneGenerator.TONE_CDMA_HIGH_L : ToneGenerator.TONE_CDMA_MED_L;
        beep(t, 250);
        if (twice) handler.postDelayed(() -> beep(t, 250), 400);
    }

    /** Works out the turn side from Google's words, or from the shape of its arrow picture. */
    private static int directionOf(NavListenerService.NavInfo info) {
        int a = guessAngle(info.title + " " + info.text);
        if (a < 0 && a > -180) return -1;
        if (a > 0 && a < 180) return 1;
        if (a == 180) return 0;
        if (info.icon != null) {
            try {
                Bitmap b = info.icon;
                int w = b.getWidth(), h = b.getHeight();
                int step = Math.max(1, Math.min(w, h) / 48);
                double sumX = 0, sum = 0;
                for (int y = 0; y < h / 2; y += step) {      // arrow head lives in the top half
                    for (int x = 0; x < w; x += step) {
                        int alpha = Color.alpha(b.getPixel(x, y));
                        if (alpha > 128) {
                            sumX += x;
                            sum++;
                        }
                    }
                }
                if (sum > 0) {
                    double cx = sumX / sum / w;
                    if (cx > 0.58) return 1;
                    if (cx < 0.42) return -1;
                }
            } catch (Exception ignored) {
            }
        }
        return 0;
    }

    private String dirWords(int dir) {
        return dir < 0 ? "left" : dir > 0 ? "right" : "straight";
    }

    private void paintTurnCard(int dir) {
        int bg, ink;
        if (!easyRead) {
            bg = cSign;
            ink = Color.WHITE;
        } else if (dir < 0) {
            bg = LEFT_BG;
            ink = Color.WHITE;
        } else if (dir > 0) {
            bg = RIGHT_BG;
            ink = DARK_INK;
        } else {
            bg = STRAIGHT_BG;
            ink = DARK_INK;
        }
        turnBg.setColor(bg);
        distTv.setTextColor(ink);
        streetTv.setTextColor(ink);
        etaTv.setTextColor(ink);
        progress.setProgressTintList(ColorStateList.valueOf(ink));
        for (View bar : bars) ((GradientDrawable) bar.getBackground()).setColor(ink);
        arrowIv.setColorFilter(ink == DARK_INK ? DARK_INK : Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
    }

    private void setGlow(int dir, float strength) {
        leftGlow.setVisibility(View.GONE);
        rightGlow.setVisibility(View.GONE);
        if (!easyRead || dir == 0 || strength <= 0) return;
        View g = dir < 0 ? leftGlow : rightGlow;
        int c = dir < 0 ? LEFT_BG : RIGHT_BG;
        GradientDrawable gd = new GradientDrawable(
                dir < 0 ? GradientDrawable.Orientation.LEFT_RIGHT : GradientDrawable.Orientation.RIGHT_LEFT,
                new int[]{c, Color.TRANSPARENT});
        g.setBackground(gd);
        g.setAlpha(strength);
        g.setVisibility(View.VISIBLE);
    }

    /** 3 bars far out, 2 within 1/4 mile, 1 within 500 ft, none at the turn. */
    private void setBars(float d) {
        if (!easyRead || d < 0) {
            barsBox.setVisibility(View.GONE);
            return;
        }
        barsBox.setVisibility(View.VISIBLE);
        int n = d > 402 ? 3 : d > 152 ? 2 : d > 60 ? 1 : 0;
        for (int i = 0; i < 3; i++) bars[i].setAlpha(i < n ? 1f : 0.2f);
    }

    // ---------- GPS speed and speed limit ----------

    /** Shows where you are on the maps without touching speed (rough position from Wi-Fi/cell). */
    private void placeOnly(Location l) {
        lastLat = l.getLatitude();
        lastLon = l.getLongitude();
        if (mapView != null && carMarker != null) {
            GeoPoint gp = new GeoPoint(lastLat, lastLon);
            carMarker.setPosition(gp);
            mapView.getController().setCenter(gp);
            mapView.invalidate();
        }
        if (clusterMap != null && clusterMarker != null) {
            GeoPoint gp = new GeoPoint(lastLat, lastLon);
            clusterMarker.setPosition(gp);
            clusterMap.getController().setCenter(gp);
        }
    }

    private boolean hasLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void startGps() {
        if (!hasLocation()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
            return;
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this);
            try {
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000, 0, this);
            } catch (Exception ignored) { }
            if (Double.isNaN(lastLat)) {
                Location best = null;
                for (String pv : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                    try {
                        Location k = lm.getLastKnownLocation(pv);
                        if (k != null && (best == null || k.getTime() > best.getTime())) best = k;
                    } catch (Exception ignored) { }
                }
                if (best != null) placeOnly(best);
            }
        } catch (SecurityException | IllegalArgumentException e) {
            statusTv.setText("GPS not available on this phone");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 2) {
            if (hasBtPerms()) {
                if (pendingChoose) chooseAdapter();
                else onConnectTap();
            } else {
                Toast.makeText(this, "Nearby devices permission is needed to talk to the car adapter", Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (hasLocation()) startGps();
        else Toast.makeText(this, "Location is needed to show your speed", Toast.LENGTH_LONG).show();
    }

    @Override
    public void onLocationChanged(Location l) {
        if (!LocationManager.GPS_PROVIDER.equals(l.getProvider())) {
            // Wi-Fi/cell position: only used to show where you are until GPS locks
            if (lastFix == 0 || System.currentTimeMillis() - lastFix > 10000) placeOnly(l);
            return;
        }
        float ms;
        if (l.hasSpeed()) {
            ms = l.getSpeed();
        } else if (prev != null && l.getTime() > prev.getTime()) {
            ms = prev.distanceTo(l) / ((l.getTime() - prev.getTime()) / 1000f);
        } else {
            ms = 0;
        }
        prev = l;
        lastFix = System.currentTimeMillis();
        boolean firstFix = Double.isNaN(lastLat);
        lastLat = l.getLatitude();
        lastLon = l.getLongitude();
        updateMap(l);
        onExtraLocation(l);
        if (firstFix) applyNight();

        double heading = l.hasBearing() && l.getSpeed() > 2 ? l.getBearing() : Double.NaN;
        limits.maybeFetch(lastLat, lastLon, heading, road -> {
            limitKmh = road.limitKmh;
            roadLanes = road.lanes;
            roadMarks = road.marks;
            updateLimitUi();
            updateLaneBar();
        });

        gpsKmh = ms * 3.6f;
        showSpeed();
    }

    /** Shows car speed when the adapter is connected, otherwise GPS speed. */
    private void showSpeed() {
        if (speedTv == null) return;
        float kmh;
        int car = CarData.freshSpeedKmh();
        if (car >= 0) kmh = car;
        else if (lastFix > 0 && System.currentTimeMillis() - lastFix < 5000) kmh = gpsKmh;
        else {
            speedTv.setText("--");
            speedTv.setTextColor(cInk);
            if (speedDial != null) speedDial.setValue(Float.NaN);
            if (classicDial != null) classicDial.setValue(Float.NaN);
            updateCluster(0, false);
            if (carSpeedTv != null) carSpeedTv.setText(hasLocation() ? "Waiting for speed…" : "No speed: location is off");
            return;
        }
        float shown = mph ? kmh / 1.60934f : kmh;
        int v = Math.round(shown);
        if (v < 1) v = 0;
        speedTv.setText(String.valueOf(v));
        if (speedDial != null) speedDial.setValue(shown);
        if (classicDial != null) classicDial.setValue(shown);
        updateCluster(shown, true);
        if (roadSpeedTv != null) roadSpeedTv.setText(String.valueOf(v));
        if (mapSpeedTv != null) mapSpeedTv.setText(String.valueOf(v));
        if (carSpeedTv != null) carSpeedTv.setText(v + (mph ? " mph" : " km/h") + (car >= 0 ? " · from the car" : " · from GPS"));
        int threshold = effectiveAlert();
        if (v >= threshold) {
            speedTv.setTextColor(RED);
            if (!alerted) {
                alerted = true;
                beep(ToneGenerator.TONE_PROP_NACK, 400);
            }
        } else {
            speedTv.setTextColor(cInk);
            if (v < threshold - 2) alerted = false;
        }
    }

    private int limitInUnits() {
        if (limitKmh <= 0) return -1;
        return mph ? Math.round(limitKmh / 1.60934f) : limitKmh;
    }

    /** Alert at the road's limit + 5 mph (8 km/h) when known, else at the fixed alert speed. */
    private int effectiveAlert() {
        int lim = limitInUnits();
        if (lim > 0) return lim + (mph ? 5 : 8);
        return alert;
    }

    private void updateLimitUi() {
        int lim = limitInUnits();
        if (lim > 0) {
            int rounded = mph ? Math.round(lim / 5f) * 5 : lim;
            limitTv.setText(String.valueOf(rounded));
            limitBox.setVisibility(View.VISIBLE);
        } else {
            limitBox.setVisibility(View.GONE);
        }
        updateAlertLabel();
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
        speedTv.setText("--");
    }

    private void toggleUnits() {
        mph = !mph;
        prefs.edit().putBoolean("mph", mph).apply();
        unitTv.setText(mph ? "mph" : "km/h");
        unitsBtn.setText(mph ? "Units: mph" : "Units: km/h");
        int converted = mph ? Math.round(alert / 1.609f) : Math.round(alert * 1.609f);
        alert = Math.round(converted / 5f) * 5;
        prefs.edit().putInt("alert", alert).apply();
        updateLimitUi();
        if (speedDial != null) speedDial.setScale(mph ? 120 : 200, mph ? 20 : 40, mph ? 5 : 10, -1, 1, mph ? "MPH" : "KM/H");
        if (classicDial != null) classicDial.setScale(mph ? 120 : 200, mph ? 20 : 40, mph ? 5 : 10, -1, 1, mph ? "MPH" : "KM/H");
        if (clSpeed != null) clSpeed.setScale(mph ? 120 : 200, mph ? 20 : 40, mph ? 5 : 10, -1, 1);
        if (antique != null) antique.setUnits(mph);
        onCarData();
    }

    private void changeAlert(int d) {
        alert = Math.max(5, Math.min(200, alert + d));
        prefs.edit().putInt("alert", alert).apply();
        alerted = false;
        updateAlertLabel();
    }

    private void updateAlertLabel() {
        if (limitInUnits() > 0) alertTv.setText("Alert: limit +" + (mph ? 5 : 8) + "\n(else " + alert + ")");
        else alertTv.setText("Alert at\n" + alert);
    }

    // ---------- Turn arrows from Google Maps ----------

    private boolean hasNotificationAccess() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    private void openNotificationAccess() {
        // Android 11+: open this app's own switch directly
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            try {
                Intent d = new Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS");
                d.putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME",
                        new android.content.ComponentName(this, NavListenerService.class).flattenToString());
                startActivity(d);
                Toast.makeText(this, "Switch on \"Allow notification access\"", Toast.LENGTH_LONG).show();
                return;
            } catch (Exception ignored) { }
        }
        try {
            startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            Toast.makeText(this, "Turn on CX-30 JV Console", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Open Settings > Notifications > Device and app notifications", Toast.LENGTH_LONG).show();
        }
    }

    private void updateStatus() {
        String gps = !hasLocation() ? "Location off" : (lastFix == 0 ? "GPS searching…" : "GPS ok");
        String nav = hasNotificationAccess() ? "Arrow access on" : "Arrow access OFF: tap \u2699 › Turn on arrow access";
        String lim = (limitKmh > 0 ? "Limit found" : "No limit data") + " · " + (roadLanes > 0 ? roadLanes + " lanes" : "No lane data");
        statusTv.setText(gps + "  ·  " + nav + "  ·  " + lim);
    }

    @Override
    public void onNav(NavListenerService.NavInfo info) {
        showNav(info);
    }

    /** Distance in meters parsed from text like "0.3 mi", "500 ft", "1,000 ft", "200 m"; -1 if none. */
    static float parseMeters(String s) {
        if (s == null) return -1;
        Matcher m = DIST.matcher(s);
        if (!m.find()) return -1;
        try {
            float v = Float.parseFloat(m.group(1).replace(",", ""));
            switch (m.group(2).toLowerCase(Locale.US)) {
                case "mi": return v * 1609.34f;
                case "ft": return v * 0.3048f;
                case "yd": return v * 0.9144f;
                case "km": return v * 1000f;
                default: return v;
            }
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Draws one tile per lane; lanes for the next turn get the turn color. */
    private void updateLaneBar() {
        updateRoad();
        if (laneBar == null) return;
        if (roadLanes <= 0) {
            laneBar.setVisibility(View.GONE);
            return;
        }
        laneBar.setVisibility(View.VISIBLE);
        laneCountTv.setText(roadLanes == 1 ? "1 lane" : roadLanes + " lanes");
        boolean navigating = lastInfo != null && lastDist >= 0 && lastDist < 1600;
        int dir = navigating ? turnDir : 0;
        boolean[] use = LaneLogic.recommend(roadMarks, dir);
        laneTiles.removeAllViews();
        int lit = dir < 0 ? LEFT_BG : dir > 0 ? RIGHT_BG : STRAIGHT_BG;
        int litInk = dir < 0 ? Color.WHITE : DARK_INK;
        for (int i = 0; i < roadMarks.length; i++) {
            ImageView tile = new ImageView(this);
            tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.setPadding(dp(8), dp(6), dp(8), dp(6));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(10));
            boolean on = i < use.length && use[i];
            bg.setColor(on ? lit : cTileOff);
            if (on) bg.setStroke(dp(2), Color.WHITE);
            tile.setBackground(bg);
            tile.setImageBitmap(drawArrow(LaneLogic.laneAngle(roadMarks[i], dir)));
            tile.setColorFilter(on ? litInk : Color.parseColor("#6B7686"), android.graphics.PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            tp.setMargins(dp(4), 0, dp(4), 0);
            laneTiles.addView(tile, tp);
        }
        laneHintTv.setText(dir < 0 ? "Use left" : dir > 0 ? "Use right" : "");
        laneHintTv.setTextColor(dir < 0 ? LEFT_BG : dir > 0 ? Color.parseColor("#C2610F") : cInk);
    }

    private NavListenerService.NavInfo lastInfo;

    private void showNav(NavListenerService.NavInfo info) {
        lastInfo = info;
        if (info == null) {
            arrowIv.setImageBitmap(drawArrow(0));
            arrowIv.setAlpha(0.35f);
            distTv.setText("No route");
            streetTv.setText("Start navigation in Google Maps");
            etaTv.setText("");
            progress.setProgress(0);
            maneuverKey = "";
            startDist = lastDist = -1;
            turnDir = 0;
            boolean saved = easyRead;
            easyRead = false;          // plain blue card while no route
            paintTurnCard(0);
            easyRead = saved;
            setGlow(0, 0);
            setBars(-1);
            updateLaneBar();
            return;
        }
        arrowIv.setAlpha(1f);
        if (info.icon != null) arrowIv.setImageBitmap(info.icon);
        else arrowIv.setImageBitmap(drawArrow(guessAngle(info.title + " " + info.text)));
        distTv.setText(info.title.isEmpty() ? "Navigating" : info.title);
        streetTv.setText(info.text);
        etaTv.setText(info.sub);

        float d = parseMeters(info.title);
        if (d < 0) d = parseMeters(info.text);

        boolean newManeuver = !info.text.equals(maneuverKey) || (d >= 0 && lastDist >= 0 && d > lastDist * 1.3f + 30);
        if (newManeuver) {
            maneuverKey = info.text;
            startDist = d;
            chimedFar = false;
            chimedNear = false;
            turnDir = directionOf(info);
        }
        paintTurnCard(turnDir);
        updateLaneBar();
        if (d < 0) {
            setBars(-1);
            setGlow(0, 0);
            return;
        }
        lastDist = d;
        if (startDist > 0) progress.setProgress(Math.round(Math.max(0f, Math.min(1f, 1f - d / startDist)) * 1000));
        setBars(d);
        setGlow(turnDir, d <= 60 ? 1f : d <= 402 ? 0.6f : 0f);
        updateRoad();

        String street = info.text.isEmpty() ? "" : ", " + info.text;
        if (!chimedFar && d <= 402 && startDist > 480) { // about 1/4 mile out
            chimedFar = true;
            if (easyRead) {
                directionTone(turnDir, false);
                say(turnDir == 0 ? "Keep straight" + street : capital(dirWords(turnDir)) + " turn ahead" + street);
            } else {
                beep(ToneGenerator.TONE_PROP_ACK, 300);
            }
        }
        if (!chimedNear && d <= 60) { // right before the turn
            chimedNear = true;
            if (easyRead) {
                directionTone(turnDir, true);
                say(turnDir == 0 ? "Keep straight" : "Turn " + dirWords(turnDir) + " now");
            } else {
                beep(ToneGenerator.TONE_PROP_BEEP2, 400);
            }
        }
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static int guessAngle(String s) {
        String t = s.toLowerCase(Locale.US);
        if (t.contains("u-turn") || t.contains("make a u")) return 180;
        if (t.contains("slight left") || t.contains("keep left")) return -40;
        if (t.contains("slight right") || t.contains("keep right")) return 40;
        if (t.contains("sharp left")) return -135;
        if (t.contains("sharp right")) return 135;
        if (t.contains("left")) return -90;
        if (t.contains("right")) return 90;
        return 0;
    }

    private Bitmap drawArrow(int angle) {
        int s = dp(110);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        c.rotate(angle, s / 2f, s / 2f);
        float u = s / 64f;
        Path path = new Path();
        path.moveTo(32 * u, 6 * u);
        path.lineTo(52 * u, 30 * u);
        path.lineTo(39 * u, 30 * u);
        path.lineTo(39 * u, 58 * u);
        path.lineTo(25 * u, 58 * u);
        path.lineTo(25 * u, 30 * u);
        path.lineTo(12 * u, 30 * u);
        path.close();
        c.drawPath(path, p);
        return b;
    }
}
