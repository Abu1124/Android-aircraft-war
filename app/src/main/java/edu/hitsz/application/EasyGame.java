package edu.hitsz.application;
import android.content.Context;
/** Simple mode preserves the desktop rule that no Boss is spawned. */
public final class EasyGame extends BaseGame {
 public EasyGame(Context context) { super(context); }
 @Override protected void initDifficulty() { }
 @Override protected boolean enableBoss() { return false; }
}
