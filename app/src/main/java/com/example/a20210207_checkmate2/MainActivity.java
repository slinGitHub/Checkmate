package com.example.a20210207_checkmate2;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.constraintlayout.widget.Guideline;
import androidx.core.graphics.Insets;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.PreferenceManager;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.RotateAnimation;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.core.graphics.drawable.DrawableCompat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;

import com.github.mikephil.charting.charts.Chart;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;
import com.google.android.material.snackbar.Snackbar;

import static com.example.a20210207_checkmate2.SettingsActivity.KEY_PREF_MEAN_DAYS;
import static java.lang.Integer.parseInt;
import android.provider.Settings;

public class MainActivity extends AppCompatActivity implements AsyncResponse {

    private String currentTheme;
    private SharedPreferences sharedPref;
    private Boolean initNightscoutURL;
    private GlucoseEntry lastDate;
    private Boolean isSyncServiceRunning = false;
    private ArrayList<GlucoseEntry> glucoseDataRawStore = new ArrayList<>();
    private CalcHba1c calcHba1c;
    private View buttonSync;
    private RotateAnimation rotateAnimation;
    long syncStartTime;

    /**
     * Single background worker for cache I/O and the HbA1c aggregation.
     * Static so a configuration change does not spawn a second thread.
     */
    private static final java.util.concurrent.ExecutorService BG_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "checkmate-bg");
                thread.setPriority(Thread.NORM_PRIORITY);
                return thread;
            });

    /** Guards against overlapping cache loads (onResume + reload tap + menu close). */
    private boolean isLoadingLocalData = false;

    private static final String PREFS_NAME = "donation_prefs";
    private static final String KEY_LAST_SHOWN = "donation_last_shown";


    //-------------------------------------------------------------------------------
    // Reload Content after getting back to Main window
    //-------------------------------------------------------------------------------
    @Override
    public void onResume() {
        super.onResume();

        SpeedLog.begin("REFRESH");
        SpeedLog.note("REFRESH", "onResume() entered (local cache + cached-chart rebuild)");

        // Check if Theme was changed
        String theme = sharedPref.getString(SettingsActivity.KEY_PREF_COLOR_THEME, "");
        if (!currentTheme.equals(theme))
            recreate();

        // start Program
        startProgram();
        SpeedLog.lap("REFRESH", "startProgram() returned to the UI thread");

        animateRefreshButton(this);

        // Wähle ein View als Parent, z. B. die Root-Layout ID
        View coordinator = findViewById(R.id.main_layout);
        showCoffeeDonationSnackbar(coordinator);

        SpeedLog.lap("REFRESH", "onResume() finished");
    }

    //-------------------------------------------------------------------------------
    // Start Program
    //-------------------------------------------------------------------------------
    @Override
    public void onCreate(Bundle savedInstanceState) {
        SpeedLog.begin("STARTUP");
        SpeedLog.note("STARTUP", "onCreate() entered");

        PreferenceManager.setDefaultValues(this, R.xml.preferences, false);
        sharedPref = PreferenceManager.getDefaultSharedPreferences(this);
        String initialTheme = sharedPref.getString(SettingsActivity.KEY_PREF_COLOR_THEME, "bright");
        if ("bright".equals(initialTheme)) {
            setTheme(R.style.AppTheme_bright);
        } else {
            setTheme(R.style.AppTheme_dark);
        }

        androidx.core.splashscreen.SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        SpeedLog.lap("STARTUP", "prefs + theme + splash installed + super.onCreate()");
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(true);


        rotateAnimation = new RotateAnimation(0, 360, Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        rotateAnimation.setDuration((long) 2 * 500);
        rotateAnimation.setRepeatCount(Animation.INFINITE);

        // Set Class for handling a crash
        Thread.setDefaultUncaughtExceptionHandler(new MyExceptionHandler(this, MainActivity.class));

        initNightscoutURL = false;

        // Set Theme if changed
        currentTheme = sharedPref.getString("currentTheme", "bright");

        String theme = sharedPref.getString(SettingsActivity.KEY_PREF_COLOR_THEME, "bright");
        if (!currentTheme.equals(theme)) {
            // Update current Theme
            sharedPref.edit().putString("currentTheme", theme).apply();
        }
        setAppTheme(theme);

        boolean isDark = "dark".equals(theme);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(!isDark);

        setContentView(R.layout.activity_main);
        SpeedLog.lap("STARTUP", "setContentView(activity_main) inflated");

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_layout), (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        Toolbar myToolbar = findViewById(R.id.my_toolbar);
        setSupportActionBar(myToolbar);
        
        Drawable owlIcon = ResourcesCompat.getDrawable(getResources(), R.drawable.ic_action_checkmateactionbarowl_black2, getTheme());
        if (owlIcon != null) {
            Drawable wrappedIcon = DrawableCompat.wrap(owlIcon);
            int tintColor = isDark ? Color.WHITE : Color.parseColor("#012D37");
            DrawableCompat.setTint(wrappedIcon, tintColor);
            getSupportActionBar().setIcon(wrappedIcon);
        } else {
            getSupportActionBar().setIcon(R.drawable.ic_action_checkmateactionbarowl_black2);
        }

        if (isDark) {
            myToolbar.setTitleTextColor(Color.WHITE);
            myToolbar.setPopupTheme(androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark);
        } else {
            myToolbar.setTitleTextColor(Color.parseColor("#012D37"));
            myToolbar.setPopupTheme(androidx.appcompat.R.style.ThemeOverlay_AppCompat_Light);
        }

        // Notification Alarm Scheduler
        if (sharedPref.getBoolean(SettingsActivity.KEY_PREF_SWITCH_NOTIFICAION, true)) {
            AlarmScheduler.schedule(this, sharedPref);
        }

        // POST_NOTIFICATIONS Permission abfragen (Android 13+)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    this, android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                androidx.core.app.ActivityCompat.requestPermissions(
                        this,
                        new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                        1001
                );
            }
        }

        // NEU: Android 12+ Exact Alarm Permission prüfen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (!alarmManager.canScheduleExactAlarms()) {
                Intent exactAlarmIntent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                exactAlarmIntent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(exactAlarmIntent);
            }
        }

        PowerManager pwrm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            boolean isIgnoring = pwrm.isIgnoringBatteryOptimizations(getPackageName());
            if (!isIgnoring) {
                new AlertDialog.Builder(this)
                        .setTitle("Battery Optimization")
                        .setMessage("To receive alerts reliably, please disable battery optimization for CheckMate.")
                        .setPositiveButton("Settings", (p1, p2) -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                            }
                        })
                        .setNegativeButton("Later", null)
                        .show();
            }
        }

        SpeedLog.lap("STARTUP", "onCreate() finished (first frame not drawn yet)");
    }

    public void setAppTheme(String theme) {
        switch (theme) {
            case "bright":
                setTheme(R.style.AppTheme_bright);
                break;
            case "dark":
                setTheme(R.style.AppTheme_dark);
                break;
//            case "blue":
//                setTheme(R.style.AppTheme_Blue);
//                break;
//            case "green":
//                setTheme(R.style.AppTheme_Green);
//                break;
//            case "violet":
//                setTheme(R.style.AppTheme_Violet);
//                break;
            default:
                break;
        }
    }

    public void startProgram() {
        SpeedLog.note("LOCAL", "startProgram() entered");

        //-------------------------------------------------------------------------------
        // Horizontal Screen Size Setting : Guideline Position (Default is 81 percent for Nexus5X)
        //-------------------------------------------------------------------------------
        float guidelinePosition = Float.parseFloat(sharedPref.getString(SettingsActivity.KEY_PREF_SCREEN_RATIO_GUIDELINE_GMI_HBA1C, "81"));
        Guideline guideLine = (Guideline) findViewById(R.id.guideline5);
        ConstraintLayout.LayoutParams params = (ConstraintLayout.LayoutParams) guideLine.getLayoutParams();
        params.guidePercent = guidelinePosition / 100;
        guideLine.setLayoutParams(params);

        //-------------------------------------------------------------------------------
        // Load local copy of glucose data off the UI thread, then refresh from Nightscout
        //-------------------------------------------------------------------------------
        loadLocalData();
    }

    //-------------------------------------------------------------------------------
    // Reads the cache AND aggregates it on a background thread, so the first frame can
    // be drawn immediately. Only the chart building itself needs the UI thread.
    //-------------------------------------------------------------------------------
    private void loadLocalData() {
        if (isLoadingLocalData) {
            return;
        }
        isLoadingLocalData = true;

        SpeedLog.begin("LOCAL");
        BG_EXECUTOR.execute(() -> {
            ArrayList<GlucoseEntry> cached = null;
            CalcHba1c calc = null;
            try {
                cached = GlucoseCacheStore.read(getApplicationContext());
                if (cached != null && !cached.isEmpty()) {
                    calc = computeHba1c(cached);
                } else {
                    SpeedLog.note("LOCAL", "no local cache available");
                }
            } catch (Exception e) {
                SpeedLog.note("LOCAL", "cache read failed: " + e);
            }

            final ArrayList<GlucoseEntry> finalCached = cached;
            final CalcHba1c finalCalc = calc;
            runOnUiThread(() -> {
                isLoadingLocalData = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                if (finalCalc != null) {
                    glucoseDataRawStore = finalCached;
                    lastDate = finalCached.get(0);
                    calcHba1c = finalCalc;

                    SpeedLog.begin("CHART");
                    createCharts(finalCalc);
                    SpeedLog.lap("CHART", "createCharts() total (6 MPAndroidChart views)");
                }
                SpeedLog.lap("LOCAL", "cache read [bg thread] + all charts built [UI thread]");

                refreshFromNetwork();
            });
        });
    }

    //-------------------------------------------------------------------------------
    // HbA1c + averages. Pure number crunching -> safe to run off the UI thread.
    //-------------------------------------------------------------------------------
    private CalcHba1c computeHba1c(ArrayList<GlucoseEntry> data) {
        SpeedLog.begin("CALC");
        CalcHba1c calc = new CalcHba1c(data);
        calc.CalcHba1c(this);
        SpeedLog.lap("CALC", "CalcHba1c.CalcHba1c() -> " + calc.getHba1cData().size()
                + " day buckets from " + data.size() + " readings");

        calc.CalcAverageHba1c(calc.getHba1cData(),
                parseInt(sharedPref.getString(SettingsActivity.KEY_PREF_HBA1C_DAYS, "90")));
        SpeedLog.lap("CALC", "CalcHba1c.CalcAverageHba1c()");
        return calc;
    }

    //-------------------------------------------------------------------------------
    // Goto Nightscout and download data + reload local saved data
    //-------------------------------------------------------------------------------
    private void refreshFromNetwork() {

        //-------------------------------------------------------------------------------
        // Goto Nightscout and download data + reload local saved data
        //-------------------------------------------------------------------------------

        // Check if Network Connection is up to Date
        if (isNetworkConnected()) {

            // Load saved settings from shared preferences
            SharedPreferences.Editor editor = sharedPref.edit();

            // Check if nightscout website is already set in preferences
            // Get the URL string from settings
            String nightscoutURLPref = sharedPref.getString(SettingsActivity.KEY_PREF_NIGHTSCOUT_URL, ""); // Does not work right now
            String nightscoutTokenPref = sharedPref.getString(SettingsActivity.KEY_PREF_NIGHTSCOUT_TOKEN, ""); // Does not work right now

            if ((nightscoutURLPref.equals("Enter your Nightscout URL here (https://YOUR_NIGHTSCOUTPAGE.herokuapp.com/)")) && !initNightscoutURL) {
                initNightscoutURL = true;
                AlertDialog.Builder alertName = new AlertDialog.Builder(this);
                final EditText editTextName1 = new EditText(this);

                alertName.setTitle("Enter your Nightscout Webpage:");
                alertName.setMessage("(https://YOURWEBPAGE.com)");
                // titles can be used regardless of a custom layout or not
                alertName.setView(editTextName1);
                LinearLayout layoutName = new LinearLayout(this);
                layoutName.setOrientation(LinearLayout.VERTICAL);
                layoutName.addView(editTextName1); // displays the user input bar
                alertName.setView(layoutName);

                alertName.setPositiveButton("Enter", (dialog, whichButton) -> {
                    editor.putString(SettingsActivity.KEY_PREF_NIGHTSCOUT_URL, editTextName1.getText().toString());
                    editor.apply();
                });

                alertName.show(); // display the dialog

                // Input Token Dialog

                AlertDialog.Builder alertName2 = new AlertDialog.Builder(this);
                final EditText editTextName2 = new EditText(this);
                alertName2.setTitle("Enter your Nightscout Access Token:");
                alertName2.setMessage("XX-XXXXXXXX");
                alertName2.setView(editTextName2);
                LinearLayout layoutName2 = new LinearLayout(this);
                layoutName2.setOrientation(LinearLayout.VERTICAL);
                layoutName2.addView(editTextName2); // displays the user input bar
                alertName2.setView(layoutName2);

                alertName2.setPositiveButton("Enter", (dialog, whichButton) -> {
                    editor.putString(SettingsActivity.KEY_PREF_NIGHTSCOUT_TOKEN, editTextName2.getText().toString());
                    editor.apply();
                    startProgram();
                });
                alertName2.setNegativeButton("Without Token", (dialog, whichButton) -> startProgram());

                alertName2.show(); // display the dialog

            } else if (!isSyncServiceRunning) {
                // Max number of data points to receive from Nightscout
                int nightscoutMaxDataPoints = parseInt(sharedPref.getString(SettingsActivity.KEY_PREF_DATA_POINTS, "30000"));
                String sinceDate = "2015-08-28";
                if (lastDate != null && nightscoutMaxDataPoints <= glucoseDataRawStore.size()) {
                    sinceDate = lastDate.dateString;
                }
                if (lastDate != null) {
                    if (new Date().getTime() - lastDate.date.getTime() < 5 * 60 * 1000) {
                        // No need to check for new data if, latest record is less than 5 minutes old
                        return;
                    }
                }

                buttonSync = this.findViewById(R.id.action_reload);
                // Save start time before executing task
                syncStartTime = System.currentTimeMillis();
                if (buttonSync != null) {
                    buttonSync.startAnimation(rotateAnimation);
                }
                // Enter String to Nightscout Data
                // Data formation example : https://github.com/nightscout/cgm-remote-monitor/blob/master/swagger.json
                String url = nightscoutURLPref + "/api/v1/entries/sgv.csv?count=" + nightscoutMaxDataPoints + "&find[dateString][$gt]=" + sinceDate; // All Data
                // Add token if necessary
                if (!nightscoutTokenPref.equals("Enter your token here for the readable role at your nightscout page."))
                    url = url + "&token=" + nightscoutTokenPref;
                //String url = nightscoutURLPref + "/api/v1/entries/sgv.csv?count=100000&find[dateString][$gt]=2015-08-28"; // Short Dataset
                //String urlVeryShort = nightscoutURLPref + "/api/v1/entries/sgv.csv"; // Very Short Dataset

                Toast.makeText(this, "Connecting to " + nightscoutURLPref, Toast.LENGTH_SHORT).show();

                // Try to get data from Nightscout
                SpeedLog.begin("NET");
                SpeedLog.note("NET", "HTTP GET started (max " + nightscoutMaxDataPoints
                        + " points, find[dateString][$gt]=" + sinceDate + ")");
                ReadGlucoseEntry task = new ReadGlucoseEntry(this);
                isSyncServiceRunning = true;
                task.execute(url);
            }
        }
    }

    //-------------------------------------------------------------------------------
    // Return data if possible from Nightscout and calculate Values
    //-------------------------------------------------------------------------------
    @Override
    public void processFinish(ArrayList<GlucoseEntry> glucoseDataRaw, boolean saveData) {
        SpeedLog.note("DATA", "processFinish(saveData=" + saveData + ", size="
                + (glucoseDataRaw == null ? -1 : glucoseDataRaw.size()) + ")");

        if (glucoseDataRaw == null || glucoseDataRaw.isEmpty()) {
            if (glucoseDataRaw != null) {
                Toast.makeText(this, "No Glucose Data found at the provided Nightscout URL..", Toast.LENGTH_SHORT).show();
            }
            finishSyncCycle(saveData);
            return;
        }

        if (saveData) {
            glucoseDataRaw.addAll(glucoseDataRawStore);
            glucoseDataRawStore = glucoseDataRaw;
        } else {
            glucoseDataRawStore = glucoseDataRaw;
        }
        lastDate = glucoseDataRaw.get(0);
        Toast.makeText(this, "Nightscout data received..", Toast.LENGTH_SHORT).show();

        //-------------------------------------------------------------------------------
        // Save Glucose Data to local file for faster startup (in separate thread)
        //-------------------------------------------------------------------------------
        if (saveData) {
            int nightscoutMaxDataPoints = parseInt(sharedPref.getString(SettingsActivity.KEY_PREF_DATA_POINTS, "30000"));
            while (glucoseDataRawStore.size() > nightscoutMaxDataPoints) {
                glucoseDataRawStore.remove(glucoseDataRawStore.size() - 1);
            }
            SaveGlucoseData save = new SaveGlucoseData(this, this, glucoseDataRawStore);
            save.execute();
        }

        //-------------------------------------------------------------------------------
        // Calculate HbA1c (background) and only then build the charts (UI thread)
        //-------------------------------------------------------------------------------
        final ArrayList<GlucoseEntry> store = glucoseDataRawStore;
        BG_EXECUTOR.execute(() -> {
            final CalcHba1c calc = computeHba1c(store);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                calcHba1c = calc;

                SpeedLog.begin("CHART");
                createCharts(calc);
                SpeedLog.lap("CHART", "createCharts() total (6 MPAndroidChart views)");

                finishSyncCycle(saveData);
            });
        });
    }

    private void finishSyncCycle(boolean saveData) {
        if (saveData) {
            SpeedLog.lap("NET", "network download + CSV parse + rebuild of all charts");
            isSyncServiceRunning = false;
        }
        if (buttonSync != null) {
            buttonSync.clearAnimation();
        }



    }

    public void createCharts(CalcHba1c calcHba1c) {

        //-------------------------------------------------------------------------------
        // Create Line Chart
        //-------------------------------------------------------------------------------
        LineChartClass lineChart = new LineChartClass(this, calcHba1c.getHba1cData(), calcHba1c.daysGoingBackCount);
        lineChart.createChart(calcHba1c.getHba1cData().size() - 1, true);
        lineChart.mChart.moveViewToX(calcHba1c.getHba1cData().size());
        SpeedLog.lap("CHART", "LineChartClass");
        //-------------------------------------------------------------------------------
        //Create Line Average Chart
        //-------------------------------------------------------------------------------
        LineChartAvgClass lineAvgChart = new LineChartAvgClass(this, calcHba1c.getHba1cData(), calcHba1c.getHba1cAverageData());
        lineAvgChart.createChart(false);
        // Get Y Max and Min from Line Chart
        YAxis YAxisLeft = lineChart.mChart.getAxisLeft();
        lineAvgChart.left.setAxisMaximum(YAxisLeft.mAxisMaximum);
        lineAvgChart.left.setAxisMinimum(YAxisLeft.mAxisMinimum);
        SpeedLog.lap("CHART", "LineChartAvgClass");

        //-------------------------------------------------------------------------------
        // Create Low Events Line Chart
        //-------------------------------------------------------------------------------
        LowLineChartClass lowLineChart = new LowLineChartClass(this, calcHba1c.getHba1cData(), calcHba1c.daysGoingBackCount);
        lowLineChart.createChart(calcHba1c.getHba1cData().size() - 1, true);
        lowLineChart.mChart.moveViewToX(calcHba1c.getHba1cData().size());
        SpeedLog.lap("CHART", "LowLineChartClass");

        //-------------------------------------------------------------------------------
        // Create Bar Chart
        //-------------------------------------------------------------------------------
        BarChartClass barChart = new BarChartClass(this, calcHba1c.getHba1cData());
        barChart.createChart(calcHba1c.getHba1cData().size() - 1, true);
        barChart.bChart.moveViewToX(calcHba1c.getHba1cData().size());
        SpeedLog.lap("CHART", "BarChartClass");
        //-------------------------------------------------------------------------------
        // Create Bar Average Chart
        //-------------------------------------------------------------------------------
        BarChartAvgClass barAvgChart = new BarChartAvgClass(this, calcHba1c.getHba1cData(), calcHba1c.getHba1cAverageData());
        barAvgChart.createChart(calcHba1c.nDays, false);
        //Get Y Max and Min from Bar Chart
        YAxis bYAxisLeft = barChart.bChart.getAxisLeft();
        barAvgChart.bLeft.setAxisMaximum(bYAxisLeft.mAxisMaximum);
        barAvgChart.bLeft.setAxisMinimum(bYAxisLeft.mAxisMinimum);
        SpeedLog.lap("CHART", "BarChartAvgClass");

        //-------------------------------------------------------------------------------
        // Create Day Line Chart
        //-------------------------------------------------------------------------------
        // Create Statistics (Mean and % in Range)
        CalcDayLineChartStats calcDayLineChartStats = new CalcDayLineChartStats(calcHba1c.getGlucoseData());

        int meanDays = parseInt(sharedPref.getString(KEY_PREF_MEAN_DAYS, "7"));
        calcDayLineChartStats.CalcMedian(meanDays);

        DayLineChartClass dayLineChart = new DayLineChartClass(this, calcHba1c.getHba1cData(), calcHba1c.getGlucoseData(), calcDayLineChartStats);
        dayLineChart.createChart(calcHba1c.getHba1cData().size() - 1, true, calcHba1c.sgvMin, calcHba1c.sgvMax);
        SpeedLog.lap("CHART", "DayLineChartClass + CalcDayLineChartStats");

        //-------------------------------------------------------------------------------
        // Synchronize line and bar chart with ChartSync
        //-------------------------------------------------------------------------------
        ChartSync chartSync = new ChartSync();
        chartSync.add(lineChart.mChart);
        chartSync.add(lowLineChart.mChart);
        chartSync.add(barChart.bChart);

        SelectionBandView band = findViewById(R.id.selectionBand);
        band.attach(lineChart.mChart);
        chartSync.onSynced = band::invalidate;
        band.select(calcHba1c.getHba1cData().size() - 1, true);

        OnChartValueSelectedListener daySelected = new OnChartValueSelectedListener() {
            @Override
            public void onValueSelected(Entry e, Highlight h) {
                SpeedLog.begin("SELECT");
                int x = (int) e.getX();
                band.select(x, true);
                lineChart.createChart(x, true);
                lineAvgChart.createChart(false);

                lowLineChart.createChart(x, true);

                barChart.createChart(x, true);
                barAvgChart.createChart(calcHba1c.nDays, false);

                dayLineChart.createChart(x, true, calcHba1c.sgvMin, calcHba1c.sgvMax);
                SpeedLog.lap("SELECT", "1 tap on chart -> all 6 charts rebuilt");
                lineChart.mChart.post(() -> chartSync.syncFrom(lineChart.mChart));
            }

            @Override
            public void onNothingSelected() {
            }
        };

        OnChartValueSelectedListener avgSelected = new OnChartValueSelectedListener() {
            @Override
            public void onValueSelected(Entry e, Highlight h) {
                int x = (int) e.getX();
                band.select(x, true);
                lineChart.createChart(x, false);
                lineAvgChart.createChart(true);

                lowLineChart.createChart(x, false);

                barChart.createChart(x, false);
                barAvgChart.createChart(calcHba1c.nDays, true);

                int meanDays = parseInt(sharedPref.getString(KEY_PREF_MEAN_DAYS, "7"));
                calcDayLineChartStats.CalcMedian(meanDays);
                dayLineChart.createMeanChart();
                lineChart.mChart.post(() -> chartSync.syncFrom(lineChart.mChart));
            }

            @Override
            public void onNothingSelected() {
            }
        };

        lineChart.mChart.setOnChartValueSelectedListener(daySelected);
        lowLineChart.mChart.setOnChartValueSelectedListener(daySelected);
        barChart.bChart.setOnChartValueSelectedListener(daySelected);

        lineAvgChart.mAChart.setOnChartValueSelectedListener(avgSelected);
        barAvgChart.bAvgChart.setOnChartValueSelectedListener(avgSelected);


        //-------------------------------------------------------------------------------
        // Start Notification Alarm
        //-------------------------------------------------------------------------------
        if (sharedPref.getBoolean(SettingsActivity.KEY_PREF_SWITCH_NOTIFICAION, true)) {
            AlarmScheduler.schedule(this, sharedPref);
        } else {
            AlarmScheduler.cancel(this);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationManager mNotificationManager =
                        (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                mNotificationManager.deleteNotificationChannel("10001");
            }
        }

        // Fire notification (only for testing)
        //NotificationHelper notificationHelper = new NotificationHelper(this);
        //notificationHelper.createNotification();

        //-------------------------------------------------------------------------------
        // Speed check: ask the framework to report the fully drawn time
        //-------------------------------------------------------------------------------
        View speedRoot = findViewById(R.id.main_layout);
        if (speedRoot != null) {
            speedRoot.post(() -> {
                SpeedLog.note("STARTUP", "reportFullyDrawn() -> charts are on screen");
                reportFullyDrawn();
            });
        }
    }

    private boolean isNetworkConnected() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        return cm.getActiveNetworkInfo() != null;
    }


    //-------------------------------------------------------------------------------
    // Options Menu
    //-------------------------------------------------------------------------------
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuInflater inflater = getMenuInflater();
        inflater.inflate(R.menu.menu, menu);
        return true;
    }

    //-------------------------------------------------------------------------------
    // Options Menu Selected
    //-------------------------------------------------------------------------------
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        if (item.getItemId() == R.id.action_aboutCheckmate) {
            Intent intent_settings_about = new Intent(this, SettingsAboutActivity.class);
            startActivity(intent_settings_about);
            return true;
        }
        if (item.getItemId() == R.id.action_settings) {
            Intent intent_settings = new Intent(this, SettingsActivity.class);
            startActivity(intent_settings);
            return true;
        }

        if (item.getItemId() == R.id.action_export_data) {
            if (calcHba1c == null) {
                Toast.makeText(this, "No data available to export", Toast.LENGTH_SHORT).show();
                return true;
            }
            // Pass the actual data list from your calcHba1c object
            String path = ExportManager.exportHba1cToCSV(this, calcHba1c.getHba1cData());

            if (path != null) {
                ExportManager.shareFile(this, path);
            } else {
                Toast.makeText(this, "No data available to export", Toast.LENGTH_SHORT).show();
            }
            return true;
        }

        if (item.getItemId() == R.id.action_reload) {
            // User chose the "Favorite" action, mark the current item
            // as a favorite...
            startProgram();

            return true;
        }
        if (item.getItemId() == R.id.action_clear_data) {
            // Clear data storage synchronously so the recreate() below cannot race the delete.
            GlucoseCacheStore.clear(this);
            glucoseDataRawStore = new ArrayList<>();
            calcHba1c = null;
            lastDate = null;
            recreate();
            return true;
        }
        // If we got here, the user's action was not recognized.
        // Invoke the superclass to handle it.
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onOptionsMenuClosed(Menu menu) {
        startProgram();
    }

//    public static Date gmtToLocalDate(Date date) {
//        String timeZone = Calendar.getInstance().getTimeZone().getID();
//        Date local = new Date(date.getTime() + TimeZone.getTimeZone(timeZone).getOffset(date.getTime()));
//        return local;
//    }


    public void onDaysButtonClick(View view) {
        if (calcHba1c == null) {
            // Charts are still being built on the background thread.
            return;
        }

        // Days Array
        int[] daysArray = new int[]{7, 15, 31};

        // Get days from Shared Preferences
        int meanDays = parseInt(sharedPref.getString(KEY_PREF_MEAN_DAYS, "7"));

        // Get next element from array
        int nextDays = daysArray[0];
        boolean found = false;
        for (int i = 0; i < daysArray.length; i++) {
            if (meanDays == daysArray[i]) {
                nextDays = daysArray[(i + 1) % daysArray.length];
                found = true;
                break;
            }
        }
        if (!found) {
            for (int d : daysArray) {
                if (d > meanDays) {
                    nextDays = d;
                    break;
                }
            }
        }
        meanDays = nextDays;

        // Store Number of Days in Shared Preferences
        sharedPref.edit().putString(KEY_PREF_MEAN_DAYS, String.valueOf(meanDays)).apply();

        CalcDayLineChartStats calcDayLineChartStats = new CalcDayLineChartStats(calcHba1c.getGlucoseData());
        calcDayLineChartStats.CalcMedian(meanDays);

        DayLineChartClass dayLineChart = new DayLineChartClass(this, calcHba1c.getHba1cData(), calcHba1c.getGlucoseData(), calcDayLineChartStats);
        dayLineChart.createMeanChart();
    }

    public void animateRefreshButton(Activity context) {
        // https://stackoverflow.com/questions/28840815/menu-item-animation-rotate-indefinitely-its-custom-icon
        Handler handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(() -> {
            buttonSync = context.findViewById(R.id.action_reload);
            if (buttonSync != null && isSyncServiceRunning) {
                buttonSync.startAnimation(rotateAnimation);
            } else if (buttonSync != null) {
                buttonSync.clearAnimation();
            }
        }, 100);
    }



    private void showCoffeeDonationSnackbar(View parentView) {
        if (!shouldShowDonationSnackbar()) return;

        String message = "Enjoying the app? Donate me a coffee to support its growth! ☕";

        Snackbar snackbar = Snackbar.make(parentView, message, Snackbar.LENGTH_INDEFINITE);

        // Snackbar an den Button binden
        //snackbar.setAnchorView(anchorView);

        setLastShownSnackbar(); // optional

        snackbar.setAction("DONATE", v -> {
            String url = "https://www.paypal.com/ncp/payment/45ZZ36ESHSZNS";
            parentView.getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            snackbar.dismiss();
        });

        snackbar.setActionTextColor(Color.parseColor("#2A9D8F"));
        snackbar.show();
    }

    // Prüfen, ob die Erinnerung angezeigt werden soll
    private boolean shouldShowDonationSnackbar() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        long lastShown = prefs.getLong(KEY_LAST_SHOWN, 0);
        long now = System.currentTimeMillis();
        long threeMonthsMillis = 1000L * 60 * 60 * 24 * 30 * 3; // ca. 3 Monate
        return now - lastShown > threeMonthsMillis;
    }

    // Zeitstempel speichern
    private void setLastShownSnackbar() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putLong(KEY_LAST_SHOWN, System.currentTimeMillis()).apply();
    }

}
