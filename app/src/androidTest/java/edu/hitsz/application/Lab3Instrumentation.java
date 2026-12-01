package edu.hitsz.application;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.SystemClock;
import android.widget.Switch;
import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.aircraft.*;
import edu.hitsz.bullet.*;
import edu.hitsz.items.*;
import edu.hitsz.music.GameAudio;
import java.lang.reflect.*;
import java.util.List;

/** Integration checks against real Activities, audio decoders, and the main Looper. */
public final class Lab3Instrumentation extends Lab2Instrumentation {
    private interface Condition { boolean test(); }
    private void await(Condition condition, String message) throws Exception {
        long end = SystemClock.uptimeMillis() + 6000;
        boolean[] ok = {false};
        while (!ok[0] && SystemClock.uptimeMillis() < end) {
            runOnMainSync(() -> ok[0] = condition.test());
            if (!ok[0]) SystemClock.sleep(50);
        }
        check(ok[0], message);
    }
    private GameActivity launch(MainActivity menu, int difficulty) {
        ActivityMonitor monitor = addMonitor(GameActivity.class.getName(), null, false);
        runOnMainSync(() -> {
            ((Switch) menu.findViewById(R.id.menu_audio)).setChecked(true);
            menu.findViewById(difficulty == GameActivity.HARD ? R.id.hard_button : R.id.normal_button).performClick();
        });
        GameActivity activity = (GameActivity) waitForMonitorWithTimeout(monitor, 5000);
        removeMonitor(monitor);
        check(activity != null && activity.getIntent().getIntExtra(GameActivity.EXTRA_DIFFICULTY, -1) == difficulty,
                "difficulty button passes selected mode through Intent");
        return activity;
    }
    private void finishActivity(Activity activity) throws Exception {
        runOnMainSync(activity::finish);
        waitForIdleSync();
        await(activity::isDestroyed, "Activity teardown completes");
    }
    @SuppressWarnings("unchecked")
    @Override protected void runAdditionalChecks() throws Exception {
        Intent menuIntent = new Intent(getTargetContext(), MainActivity.class);
        menuIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity menu = (MainActivity) startActivitySync(menuIntent);
        ActivityMonitor monitor = addMonitor(GameActivity.class.getName(), null, false);
        runOnMainSync(() -> {
            ((Switch)menu.findViewById(R.id.menu_audio)).setChecked(false);
            menu.findViewById(R.id.easy_button).performClick();
        });
        GameActivity easy = (GameActivity) waitForMonitorWithTimeout(monitor, 5000);
        removeMonitor(monitor);
        check(easy != null && easy.getGame() instanceof EasyGame, "menu button launches EasyGame using Intent");
        await(() -> easy.getGame().isRenderThreadAlive(), "easy scene starts render worker");
        boolean[] safeHeader = {false};
        runOnMainSync(() -> {
            int[] position = new int[2];
            easy.findViewById(R.id.back_button).getLocationOnScreen(position);
            int inset = easy.getWindow().getDecorView().getRootWindowInsets().getInsets(
                    android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.displayCutout()).top;
            safeHeader[0] = position[1] >= inset;
        });
        check(safeHeader[0], "game header stays below status bar and display cutout");
        check(!easy.getIntent().getBooleanExtra(GameActivity.EXTRA_AUDIO_ENABLED, true), "music switch passed through Intent");
        boolean[] muted = {false};
        runOnMainSync(() -> muted[0] = !easy.getAudio().isEnabled() && !easy.getAudio().isMusicPlaying());
        check(muted[0], "disabled music does not start BGM");
        runOnMainSync(() -> easy.getGame().pauseGame());
        check(!easy.getGame().enableBoss(), "easy mode disables Boss");
        runOnMainSync(() -> ((Switch)easy.findViewById(R.id.game_audio)).setChecked(true));
        await(() -> easy.getAudio().isMusicPlaying(), "enabling music starts prepared normal BGM");
        await(() -> easy.getAudio().areEffectsReady(), "all four SoundPool effects decode successfully");
        BaseGame game = easy.getGame();
        Method reset = BaseGame.class.getDeclaredMethod("resetSession"); reset.setAccessible(true);
        Method update = BaseGame.class.getDeclaredMethod("updateGame"); update.setAccessible(true);
        reset.invoke(game); waitForIdleSync();
        List<AbstractAircraft> enemies = (List<AbstractAircraft>) field("enemyAircrafts").get(game);
        List<BaseBullet> bullets = (List<BaseBullet>) field("heroBullets").get(game);
        List<BaseBullet> enemyBullets = (List<BaseBullet>) field("enemyBullets").get(game);
        List<AbstractItem> items = (List<AbstractItem>) field("items").get(game);
        int before = effectCount(easy);
        enemies.add(new MobEnemy(256,250,0,0,30));
        bullets.add(new HeroBullet(256,250,0,0,30)); update.invoke(game); waitForIdleSync();
        check(effectCount(easy) > before, "hero hit event plays SoundPool effect");
        before = effectCount(easy);
        HeroAircraft hero = HeroAircraft.getInstance();
        enemyBullets.add(new EnemyBullet(hero.getLocationX(),hero.getLocationY(),0,0,10));
        update.invoke(game); waitForIdleSync();
        check(effectCount(easy) > before, "enemy hit event plays SoundPool effect");
        before = effectCount(easy);
        items.add(new item1(hero.getLocationX(),hero.getLocationY(),0,0)); update.invoke(game); waitForIdleSync();
        check(effectCount(easy) > before, "supply pickup plays SoundPool effect");
        before = effectCount(easy);
        items.add(new item4(hero.getLocationX(),hero.getLocationY(),0,0)); update.invoke(game); waitForIdleSync();
        check(effectCount(easy) > before, "bomb pickup plays SoundPool effect");
        runOnMainSync(() -> ((Switch)easy.findViewById(R.id.game_audio)).setChecked(false));
        before = effectCount(easy);
        items.add(new item1(hero.getLocationX(),hero.getLocationY(),0,0)); update.invoke(game); waitForIdleSync();
        check(effectCount(easy) == before, "muted mode suppresses actual gameplay effects");
        runOnMainSync(() -> ((Switch)easy.findViewById(R.id.game_audio)).setChecked(true));
        await(() -> easy.getAudio().isMusicPlaying(), "music resumes after unmuting");
        runOnMainSync(easy::onPause);
        runOnMainSync(() -> muted[0] = !easy.getAudio().isMusicPlaying());
        check(muted[0] && !game.isRenderThreadAlive(), "background pause stops music and game worker");
        runOnMainSync(easy::onResume);
        await(() -> easy.getAudio().isMusicPlaying(), "foreground resumes BGM");
        runOnMainSync(game::pauseGame);
        before = effectCount(easy);
        enemies.add(new MobEnemy(hero.getLocationX(),hero.getLocationY(),0,0,30));
        update.invoke(game);
        await(easy::hasResultDialog, "worker game-over Message opens result dialog on main Looper");
        check(effectCount(easy) > before, "game over plays its SoundPool effect");
        runOnMainSync(() -> muted[0] = !easy.getAudio().isMusicPlaying());
        check(muted[0] && !game.isRenderThreadAlive(), "result dialog stops BGM and render worker");
        Field dialogField = GameActivity.class.getDeclaredField("resultDialog"); dialogField.setAccessible(true);
        runOnMainSync(() -> {
            try { ((AlertDialog)dialogField.get(easy)).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); }
            catch (IllegalAccessException e) { throw new AssertionError(e); }
        });
        await(() -> !game.isGameOver() && game.isRenderThreadAlive(), "play again resets scene and resumes render worker");
        finishActivity(easy);
        check(easy.getAudio().isReleased() && !game.isRenderThreadAlive(), "finish releases audio and stops worker");

        GameActivity normal = launch(menu, GameActivity.NORMAL);
        await(() -> normal.getGame().isRenderThreadAlive(), "normal scene starts");
        runOnMainSync(() -> normal.getGame().pauseGame());
        check(normal.getGame().getClass() == NormalGame.class && normal.getGame().mobSpawnCycle == 15
                && normal.getGame().enemySpeedFactor() == 2, "normal mode applies original desktop difficulty parameters");
        finishActivity(normal);

        GameActivity hard = launch(menu, GameActivity.HARD);
        await(() -> hard.getGame().isRenderThreadAlive(), "hard scene starts");
        runOnMainSync(() -> hard.getGame().pauseGame());
        BaseGame hardGame = hard.getGame();
        check(hardGame instanceof HardGame && hardGame.enemyHpFactor() == 2 && hardGame.bossHpFactor() == 2,
                "hard mode applies mob and Boss HP multipliers");
        reset.invoke(hardGame); waitForIdleSync();
        field("score").setInt(hardGame, 1000);
        field("bossSpawnCounter").setInt(hardGame, 2999);
        Method spawn = BaseGame.class.getDeclaredMethod("spawnBoss"); spawn.setAccessible(true); spawn.invoke(hardGame);
        await(() -> hard.getAudio().getDesiredTrack() == R.raw.bgm_boss && hard.getAudio().isMusicPlaying(),
                "Boss spawn switches normal BGM to prepared Boss BGM");
        List<AbstractAircraft> bosses = (List<AbstractAircraft>)field("enemyAircrafts").get(hardGame);
        AbstractAircraft boss = bosses.get(0);
        List<BaseBullet> hardBullets = (List<BaseBullet>)field("heroBullets").get(hardGame);
        hardBullets.add(new HeroBullet(boss.getLocationX(),boss.getLocationY(),0,0,2000));
        update.invoke(hardGame);
        await(() -> hard.getAudio().getDesiredTrack() == R.raw.bgm && hard.getAudio().isMusicPlaying(),
                "Boss death restores normal BGM");
        finishActivity(hard);
        finishActivity(menu);
    }
    private int effectCount(GameActivity activity) {
        int[] count = {0};
        runOnMainSync(() -> count[0] = activity.getAudio().getEffectPlayCount());
        return count[0];
    }
}
