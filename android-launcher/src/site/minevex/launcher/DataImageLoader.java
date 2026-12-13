package site.minevex.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;

/** Decodes a data:image/...;base64 favicon returned by the status API and caches it so the
 *  server icon can be shown without any network image library. */
public final class DataImageLoader {
    private DataImageLoader() {}

    public static File cacheFile(android.content.Context ctx) {
        File dir = new File(ctx.getFilesDir(), "launcher");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "server_icon.png");
    }

    public static Bitmap decode(String dataUrl) {
        if (dataUrl == null) return null;
        try {
            int comma = dataUrl.indexOf(',');
            if (comma < 0) return null;
            byte[] raw = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(raw, 0, raw.length);
        } catch (Exception e) {
            return null;
        }
    }

    public static void save(android.content.Context ctx, Bitmap bitmap) {
        try {
            FileOutputStream out = new FileOutputStream(cacheFile(ctx));
            try {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
        }
    }

    public static void loadCached(android.content.Context ctx, ImageView view, int fallbackRes) {
        try {
            File f = cacheFile(ctx);
            if (f.exists()) {
                Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (b != null) { view.setImageBitmap(b); return; }
            }
        } catch (Exception ignored) {
        }
        view.setImageResource(fallbackRes);
    }
}
