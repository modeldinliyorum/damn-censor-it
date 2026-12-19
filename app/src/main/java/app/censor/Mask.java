package app.censor;

import android.graphics.RectF;

final class Mask {
    int region, style;
    RectF rect;
    Mask(int region, RectF rect, int style) {
        this.region=region;
        this.rect=rect;
        this.style=style;
    }
}
