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
                case "clases": pag().calendario(d, d.getString("fecha"), p -> p.js("(l=>l.length||__rg.calendario(" + c(d, "fecha") + ").semana||__rg.respondida()?l:null)(__rg.clases(" + c(d, "fecha") + "))",
                    // Sin clases y sin respuesta de la web, no es que no haya clases
                    r -> { if (r instanceof JSONArray) fin.va(new JSONObject().put("clases", r)); else mal.va(Pagina.LENTA); }, mal), mal); break;
                case "reservas": pag().lista(d, r -> fin.va(new JSONObject().put("reservas", r)), mal); break;
                case "anular": anula(d, fin, mal); break;
                case "reservar": reserva(d, fin, mal); break;
                case "carrera": carrera(d, fin); break;
                default: mal.va("Orden desconocida");
            } };
            // Si este hueco era de otro socio, se empieza sin su sesión
            android.content.SharedPreferences sp = getSharedPreferences("hueco" + hueco, 0); String u = d.getString("usuario");
            // «Probar» también empieza de cero: si no, una sesión abierta taparía una contraseña mal escrita
            if (u.equals(sp.getString("u", "")) && !op.equals("probar")) sigue.va();
            else { if (normal != null) { normal.cierra(); normal = null; }
                CookieManager.getInstance().removeAllCookies(x -> { sp.edit().putString("u", u).commit(); try { sigue.va(); } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); } }); }
        } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); }
    }
    private static String c(JSONObject d, String k) { return JSONObject.quote(d.optString(k)); }
    private Pagina pag() { if (normal == null || normal.muerta) normal = new Pagina(); return normal; }

    // ----- Reservar y anular al momento -----
    private void reserva(JSONObject d, Ok fin, Mal mal) throws Exception {
        String q = consulta(d, d);
        pag().calendario(d, d.getString("fecha"), p -> p.intento(q, r -> {
            String e = r.optString("estado"); if (e.equals("sesion")) p.usada = 0;
            if (r.optLong("clicReservar") == 0 && !e.equals("enviada") && !e.equals("reservada") && !e.equals("conflicto") && !e.equals("sin_respuesta") && !e.equals("sin_intento") && !e.equals("error")) { fin.va(r); return; }
            p.confirma(d, d, r, fin);
        }), mal);
    }
    private void anula(JSONObject d, Ok fin, Mal mal) throws Exception {
        String id = d.getString("id"); if (!id.matches("\\d+")) { mal.va("Reserva desconocida"); return; }
        Pagina p = pag();
        p.lista(d, antes -> {
            if (!tiene((JSONArray) antes, id)) { fin.va(new JSONObject().put("ok", true).put("reservas", antes)); return; }
            p.abre("/cat/poliwin/anularreserva/" + id + "/s", x -> p.lista(d, r -> {
                if (tiene((JSONArray) r, id)) mal.va("La reserva sigue apareciendo en la web: no se ha anulado."); else fin.va(new JSONObject().put("ok", true).put("reservas", r));
            }, mal), mal);
        }, mal);
    }
    private static boolean tiene(JSONArray a, String id) { for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return true; return false; }
    private static String consulta(JSONObject d, JSONObject k) throws Exception {
        return new JSONObject().put("fecha", k.getString("fecha")).put("actividad", k.getString("actividad")).put("inicio", k.getString("inicio")).put("simulacro", d.optBoolean("simulacro")).toString();
    }

    // ----- La hora de apertura -----
    private void carrera(JSONObject d, Ok fin) throws Exception {
        JSONArray cs = d.getJSONArray("clases"), res = new JSONArray(); int[] faltan = { cs.length() };
        for (int i = 0; i < cs.length(); i++) res.put(JSONObject.NULL);
        List<Corredor> ks = new ArrayList<>();
        for (int i = 0; i < cs.length(); i++) { int n = i; ks.add(new Corredor(d, cs.getJSONObject(i), r -> { res.put(n, r); if (--faltan[0] == 0) fin.va(new JSONObject().put("resultados", res)); })); }
        // La primera página entra con la contraseña; las demás aprovechan su sesión
        ks.get(0).despues = () -> { for (Corredor k : ks.subList(1, ks.size())) k.prepara(); };
        ks.get(0).prepara();
    }

    private final class Corredor {
        static final long VENTANA = 8000, REFRESCO = 1200, PAUSA = 60;
        final JSONObject d, k; final Ok fin; final long T; final String q, fecha; Pagina p = new Pagina(); Runnable despues; final JSONArray pasos = new JSONArray();
        long refresco; int perdida; boolean lanzado;
        Corredor(JSONObject d, JSONObject k, Ok fin) throws Exception { this.d = d; this.k = k; this.fin = fin; T = d.getLong("T"); fecha = k.getString("fecha"); q = consulta(d, k); }

        long rel() { return SystemClock.elapsedRealtime() - T; }
        void apunta(String s) { pasos.put("T" + (rel() >= 0 ? "+" : "−") + Math.abs(rel()) + " ms · " + s); Log.i("RG", hueco + " " + rel() + " " + s); }

        void suelta() { Runnable r = despues; despues = null; if (r != null) r.run(); }
        void prepara() {
            if (p.muerta) p = new Pagina();
            apunta("abriendo la web");
            try { p.calendario(d, fecha, x -> { apunta("sesión y calendario listos"); suelta(); fija(); }, m -> { apunta(m); if (m.equals(CLAVE)) acaba(estado("clave", m)); else if (rel() < -15000) h.postDelayed(this::prepara, 3000); else acaba(estado("error", m)); }); }
            catch (Exception e) { acaba(estado("error", e.getMessage())); }
        }
        // Diez segundos antes vuelve a pedir la semana y comprueba que la clase está
        void fija() {
            en(-10000, () -> { if (rel() > -3000) { espera(); return; }
                p.semana(fecha, x -> p.js("__rg.localiza(" + q + ")", r -> { apunta(((JSONObject) r).optBoolean("hay") ? "clase localizada: " + ((JSONObject) r).optString("texto") : "la clase aún no sale en el calendario"); }, m -> { }), m -> apunta("calendario sin refrescar"));
                espera(); });
        }
        void espera() {
            p.paciencia = 400;
            if (rel() < -4000) en(-4000, () -> p.js("__rg.calienta()", r -> { }, m -> { }));
            if (rel() < -1500) en(-1500, () -> p.js("__rg.calienta()&&__rg.sinAnimacion()", r -> { }, m -> { }));
            en(-40, () -> { while (rel() < 0) SystemClock.sleep(1); lanza(); });
        }
        void en(long cuando, Runnable r) { h.postDelayed(r, Math.max(0, cuando - rel())); }

        void lanza() {
            if (!lanzado) { lanzado = true; refresco = SystemClock.elapsedRealtime(); }
            long ini = rel();
            p.intento(q, r -> {
                String e = r.optString("estado"); long c = r.optLong("clicReservar");
                apunta(e + " (salió en +" + ini + " ms" + (r.has("abre") ? ", abrir " + r.optLong("abre") + " ms" : "") + (c > 0 ? ", «Reservar» pulsado" : "") + ")" + (r.has("aviso") ? " «" + r.optString("aviso") + "»" : ""));
                // La web ha pedido entrar otra vez: se entra y se sigue, si aún hay tiempo
                if (e.equals("sesion") && rel() < VENTANA) { p.usada = 0; p.calendario(d, fecha, x -> lanza(), m -> { try { cierra(r); } catch (Exception x) { acaba(r); } }); return; }
                boolean otra = e.equals("cerrada") || e.equals("no_encontrada") || e.equals("sin_respuesta") || e.equals("no_reservable") || e.equals("aviso") || e.equals("error") || e.equals("sin_intento");
                // Tras pulsar «Reservar» no se repite a ciegas, salvo que la web haya dicho claramente que no era la hora
                if (!otra || c > 0 && !e.equals("cerrada") || rel() > VENTANA) { cierra(r); return; }
                perdida = e.equals("no_encontrada") ? perdida + 1 : 0; long a = SystemClock.elapsedRealtime();
                if (perdida >= 2 || rel() > REFRESCO && a - refresco > REFRESCO) {
                    apunta("vuelvo a pedir el calendario"); perdida = 0;
                    p.semana(fecha, 1200, x -> { refresco = SystemClock.elapsedRealtime(); lanza(); }, m -> { refresco = SystemClock.elapsedRealtime(); lanza(); });
                } else h.postDelayed(this::lanza, PAUSA);
            });
        }
        void cierra(JSONObject r) throws Exception {
            String e = r.optString("estado");
            if (e.equals("simulacro") || e.equals("edad") || d.optBoolean("simulacro")) { acaba(r); return; }
            p.paciencia = 2000; p.confirma(d, k, r, x -> acaba((JSONObject) x));
        }
        JSONObject estado(String e, String m) { try { return new JSONObject().put("estado", e).put("aviso", String.valueOf(m)); } catch (Exception x) { return new JSONObject(); } }
        void acaba(JSONObject r) { try { r.put("pasos", pasos); fin.va(r); } catch (Exception e) { } p.cierra(); suelta(); }
    }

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
        /** Abre el calendario en la semana de esa fecha. Aprovecha la página si se usó hace poco. */
        void calendario(JSONObject d, String fecha, Lista ok, Mal mal) {
            Hecho abrir = () -> entra(d, () -> js("!!window.__viejo||/\\/groupclasses\\//.test(location.pathname)||(window.__viejo=1)&&__rg.irActividades()", r -> {
                if (!Boolean.TRUE.equals(r)) { mal.va("No encuentro «Activitats dirigides» en la web."); return; }
                donde = "abrir el calendario";
                hasta("window.__viejo?null:__rg.calendario(" + JSONObject.quote(fecha) + ")", x -> x instanceof JSONObject && ((JSONObject) x).optBoolean("listo"), 15000, 40,
                    x -> { if (((JSONObject) x).optBoolean("publico")) { mal.va("La web ha abierto el calendario público, donde no se puede reservar."); return; } semana(fecha, y -> { usada = SystemClock.elapsedRealtime(); ok.va(this); }, mal); }, mal, LENTA);
            }, mal), mal);
            try {
                if (usada > 0 && SystemClock.elapsedRealtime() - usada < 300000) semana(fecha, y -> { usada = SystemClock.elapsedRealtime(); ok.va(this); }, m -> { try { abrir.va(); } catch (Exception e) { mal.va(LENTA); } });
                else abrir.va();
            } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); }
        }
        /** Pide la semana al servidor y espera a que lleguen tarjetas nuevas. Si no llega ninguna, puede ser una semana sin clases. */
        void semana(String fecha, Ok ok, Mal mal) { semana(fecha, 4000, ok, mal); }
        void semana(String fecha, long ms, Ok ok, Mal mal) {
            js("__rg.pideFecha(" + JSONObject.quote(fecha) + ")", r -> { if (!Boolean.TRUE.equals(r)) { mal.va("El calendario no está."); return; }
                hasta("__rg.calendario(" + JSONObject.quote(fecha) + ")", x -> ((JSONObject) x).optInt("semana") > 0, ms, 30, ok, m -> { try { ok.va(null); } catch (Exception e) { mal.va(String.valueOf(e.getMessage())); } }, ""); }, mal);
        }
        void intento(String q, Uno fin) {
            Mal mal = m -> { try { fin.va(new JSONObject().put("estado", "error").put("aviso", m)); } catch (Exception e) { } };
            Runnable mira = () -> hasta("__rg.mira()", x -> x instanceof JSONObject, 12000, 12, x -> fin.va((JSONObject) x), mal, "Sin respuesta.");
            // Un intento no se repite aunque se pierda la respuesta: se mira cómo va, para no pulsar dos veces
            una("__rg.intenta(" + q + ")", r -> { if (r instanceof JSONObject) fin.va((JSONObject) r); else mira.run(); }, m -> { if (m.equals(PERDIDA)) mira.run(); else mal.va(m); }, true);
        }
        void lista(JSONObject d, Ok ok, Mal mal) {
            Ok lee = e -> js("__rg.reservas()", ok, mal);
            usada = 0;
            abre("/cat/poliwin/mevesreserves/", e -> { if (((JSONObject) e).optBoolean("dentro")) lee.va(e); else entra(d, () -> abre("/cat/poliwin/mevesreserves/", lee, mal), mal); }, mal);
        }
        /** Lo que diga «Mis reservas» es lo que vale. */
        void confirma(JSONObject d, JSONObject k, JSONObject r, Ok fin) throws Exception {
            String antes = r.optString("estado"); boolean pulsado = r.optLong("clicReservar") > 0;
            lista(d, l -> {
                JSONArray a = (JSONArray) l; boolean esta = false; String act = norma(k.getString("actividad")), ini = k.getString("inicio");
                for (int i = 0; i < a.length(); i++) { JSONObject x = a.getJSONObject(i); String n = norma(x.optString("actividad")); if (k.getString("fecha").equals(x.optString("fecha")) && ini.equals(x.optString("inicio")) && (n.contains(act) || act.contains(n))) esta = true; }
                if (esta) r.put("estado", pulsado ? "reservada" : "ya_reservada");
                else if (antes.equals("reservada") || antes.equals("enviada") || antes.equals("ya_reservada")) r.put("estado", "sin_confirmar");
                fin.va(r);
            }, m -> { try { if (antes.equals("reservada") || antes.equals("enviada") || antes.equals("ya_reservada")) r.put("estado", "sin_confirmar"); fin.va(r); } catch (Exception e) { } });
        }
    }
    static String norma(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("\\s+", " ").trim().toLowerCase(); }
}
