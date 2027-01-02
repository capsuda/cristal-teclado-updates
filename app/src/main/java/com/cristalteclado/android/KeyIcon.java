package com.cristalteclado.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class KeyIcon extends View {
    enum Type { SHIFT, UPPER, LOCKED, DELETE, EMOJI, MICROPHONE, PASTE, REPLY, RECENT, SEARCH, NEXT, LEFT, RIGHT, SETTINGS, EDIT, GLOBE, HIDE }

    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Type type;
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

    void setType(Type next) {
        if (type == next) return;
        type = next;
        invalidate();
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
            case MICROPHONE -> {
                canvas.drawRoundRect(9, 3, 15, 14, 3, 3, pen);
                canvas.drawArc(6, 8, 18, 18, 0, 180, false, pen);
                canvas.drawLine(12, 18, 12, 21, pen);
                canvas.drawLine(9, 21, 15, 21, pen);
            }
            case PASTE -> {
                shape(canvas, false, 9, 5, 5, 5, 5, 21, 19, 21, 19, 5, 15, 5);
                canvas.drawRoundRect(9, 3, 15, 7, 1, 1, pen);
                canvas.drawLine(9, 12, 15, 12, pen);
                canvas.drawLine(9, 16, 15, 16, pen);
            }
            case REPLY -> {
                canvas.drawRoundRect(3, 4, 21, 17, 4, 4, pen);
                shape(canvas, false, 8, 17, 7, 21, 13, 17);
                canvas.drawLine(8, 10, 16, 10, pen);
            }
            case RECENT -> {
                canvas.drawCircle(12, 12, 9, pen);
                shape(canvas, false, 12, 7, 12, 12, 15, 14);
            }
            case SEARCH -> {
                canvas.drawCircle(10, 10, 6, pen);
                canvas.drawLine(14.5f, 14.5f, 20, 20, pen);
            }
            case LEFT -> shape(canvas, false, 14, 6, 8, 12, 14, 18);
            case RIGHT -> shape(canvas, false, 10, 6, 16, 12, 10, 18);
            case HIDE -> shape(canvas, false, 5, 9, 12, 16, 19, 9);
            case GLOBE -> {
                canvas.drawCircle(12, 12, 9, pen);
                canvas.drawOval(8, 3, 16, 21, pen);
                canvas.drawLine(3, 12, 21, 12, pen);
            }
            case SETTINGS -> {
                for (int i = 0; i < 3; i++) {
                    int y = 5 + i * 7;
                    int x = i == 1 ? 16 : 8;
                    canvas.drawLine(3, y, x - 2, y, pen);
                    canvas.drawCircle(x, y, 2, pen);
                    canvas.drawLine(x + 2, y, 21, y, pen);
                }
            }
            case EDIT -> {
                shape(canvas, true, 4, 20, 5, 15, 17, 3, 21, 7, 9, 19);
                canvas.drawLine(14, 6, 18, 10, pen);
                canvas.drawLine(14, 20, 21, 20, pen);
            }
            case NEXT -> {
                shape(canvas, false, 4, 12, 16, 12, 11, 7, 16, 12, 11, 17);
                canvas.drawLine(20, 7, 20, 17, pen);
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
