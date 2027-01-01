package id.voriella.voriella;

import android.content.Intent;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

/** Diwajibkan Android dari sebuah asisten bawaan. Aplikasi lain tetap memakai pengenal ucapan HP, bukan ini. */
public final class PanggilanTulis extends RecognitionService {
    @Override
    protected void onStartListening(Intent i, Callback l) {
        try {
            l.error(SpeechRecognizer.ERROR_CLIENT);
        } catch (RemoteException ignored) {
            // yang meminta sudah pergi
        }
    }

    @Override
    protected void onCancel(Callback l) {
    }

    @Override
    protected void onStopListening(Callback l) {
    }
}
