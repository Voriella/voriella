package id.voriella.voriella;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.voice.VoiceInteractionSession;
import android.service.voice.VoiceInteractionSessionService;
import android.util.Log;

/** Dipanggil lewat gerakan asisten HP atau namanya: membuka lembar percakapan di atas aplikasi yang sedang dipakai, dan mendengarkan. Isi aplikasi yang sedang tampil tidak dibaca. */
public final class PanggilanSesi extends VoiceInteractionSessionService {
    @Override
    public VoiceInteractionSession onNewSession(Bundle a) {
        return new VoiceInteractionSession(this) {
            @Override
            public void onCreate() {
                super.onCreate();
                setUiEnabled(false);
            }

            @Override
            public void onShow(Bundle args, int flags) {
                super.onShow(args, flags);
                if (AsistenActivity.called == null) AsistenActivity.called = "";
                Intent i = new Intent(getContext(), AsistenActivity.inFront ? AsistenActivity.class : SahutActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                try {
                    // startAssistantActivity membuat tugas baru: layar penuh yang sudah terlihat akan terbuka dua kali.
                    if (AsistenActivity.inFront) getContext().startActivity(i);
                    else startAssistantActivity(i);
                } catch (RuntimeException e) {
                    Log.w("Voriella", "voriella: membuka dari panggilan", e);
                    AsistenActivity.called = null;
                }
                hide();
            }
        };
    }
}
