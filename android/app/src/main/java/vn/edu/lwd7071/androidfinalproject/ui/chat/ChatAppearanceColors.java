package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import androidx.annotation.NonNull;
import com.google.android.material.color.MaterialColors;

record ChatAppearanceColors(int outgoing, int incoming, int text, int surface, int dot) {
    static ChatAppearanceColors from(View view, String preset) {
        boolean dark = (view.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        return switch (preset) {
            case "OCEAN" -> dark
                    ? new ChatAppearanceColors(0xff244765, 0xff25343f, 0xffecf6ff, 0xff14232e, 0xff395065)
                    : new ChatAppearanceColors(0xffd2e9ff, 0xffe6eff6, 0xff182e43, 0xfff2f8fc, 0xffc9dbe9);
            case "PLUM" -> dark
                    ? new ChatAppearanceColors(0xff503357, 0xff362d3b, 0xffffefff, 0xff241c28, 0xff584661)
                    : new ChatAppearanceColors(0xfff1d9f4, 0xfff3e9f4, 0xff3b2344, 0xfff9f1fa, 0xffdecbe1);
            default -> new ChatAppearanceColors(
                    MaterialColors.getColor(view, com.google.android.material.R.attr.colorPrimaryContainer),
                    MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceVariant),
                    MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnPrimaryContainer),
                    MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurface),
                    MaterialColors.getColor(view, com.google.android.material.R.attr.colorOutlineVariant));
        };
    }

    Drawable wallpaper(String mode) {
        if ("DEFAULT".equals(mode) || "PHOTO".equals(mode)) return null;
        if ("SOLID".equals(mode)) return new ColorDrawable(surface);
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override public void draw(@NonNull Canvas canvas) {
                var area = getBounds();
                paint.setColor(surface);
                canvas.drawRect(area, paint);
                paint.setColor(dot);
                for (int x = area.left + 12; x < area.right; x += 30) {
                    for (int y = area.top + 12; y < area.bottom; y += 30) canvas.drawCircle(x, y, 2, paint);
                }
            }

            @Override public void setAlpha(int alpha) { }
            @Override public void setColorFilter(ColorFilter colorFilter) { }
            @Override public int getOpacity() { return PixelFormat.OPAQUE; }
        };
    }
}
