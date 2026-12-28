package app.reservasgym;

import android.os.SystemClock;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

/** Cuánto se desvía el reloj del móvil de la hora exacta de Internet (SNTP). */
final class Reloj {
    private Reloj() { }

    /** Milisegundos que hay que sumar al reloj del móvil, o null si no se ha podido saber. No llamar en el hilo de la interfaz. */
    static Long desfase() {
        Long mejor = null; long ida = 1000;
        for (String h : new String[]{"time.google.com", "time.google.com", "time.cloudflare.com", "es.pool.ntp.org"}) {
            try (DatagramSocket s = new DatagramSocket()) {
                s.setSoTimeout(1500); byte[] b = new byte[48]; b[0] = 0x23;
                InetAddress a = InetAddress.getByName(h); long w0 = System.currentTimeMillis(), e0 = SystemClock.elapsedRealtimeNanos();
                s.send(new DatagramPacket(b, 48, a, 123)); DatagramPacket p = new DatagramPacket(b, 48); s.receive(p);
                long total = (SystemClock.elapsedRealtimeNanos() - e0) / 1_000_000, w1 = w0 + total, t1 = lee(b, 32), t2 = lee(b, 40);
                int capa = b[1] & 0xff; if (p.getLength() < 48 || (b[0] & 7) != 4 || capa == 0 || capa > 15 || t1 <= 0 || !p.getAddress().equals(a)) continue;
                long viaje = total - (t2 - t1);
                if (viaje >= 0 && viaje < ida) { ida = viaje; mejor = ((t1 - w0) + (t2 - w1)) / 2; }
            } catch (Exception e) { }
        }
        return mejor;
    }
    private static long lee(byte[] b, int i) {
        long s = 0, f = 0; for (int k = 0; k < 4; k++) { s = s << 8 | b[i + k] & 0xff; f = f << 8 | b[i + 4 + k] & 0xff; }
        return s == 0 ? 0 : (s - 2208988800L + ((s & 0x80000000L) == 0 ? 0x100000000L : 0)) * 1000 + (f * 1000 >> 32);
    }
}
