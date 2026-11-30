package com.example.a20210207_checkmate2;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.PreferenceManager;

import com.example.a20210207_checkmate2.BuildConfig;

public class SettingsAboutActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);

        SharedPreferences sharedPref = PreferenceManager.getDefaultSharedPreferences(this);
        String theme = sharedPref.getString(SettingsActivity.KEY_PREF_COLOR_THEME, "bright");
        setAppTheme(theme);
        boolean isDark = "dark".equals(theme);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(!isDark);

        setContentView(R.layout.activity_settings_about);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.about_layout), (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        //Activate Hyperlink at About Checkmate Screen
        setupHyperlink();
        setupDonateButtons();
    }

    public void setAppTheme(String theme) {
        switch (theme) {
            case "bright":
                setTheme(R.style.AppTheme_bright);
                break;
            case "dark":
                setTheme(R.style.AppTheme_dark);
                break;
            default:
                setTheme(R.style.AppTheme_bright);
                break;
        }
    }

    private void setupHyperlink() {
        TextView linkTextView = findViewById(R.id.linkToCheckmate);
        linkTextView.setMovementMethod(LinkMovementMethod.getInstance());
    }

    private void setupDonateButtons() {

        Button btn1 = findViewById(R.id.buttonDonate1);
        btn1.setOnClickListener(v -> {
            String url = "https://www.paypal.com/ncp/payment/8T3VKNJWEZY6L";
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        });


        Button btn2 = findViewById(R.id.buttonDonate2);
        btn2.setOnClickListener(v -> {
            String url = "https://www.paypal.com/ncp/payment/SDR8V34ARKT28";
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        });

        Button btn3 = findViewById(R.id.buttonDonate3);
        btn3.setOnClickListener(v -> {
            String url = "https://www.paypal.com/ncp/payment/F5FFYQUHQ9UTC";
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        });

        Button btnPayPal = findViewById(R.id.buttonDonate);
        btnPayPal.setOnClickListener(v -> {
            String url = "https://www.paypal.com/ncp/payment/45ZZ36ESHSZNS";
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        });

        //Get Build Version Name for About SkinSafe page
        TextView tvVersion = findViewById(R.id.textVersion);
        if (tvVersion != null) {
            tvVersion.setText(BuildConfig.VERSION_NAME);
        }

    }
}
