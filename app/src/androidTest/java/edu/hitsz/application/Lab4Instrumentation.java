package edu.hitsz.application;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.rank.*;
import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import java.io.File;
import java.io.FileOutputStream;
import android.graphics.Bitmap;

public class Lab4Instrumentation extends Lab3Instrumentation {
    private static final String CONTRACT_DB = "rank_contract_test.db";
    private static final String UI_DB = "rank_ui_test.db";
    private interface Condition { boolean test(); }
    private void await(Condition test, String label) {
        boolean[] ready = {false}; long end = SystemClock.uptimeMillis() + 6000;
        while (!ready[0] && SystemClock.uptimeMillis() < end) {
            runOnMainSync(() -> ready[0] = test.test());
            if (!ready[0]) SystemClock.sleep(40);
        }
        check(ready[0], label);
    }
    private void close(Activity activity) {
        runOnMainSync(activity::finish); await(activity::isDestroyed, "ranking Activity destroys cleanly");
    }
    private void capture(String name) throws Exception {
        waitForIdleSync();
        SystemClock.sleep(500); // Let the Activity/IME transition finish before visual evidence.
        Bitmap bitmap = getUiAutomation().takeScreenshot();
        try (FileOutputStream stream = new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null), name))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
        } finally { bitmap.recycle(); }
    }
    @Override protected void runAdditionalChecks() throws Exception {
        super.runAdditionalChecks();
        // Redirect UI storage to an isolated database; never delete the player's rank.db.
        getTargetContext().deleteDatabase(UI_DB);
        Field factory = RankDaoFactory.class.getDeclaredField("instance");
        factory.setAccessible(true);
        factory.set(null, new SqliteRankDao(getTargetContext(), UI_DB));
        RankDaoContract.verify(new MemoryRankDao(), this::check);
        getTargetContext().deleteDatabase(CONTRACT_DB);
        int stored;
        try (SqliteRankDao contract = new SqliteRankDao(getTargetContext(), CONTRACT_DB)) {
            RankDaoContract.verify(contract, this::check);
            stored = contract.listByDifficulty(0).size();
        }
        try (SqliteRankDao reopened = new SqliteRankDao(getTargetContext(), CONTRACT_DB)) {
            check(stored > 0 && reopened.listByDifficulty(0).size() == stored,
                    "SQLite records survive closing and reopening the database");
        }
        getTargetContext().deleteDatabase(CONTRACT_DB);
        boolean invalid = false;
        try { new RankRecord(0, "  ", 0, 1, 0, "invalid"); } catch (IllegalArgumentException expected) { invalid = true; }
        check(invalid, "empty player name rejected");
        Intent intent = new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity menu = (MainActivity)startActivitySync(intent);
        ActivityMonitor ranks = addMonitor(RankActivity.class.getName(), null, false);
        runOnMainSync(() -> menu.findViewById(R.id.ranking_button).performClick());
        RankActivity rank = (RankActivity)waitForMonitorWithTimeout(ranks, 5000); removeMonitor(ranks);
        check(rank != null, "menu opens leaderboard");
        await(() -> ((TextView)rank.findViewById(R.id.rank_empty)).getText().toString().contains("暂无"), "empty leaderboard is shown");
        capture("lab4-empty.png");
        check(RankDaoFactory.isPersistent(), "production backend reports persistence");
        ActivityMonitor entryMonitor = addMonitor(RankSubmitActivity.class.getName(), null, false);
        runOnMainSync(() -> rank.findViewById(R.id.rank_add).performClick());
        RankSubmitActivity entry = (RankSubmitActivity)waitForMonitorWithTimeout(entryMonitor, 5000); removeMonitor(entryMonitor);
        runOnMainSync(() -> entry.findViewById(R.id.entry_save).performClick());
        check(((EditText)entry.findViewById(R.id.entry_name)).getError() != null, "entry rejects blank name without navigating");
        runOnMainSync(() -> {
            ((EditText)entry.findViewById(R.id.entry_name)).setText("UI测试");
            ((EditText)entry.findViewById(R.id.entry_score)).setText("2147483648");
            entry.findViewById(R.id.entry_save).performClick();
        });
        check(((EditText)entry.findViewById(R.id.entry_score)).getError() != null, "entry rejects integer overflow");
        runOnMainSync(() -> {
            ((EditText)entry.findViewById(R.id.entry_score)).setText("345");
            entry.findViewById(R.id.entry_save).performClick();
            entry.findViewById(R.id.entry_save).performClick();
        });
        await(entry::isDestroyed, "entry saves and returns to existing leaderboard");
        ListView list = rank.findViewById(R.id.rank_list);
        await(() -> list.getAdapter().getCount() == 1, "saved record appears exactly once");
        RankAdapter adapter = (RankAdapter)list.getAdapter();
        check(adapter.getItem(0).getName().equals("UI测试") && adapter.getItem(0).getScore() == 345,
                "entry name and score preserved");
        capture("lab4-list.png");
        boolean[] recycled = {false};
        runOnMainSync(() -> {
            RankAdapter sample = new RankAdapter(rank, record -> { });
            sample.submitList(java.util.Arrays.asList(adapter.getItem(0), adapter.getItem(0).withId(999)));
            View row = sample.getView(0, null, list);
            boolean firstGold = ((ColorDrawable)row.getBackground()).getColor() == Color.rgb(255,244,204);
            row = sample.getView(1, row, list);
            recycled[0] = firstGold && ((ColorDrawable)row.getBackground()).getColor() == Color.WHITE;
        });
        check(recycled[0], "recycled row resets first-place highlight");
        runOnMainSync(() -> list.getChildAt(0).findViewById(R.id.rank_delete).performClick());
        Field confirmation = RankActivity.class.getDeclaredField("deleteDialog"); confirmation.setAccessible(true);
        runOnMainSync(() -> {
            try { ((AlertDialog)confirmation.get(rank)).getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); }
            catch (IllegalAccessException error) { throw new AssertionError(error); }
        });
        waitForIdleSync();
        check(adapter.getCount() == 1, "cancel deletion keeps record");
        runOnMainSync(() -> {
            list.getChildAt(0).findViewById(R.id.rank_delete).performClick();
            try { ((AlertDialog)confirmation.get(rank)).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); }
            catch (IllegalAccessException error) { throw new AssertionError(error); }
        });
        await(() -> list.getAdapter().getCount() == 0, "confirm deletion updates DAO and empty leaderboard");
        RankDao dao = RankDaoFactory.get(getTargetContext());
        check(dao.listByDifficulty(0).isEmpty(), "confirmed UI deletion removes backing record");
        dao.insert(new RankRecord(0, "普通记录", 700, System.currentTimeMillis(), 1, UUID.randomUUID().toString()));
        runOnMainSync(() -> ((Spinner)rank.findViewById(R.id.rank_difficulty)).setSelection(1));
        await(() -> list.getAdapter().getCount() == 1 && ((RankAdapter)list.getAdapter()).getItem(0).getDifficulty() == 1,
                "difficulty filter loads matching records only");
        close(rank); close(menu);

        Intent gameIntent = new Intent(getTargetContext(), GameActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        GameActivity game = (GameActivity)startActivitySync(gameIntent);
        await(() -> game.getGame().isRenderThreadAlive(), "game starts for score handoff");
        runOnMainSync(() -> game.getGame().pauseGame());
        Thread event = new Thread(() -> game.onGameOver(1234)); event.start(); event.join();
        await(game::hasResultDialog, "game result dialog supports score recording");
        Field result = GameActivity.class.getDeclaredField("resultDialog"); result.setAccessible(true);
        ActivityMonitor entryResultMonitor = addMonitor(RankSubmitActivity.class.getName(), null, false);
        runOnMainSync(() -> {
            try { ((AlertDialog)result.get(game)).getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); }
            catch (IllegalAccessException error) { throw new AssertionError(error); }
        });
        RankSubmitActivity gameEntry = (RankSubmitActivity)waitForMonitorWithTimeout(entryResultMonitor, 5000); removeMonitor(entryResultMonitor);
        check(gameEntry != null && !gameEntry.findViewById(R.id.entry_score).isEnabled()
                && ((EditText)gameEntry.findViewById(R.id.entry_score)).getText().toString().equals("1234"),
                "game score passed to form and cannot be edited");
        check(gameEntry.getIntent().getStringExtra(RankIntents.SUBMISSION_ID) != null,
                "game supplies fixed idempotence key");
        capture("lab4-game-entry.png");
        ActivityMonitor savedRanks = addMonitor(RankActivity.class.getName(), null, false);
        runOnMainSync(() -> {
            ((EditText)gameEntry.findViewById(R.id.entry_name)).setText("实战测试");
            gameEntry.findViewById(R.id.entry_save).performClick();
        });
        RankActivity savedRank = (RankActivity)waitForMonitorWithTimeout(savedRanks, 5000); removeMonitor(savedRanks);
        check(savedRank != null, "saving game result opens leaderboard");
        await(() -> {
            RankAdapter saved = (RankAdapter)((ListView)savedRank.findViewById(R.id.rank_list)).getAdapter();
            return saved.getCount() == 1 && saved.getItem(0).getScore() == 1234;
        }, "actual result payload saved into matching difficulty leaderboard");
        close(savedRank);
        await(game::hasResultDialog, "returning from leaderboard restores game result dialog");
        close(game);
    }
}
