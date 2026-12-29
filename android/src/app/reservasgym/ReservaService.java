package app.reservasgym;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Dirige la reserva a la hora de apertura: reparte el trabajo entre los socios y recoge el resultado. */
public class ReservaService extends Service {
    private final Handler h = new Handler(Looper.getMainLooper()); private boolean enMarcha; private PowerManager.WakeLock despierto; private WifiManager.WifiLock wifi;
    private final List<Cliente> clientes = new ArrayList<>();

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int f, int id) {
        Notification n = Alarma.nota(this, Alarma.MARCHA).setContentTitle("Reserva en marcha").setContentText("Preparando la reserva para cuando se abra el plazo.").setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE); else startForeground(1, n);
        if (enMarcha) return START_NOT_STICKY;
        enMarcha = true;
        despierto = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rg:reserva"); despierto.acquire(175_000);
        try { WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE); wifi = wm.createWifiLock(Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF, "rg:wifi"); wifi.acquire(); } catch (Exception e) { }
        try { Alarma.programa(this); empieza(); } catch (Exception e) { Log.e("RG", "servicio", e); acaba(); }
        return START_NOT_STICKY;
    }

    /** Las auto-reservas que tocan ahora. Quedan marcadas para que no salgan dos veces. */
    private void empieza() throws Exception {
        long ahora = System.currentTimeMillis(); JSONArray tareas = new JSONArray(); long[] T = { 0 };
        Almacen.con(this, d -> {
            JSONArray rs = d.getJSONArray("reglas");
            // Cada auto-reserva puede tener su hora: primero la que antes se abre. Las demás salen al acabar esta
            for (int i = 0; i < rs.length(); i++) if (toca(rs.getJSONObject(i), ahora)) { long p = rs.getJSONObject(i).getLong("prox"); if (T[0] == 0 || p < T[0]) T[0] = p; }
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.getJSONObject(i); long p = r.optLong("prox");
                if (p != T[0] || !toca(r, ahora)) continue;
                r.put("hecha", p).put("enCurso", true); tareas.put(new JSONObject(r.toString()));
            }
            return null;
        });
        if (tareas.length() == 0) { acaba(); return; }
        Alarma.vigila(this, T[0]);
        new Thread(() -> { Long df = Reloj.desfase(); h.post(() -> { try { reparte(tareas, T[0], df); } catch (Exception e) { Log.e("RG", "reparte", e); acaba(); } }); }).start();
    }

    private static boolean toca(JSONObject r, long ahora) { long p = r.optLong("prox"); return r.optBoolean("activa") && p != 0 && p != r.optLong("hecha") && p - ahora <= Horario.ANTES + 20000 && ahora - p <= Horario.TARDE; }

    private void reparte(JSONArray tareas, long T, Long desfase) throws Exception {
        long a = System.currentTimeMillis(), e = SystemClock.elapsedRealtime(), Tel = e + (T - a - (desfase == null ? 0 : desfase));
        JSONArray socios = Almacen.con(this, d -> new JSONArray(d.getJSONArray("socios").toString()));
        JSONArray[] res = new JSONArray[tareas.length()]; for (int i = 0; i < res.length; i++) res[i] = new JSONArray();
        int[] faltan = { 0 }; Revision rev = new Revision(tareas, T); List<Runnable> salidas = new ArrayList<>();
        for (int s = 0; s < socios.length(); s++) {
            JSONObject socio = socios.getJSONObject(s); JSONArray clases = new JSONArray(); List<Integer> de = new ArrayList<>();
            for (int i = 0; i < tareas.length(); i++) {
                JSONObject r = tareas.getJSONObject(i); JSONArray q = r.getJSONArray("socios"); boolean si = false; for (int j = 0; j < q.length(); j++) si |= socio.getString("id").equals(q.getString(j));
                if (si) { de.add(i); clases.put(new JSONObject().put("fecha", r.getString("fecha")).put("actividad", r.getString("actividad")).put("inicio", r.getString("inicio"))); }
            }
            if (de.isEmpty()) continue;
            JSONObject d = new JSONObject().put("usuario", socio.getString("usuario")).put("clave", Secreto.descifra(socio.getString("clave"))).put("T", Tel).put("apertura", T).put("clases", clases);
            Cliente c = new Cliente(this, socio.getInt("hueco")); clientes.add(c); faltan[0]++; String nombre = socio.getString("nombre"); for (int i : de) rev.espera(i, nombre);
            salidas.add(() -> c.pide("carrera", d, Math.max(30_000, Tel - SystemClock.elapsedRealtime() + 60_000), x -> rev.llega(de.get(x.optInt("clase")), nombre, x), r -> {
                try { JSONArray x = r.optJSONArray("resultados");
                    for (int j = 0; j < de.size(); j++) { JSONObject o = x == null ? new JSONObject().put("estado", "error").put("aviso", r.optString("error")) : x.getJSONObject(j); res[de.get(j)].put(o.put("socio", socio.getString("nombre")).put("socioId", socio.getString("id"))); }
                } catch (Exception ex) { Log.e("RG", "resultado", ex); }
                if (--faltan[0] == 0) termina(tareas, res, T, desfase);
            }));
        }
        if (salidas.isEmpty()) { termina(tareas, res, T, desfase); return; }
        for (Runnable r : salidas) r.run();
        // Si alguno no ha contestado, se avisa con lo que haya antes de la hora
        long queda = Tel - SystemClock.elapsedRealtime() - 4500; if (queda > 0) h.postDelayed(() -> { if (faltan[0] > 0) rev.avisa(); }, queda);
    }

    /** La revisión de unos segundos antes: si cada socio ha podido entrar y su clase está. */
    private final class Revision {
        final JSONArray tareas; final long T; final java.util.Map<String, JSONObject> partes = new java.util.LinkedHashMap<>(); boolean hecha;
        Revision(JSONArray tareas, long T) { this.tareas = tareas; this.T = T; }
        void espera(int i, String socio) { partes.put(i + "|" + socio, new JSONObject()); }
        void llega(int i, String socio, JSONObject r) { partes.put(i + "|" + socio, r); for (JSONObject x : partes.values()) if (x.length() == 0) return; avisa(); }
        void avisa() {
            if (hecha) return; hecha = true; boolean bien = true; StringBuilder s = new StringBuilder();
            for (int i = 0; i < tareas.length(); i++) {
                JSONObject t = tareas.optJSONObject(i); if (i > 0) s.append("\n"); s.append(t.optString("actividad")).append(" ").append(t.optString("inicio")).append(" · "); String sep = "";
                for (java.util.Map.Entry<String, JSONObject> p : partes.entrySet()) { if (!p.getKey().startsWith(i + "|")) continue;
                    String e = p.getValue().optString("estado"); boolean ok = e.equals("armada") || e.equals("cerrada") || e.equals("ya_reservada"); bien &= ok;
                    s.append(sep).append(p.getKey().substring(p.getKey().indexOf('|') + 1)).append(": ").append(e.equals("ya_reservada") ? "ya la tiene" : ok ? "todo listo" : e.isEmpty() || e.equals("sin_respuesta") ? "la web no ha contestado a tiempo" : frase(p.getValue())); sep = ", "; }
            }
            s.append("\n").append(bien ? "Se pide a las " : "Se intentará igualmente a las ").append(java.time.Instant.ofEpochMilli(T).atZone(Horario.MADRID).toLocalTime().toString().substring(0, 5)).append(".");
            Alarma.avisa(ReservaService.this, Alarma.REVISION, bien ? "Revisión correcta" : "La revisión ha encontrado un problema", s.toString(), bien);
        }
    }

    /** Lo que envió la web al reservar, para el detalle del historial. */
    static void tecnico(JSONObject r, JSONArray det) {
        JSONArray e = r.optJSONArray("envios"); for (int i = 0; e != null && i < e.length(); i++) det.put("Envío: " + e.optString(i));
        if (!r.optString("boton").isEmpty()) det.put("Botón: " + r.optString("boton"));
    }
    static String frase(JSONObject r) {
        String a = r.optString("aviso");
        switch (r.optString("estado")) {
            case "reservada": return "reservada";
            case "ya_reservada": return "ya estaba reservada";
            case "llena": return "clase llena";
            case "conflicto": return "ya tiene otra reserva a esa hora";
            case "edad": return "la clase no admite su edad";
            case "cerrada": return "la web dijo que el plazo no estaba abierto";
            case "no_encontrada": return "la clase no aparece en el calendario";
            case "sin_confirmar": return "no se ha podido confirmar; mira «Mis reservas»";
            case "sin_respuesta": return "la web no abrió la clase al pulsarla";
            case "sesion": return "la web pidió entrar otra vez al pulsar la clase";
            case "sin_intento": return "la web cambió de página al pulsar la clase";
            case "clave": return "la web no acepta su usuario o contraseña";
            default: return a.isEmpty() ? "la web no respondió" : a;
        }
    }

    private void termina(JSONArray tareas, JSONArray[] res, long T, Long desfase) {
        try {
            for (int i = 0; i < tareas.length(); i++) {
                JSONObject t = tareas.getJSONObject(i); int bien = 0; StringBuilder s = new StringBuilder(); JSONArray det = new JSONArray(); List<String> claves = new ArrayList<>();
                det.put(desfase == null ? "Hora de Internet no disponible: se usó la del móvil" : "Reloj del móvil corregido en " + desfase + " ms");
                for (int j = 0; j < res[i].length(); j++) {
                    JSONObject r = res[i].getJSONObject(j); String e = r.optString("estado"); if (e.equals("reservada") || e.equals("ya_reservada")) bien++; if (e.equals("clave")) claves.add(r.optString("socioId"));
                    if (s.length() > 0) s.append(" · "); s.append(r.optString("socio")).append(": ").append(frase(r));
                    JSONArray p = r.optJSONArray("pasos"); det.put("— " + r.optString("socio")); for (int k = 0; p != null && k < p.length(); k++) det.put(p.getString(k));
                    tecnico(r, det);
                }
                if (res[i].length() == 0) s.append("No tiene ningún socio asignado.");
                boolean ok = bien > 0 && bien == res[i].length(); String txt = s.toString(), est = ok ? "bien" : "mal", tit = t.getString("actividad") + " · " + t.getString("fecha").substring(8) + "/" + t.getString("fecha").substring(5, 7) + " " + t.getString("inicio");
                Almacen.con(this, d -> {
                    Almacen.anota(d, est, tit, txt, det); JSONObject r = Almacen.busca(d.getJSONArray("reglas"), t.getString("id"));
                    for (String c : claves) { JSONObject so = Almacen.busca(d.getJSONArray("socios"), c); if (so != null) so.put("fallo", true); }
                    if (r != null) { r.put("ultimo", new JSONObject().put("estado", est).put("texto", txt).put("t", T)); r.remove("enCurso"); if (!r.optBoolean("semanal", true)) r.put("activa", false); }
                    return null;
                });
                Alarma.avisa(this, ok ? "¡Reservada! " + t.getString("actividad") : "Reserva sin completar: " + t.getString("actividad"), txt, ok);
            }
        } catch (Exception e) { Log.e("RG", "termina", e); }
        acaba();
    }

    private void acaba() {
        for (Cliente c : clientes) c.suelta(); clientes.clear(); enMarcha = false;
        // Lo que siga «en curso» no ha llegado a terminar
        try {
            List<String> mal = new ArrayList<>(); String m = "La reserva se cortó antes de terminar. Comprueba «Mis reservas».";
            Almacen.con(this, d -> { JSONArray rs = d.getJSONArray("reglas"); for (int i = 0; i < rs.length(); i++) { JSONObject r = rs.getJSONObject(i); if (!r.optBoolean("enCurso")) continue;
                r.remove("enCurso"); r.put("ultimo", new JSONObject().put("estado", "mal").put("texto", m).put("t", r.optLong("hecha"))); if (!r.optBoolean("semanal", true)) r.put("activa", false);
                Almacen.anota(d, "mal", r.getString("actividad") + " · " + r.getString("inicio"), m, null); mal.add(r.getString("actividad")); } return null; });
            for (String a : mal) Alarma.avisa(this, "Reserva sin completar: " + a, m, false);
        } catch (Exception e) { Log.e("RG", "cortada", e); }
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Exception e) { }
        MainActivity.refresca();
        try { Alarma.programa(this); } catch (Exception e) { Log.e("RG", "programa", e); }
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
        if (despierto != null && despierto.isHeld()) despierto.release();
    }
    /** Android 14 corta los servicios cortos a los tres minutos. */
    @Override public void onTimeout(int id) { acaba(); }
}
