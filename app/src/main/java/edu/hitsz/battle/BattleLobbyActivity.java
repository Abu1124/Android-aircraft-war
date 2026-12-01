package edu.hitsz.battle;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import edu.hitsz.account.LoginActivity;
import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.application.GameActivity;
import edu.hitsz.net.BattleClient;
import edu.hitsz.net.OnlineUser;
import edu.hitsz.net.ServerConfig;
import edu.hitsz.net.Session;

/** 联机大厅：连上 WebSocket、展示在线玩家、发起或被邀请对战。 */
public final class BattleLobbyActivity extends Activity implements BattleClient.Listener {
    private final List<OnlineUser> users = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TextView status, serverLabel, accountLabel;
    private Button loginButton;
    private AlertDialog inviteDialog;
    private boolean startingBattle;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_battle_lobby);
        getWindow().getDecorView().post(() -> {
            android.view.WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) bars.setSystemBarsAppearance(
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        });
        status = findViewById(R.id.battle_status);
        serverLabel = findViewById(R.id.battle_server);
        accountLabel = findViewById(R.id.battle_account);
        loginButton = findViewById(R.id.battle_login);
        serverLabel.setText(getString(R.string.battle_server, ServerConfig.getBaseUrl(this)));

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        ListView list = findViewById(R.id.battle_users);
        list.setEmptyView(findViewById(R.id.battle_empty));
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> invite(users.get(position)));

        findViewById(R.id.battle_back).setOnClickListener(v -> leaveLobby());
        loginButton.setOnClickListener(v -> startActivity(new Intent(this, LoginActivity.class)));
    }

    @Override protected void onResume() {
        super.onResume();
        if (!Session.isLoggedIn(this)) {
            showLoginPrompt();
            return;
        }
        loginButton.setVisibility(View.GONE);
        accountLabel.setText(getString(R.string.cloud_account, Session.getNickname(this)));
        status.setText(R.string.battle_connecting);
        BattleClient.get().setListener(this);
        BattleClient.get().connect(this, Session.getUserId(this));
    }

    @Override protected void onDestroy() {
        BattleClient.get().clearListener(this);
        if (inviteDialog != null) {
            inviteDialog.dismiss();
            inviteDialog = null;
        }
        super.onDestroy();
    }

    @Override protected void onPause() {
        BattleClient.get().clearListener(this);
        if (inviteDialog != null) inviteDialog.dismiss();
        super.onPause();
    }

    @Override protected void onStop() {
        if (!startingBattle) BattleClient.get().disconnect();
        super.onStop();
    }

    @Override public void onBackPressed() { leaveLobby(); }

    private void showLoginPrompt() {
        loginButton.setVisibility(View.VISIBLE);
        accountLabel.setText(R.string.session_none);
        status.setText(R.string.battle_need_login);
    }

    private void leaveLobby() {
        BattleClient.get().disconnect();
        finish();
    }

    private void invite(OnlineUser target) {
        if (!BattleClient.get().isConnected()) {
            Toast.makeText(this, R.string.battle_not_connected, Toast.LENGTH_SHORT).show();
            return;
        }
        if (BattleClient.get().invite(target.getUserId())) {
            status.setText(getString(R.string.battle_invited_waiting, target.getNickname()));
        } else {
            Toast.makeText(this, R.string.battle_not_connected, Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onOnlineList(List<OnlineUser> incoming) {
        long self = Session.getUserId(this);
        users.clear();
        adapter.clear();
        for (OnlineUser user : incoming) {
            if (user.getUserId() == self) continue;
            users.add(user);
            adapter.add(getString(R.string.battle_online_user, user.getNickname(), user.getUserId()));
        }
        status.setText(getString(R.string.battle_online_count, users.size()));
    }

    @Override public void onInvited(long battleId, long fromUserId, String fromNickname) {
        if (inviteDialog != null) return;
        inviteDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.battle_invite_title)
                .setMessage(getString(R.string.battle_invite_message, fromNickname))
                .setCancelable(false)
                .setPositiveButton(R.string.battle_accept, (dialog, which) -> {
                    inviteDialog = null;
                    BattleClient.get().accept(battleId);
                })
                .setNegativeButton(R.string.battle_reject, (dialog, which) -> {
                    inviteDialog = null;
                    BattleClient.get().reject(battleId);
                })
                .create();
        inviteDialog.setOnDismissListener(dialog -> { if (inviteDialog == dialog) inviteDialog = null; });
        inviteDialog.show();
    }

    @Override public void onStart(long battleId, long opponentUserId, String opponentNickname) {
        startingBattle = true;
        Intent intent = new Intent(this, GameActivity.class);
        intent.putExtra(GameActivity.EXTRA_DIFFICULTY, GameActivity.NORMAL);
        intent.putExtra(GameActivity.EXTRA_BATTLE_ID, battleId);
        intent.putExtra(GameActivity.EXTRA_OPPONENT, opponentNickname);
        startActivity(intent);
        finish();
    }

    @Override public void onRivalScore(long battleId, int score) { }

    @Override public void onRivalDead(long battleId, int score) { }

    @Override public void onResult(long battleId, int myScore, int rivalScore, String result, String reason) {
        if (!startingBattle) status.setText(getString(R.string.battle_result, myScore, rivalScore));
    }

    @Override public void onInviteRejected(long battleId) {
        status.setText(R.string.battle_rejected);
    }

    @Override public void onError(int code, String message) {
        status.setText(message);
    }

    @Override public void onClosed(String reason) {
        if (inviteDialog != null) inviteDialog.dismiss();
        status.setText(getString(R.string.battle_closed, reason == null ? "" : reason));
    }
}
