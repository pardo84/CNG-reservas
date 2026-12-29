package app.reservasgym;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** Habla con el navegador de un socio, que vive en otro proceso. Todo en el hilo principal. */
final class Cliente {
    interface Resp { void da(JSONObject r); }
    private static final Class<?>[] CLASES = { SesionGym.S0.class, SesionGym.S1.class, SesionGym.S2.class, SesionGym.S3.class };
    private final Context c; private final int hueco; private final Handler h = new Handler(Looper.getMainLooper());
    private Messenger alli; private boolean unido; private final List<Runnable> cola = new ArrayList<>(); private final List<Resp> vivas = new ArrayList<>();
    private final ServiceConnection con = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) { alli = new Messenger(b); List<Runnable> l = new ArrayList<>(cola); cola.clear(); for (Runnable r : l) r.run(); }
        @Override public void onServiceDisconnected(ComponentName n) { alli = null; for (Resp r : new ArrayList<>(vivas)) r.da(error("Android ha cerrado el navegador. Vuelve a probar.")); }
        @Override public void onNullBinding(ComponentName n) { onServiceDisconnected(n); }
    };
    Cliente(Context c, int hueco) { this.c = c; this.hueco = hueco; }

    static JSONObject error(String m) { try { return new JSONObject().put("error", m); } catch (Exception e) { return new JSONObject(); } }

    /** Una sola respuesta por petición, aunque tarde demasiado o se cierre el otro proceso. */
    void pide(String op, JSONObject datos, long limite, Resp fin) { pide(op, datos, limite, x -> { }, fin); }
    /** `parte` recibe lo que se va sabiendo antes de acabar. */
    void pide(String op, JSONObject datos, long limite, Resp parte, Resp fin) {
        boolean[] ya = { false }; Resp[] r = { null };
        r[0] = x -> { if (ya[0]) return; ya[0] = true; vivas.remove(r[0]); fin.da(x); };
        vivas.add(r[0]); h.postDelayed(() -> r[0].da(error("La web del gimnasio no ha contestado a tiempo.")), limite);
        Runnable manda = () -> {
            try {
                Message m = Message.obtain(); Bundle b = new Bundle(); b.putString("op", op); b.putString("d", datos.toString()); m.setData(b);
                m.replyTo = new Messenger(new Handler(Looper.getMainLooper(), q -> { try { String p = q.getData().getString("p"); if (p != null) { if (!ya[0]) parte.da(new JSONObject(p)); return true; } r[0].da(new JSONObject(q.getData().getString("r"))); } catch (Exception e) { r[0].da(error("Respuesta ilegible.")); } return true; }));
                alli.send(m);
            } catch (Exception e) { r[0].da(error("No se pudo abrir el navegador del gimnasio.")); }
        };
        if (alli != null) { manda.run(); return; }
        cola.add(manda);
        if (!unido) unido = c.bindService(new Intent(c, CLASES[hueco]), con, Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);
        if (!unido) r[0].da(error("No se pudo abrir el navegador del gimnasio."));
    }
    void suelta() { if (unido) try { c.unbindService(con); } catch (Exception e) { } unido = false; alli = null; cola.clear(); }
}
