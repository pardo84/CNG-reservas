package app.reservasgym;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.time.LocalTime;
import org.json.JSONArray;
import org.json.JSONObject;

/** La interfaz: una página propia, guardada en la app, con un puente para pedir cosas. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static WeakReference<MainActivity> viva = new WeakReference<>(null);
    private WebView web; private FrameLayout marco; private Updater updater; private final Cliente[] clientes = new Cliente[Almacen.MAX_SOCIOS];

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); viva = new WeakReference<>(this);
        if (getResources().getBoolean(R.bool.prueba)) WebView.setWebContentsDebuggingEnabled(true);
        web = new WebView(this); web.setBackgroundColor(getColor(R.color.fondo));
        marco = new FrameLayout(this); marco.setBackgroundColor(getColor(R.color.fondo)); marco.addView(web, new FrameLayout.LayoutParams(-1, -1)); setContentView(marco);
        marco.setOnApplyWindowInsetsListener((v, ins) -> {
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout()); v.setPadding(i.left, i.top, i.right, i.bottom); return WindowInsets.CONSUMED; }
            v.setPadding(ins.getSystemWindowInsetLeft(), ins.getSystemWindowInsetTop(), ins.getSystemWindowInsetRight(), ins.getSystemWindowInsetBottom()); return ins.consumeSystemWindowInsets();
        });
        web.getSettings().setJavaScriptEnabled(true); web.getSettings().setDomStorageEnabled(true); web.getSettings().setAllowFileAccess(false); web.getSettings().setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (!HOST.equals(r.getUrl().getHost())) return null;
                try { return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html")); } catch (Exception e) { return null; }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl(); if (HOST.equals(u.getHost())) return false;
                if ("https".equals(u.getScheme()) && "github.com".equals(u.getHost())) try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { }
                return true;
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { if (web != v) return true; web = null; marco.removeView(v); v.destroy(); recreate(); return true; }
        });
        updater = new Updater(this, web); web.addJavascriptInterface(new Puente(), "AndroidApp"); web.loadUrl("https://" + HOST + "/");
        try { Alarma.programa(this); } catch (Exception e) { android.util.Log.e("RG", "programa", e); }
    }
    @Override protected void onResume() { super.onResume(); if (updater != null) updater.onResume(); refresca(); }
    // Al salir un momento y volver, el navegador sigue listo; pasado un rato se cierra para no gastar
    private final android.os.Handler tarde = new android.os.Handler(android.os.Looper.getMainLooper()); private final Runnable suelta = this::web_suelta;
    @Override protected void onStart() { super.onStart(); tarde.removeCallbacks(suelta); }
    @Override protected void onStop() { super.onStop(); tarde.postDelayed(suelta, 180_000); }
    @Override protected void onDestroy() { tarde.removeCallbacks(suelta); web_suelta(); if (updater != null) updater.cerrar(); super.onDestroy(); }
    private void web_suelta() { for (int i = 0; i < clientes.length; i++) if (clientes[i] != null && pendientes == 0) { clientes[i].suelta(); clientes[i] = null; } }
    private int pendientes;
    @Override public void onBackPressed() { if (web == null) { finish(); return; } web.evaluateJavascript("window.__atras?window.__atras():false", r -> { if (!"true".equals(r)) moveTaskToBack(true); }); }
    @Override public void onRequestPermissionsResult(int q, String[] p, int[] r) { refresca(); if (r.length > 0 && r[0] != PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) avisos(); }

    /** Los datos han cambiado fuera de la página (una reserva a la hora, un permiso). */
    static void refresca() { MainActivity a = viva.get(); if (a != null) a.runOnUiThread(() -> { if (a.web != null) a.web.evaluateJavascript("window.__refresca&&window.__refresca()", null); }); }
    private void responde(int n, JSONObject r) { if (web != null) web.evaluateJavascript("window.__resp&&window.__resp(" + n + "," + r + ")", null); }
    private boolean bateria() { return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }
    private void avisos() { try { startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())); } catch (Exception e) { } }

    private static JSONArray detalle(JSONObject r) { JSONArray a = new JSONArray(); ReservaService.tecnico(r, a); return a.length() == 0 ? null : a; }
    private interface Hace { Object haz() throws Exception; }
    /** Cada orden devuelve {ok:…} o {error:«…»}. */
    private static String da(Hace f) { try { Object r = f.haz(); return new JSONObject().put("ok", r == null ? true : r).toString(); } catch (Exception e) { return Cliente.error(e.getMessage() == null ? "Algo ha fallado." : e.getMessage()).toString(); } }

    final class Puente {
        @JavascriptInterface public String estado() { return da(() -> Almacen.con(MainActivity.this, d -> {
            JSONObject r = new JSONObject(d.toString()); JSONArray s = r.getJSONArray("socios"); for (int i = 0; i < s.length(); i++) s.getJSONObject(i).remove("clave");
            return r.put("max", Almacen.MAX_SOCIOS).put("ahora", System.currentTimeMillis()).put("navegador", String.valueOf(WebView.getCurrentWebViewPackage() == null ? "" : WebView.getCurrentWebViewPackage().versionName)).put("android", Build.VERSION.RELEASE).put("permisos", new JSONObject().put("avisos", getSystemService(NotificationManager.class).areNotificationsEnabled()).put("alarma", Alarma.exacta(MainActivity.this)).put("bateria", bateria()));
        })); }

        /** {id?, nombre, usuario, clave?} */
        @JavascriptInterface public String guardaSocio(String j) { return da(() -> { JSONObject n = new JSONObject(j); String cl = n.optString("clave"), nom = n.optString("nombre").trim(), us = n.optString("usuario").trim(); String cif = cl.isEmpty() ? null : Secreto.cifra(cl);
            if (nom.isEmpty() || us.isEmpty()) throw new Exception("Falta el nombre o el usuario.");
            return Almacen.con(MainActivity.this, d -> { JSONArray a = d.getJSONArray("socios"); JSONObject s = Almacen.busca(a, n.optString("id"));
                for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i) != s && us.equalsIgnoreCase(a.getJSONObject(i).optString("usuario"))) throw new Exception("Ese usuario ya está en la app.");
                if (s == null) { if (cif == null) throw new Exception("Falta la contraseña."); if (a.length() >= Almacen.MAX_SOCIOS) throw new Exception("Caben " + Almacen.MAX_SOCIOS + " socios como máximo.");
                    int h = 0; for (boolean libre = false; !libre; ) { libre = true; for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getInt("hueco") == h) { libre = false; h++; break; } }
                    s = new JSONObject().put("id", Almacen.nuevoId()).put("hueco", h); a.put(s); }
                else if (cif == null && !us.equals(s.optString("usuario"))) throw new Exception("Escribe también la contraseña del nuevo usuario.");
                s.put("nombre", nom).put("usuario", us); if (cif != null) s.put("clave", cif); s.remove("fallo"); return s.getString("id"); }); }); }
        @JavascriptInterface public String borraSocio(String id) { return da(() -> { Almacen.con(MainActivity.this, d -> { Almacen.quita(d.getJSONArray("socios"), id); JSONArray r = d.getJSONArray("reglas");
            for (int i = r.length() - 1; i >= 0; i--) { JSONArray s = r.getJSONObject(i).getJSONArray("socios"); for (int k = s.length() - 1; k >= 0; k--) if (id.equals(s.getString(k))) s.remove(k); if (s.length() == 0) r.remove(i); } return null; }); Alarma.programa(MainActivity.this); return null; }); }

        /** {id?, actividad, dia, inicio, socios:[ids], semanal, activa} */
        @JavascriptInterface public String guardaRegla(String j) { return da(() -> { JSONObject n = new JSONObject(j); LocalTime.parse(n.getString("inicio")); int dia = n.getInt("dia"); if (dia < 0 || dia > 6 || n.getString("actividad").trim().isEmpty()) throw new Exception("Falta la clase."); if (n.getJSONArray("socios").length() == 0) throw new Exception("Elige al menos un socio.");
            Almacen.con(MainActivity.this, d -> { JSONArray a = d.getJSONArray("reglas"); JSONObject r = Almacen.busca(a, n.optString("id"));
                if (r == null) { for (int i = 0; i < a.length(); i++) { JSONObject x = a.getJSONObject(i); if (x.getInt("dia") == dia && x.getString("inicio").equals(n.getString("inicio")) && x.getString("actividad").equalsIgnoreCase(n.getString("actividad"))) throw new Exception("Ya tienes una auto-reserva de esa clase."); } r = new JSONObject().put("id", Almacen.nuevoId()); a.put(r); }
                for (String k : new String[]{"actividad", "dia", "inicio", "socios", "semanal", "activa"}) r.put(k, n.get(k)); return null; }); Alarma.programa(MainActivity.this); return null; }); }
        @JavascriptInterface public String borraRegla(String id) { return da(() -> { Almacen.con(MainActivity.this, d -> { Almacen.quita(d.getJSONArray("reglas"), id); return null; }); Alarma.programa(MainActivity.this); return null; }); }
        @JavascriptInterface public String ajustes(String hora, int dias) { return da(() -> { LocalTime.parse(hora); if (dias < 0 || dias > 30) throw new Exception("Días no válidos."); Almacen.con(MainActivity.this, d -> { d.put("ajustes", new JSONObject().put("hora", hora).put("dias", dias)); JSONArray r = d.getJSONArray("reglas"); for (int i = 0; i < r.length(); i++) r.getJSONObject(i).put("prox", 0); return null; }); Alarma.programa(MainActivity.this); return null; }); }

        /** Ensayo de verdad: con su alarma, para poder bloquear el móvil. Se queda en «Reservar» sin pulsarlo. */
        @JavascriptInterface public String simulacro(String regla) { return da(() -> { long T = System.currentTimeMillis() + 120_000; Almacen.con(MainActivity.this, d -> { JSONArray rs = d.getJSONArray("reglas"); JSONObject r = Almacen.busca(rs, regla); if (r == null) throw new Exception("Esa auto-reserva ya no está.");
            for (int i = 0; i < rs.length(); i++) { JSONObject x = rs.getJSONObject(i); if (x.optBoolean("activa") && Math.abs(x.optLong("prox") - T) < 600_000) throw new Exception("Hay una reserva de verdad en menos de 10 minutos. Haz el simulacro después."); }
            d.put("simulacro", new JSONObject().put("regla", regla).put("T", T).put("fecha", Horario.proxima(T, r.getInt("dia"), LocalTime.parse(r.getString("inicio"))))); return null; }); Alarma.programa(MainActivity.this); return T; }); }

        @JavascriptInterface public void permiso(String cual) { runOnUiThread(() -> { try {
            if (cual.equals("avisos")) { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 5); else avisos(); }
            else if (cual.equals("bateria")) startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
            else if (cual.equals("alarma") && Build.VERSION.SDK_INT >= 31) startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } }); }

        /** Preguntas a la web del gimnasio: la respuesta llega después a window.__resp(n, …). */
        @JavascriptInterface public void pide(int n, String socio, String op, String datos) { runOnUiThread(() -> { try {
            JSONObject s = Almacen.con(MainActivity.this, d -> Almacen.busca(d.getJSONArray("socios"), socio)); if (s == null) throw new Exception("Ese socio ya no está.");
            JSONObject q = new JSONObject(datos).put("usuario", s.getString("usuario")).put("clave", Secreto.descifra(s.getString("clave"))); int h = s.getInt("hueco");
            if (!op.matches("probar|clases|reservas|anular|reservar|prepara")) throw new Exception("Orden desconocida");
            if (clientes[h] == null) clientes[h] = new Cliente(getApplicationContext(), h); pendientes++;
            clientes[h].pide(op, q, 90_000, r -> { pendientes--; try {
                boolean clave = SesionGym.CLAVE.equals(r.optString("error"));
                Almacen.con(MainActivity.this, d -> { JSONObject x = Almacen.busca(d.getJSONArray("socios"), socio); if (x != null) { if (clave) x.put("fallo", true); else if (!r.has("error")) x.remove("fallo"); }
                    if (op.equals("anular")) Almacen.anota(d, r.has("error") ? "mal" : "info", "Anular · " + q.optString("titulo"), s.getString("nombre") + ": " + (r.has("error") ? r.getString("error") : "anulada"), null);
                    if (op.equals("reservar")) { String e = r.optString("estado"); r.put("frase", r.has("error") ? r.getString("error") : ReservaService.frase(r)); r.put("bien", e.equals("reservada") || e.equals("ya_reservada"));
                        Almacen.anota(d, r.getBoolean("bien") ? "bien" : "mal", q.getString("actividad") + " · " + q.getString("fecha").substring(8) + "/" + q.getString("fecha").substring(5, 7) + " " + q.getString("inicio"), s.getString("nombre") + ": " + r.getString("frase"), detalle(r)); }
                    return null; });
            } catch (Exception e) { } responde(n, r); });
        } catch (Exception e) { responde(n, Cliente.error(e.getMessage())); } }); }

        @JavascriptInterface public void update(String url) { runOnUiThread(() -> updater.start(url)); }
    }
}
