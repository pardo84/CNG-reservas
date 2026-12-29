package app.reservasgym;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * El navegador de un socio en la web del gimnasio, en su propio proceso. La página del gimnasio no tiene
 * ningún puente con la app: desde aquí se le pregunta y se le manda, y ella no puede llamar a nada.
 */
public class SesionGym extends Service {
    public static class S0 extends SesionGym { public S0() { super(0); } }
    public static class S1 extends SesionGym { public S1() { super(1); } }
    public static class S2 extends SesionGym { public S2() { super(2); } }
    public static class S3 extends SesionGym { public S3() { super(3); } }

    interface Ok { void va(Object r) throws Exception; }
    interface Mal { void va(String motivo); }
    interface Hecho { void va() throws Exception; }
    interface Lista { void va(SesionGym.Pagina p) throws Exception; }
    interface Uno { void va(JSONObject r) throws Exception; }
    interface Vale { boolean es(Object r) throws Exception; }

    private static boolean preparado;
    private final int hueco; private final Handler h = new Handler(Looper.getMainLooper());
    /** Solo en pruebas: porcentaje de respuestas que se pierden, como hace Android a veces al cambiar de página. */
    private int pierde;
    String base, motor; private Pagina normal; private final List<Pagina> abiertas = new ArrayList<>();
    SesionGym(int hueco) { this.hueco = hueco; }

    @Override public void onCreate() {
        super.onCreate();
        if (!preparado) { WebView.setDataDirectorySuffix("socio" + hueco); preparado = true; }
        base = getString(R.string.gym_base); if (getResources().getBoolean(R.bool.prueba)) pierde = getResources().getInteger(R.integer.pierde);
        try (InputStream in = getAssets().open("reserva.js")) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); motor = o.toString("UTF-8"); }
        catch (Exception e) { motor = ""; }
    }
    @Override public IBinder onBind(Intent i) { return new Messenger(new Handler(Looper.getMainLooper(), this::recibe)).getBinder(); }
    @Override public void onDestroy() { for (Pagina p : new ArrayList<>(abiertas)) p.cierra(); super.onDestroy(); }

    // Una orden detrás de otra: todas usan la misma página. La carrera tiene las suyas y no espera
    private final java.util.ArrayDeque<Runnable> cola = new java.util.ArrayDeque<>(); private boolean ocupada;
    private void sigue() { Runnable r = cola.poll(); ocupada = r != null; if (r != null) r.run(); }

    private boolean recibe(Message m) {
        String op = m.getData().getString("op"), datos = m.getData().getString("d"); Messenger a = m.replyTo; boolean suya = op.equals("carrera");
        if (suya) { hazla(op, datos, a, () -> { }); return true; }
        cola.add(() -> hazla(op, datos, a, () -> h.post(this::sigue))); if (!ocupada) sigue();
        return true;
    }
    private void hazla(String op, String datos, Messenger a, Runnable libre) {
        boolean[] ya = { false };
        Ok fin = r -> { if (ya[0]) return; ya[0] = true; h.removeCallbacksAndMessages(ya); libre.run(); Message q = Message.obtain(); Bundle b = new Bundle(); b.putString("r", String.valueOf(r)); q.setData(b); a.send(q); };
        Mal mal = t -> { try { fin.va(new JSONObject().put("error", t)); } catch (Exception e) { } };
        // Nada se queda esperando para siempre: se dice en qué paso se paró y la próxima vez se empieza con una página nueva
        if (!op.equals("carrera")) h.postAtTime(() -> { String p = normal == null ? "empezar" : normal.donde; if (normal != null) { normal.cierra(); normal = null; } mal.va("La web del gimnasio se ha quedado parada al " + p + ". Vuelve a probar."); }, ya, android.os.SystemClock.uptimeMillis() + 75000);
        try {
            JSONObject d = new JSONObject(datos);
            Hecho sigue = () -> { switch (op) {
                case "probar": pag().entra(d, () -> fin.va(new JSONObject().put("ok", true)), mal); break;
                case "clases": semana(d, fin, mal); break;
                case "reservas": lista(d, r -> fin.va(new JSONObject().put("reservas", r)), mal); break;
                case "prepara": pag().calendario(d, d.getString("fecha"), p -> fin.va(new JSONObject().put("ok", true)), mal); break;
                case "anular": anula(d, fin, mal); break;
                case "reservar": reserva(d, fin, mal); break;
                case "carrera": carrera(d, fin, r -> { Message q = Message.obtain(); Bundle b = new Bundle(); b.putString("p", r.toString()); q.setData(b); a.send(q); }); break;
                default: mal.va("Orden desconocida");
            } };
            // Si este hueco era de otro socio, se empieza sin su sesión
            android.content.SharedPreferences sp = getSharedPreferences("hueco" + hueco, 0); String u = d.getString("usuario");
            // «Probar» también empieza de cero: si no, una sesión abierta taparía una contraseña mal escrita
            if (u.equals(sp.getString("u", "")) && !op.equals("probar")) sigue.va();
            else { if (normal != null) { normal.cierra(); normal = null; } if (!u.equals(sp.getString("u", ""))) sp.edit().remove("mis").commit();
                CookieManager.getInstance().removeAllCookies(x -> { sp.edit().putString("u", u).commit(); try { sigue.va(); } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); } }); }
        } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); }
    }
    private static String c(JSONObject d, String k) { return JSONObject.quote(d.optString(k)); }
    private Pagina pag() { if (normal == null || normal.muerta) normal = new Pagina(); return normal; }

    // ----- Leer: una petición suelta, sin abrir la página. Si la web no contesta como se espera, se abre -----
    private Pagina ligera; private int nLee; private long largoHasta;
    private android.content.SharedPreferences notas() { return getSharedPreferences("hueco" + hueco, 0); }
    /** Lo que se fía de la lectura directa vale para esta versión: con otra, se vuelve a comprobar. */
    private String sello() { try { return String.valueOf(getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode()); } catch (Exception e) { return "?"; } }
    private void lee(String que, JSONObject q, Uno ok, Mal mal) {
        if (ligera == null || ligera.muerta) { ligera = new Pagina(); ligera.w.loadUrl(base + VACIA); }
        Pagina p = ligera; int n = ++nLee;
        p.hasta("location.pathname===" + JSONObject.quote(VACIA) + "&&document.readyState!=='loading'?1:null", x -> x instanceof Number, 5000, 10, x ->
            p.js("__rg.lee(" + n + "," + JSONObject.quote(que) + "," + q + ")", y -> p.hasta("__rg.leido(" + n + ")", z -> z instanceof JSONObject, 20000, 20, z -> ok.va((JSONObject) z), mal, Pagina.LENTA), mal), mal, Pagina.LENTA);
    }
    /** Lee y, si la sesión ha caducado, entra una vez y repite. `abre` es el camino largo. */
    private void directo(JSONObject d, String que, JSONObject q, boolean entrado, Uno ok, Hecho abre, Mal mal) {
        lee(que, q, r -> {
            if (r.has("error")) mal.va(Pagina.LENTA);
            else if (r.optBoolean("fuera") && !entrado) pag().entra(d, () -> directo(d, que, q, true, ok, abre, mal), mal);
            else if (r.optBoolean("fuera") || r.optBoolean("forma")) abre.va();
            else ok.va(r);
        }, mal);
    }
    private void semana(JSONObject d, Ok fin, Mal mal) throws Exception {
        String f = d.getString("fecha"), cual = notas().getString("cual", "");
        Hecho abre = () -> { notas().edit().remove("cual").commit(); largoHasta = SystemClock.elapsedRealtime() + 600000; Log.i("RG", "calendario: abro la página");
            pag().calendario(d, f, p -> p.js("(c=>c.tiene||c.semana||__rg.respondida()?__rg.semana():null)(__rg.calendario(" + JSONObject.quote(f) + "))",
                // Sin clases y sin respuesta de la web, no es que no haya clases
                r -> { if (r instanceof JSONObject) fin.va(new JSONObject().put("semana", r)); else mal.va(Pagina.LENTA); }, mal), mal); };
        if (SystemClock.elapsedRealtime() < largoHasta) { abre.va(); return; }
        directo(d, "semana", new JSONObject().put("fecha", f).put("cual", cual), false, r -> { if (!cual.equals(r.optString("cual"))) notas().edit().putString("cual", r.getString("cual")).commit(); fin.va(new JSONObject().put("semana", r.get("semana"))); }, abre, mal);
    }
    /** «Mis reservas». La primera vez se lee de las dos maneras; la corta solo se usa si dicen exactamente lo mismo. */
    private void lista(JSONObject d, Ok ok, Mal mal) {
        String s = sello(), v = notas().getString("mis", "");
        if (v.equals("si" + s)) { directo(d, "reservas", new JSONObject(), false, r -> ok.va(r.getJSONArray("reservas")), () -> { notas().edit().putString("mis", "no" + s).commit(); pag().lista(d, ok, mal); }, mal); return; }
        pag().lista(d, l -> {
            JSONArray a = (JSONArray) l; ok.va(a); if (v.equals("no" + s) || a.length() == 0) return;
            lee("reservas", new JSONObject(), r -> { if (r.has("error") || r.optBoolean("fuera")) return; boolean igual = resumen(a).equals(resumen(r.optJSONArray("reservas"))); Log.i("RG", "mis reservas, lectura directa: " + (igual ? "igual" : "distinta")); notas().edit().putString("mis", (igual ? "si" : "no") + s).commit(); }, m -> { });
        }, mal);
    }
    private static String resumen(JSONArray a) { StringBuilder b = new StringBuilder(); for (int i = 0; a != null && i < a.length(); i++) { JSONObject x = a.optJSONObject(i); for (String k : new String[]{"id", "fecha", "inicio", "fin", "actividad", "sala"}) b.append(x.optString(k)).append('|'); } return b.toString(); }

    // ----- Reservar y anular al momento -----
    private void reserva(JSONObject d, Ok fin, Mal mal) throws Exception { reserva(d, fin, mal, true); }
    private void reserva(JSONObject d, Ok fin, Mal mal, boolean otra) throws Exception {
        String q = consulta(d, d); long antes = SystemClock.elapsedRealtime();
        pag().calendario(d, d.getString("fecha"), p -> p.intento(q, r -> {
            String e = r.optString("estado"); boolean pulsado = r.optLong("clicReservar") > 0;
            // Con el calendario de hace un rato puede haber cambiado algo: si no se ha pulsado nada, se mira otra vez con uno nuevo
            if (!pulsado && otra && (e.equals("sesion") || p.usada < antes && (e.equals("llena") || e.equals("no_encontrada") || e.equals("no_reservable")))) { p.usada = 0; reserva(d, fin, mal, false); return; }
            if (pulsado || e.equals("sesion") || e.equals("sin_intento") || e.equals("error")) p.usada = 0;
            if (!pulsado && !e.equals("enviada") && !e.equals("reservada") && !e.equals("conflicto") && !e.equals("sin_respuesta") && !e.equals("sin_intento") && !e.equals("error")) { fin.va(r); return; }
            confirma(d, d, r, fin);
        }), mal);
    }
    /** Lo que diga «Mis reservas» es lo que vale. */
    private void confirma(JSONObject d, JSONObject k, JSONObject r, Ok fin) throws Exception {
        String antes = r.optString("estado"); boolean pulsado = r.optLong("clicReservar") > 0, dudosa = antes.equals("reservada") || antes.equals("enviada") || antes.equals("ya_reservada");
        lista(d, l -> {
            JSONArray a = (JSONArray) l; boolean esta = false; String act = norma(k.getString("actividad")), ini = k.getString("inicio");
            for (int i = 0; i < a.length(); i++) { JSONObject x = a.getJSONObject(i); String n = norma(x.optString("actividad")); if (k.getString("fecha").equals(x.optString("fecha")) && ini.equals(x.optString("inicio")) && (n.contains(act) || act.contains(n) || norma(x.optString("texto")).contains(act))) esta = true; }
            if (esta) r.put("estado", pulsado ? "reservada" : "ya_reservada"); else if (dudosa) r.put("estado", "sin_confirmar");
            fin.va(r.put("reservas", a));
        }, m -> { try { if (dudosa) r.put("estado", "sin_confirmar"); fin.va(r); } catch (Exception e) { } });
    }
    private void anula(JSONObject d, Ok fin, Mal mal) throws Exception {
        String id = d.getString("id"); if (!id.matches("\\d+")) { mal.va("Reserva desconocida"); return; }
        Uno bien = r -> fin.va(r.put("ok", true));
        // Primero por el camino corto. Si después sigue en la lista, abriendo la página
        Runnable abre = () -> { Pagina p = pag(); p.lista(d, antes -> {
            if (!tiene((JSONArray) antes, id)) { bien.va(new JSONObject().put("reservas", antes)); return; }
            p.abre("/cat/poliwin/anularreserva/" + id + "/s", x -> p.lista(d, r -> {
                if (tiene((JSONArray) r, id)) mal.va("La reserva sigue apareciendo en la web: no se ha anulado."); else bien.va(new JSONObject().put("reservas", r));
            }, mal), mal);
        }, mal); };
        if (!notas().getString("mis", "").equals("si" + sello())) { abre.run(); return; }
        if (normal != null) normal.usada = 0;
        lee("anula", new JSONObject().put("id", id), x -> lista(d, r -> { if (tiene((JSONArray) r, id)) abre.run(); else bien.va(new JSONObject().put("reservas", r)); }, mal), mal);
    }
    private static boolean tiene(JSONArray a, String id) { for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return true; return false; }
    private static String consulta(JSONObject d, JSONObject k) throws Exception {
        return new JSONObject().put("fecha", k.getString("fecha")).put("actividad", k.getString("actividad")).put("inicio", k.getString("inicio")).toString();
    }

    // ----- La hora de apertura -----
    private void carrera(JSONObject d, Ok fin, Uno parte) throws Exception {
        JSONArray cs = d.getJSONArray("clases"), res = new JSONArray(); int[] faltan = { cs.length() };
        for (int i = 0; i < cs.length(); i++) res.put(JSONObject.NULL);
        List<Corredor> ks = new ArrayList<>();
        for (int i = 0; i < cs.length(); i++) { int n = i; ks.add(new Corredor(d, cs.getJSONObject(i), r -> { res.put(n, r); if (--faltan[0] == 0) fin.va(new JSONObject().put("resultados", res)); }, r -> parte.va(new JSONObject().put("clase", n).put("estado", r.optString("estado")).put("aviso", r.optString("aviso"))))); }
        // La primera página entra con la contraseña; las demás aprovechan su sesión
        ks.get(0).despues = () -> { for (Corredor k : ks.subList(1, ks.size())) k.prepara(); };
        ks.get(0).prepara();
    }

    private final class Corredor {
        static final long VENTANA = 8000, REFRESCO = 1200, PAUSA = 60, PASO = 900;
        final JSONObject d, k; final Ok fin; final Uno parte; final long T; final String q, fecha; boolean directa = true; Pagina p = new Pagina(); Runnable despues; final JSONArray pasos = new JSONArray();
        long refresco; int perdida; boolean lanzado;
        Corredor(JSONObject d, JSONObject k, Ok fin, Uno parte) throws Exception { this.parte = parte; this.d = d; this.k = k; this.fin = fin; T = d.getLong("T"); fecha = k.getString("fecha"); q = consulta(d, k); }
        String con(String algo) { return q.substring(0, q.length() - 1) + "," + algo + "}"; }
        /** Cuándo hay que soltar la petición para que llegue al gimnasio cuando su reloj dé la hora. Sin medida, a la hora exacta. */
        long tiro; boolean medido;

        long rel() { return SystemClock.elapsedRealtime() - T; }
        void apunta(String s) { pasos.put("T" + (rel() >= 0 ? "+" : "−") + Math.abs(rel()) + " ms · " + s); Log.i("RG", hueco + " " + rel() + " " + s); }

        void suelta() { Runnable r = despues; despues = null; if (r != null) r.run(); }
        void prepara() {
            if (p.muerta) p = new Pagina();
            apunta("abriendo la web");
            try { p.calendario(d, fecha, x -> { apunta("sesión y calendario listos"); suelta(); mide(); }, m -> { apunta(m); if (m.equals(CLAVE)) acaba(estado("clave", m)); else if (rel() < -15000) h.postDelayed(this::prepara, 3000); else acaba(estado("error", m)); }); }
            catch (Exception e) { acaba(estado("error", e.getMessage())); }
        }
        // ----- El reloj que manda es el del gimnasio, y no va en hora. Se busca el instante en que cambia de segundo -----
        double lo = -1e12, hi = 1e12, viaje = 1e9; int medidas;
        void mide() {
            if (medidas >= 18 || medidas >= 5 && hi - lo < 14 || rel() > -26000) { apunta_reloj(); fija(); return; }
            // Las primeras son para saber cuánto tarda el viaje; las demás, para llegar justo en el cambio de segundo que se supone
            double o = (lo + hi) / 2; long falta = medidas < 4 || lo < -1e11 ? 0 : (long) (((1000 - (System.currentTimeMillis() + viaje / 2 + o) % 1000) % 1000 + 1000) % 1000); int n = ++medidas;
            Mal sigue = m -> { if (rel() > -26000) mide(); else h.postDelayed(this::mide, 200); };
            h.postDelayed(() -> p.js("__rg.lee(" + n + ",'hora')", x -> p.hasta("__rg.leido(" + n + ")", z -> z instanceof JSONObject, 3000, 15, z -> {
                JSONObject r = (JSONObject) z; double v = r.optDouble("viaje", 0), f = r.optDouble("fecha", 0);
                if (v > 0 && f > 0) { viaje = Math.min(viaje, v);
                    // Un viaje más lento de lo normal no dice a qué hora llegó
                    if (n > 2 && v <= viaje * 1.5 + 10) { double c = r.optDouble("t") + v / 2; lo = Math.max(lo, f - c); hi = Math.min(hi, f + 1000 - c); } }
                mide(); }, sigue, ""), sigue), falta);
        }
        void apunta_reloj() {
            double ancho = Math.abs(hi - lo), o = (lo + hi) / 2;
            if (lo < -1e11 || ancho > 300) { apunta("reloj del gimnasio sin medir: se usa la hora exacta"); return; }
            // Desde ahora mismo, cuánto falta para que su reloj marque la apertura
            long suya = SystemClock.elapsedRealtime() + Math.round(d.optLong("apertura") - (System.currentTimeMillis() + o)) - T;
            if (suya < -8000 || suya > 40000) { apunta("el reloj del gimnasio marca algo raro (" + suya + " ms): se usa la hora exacta"); return; }
            tiro = suya - Math.round(viaje / 2) + Math.min(60, Math.round(ancho / 2) + 12); medido = true;
            apunta("el reloj del gimnasio va " + Math.abs(suya) + " ms " + (suya >= 0 ? "atrasado" : "adelantado") + " (±" + Math.round(ancho / 2) + "), viaje de " + Math.round(viaje) + " ms: la petición saldrá en T" + (tiro >= 0 ? "+" : "−") + Math.abs(tiro) + " ms");
        }
        // Veinte segundos antes vuelve a pedir la semana y comprueba que la clase está
        void fija() {
            en(-20000, () -> { if (rel() > -6000) { espera(); return; }
                recarga(() -> p.js("__rg.localiza(" + q + ")", r -> apunta(((JSONObject) r).optBoolean("hay") ? "clase localizada: " + ((JSONObject) r).optString("texto") : "la clase aún no sale en el calendario"), m -> { }));
                espera(); });
        }
        boolean cargando, ensayando, armada;
        /** Doce segundos antes pulsa la clase, sin reservar. Así se ve si la sesión vale y si la web ya enseña «Reservar» antes de la hora. */
        void ensaya() {
            if (cargando) { if (rel() < tiro - 6000) h.postDelayed(this::ensaya, 100); return; }
            if (rel() > tiro - 5000) return;
            ensayando = true;
            p.intento(con("\"arma\":true,\"esperaAbrir\":6000"), r -> {
                ensayando = false; String e = r.optString("estado"); armada = e.equals("armada");
                apunta("ensayo: " + (armada ? "la web ya enseña «Reservar», queda a falta de pulsarlo (abrir " + r.optLong("abre") + " ms)" : e + (r.has("abre") ? ", contesta en " + r.optLong("abre") + " ms" : "") + (r.has("aviso") ? " «" + r.optString("aviso") + "»" : "")));
                if (e.equals("sesion") && rel() < tiro - 6000) recarga(this::ensaya); else parte.va(r);
            });
        }
        /** Trae el calendario otra vez. Son unos dos segundos: mientras dura, no se intenta nada. */
        void recarga(Runnable luego) { cargando = true; p.usada = 0; p.calendario(d, fecha, x -> { cargando = false; luego.run(); }, m -> { cargando = false; apunta(m); luego.run(); }); }
        void espera() {
            en(tiro - 12000, this::ensaya);
            en(-3000, () -> p.paciencia = 400);
            if (rel() < tiro - 4000) en(tiro - 4000, () -> p.js("__rg.calienta()", r -> { }, m -> { }));
            if (rel() < tiro - 1500) en(tiro - 1500, () -> p.js("__rg.calienta()&&__rg.sinAnimacion()", r -> { }, m -> { }));
            // Con datos móviles, la antena se adormece en cuanto deja de haber tráfico y despertarla cuesta unas décimas
            for (long x : new long[]{ 700, 350 }) if (rel() < tiro - x) en(tiro - x, () -> p.js("__rg.calienta()", r -> { }, m -> { }));
            // Si su reloj va muy atrasado también se prueba a la hora exacta, siempre que dé tiempo a volver antes del momento bueno
            long antes = tiro > PASO ? 0 : tiro; en(antes - 40, () -> { hasta(antes); lanza(); });
        }
        void en(long cuando, Runnable r) { h.postDelayed(r, Math.max(0, cuando - rel())); }

        void hasta(long cuando) { while (rel() < cuando - 2) SystemClock.sleep(1); while (rel() < cuando) { } }
        void lanza() {
            // Que un intento a destiempo no tenga ocupada la sesión justo cuando se abre
            long f = tiro - rel(); if (medido && f > 0 && f <= PASO) { if (f > 25) { h.postDelayed(this::lanza, f - 20); return; } hasta(tiro); }
            if ((cargando || ensayando) && rel() < 20000 + tiro) { h.postDelayed(this::lanza, 15); return; }
            if (!lanzado) { lanzado = true; refresco = SystemClock.elapsedRealtime(); }
            long ini = rel(); boolean ya = armada, corta = directa && !ya; armada = false;
            p.intento(ya ? null : corta ? con("\"directa\":true") : q, r -> {
                String e = r.optString("estado"); long c = r.optLong("clicReservar");
                apunta(e + " (salió en +" + ini + " ms" + (r.has("abre") ? ", abrir " + r.optLong("abre") + " ms" : "") + (r.optBoolean("directa") ? ", reserva directa" : c > 0 ? ", «Reservar» pulsado" : "") + ")" + (r.has("aviso") ? " «" + r.optString("aviso") + "»" : ""));
                if (e.equals("desarmada")) { lanza(); return; }
                // La web ha pedido entrar otra vez: se entra y se sigue, si aún hay tiempo
                if (e.equals("sesion") && rel() < VENTANA + Math.max(0, tiro)) { recarga(this::lanza); return; }
                // La web no acepta la reserva de un solo paso: se sigue abriendo la clase
                if (corta && r.optBoolean("directa") && (e.equals("aviso") || e.equals("no_reservable") || e.equals("error"))) { directa = false; h.post(this::lanza); return; }
                boolean otra = e.equals("cerrada") || e.equals("no_encontrada") || e.equals("sin_respuesta") || e.equals("no_reservable") || e.equals("aviso") || e.equals("error") || e.equals("sin_intento");
                // Tras pulsar «Reservar» no se repite a ciegas, salvo que la web haya dicho claramente que no era la hora
                if (!otra || c > 0 && !e.equals("cerrada") || rel() > VENTANA + Math.max(0, tiro)) { cierra(r); return; }
                perdida = e.equals("no_encontrada") ? perdida + 1 : 0; long a = SystemClock.elapsedRealtime();
                // «Aún no es la hora» lo dice el servidor en cada intento: recargar no lo cambia y haría perder dos segundos
                if (perdida >= 2 || e.equals("sin_intento") || !e.equals("cerrada") && rel() > tiro + REFRESCO && a - refresco > REFRESCO) {
                    apunta("vuelvo a pedir el calendario"); perdida = 0;
                    recarga(() -> { refresco = SystemClock.elapsedRealtime(); lanza(); });
                } else if (e.equals("cerrada") && rel() < tiro + 3000) h.post(this::lanza); else h.postDelayed(this::lanza, PAUSA);
            });
        }
        void cierra(JSONObject r) throws Exception {
            String e = r.optString("estado");
            if (e.equals("edad")) { acaba(r); return; }
            p.paciencia = 2000; boolean corta = directa && r.optLong("clicReservar") > 0; confirma(d, k, r, x -> { JSONObject o = (JSONObject) x;
                // Se envió de un solo paso y «Mis reservas» dice que no está: queda tiempo para hacerlo abriendo la clase
                if (corta && o.has("reservas") && o.optString("estado").equals("sin_confirmar") && rel() < VENTANA + 6000 + Math.max(0, tiro)) { directa = false; armada = false; apunta("no consta en «Mis reservas»: se intenta abriendo la clase"); recarga(this::lanza); return; }
                acaba(o); });
        }
        JSONObject estado(String e, String m) { try { return new JSONObject().put("estado", e).put("aviso", String.valueOf(m)); } catch (Exception x) { return new JSONObject(); } }
        void acaba(JSONObject r) { try { r.put("pasos", pasos); fin.va(r); } catch (Exception e) { } p.cierra(); suelta(); }
    }

    /** Una página vacía que no sale del móvil, pero que para el navegador es de la web del gimnasio: desde ella se le puede preguntar. */
    static final String VACIA = "/__reservas_gym";
    static final String CLAVE = "La web no acepta el usuario o la contraseña.";

    // ----- Una pestaña -----
    final class Pagina {
        final WebView w = new WebView(SesionGym.this); boolean muerta; long usada, paciencia = 2000; String donde = "empezar";

        Pagina() {
            abiertas.add(this);
            WebSettings s = w.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false);
            s.setUseWideViewPort(true); s.setLoadsImagesAutomatically(false); s.setSaveFormData(false);
            // La misma identidad que usaba el bot: la web enseña así la semana entera
            s.setUserAgentString("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            w.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return r.isForMainFrame() && !mia(r.getUrl()); }
                @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                    return r.isForMainFrame() && mia(r.getUrl()) && VACIA.equals(r.getUrl().getPath()) ? new android.webkit.WebResourceResponse("text/html", "utf-8", new java.io.ByteArrayInputStream("<!doctype html><title>rg</title>".getBytes())) : null; }
                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail x) { cierra(); return true; }
            });
            // Nadie la ve, pero necesita un tamaño de ordenador para que la página se coloque
            DisplayMetrics m = getResources().getDisplayMetrics(); int an = (int) (1280 * m.density), al = (int) (900 * m.density);
            w.measure(View.MeasureSpec.makeMeasureSpec(an, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(al, View.MeasureSpec.EXACTLY)); w.layout(0, 0, an, al);
        }
        private boolean mia(Uri u) { Uri b = Uri.parse(base); return b.getScheme().equals(u.getScheme()) && b.getAuthority().equals(u.getAuthority()); }
        void cierra() { if (muerta) return; muerta = true; abiertas.remove(this); w.destroy(); }

        /** Pregunta algo a la página. Si aún no tiene el motor, se lo pone y repite. */
        void js(String expr, Ok ok, Mal mal) { js(expr, ok, mal, 3); }
        /** Si la página cambia mientras se le pregunta, Android puede no contestar nunca. Entonces se repite: lo que se pide así se puede repetir sin peligro. */
        private void js(String expr, Ok ok, Mal mal, int veces) { una(expr, ok, m -> { if (m.equals(PERDIDA) && veces > 1) js(expr, ok, mal, veces - 1); else mal.va(m); }, true); }
        static final String PERDIDA = "La página no contesta.";
        void evalua(String s, android.webkit.ValueCallback<String> ok, Mal mal) {
            if (muerta) { mal.va("Android ha cerrado el navegador."); return; }
            boolean[] ya = { false }; Runnable tarde = () -> { if (!ya[0]) { ya[0] = true; mal.va(PERDIDA); } };
            h.postDelayed(tarde, paciencia);
            w.evaluateJavascript(s, r -> { if (ya[0] || pierde > 0 && Math.random() * 100 < pierde) return; ya[0] = true; h.removeCallbacks(tarde); ok.onReceiveValue(r); });
        }
        private void una(String expr, Ok ok, Mal mal, boolean repite) {
            evalua("(()=>{if(!window.__rg)return '!';try{return JSON.stringify({r:" + expr + "})}catch(e){return JSON.stringify({e:String(e)})}})()", s -> {
                try {
                    Object v = new JSONTokener(s).nextValue();
                    if ("!".equals(v) && repite) { evalua(motor, x -> una(expr, ok, mal, false), mal); return; }
                    if (!(v instanceof String) || "!".equals(v)) { mal.va("La página no responde."); return; }
                    JSONObject o = new JSONObject((String) v);
                    if (o.has("e")) mal.va(o.getString("e")); else ok.va(o.opt("r"));
                } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); }
            }, mal);
        }
        /** Repite la pregunta hasta que la respuesta valga. */
        void hasta(String expr, Vale vale, long ms, long cada, Ok ok, Mal mal, String motivo) {
            long fin = SystemClock.elapsedRealtime() + ms; Runnable[] r = { null };
            Mal otra = m -> { if (muerta || SystemClock.elapsedRealtime() > fin) mal.va(motivo); else h.postDelayed(r[0], cada); };
            r[0] = () -> js(expr, x -> { if (vale.es(x)) ok.va(x); else otra.va(""); }, otra);
            r[0].run();
        }
        static final String LENTA = "La web del gimnasio no responde. Prueba más tarde.";
        /** Tras pulsar algo que cambia de página, espera a la nueva y dice en qué estado ha quedado. */
        void nueva(Ok ok, Mal mal) { hasta("window.__viejo?null:__rg.estado()", x -> x instanceof JSONObject && ((JSONObject) x).optBoolean("listo") && ((JSONObject) x).optString("ruta").startsWith("/cat"), 20000, 40, ok, mal, LENTA); }
        void abre(String ruta, Ok ok, Mal mal) { abre(ruta, ok, mal, 3); }
        private void abre(String ruta, Ok ok, Mal mal, int veces) {
            donde = "abrir " + (ruta.contains("meves") ? "«Mis reservas»" : ruta.contains("anular") ? "la anulación" : "la página de reservas");
            Runnable va = () -> { if (muerta) { mal.va("Android ha cerrado el navegador."); return; } w.loadUrl(base + ruta); nueva(ok, mal); };
            evalua("window.__viejo=1", x -> va.run(), m -> { if (veces > 1 && !muerta) abre(ruta, ok, mal, veces - 1); else va.run(); });
        }

        /** Deja la página en «Reserves» con la sesión comprobada contra el servidor. */
        void entra(JSONObject d, Hecho ok, Mal mal) {
            usada = 0;
            abre("/cat/poliwin/reserves", e -> {
                if (((JSONObject) e).optBoolean("dentro")) { ok.va(); return; }
                if (!mia(Uri.parse(String.valueOf(w.getUrl())))) { mal.va(LENTA); return; }
                // La contraseña solo se escribe si la página es la del gimnasio
                donde = "enviar el usuario y la contraseña";
                Lista enviada = dudosa -> nueva(f -> abre("/cat/poliwin/reserves", g -> {
                    if (((JSONObject) g).optBoolean("dentro")) { CookieManager.getInstance().flush(); ok.va(); }
                    else mal.va(dudosa == null ? CLAVE : LENTA);
                }, mal), mal);
                // Se envía una sola vez: con una contraseña mal escrita, repetir gastaría intentos en la web
                una("location.origin===" + JSONObject.quote(base) + "&&(window.__viejo=1)&&__rg.entra(" + c(d, "usuario") + "," + c(d, "clave") + ")", r -> {
                    if (!Boolean.TRUE.equals(r)) { mal.va("La página de entrada del gimnasio ha cambiado."); return; }
                    enviada.va(null);
                }, m -> { if (!m.equals(PERDIDA)) { mal.va(m); return; } try { enviada.va(this); } catch (Exception x) { mal.va(LENTA); } }, true);
            }, mal);
        }
        /** Deja abierto el calendario en la semana de esa fecha. Aprovecha la página si se usó hace poco y ya está en ella. */
        void calendario(JSONObject d, String fecha, Lista ok, Mal mal) {
            String f = JSONObject.quote(fecha), cual = notas().getString("cual", "");
            Hecho hecho = () -> { usada = SystemClock.elapsedRealtime(); ok.va(this); };
            // Por el camino largo se aprende la dirección del calendario, para ir directo la próxima vez
            Hecho aprende = () -> js("(location.pathname.match(/\\/groupclasses\\/[\\w-]+\\/(\\w+)/)||[])[1]||''", x -> { if (x instanceof String && !((String) x).isEmpty()) notas().edit().putString("cual", (String) x).commit(); hecho.va(); }, m -> { try { hecho.va(); } catch (Exception e) { mal.va(LENTA); } });
            Hecho largo = () -> entra(d, () -> js("!!window.__viejo||/\\/groupclasses\\//.test(location.pathname)||(window.__viejo=1)&&__rg.irActividades()", r -> {
                if (!Boolean.TRUE.equals(r)) { mal.va("No encuentro «Activitats dirigides» en la web."); return; }
                donde = "abrir el calendario";
                hasta("window.__viejo?null:__rg.calendario(" + f + ")", x -> x instanceof JSONObject && ((JSONObject) x).optBoolean("listo"), 15000, 40,
                    x -> { if (((JSONObject) x).optBoolean("publico")) { mal.va("La web ha abierto el calendario público, donde no se puede reservar."); return; }
                        if (((JSONObject) x).optBoolean("tiene")) aprende.va(); else pideSemana(fecha, y -> aprende.va(), mal); }, mal, LENTA);
            }, mal), mal);
            // Cada semana tiene su dirección: con la sesión abierta se llega de una vez
            boolean[] entrado = { false }; Hecho[] corto = { null };
            corto[0] = () -> { usada = 0; if (cual.isEmpty()) { largo.va(); return; }
                abre("/cat/poliwin/groupclasses/" + fecha + "/" + cual, e -> {
                    if (((JSONObject) e).optBoolean("entrada")) { if (entrado[0]) { largo.va(); return; } entrado[0] = true; entra(d, corto[0], mal); return; }
                    js("__rg.calendario(" + f + ")", c -> { JSONObject o = (JSONObject) c; if (o.optBoolean("listo") && o.optBoolean("tiene") && !o.optBoolean("publico")) hecho.va(); else largo.va(); }, mal); }, mal); };
            try {
                if (usada > 0 && SystemClock.elapsedRealtime() - usada < 300000) js("__rg.calendario(" + f + ")", c -> { if (((JSONObject) c).optBoolean("listo") && ((JSONObject) c).optBoolean("tiene")) ok.va(this); else corto[0].va(); }, m -> { try { corto[0].va(); } catch (Exception e) { mal.va(LENTA); } });
                else corto[0].va();
            } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); }
        }
        /** Pide la semana desde el propio calendario, como si se tocara el día. Si no llega ninguna tarjeta, puede ser una semana sin clases. */
        private void pideSemana(String fecha, Ok ok, Mal mal) {
            js("__rg.pideFecha(" + JSONObject.quote(fecha) + ")", r -> { if (!Boolean.TRUE.equals(r)) { mal.va("El calendario no está."); return; }
                hasta("__rg.calendario(" + JSONObject.quote(fecha) + ")", x -> ((JSONObject) x).optInt("semana") > 0, 8000, 30, ok, m -> { try { ok.va(null); } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); } }, ""); }, mal);
        }
        /** Sin clase, pulsa el «Reservar» que el ensayo dejó a la vista. */
        void intento(String q, Uno fin) {
            Mal mal = m -> { try { fin.va(new JSONObject().put("estado", "error").put("aviso", m)); } catch (Exception e) { } };
            Runnable mira = () -> hasta("__rg.mira()", x -> x instanceof JSONObject, 12000, 12, x -> fin.va((JSONObject) x), mal, "Sin respuesta.");
            // Un intento no se repite aunque se pierda la respuesta: se mira cómo va, para no pulsar dos veces
            una(q == null ? "__rg.pulsa()" : "__rg.intenta(" + q + ")", r -> { if (r instanceof JSONObject) fin.va((JSONObject) r); else mira.run(); }, m -> { if (m.equals(PERDIDA)) mira.run(); else mal.va(m); }, true);
        }
        void lista(JSONObject d, Ok ok, Mal mal) {
            Ok lee = e -> js("__rg.reservas()", ok, mal);
            usada = 0;
            abre("/cat/poliwin/mevesreserves/", e -> { if (((JSONObject) e).optBoolean("dentro")) lee.va(e); else entra(d, () -> abre("/cat/poliwin/mevesreserves/", lee, mal), mal); }, mal);
        }
    }
    static String norma(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("\\s+", " ").trim().toLowerCase(); }
}
