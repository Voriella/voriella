package id.voriella.voriella;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.loader.ResourcesLoader;
import android.content.res.loader.ResourcesProvider;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.IOException;

/** Bila yang berjalan satu titik evolusi, gambar, layar, dan asetnya juga diambil dari sana; yang tidak ada di sana dari APK-nya. */
public final class Aplikasi extends Application {
    @Override
    protected void attachBaseContext(Context c) {
        super.attachBaseContext(c);
        File f = Pohon.running(getFilesDir());
        if (f == null || android.os.Build.VERSION.SDK_INT < 30) return;
        ResourcesLoader l = new ResourcesLoader();
        try (ParcelFileDescriptor d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)) {
            l.addProvider(ResourcesProvider.loadFromApk(d));
        } catch (IOException e) {
            throw new IllegalStateException(e);  // Pabrik menghitungnya
        }
        getResources().addLoaders(l);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityPreCreated(Activity a, Bundle b) {
                if (android.os.Build.VERSION.SDK_INT >= 30) a.getResources().addLoaders(l);
            }

            @Override
            public void onActivityCreated(Activity a, Bundle b) {
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityResumed(Activity a) {
            }

            @Override
            public void onActivityPaused(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        });
    }
}
