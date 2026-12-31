package com.cristalteclado.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

final class Ui {
    static final String THEME = "theme";
    static final String KEY_HEIGHT = "key_height_dp";
    static final String SIDE_PUNCTUATION = "side_punctuation";
    static final int DEFAULT_HEIGHT = 40;
    static final int MIN_HEIGHT = 32;
    static final int MAX_HEIGHT = 54;

    static boolean validHeight(int height) {
        return height >= MIN_HEIGHT && height <= MAX_HEIGHT;
    }

    static int keyHeight(Context context) {
        int height = settings(context).getInt(KEY_HEIGHT, DEFAULT_HEIGHT);
        return validHeight(height) ? height : DEFAULT_HEIGHT;
    }

    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("cristal", Context.MODE_PRIVATE);
    }

    static boolean dark(Context context) {
        return switch (settings(context).getInt(THEME, 0)) {
            case 1 -> false;
            case 2 -> true;
            default -> (context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        };
    }

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static int tint(int rgb, int alpha) {
        return (rgb & 0x00ffffff) | (alpha << 24);
    }

    static GradientDrawable surface(Context context, int color, float radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radius));
        if (stroke != Color.TRANSPARENT) {
            shape.setStroke(Math.max(1, dp(context, 0.6f)), stroke);
        }
        return shape;
    }

    static StateListDrawable touchSurface(Context context, int color, int pressed,
            float radius, int stroke) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] { android.R.attr.state_pressed },
                surface(context, pressed, radius, stroke));
        states.addState(new int[] {}, surface(context, color, radius, stroke));
        return states;
    }

    static TextView label(Context context, String value, float size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        return view;
    }

    private Ui() {}
}
