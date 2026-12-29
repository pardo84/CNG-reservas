package app.reservasgym;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;

/** Programa el despertar de la siguiente apertura. También al encender el móvil, al actualizar la app y si cambia la hora. */
public class Alarma extends BroadcastReceiver {
    static final String RESULTADO = "resultado", MARCHA = "marcha", REVISION = "revision";

    @Override public void onReceive(Context c, Intent i) { try { programa(c); } catch (Exception e) { Log.e("RG", "alarma", e); } }

    static synchronized void programa(Context c) {
        long ahora = System.currentTimeMillis();
        java.util.List<String[]> perdidas = new java.util.ArrayList<>();
        long t = Almacen.con(c, d -> {
            long prox = Long.MAX_VALUE; JSONArray rs = d.getJSONArray("reglas");
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.getJSONObject(i); long antes = r.optLong("prox"), hecha = r.optLong("hecha");
                if (r.optBoolean("activa") && antes > 0 && antes + Horario.TARDE < ahora) {
                    boolean cortada = hecha == antes && r.optBoolean("enCurso") && antes + 2 * Horario.TARDE < ahora;
                    if (hecha != antes || cortada) {
                        String m = cortada ? "Android cerró la app durante la reserva. Comprueba «Mis reservas»." : "El móvil estaba apagado o Android no despertó la app. No se ha reservado.";
                        r.put("ultimo", new JSONObject().put("estado", "mal").put("texto", m).put("t", antes)); r.remove("enCurso");
                        Almacen.anota(d, "mal", r.optString("actividad") + " · " + r.optString("inicio"), m, null);
                        if (!r.optBoolean("semanal", true)) r.put("activa", false);
                        perdidas.add(new String[]{r.optString("actividad"), m});
                    }
                }
                if (!r.optBoolean("activa")) { r.put("prox", 0); continue; }
                long p = Horario.siguiente(ahora, r.getInt("dia"), Almacen.apertura(d, r), Almacen.dias(d));
                if (p == r.optLong("hecha")) { p = Horario.siguiente(p + Horario.TARDE + 1000, r.getInt("dia"), Almacen.apertura(d, r), Almacen.dias(d)); }
                if (r.optBoolean("enCurso")) { prox = Math.min(prox, p); continue; }
                r.put("prox", p).put("fecha", Horario.fecha(p, Almacen.dias(d))); prox = Math.min(prox, p);
            }
            d.remove("simulacro"); return prox;
        });
        for (String[] p : perdidas) avisa(c, "No se pudo reservar " + p[0], p[1], false);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getForegroundService(c, 1, new Intent(c, ReservaService.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (t == Long.MAX_VALUE) { am.cancel(pi); return; }
        long cuando = Math.max(t - Horario.ANTES, ahora + 300);
        // Como la alarma del despertador: Android no la retrasa aunque el móvil lleve horas parado
        if (exacta(c)) am.setAlarmClock(new AlarmManager.AlarmClockInfo(cuando, abre(c)), pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, pi);
        Log.i("RG", "alarma en " + (cuando - ahora) + " ms");
    }

    /** Un segundo aviso para después de la reserva: si Android ha matado la app a mitad, se cuenta y se sigue con la próxima. */
    static void vigila(Context c, long T) {
        AlarmManager am = c.getSystemService(AlarmManager.class); PendingIntent pi = PendingIntent.getBroadcast(c, 3, new Intent(c, Alarma.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        long t = T + 2 * Horario.TARDE + 5000; if (exacta(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi); else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
    }

    static boolean exacta(Context c) { return Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms(); }
    static PendingIntent abre(Context c) { return PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE); }

    static Notification.Builder nota(Context c, String canal) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(RESULTADO, "Resultado de las reservas", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(MARCHA, "Reserva en marcha", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(REVISION, "Revisión antes de reservar", NotificationManager.IMPORTANCE_DEFAULT));
        return new Notification.Builder(c, canal).setSmallIcon(R.drawable.ic_aviso).setColor(0xFF1F7AE0).setContentIntent(abre(c));
    }
    private static android.graphics.Bitmap dibujo(Context c, int cual) {
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888); android.graphics.drawable.Drawable d = c.getDrawable(cual); d.setBounds(0, 0, 256, 256); d.draw(new android.graphics.Canvas(b)); return b;
    }
    /** Todo lo que la app hace sola acaba en un aviso, con su dibujo de hecho o de error. */
    static void avisa(Context c, String titulo, String texto, boolean bien) { avisa(c, RESULTADO, titulo, texto, bien); }
    static void avisa(Context c, String canal, String titulo, String texto, boolean bien) {
        // De revisión, solo la última. Cada aviso va en su grupo: si no, Android los junta y esconde los dibujos
        int id = canal.equals(REVISION) ? 2 : (int) (System.currentTimeMillis() & 0xfffffff) + 10;
        c.getSystemService(NotificationManager.class).notify(id,
            nota(c, canal).setGroup("aviso" + id).setSmallIcon(bien ? R.drawable.ic_bien : R.drawable.ic_mal).setLargeIcon(dibujo(c, bien ? R.drawable.ic_hecho : R.drawable.ic_fallo)).setColor(bien ? 0xFF0B9E57 : 0xFFC81E1E).setContentTitle(titulo).setContentText(texto).setStyle(new Notification.BigTextStyle().bigText(texto)).setAutoCancel(true).build());
    }
}
