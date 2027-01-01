package id.voriella.voriella;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.view.View;
import android.view.ViewGroup;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Layar kedua yang tidak terlihat, untuk memotret halaman buatan Voriella seperti yang dilihat pengguna, dengan gerak dan canvas-nya.
 * Layar semacam ini milik aplikasi sendiri dan tidak memerlukan izin. Dibuat dan ditutup di thread utama.
 */
final class LayarPotret {
    static final int W = 720, H = 1480, DPI = 320;  // 360 x 740 piksel CSS
    private final ImageReader reader;
    private final VirtualDisplay display;
    private final Presentation window;

    LayarPotret(Context c, View v) {
        reader = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 3);
        display = c.getSystemService(DisplayManager.class).createVirtualDisplay("voriella-potret", W, H, DPI, reader.getSurface(), 0);
        window = new Presentation(c, display.getDisplay());
        window.setContentView(v, new ViewGroup.LayoutParams(-1, -1));
        window.show();
    }

    /** Yang sedang tampil, atau null bila belum ada yang digambar. */
    Bitmap take() {
        try (Image i = reader.acquireLatestImage()) {
            if (i == null) return null;
            Image.Plane p = i.getPlanes()[0];
            Bitmap b = Bitmap.createBitmap(p.getRowStride() / p.getPixelStride(), H, Bitmap.Config.ARGB_8888);
            b.copyPixelsFromBuffer(p.getBuffer());
            return Bitmap.createBitmap(b, 0, 0, W, H);
        }
    }

    void close() {
        try {
            window.dismiss();
        } finally {
            display.release();
            reader.close();
        }
    }

    /** Berdampingan, dalam satu JPEG. */
    static byte[] sheet(List<Bitmap> all) {
        List<Bitmap> l = new ArrayList<>(all);
        l.removeIf(b -> b == null);
        if (l.isEmpty()) return null;
        int w = 540, h = w * H / W, gap = 16;
        Bitmap b = Bitmap.createBitmap(l.size() * (w + gap) - gap, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFFFFFFFF);
        for (int i = 0; i < l.size(); i++) c.drawBitmap(l.get(i), null, new android.graphics.Rect(i * (w + gap), 0, i * (w + gap) + w, h), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 82, out);
        return out.toByteArray();
    }
}
