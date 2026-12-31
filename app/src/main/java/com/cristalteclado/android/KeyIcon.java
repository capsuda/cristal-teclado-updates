package com.cristalteclado.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class KeyIcon extends View {
    enum Type { SHIFT, UPPER, LOCKED, DELETE, EMOJI, SEARCH, RETURN, HIDE, KEYBOARD, NEXT }

    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Type type;
    private final int size;

    KeyIcon(Context context, Type type, int color, int size) {
        super(context);
        this.type = type;
        this.size = size;
        pen.setColor(color);
        pen.setStrokeWidth(1.7f);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override protected void onDraw(Canvas canvas) {
        float side = Math.min(Ui.dp(getContext(), size), Math.min(getWidth(), getHeight()));
        canvas.save();
        canvas.translate((getWidth() - side) / 2f, (getHeight() - side) / 2f);
        canvas.scale(side / 24, side / 24);
        pen.setStyle(Paint.Style.STROKE);
        switch (type) {
            case SHIFT, UPPER, LOCKED -> {
                if (type != Type.SHIFT) pen.setStyle(Paint.Style.FILL_AND_STROKE);
                float bottom = type == Type.LOCKED ? 17 : 20;
                shape(canvas, true, 12, 3, 21, 12, 16, 12, 16, bottom,
                        8, bottom, 8, 12, 3, 12);
                if (type == Type.LOCKED) canvas.drawLine(8, 21, 16, 21, pen);
            }
            case DELETE -> {
                shape(canvas, true, 2, 12, 9, 5, 21, 5, 21, 19, 9, 19);
                canvas.drawLine(11, 9, 17, 15, pen);
                canvas.drawLine(17, 9, 11, 15, pen);
            }
            case EMOJI -> {
                canvas.drawCircle(12, 12, 9, pen);
                canvas.drawArc(7, 9, 17, 17, 15, 150, false, pen);
                pen.setStyle(Paint.Style.FILL);
                canvas.drawCircle(9, 9, 1, pen);
                canvas.drawCircle(15, 9, 1, pen);
            }
            case SEARCH -> {
                canvas.drawCircle(10, 10, 6, pen);
                canvas.drawLine(14.5f, 14.5f, 20, 20, pen);
            }
            case RETURN -> shape(canvas, false, 20, 6, 20, 14, 5, 14, 10, 9,
                    5, 14, 10, 19);
            case NEXT -> {
                shape(canvas, false, 4, 12, 16, 12, 11, 7, 16, 12, 11, 17);
                canvas.drawLine(20, 7, 20, 17, pen);
            }
            case HIDE -> shape(canvas, false, 5, 9, 12, 16, 19, 9);
            case KEYBOARD -> {
                canvas.drawRoundRect(2, 5, 22, 19, 3, 3, pen);
                for (int x = 6; x <= 18; x += 4) canvas.drawPoint(x, 9, pen);
                canvas.drawLine(8, 14, 16, 14, pen);
            }
        }
        canvas.restore();
    }

    private void shape(Canvas canvas, boolean closed, float... coordinates) {
        path.reset();
        path.moveTo(coordinates[0], coordinates[1]);
        for (int index = 2; index < coordinates.length; index += 2) {
            path.lineTo(coordinates[index], coordinates[index + 1]);
        }
        if (closed) path.close();
        canvas.drawPath(path, pen);
    }
}
