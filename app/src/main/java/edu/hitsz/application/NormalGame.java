package edu.hitsz.application;

import android.content.Context;
import android.graphics.Bitmap;

/** Desktop Level2: doubled spawn frequency and mob speed. */
public class NormalGame extends BaseGame {
    public NormalGame(Context context) { super(context); }
    @Override protected void initDifficulty() {
        mobSpawnCycle /= 2;
        eliteSpawnCycle /= 2;
        elitePlusSpawnCycle /= 2;
        eliteProSpawnCycle /= 2;
    }
    @Override protected int enemySpeedFactor() { return 2; }
    @Override protected Bitmap backgroundImage() { return ImageManager.BACKGROUND_IMAGE_2; }
}
