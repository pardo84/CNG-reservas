package app.reservasgym;

import android.content.Context;
import java.time.LocalTime;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Socios, auto-reservas, historial y ajustes. Solo se usa desde el proceso principal. */
final class Almacen {
    static final String HORA = "09:10";
    static final int MAX_SOCIOS = 4, MAX_HISTORIAL = 200;
    private static JSONObject d;
    private Almacen() { }

    interface Cambio<T> { T haz(JSONObject d) throws Exception; }

    /** Lee o cambia los datos sin que dos cosas a la vez se pisen, y los guarda si han cambiado. */
    static synchronized <T> T con(Context c, Cambio<T> f) {
        try {
            if (d == null) d = new JSONObject(c.getSharedPreferences("datos", 0).getString("d", "{}"));
            String antes = d.toString();
            for (String k : new String[]{"socios", "reglas", "historial"}) if (!d.has(k)) d.put(k, new JSONArray());
            if (!d.has("ajustes")) d.put("ajustes", new JSONObject().put("hora", HORA).put("dias", 7));
            // Hasta la 1.0.10 la hora de serie era las 9:15: quien no la había cambiado pasa a la nueva, una sola vez
            if (!d.has("base")) { JSONObject a = d.getJSONObject("ajustes"); if (a.optString("hora").equals("09:15")) a.put("hora", HORA); d.put("base", HORA); }
            T r = f.haz(d); String ahora = d.toString();
            if (!ahora.equals(antes)) c.getSharedPreferences("datos", 0).edit().putString("d", ahora).commit();
            return r;
        } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new RuntimeException(e.getMessage(), e); }
    }
    static JSONObject busca(JSONArray a, String id) { for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && id.equals(o.optString("id"))) return o; } return null; }
    static void quita(JSONArray a, String id) { for (int i = a.length() - 1; i >= 0; i--) if (id.equals(a.optJSONObject(i).optString("id"))) a.remove(i); }
    static String nuevoId() { return java.util.UUID.randomUUID().toString().substring(0, 8); }
    /** La hora de esa auto-reserva; si no tiene una propia, la general. */
    static LocalTime apertura(JSONObject d, JSONObject regla) { String h = regla.optString("hora"); return h.isEmpty() ? apertura(d) : LocalTime.parse(h); }
    static LocalTime apertura(JSONObject d) { return LocalTime.parse(d.optJSONObject("ajustes").optString("hora", HORA)); }
    static int dias(JSONObject d) { return d.optJSONObject("ajustes").optInt("dias", 7); }

    /** Añade una línea al principio del historial. estado: bien, mal o info. */
    static void anota(JSONObject d, String estado, String titulo, String texto, JSONArray detalle) throws JSONException {
        JSONArray h = d.getJSONArray("historial"), n = new JSONArray();
        n.put(new JSONObject().put("t", System.currentTimeMillis()).put("estado", estado).put("titulo", titulo).put("texto", texto).put("detalle", detalle == null ? new JSONArray() : detalle));
        for (int i = 0; i < h.length() && i < MAX_HISTORIAL - 1; i++) n.put(h.get(i));
        d.put("historial", n);
    }
}
