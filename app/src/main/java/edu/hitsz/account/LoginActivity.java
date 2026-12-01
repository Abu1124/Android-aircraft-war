package edu.hitsz.account;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.net.ApiClient;
import edu.hitsz.net.ApiException;
import edu.hitsz.net.ServerConfig;
import edu.hitsz.net.Session;

/** Optional account page: players may stay logged out and only use the local leaderboard. */
public final class LoginActivity extends Activity {
    private EditText server, username, password, nickname;
    private TextView status, sessionInfo;
    private Button submit, logout;
    private boolean registerMode, busy;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_login);
        getWindow().getDecorView().post(() -> {
            android.view.WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) bars.setSystemBarsAppearance(
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        });
        server = findViewById(R.id.login_server);
        username = findViewById(R.id.login_username);
        password = findViewById(R.id.login_password);
        nickname = findViewById(R.id.login_nickname);
        status = findViewById(R.id.login_status);
        sessionInfo = findViewById(R.id.login_session);
        submit = findViewById(R.id.login_submit);
        logout = findViewById(R.id.login_logout);
        server.setText(ServerConfig.getBaseUrl(this));

        findViewById(R.id.login_back).setOnClickListener(v -> finish());
        ((RadioGroup) findViewById(R.id.login_mode)).setOnCheckedChangeListener((group, checkedId) -> {
            registerMode = checkedId == R.id.login_mode_register;
            nickname.setVisibility(registerMode ? View.VISIBLE : View.GONE);
            submit.setText(registerMode ? R.string.register : R.string.login);
            status.setText("");
        });
        findViewById(R.id.login_test).setOnClickListener(v -> testConnection());
        submit.setOnClickListener(v -> submit());
        logout.setOnClickListener(v -> {
            Session.clear(this);
            password.setText("");
            status.setText("");
            refreshSession();
        });
        refreshSession();
    }

    private void refreshSession() {
        if (Session.isLoggedIn(this)) {
            sessionInfo.setText(getString(R.string.session_current,
                    Session.getNickname(this), Session.getUsername(this)));
            logout.setVisibility(View.VISIBLE);
        } else {
            sessionInfo.setText(R.string.session_none);
            logout.setVisibility(View.GONE);
        }
    }

    private boolean rememberServer() {
        String value = server.getText().toString().trim();
        if (value.isEmpty()) {
            server.setError(getString(R.string.server_error));
            return false;
        }
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            server.setError(getString(R.string.server_error_prefix));
            return false;
        }
        // Saved before every call, so a new address applies to the next request immediately.
        ServerConfig.setBaseUrl(this, value);
        return true;
    }

    private void testConnection() {
        if (busy || !rememberServer()) return;
        busy = true;
        status.setText(R.string.connecting);
        ApiClient.get().get(this, "/health", new ApiClient.Callback() {
            @Override public void onSuccess(JSONObject data) {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                status.setText(getString(R.string.health_ok, data.optString("serverTime", "")));
            }

            @Override public void onError(ApiException error) {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                status.setText(error.getMessage());
            }
        });
    }

    private void submit() {
        if (busy || !rememberServer()) return;
        String name = username.getText().toString().trim();
        String pass = password.getText().toString();
        String nick = nickname.getText().toString().trim();
        if (name.isEmpty()) {
            username.setError(getString(R.string.username_error));
            return;
        }
        if (pass.isEmpty()) {
            password.setError(getString(R.string.password_error));
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("username", name);
            body.put("password", pass);
            if (registerMode && !nick.isEmpty()) body.put("nickname", nick);
        } catch (JSONException error) {
            status.setText(R.string.bad_request);
            return;
        }
        busy = true;
        submit.setEnabled(false);
        status.setText(registerMode ? R.string.registering : R.string.logging_in);
        String path = registerMode ? "/auth/register" : "/auth/login";
        ApiClient.get().post(this, path, body, new ApiClient.Callback() {
            @Override public void onSuccess(JSONObject data) {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                submit.setEnabled(true);
                long userId = data.optLong("userId", 0L);
                String account = data.optString("username", name);
                String shown = data.optString("nickname", account);
                Session.save(LoginActivity.this, userId, account, shown);
                Toast.makeText(LoginActivity.this,
                        registerMode ? R.string.register_ok : R.string.login_ok,
                        Toast.LENGTH_SHORT).show();
                finish();
            }

            @Override public void onError(ApiException error) {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                submit.setEnabled(true);
                status.setText(error.getMessage());
            }
        });
    }
}
