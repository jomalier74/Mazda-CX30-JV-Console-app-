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

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity implements LocationListener, NavListenerService.Listener {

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
            if (lastFix > 0 && System.currentTimeMillis() - lastFix > 5000) speedTv.setText("--");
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
        mph = prefs.getBoolean("mph", true);
        alert = prefs.getInt("alert", 70);
        hud = prefs.getBoolean("hud", false);
        nightMode = prefs.getInt("night", 0);
        easyRead = prefs.getBoolean("easy", true);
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
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTag("bold");
        styleText(b, true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(MID);
        bg.setStroke(dp(1), Color.parseColor("#2B56A8"));
        bg.setCornerRadius(dp(12));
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
        TextView title = text("Mazda CX-30 JV Console", 20, Color.WHITE, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        clockTv = text("--:--", 18, SOFT, false);
        header.addView(title);
        header.addView(clockTv);
        root.addView(header);

        // Lane bar: lanes on the road ahead, lanes to use lit up
        laneBar = row();
        laneBar.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable lb = new GradientDrawable();
        lb.setColor(Color.parseColor("#0A1530"));
        lb.setCornerRadius(dp(14));
        laneBar.setBackground(lb);
        laneCountTv = text("", 14, SOFT, false);
        laneCountTv.setMinWidth(dp(64));
        laneTiles = row();
        laneHintTv = text("", 15, Color.WHITE, true);
        laneHintTv.setGravity(Gravity.END);
        laneHintTv.setMinWidth(dp(84));
        laneBar.addView(laneCountTv);
        laneBar.addView(laneTiles, new LinearLayout.LayoutParams(0, dp(46), 1f));
        laneBar.addView(laneHintTv);
        LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lbp.setMargins(0, dp(8), 0, dp(4));
        root.addView(laneBar, lbp);
        laneBar.setVisibility(View.GONE);

        content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER);
        root.addView(content, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Speed column with speed-limit sign
        speedCol = new LinearLayout(this);
        speedCol.setOrientation(LinearLayout.HORIZONTAL);
        speedCol.setGravity(Gravity.CENTER);

        LinearLayout speedStack = new LinearLayout(this);
        speedStack.setOrientation(LinearLayout.VERTICAL);
        speedStack.setGravity(Gravity.CENTER);
        speedTv = text("--", 120, Color.WHITE, true);
        speedTv.setGravity(Gravity.CENTER);
        speedTv.setIncludeFontPadding(false);
        unitTv = text(mph ? "mph" : "km/h", 22, SOFT, false);
        unitTv.setGravity(Gravity.CENTER);
        speedStack.addView(speedTv);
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
        tb.setColor(BLUE);
        tb.setCornerRadius(dp(20));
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
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#0A3FB0")));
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
        alertTv = text("", 14, Color.WHITE, true);
        alertTv.setGravity(Gravity.CENTER);
        alertTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button plus = button("Alert +5", v -> changeAlert(5));
        r1.addView(unitsBtn);
        r1.addView(minus);
        r1.addView(alertTv);
        r1.addView(plus);
        root.addView(r1);

        // Controls row 2: HUD, night, arrow access
        LinearLayout r2 = row();
        hudBtn = button("", v -> toggleHud());
        nightBtn = button("", v -> cycleNight());
        Button access = button("Arrows", v -> openNotificationAccess());
        easyBtn = button("", v -> toggleEasy());
        voiceBtn = button("", v -> toggleVoice());
        r2.addView(easyBtn);
        r2.addView(voiceBtn);
        r2.addView(hudBtn);
        r2.addView(nightBtn);
        r2.addView(access);
        root.addView(r2);

        statusTv = text("", 13, SOFT, false);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, dp(4), 0, 0);
        root.addView(statusTv);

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
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyOrientation(newConfig.orientation);
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        NavListenerService.setListener(this);
        startGps();
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        NavListenerService.setListener(null);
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

    private void applyHud() {
        frame.setScaleX(hud ? -1f : 1f);
        frame.setBackgroundColor(hud ? Color.BLACK : DEEP);
        updateModeLabels();
    }

    private void cycleNight() {
        nightMode = (nightMode + 1) % 3;
        prefs.edit().putInt("night", nightMode).apply();
        applyNight();
    }

    private void applyNight() {
        lastNightCheck = System.currentTimeMillis();
        boolean night;
        if (nightMode == 1) night = true;
        else if (nightMode == 2) night = false;
        else night = Double.isNaN(lastLat) ? SunTimes.isNightByClock() : SunTimes.isNight(lastLat, lastLon);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = night ? 0.15f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        root.setAlpha(night ? 0.85f : 1f);
        updateModeLabels();
    }

    private void updateModeLabels() {
        if (hudBtn != null) hudBtn.setText(hud ? "HUD: on" : "HUD: off");
        if (nightBtn != null) nightBtn.setText(nightMode == 0 ? "Night: auto" : nightMode == 1 ? "Night: on" : "Night: off");
        if (easyBtn != null) easyBtn.setText(easyRead ? "Easy: on" : "Easy: off");
        if (voiceBtn != null) voiceBtn.setText(voiceOn ? "Voice: on" : "Voice: off");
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
            bg = BLUE;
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
        } catch (SecurityException | IllegalArgumentException e) {
            statusTv.setText("GPS not available on this phone");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (hasLocation()) startGps();
        else Toast.makeText(this, "Location is needed to show your speed", Toast.LENGTH_LONG).show();
    }

    @Override
    public void onLocationChanged(Location l) {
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
        if (firstFix) applyNight();

        double heading = l.hasBearing() && l.getSpeed() > 2 ? l.getBearing() : Double.NaN;
        limits.maybeFetch(lastLat, lastLon, heading, road -> {
            limitKmh = road.limitKmh;
            roadLanes = road.lanes;
            roadMarks = road.marks;
            updateLimitUi();
            updateLaneBar();
        });

        int v = Math.round(mph ? ms * 2.23694f : ms * 3.6f);
        if (v < 1) v = 0;
        speedTv.setText(String.valueOf(v));
        int threshold = effectiveAlert();
        if (v >= threshold) {
            speedTv.setTextColor(RED);
            if (!alerted) {
                alerted = true;
                beep(ToneGenerator.TONE_PROP_NACK, 400);
            }
        } else {
            speedTv.setTextColor(Color.WHITE);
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
        try {
            startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            Toast.makeText(this, "Turn on CX-30 JV Console", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Open Settings > Notifications > Device and app notifications", Toast.LENGTH_LONG).show();
        }
    }

    private void updateStatus() {
        String gps = !hasLocation() ? "Location off" : (lastFix == 0 ? "GPS searching…" : "GPS ok");
        String nav = hasNotificationAccess() ? "Arrow access on" : "Arrow access off: tap Arrow access";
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
            bg.setColor(on ? lit : Color.parseColor("#1A1F29"));
            if (on) bg.setStroke(dp(2), Color.WHITE);
            tile.setBackground(bg);
            tile.setImageBitmap(drawArrow(LaneLogic.laneAngle(roadMarks[i], dir)));
            tile.setColorFilter(on ? litInk : Color.parseColor("#6B7686"), android.graphics.PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            tp.setMargins(dp(4), 0, dp(4), 0);
            laneTiles.addView(tile, tp);
        }
        laneHintTv.setText(dir < 0 ? "Use left" : dir > 0 ? "Use right" : "");
        laneHintTv.setTextColor(dir < 0 ? Color.parseColor("#93B4FF") : dir > 0 ? RIGHT_BG : Color.WHITE);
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
