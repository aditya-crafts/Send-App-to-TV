package dev.droptv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;

/**
 * Soft tonal lighting behind the composition. Gradients are prepared when size changes,
 * not animated per frame. Android 12+ also applies a small hardware blur on this
 * decorative backing layer; no screenshot capture or live content blur is needed.
 */
public final class GlassBackdrop extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RadialGradient[] pools = new RadialGradient[3];
    private final int[] colors;

    public GlassBackdrop(Context context, AttributeSet attrs) {
        super(context, attrs);
        colors = new int[]{context.getColor(R.color.glow_a),
                context.getColor(R.color.glow_b), context.getColor(R.color.glow_c)};
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (Build.VERSION.SDK_INT >= 31) {
            float blur = 18 * getResources().getDisplayMetrics().density;
            setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w <= 0 || h <= 0) return;
        float size = Math.max(w, h * 0.65f);
        pools[0] = pool(w * 0.10f, h * 0.13f, size * 0.68f, colors[0]);
        pools[1] = pool(w * 0.96f, h * 0.43f, size * 0.62f, colors[1]);
        pools[2] = pool(w * 0.18f, h * 0.92f, size * 0.72f, colors[2]);
    }

    private RadialGradient pool(float x, float y, float radius, int color) {
        int rgb = color & 0x00ffffff;
        return new RadialGradient(x, y, Math.max(1, radius),
                new int[]{color, (0x82 << 24) | rgb, Color.TRANSPARENT},
                new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (RadialGradient pool : pools) {
            if (pool == null) continue;
            paint.setShader(pool);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        }
        paint.setShader(null);
    }
}
