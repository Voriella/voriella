package id.voriella.voriella;

import android.media.AudioTrack;

/** Selama ada yang dikerjakan, HP tidak membekukan aplikasinya, juga bila ditinggal ke aplikasi lain atau layarnya mati. Dipakai dengan try. */
final class Terjaga implements AutoCloseable {
    private static int many;
    private static AudioTrack track;

    private boolean closed;

    Terjaga() {
        synchronized (Terjaga.class) {
            many++;
            if (track == null) track = AsistenPort.silence();
        }
    }

    @Override
    public void close() {
        synchronized (Terjaga.class) {
            if (closed) return;
            closed = true;
            if (--many > 0 || track == null) return;
            track.release();
            track = null;
        }
    }
}
