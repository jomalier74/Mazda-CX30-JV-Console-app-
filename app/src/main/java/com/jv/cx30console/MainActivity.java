package com.jv.cx30console;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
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
import android.media.AudioManager;
import android.media.ToneGenerator;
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
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class MainActivity extends Activity implements LocationListener, NavListenerService.Listener {

    private static final int BLUE = Color.parseColor("#1565FF");
    private static final int DEEP = Color.parseColor("#061A44");
    private static final int MID = Color.parseColor("#0A2A66");
    private static final int SOFT = Color.parseColor("#9DB8E8");
    private static final int RED = Color.parseColor("#FF4D5E");

    private TextView speedTv, unitTv, distTv, streetTv, etaTv, statusTv, alertTv, clockTv;
    private ImageView arrowIv;
    private LinearLayout content, speedCol, turnBox;
    private Button unitsBtn;

    private SharedPreferences prefs;
    private boolean mph;
    private int alert;
    private boolean alerted;
    private ToneGenerator tone;
    private LocationManager lm;
    private Location prev;
    private long lastFix;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            clockTv.setText(android.text.format.DateFormat.getTimeFormat(MainActivity.this).format(new java.util.Date()));
            if (lastFix > 0 && System.currentTimeMillis() - lastFix > 5000) {
                speedTv.setText("--");
            }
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
        try {
            tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90);
        } catch (Exception e) {
            tone = null;
        }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        buildUi();
        applyOrientation(getResources().getConfiguration().orientation);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(MID);
        bg.setStroke(dp(1), Color.parseColor("#2B56A8"));
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(DEEP);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Mazda CX-30 JV Console", 20, Color.WHITE, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        clockTv = text("--:--", 18, SOFT, false);
        header.addView(title);
        header.addView(clockTv);
        root.addView(header);

        // Main content: speed + turn card
        content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER);
        root.addView(content, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        speedCol = new LinearLayout(this);
        speedCol.setOrientation(LinearLayout.VERTICAL);
        speedCol.setGravity(Gravity.CENTER);
        speedTv = text("--", 130, Color.WHITE, true);
        speedTv.setGravity(Gravity.CENTER);
        speedTv.setIncludeFontPadding(false);
        unitTv = text(mph ? "mph" : "km/h", 22, SOFT, false);
        unitTv.setGravity(Gravity.CENTER);
        speedCol.addView(speedTv);
        speedCol.addView(unitTv);
        content.addView(speedCol);

        turnBox = new LinearLayout(this);
        turnBox.setOrientation(LinearLayout.HORIZONTAL);
        turnBox.setGravity(Gravity.CENTER_VERTICAL);
        turnBox.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable tb = new GradientDrawable();
        tb.setColor(BLUE);
        tb.setCornerRadius(dp(20));
        turnBox.setBackground(tb);

        arrowIv = new ImageView(this);
        arrowIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        turnBox.addView(arrowIv, new LinearLayout.LayoutParams(dp(110), dp(110)));

        LinearLayout turnText = new LinearLayout(this);
        turnText.setOrientation(LinearLayout.VERTICAL);
        turnText.setPadding(dp(14), 0, 0, 0);
        distTv = text("No route", 40, Color.WHITE, true);
        streetTv = text("Start navigation in Google Maps", 19, Color.WHITE, false);
        etaTv = text("", 15, Color.parseColor("#DDE8FF"), false);
        streetTv.setMaxLines(2);
        turnText.addView(distTv);
        turnText.addView(streetTv);
        turnText.addView(etaTv);
        turnBox.addView(turnText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(turnBox);

        // Controls
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        unitsBtn = button(mph ? "Units: mph" : "Units: km/h", v -> toggleUnits());
        Button minus = button("Alert −5", v -> changeAlert(-5));
        alertTv = text("", 16, Color.WHITE, true);
        alertTv.setGravity(Gravity.CENTER);
        alertTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f));
        Button plus = button("Alert +5", v -> changeAlert(5));
        Button access = button("Arrow access", v -> openNotificationAccess());
        controls.addView(unitsBtn);
        controls.addView(minus);
        controls.addView(alertTv);
        controls.addView(plus);
        controls.addView(access);
        root.addView(controls);

        statusTv = text("", 13, SOFT, false);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, dp(6), 0, 0);
        root.addView(statusTv);

        setContentView(root);
        updateAlertLabel();
        showNav(null);
    }

    private void applyOrientation(int orientation) {
        boolean land = orientation == Configuration.ORIENTATION_LANDSCAPE;
        content.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams sp, tp;
        if (land) {
            sp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f);
            tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f);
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

    // ---------- GPS speed ----------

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
        int v = Math.round(mph ? ms * 2.23694f : ms * 3.6f);
        if (v < 1) v = 0;
        speedTv.setText(String.valueOf(v));
        if (v >= alert) {
            speedTv.setTextColor(RED);
            if (!alerted) {
                alerted = true;
                if (tone != null) tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 400);
            }
        } else {
            speedTv.setTextColor(Color.WHITE);
            if (v < alert - 2) alerted = false;
        }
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
        updateAlertLabel();
    }

    private void changeAlert(int d) {
        alert = Math.max(5, Math.min(200, alert + d));
        prefs.edit().putInt("alert", alert).apply();
        alerted = false;
        updateAlertLabel();
    }

    private void updateAlertLabel() {
        alertTv.setText("Alert\n" + alert);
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
        statusTv.setText(gps + "  ·  " + nav);
    }

    @Override
    public void onNav(NavListenerService.NavInfo info) {
        showNav(info);
    }

    private void showNav(NavListenerService.NavInfo info) {
        if (info == null) {
            arrowIv.setImageBitmap(drawArrow(0));
            arrowIv.setAlpha(0.35f);
            distTv.setText("No route");
            streetTv.setText("Start navigation in Google Maps");
            etaTv.setText("");
            return;
        }
        arrowIv.setAlpha(1f);
        if (info.icon != null) {
            arrowIv.setImageBitmap(info.icon);
        } else {
            arrowIv.setImageBitmap(drawArrow(guessAngle(info.title + " " + info.text)));
        }
        distTv.setText(info.title.isEmpty() ? "Navigating" : info.title);
        streetTv.setText(info.text);
        etaTv.setText(info.sub);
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
