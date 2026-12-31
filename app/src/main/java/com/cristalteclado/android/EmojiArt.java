package com.cristalteclado.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

final class EmojiArt extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private final int size;
    private Bitmap art;

    EmojiArt(Context context, int sizeDp) {
        super(context);
        size = Ui.dp(context, sizeDp);
    }

    void show(Bitmap image) {
        art = image;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (art == null) return;
        float side = Math.min(size, Math.min(getWidth(), getHeight()));
        float left = (getWidth() - side) / 2f;
        float top = (getHeight() - side) / 2f;
        bounds.set(left, top, left + side, top + side);
        canvas.drawBitmap(art, null, bounds, paint);
    }
}
