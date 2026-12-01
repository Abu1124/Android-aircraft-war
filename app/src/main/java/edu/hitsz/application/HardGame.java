package edu.hitsz.application;

import android.content.Context;
import android.graphics.Bitmap;

/** Desktop Level3 additionally doubles mob HP and Boss HP. */
public final class HardGame extends NormalGame {
    public HardGame(Context context) { super(context); }
    @Override protected int enemyHpFactor() { return 2; }
    @Override protected int bossHpFactor() { return 2; }
    @Override protected Bitmap backgroundImage() { return ImageManager.BACKGROUND_IMAGE_3; }
}
