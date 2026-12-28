package app.reservasgym;
import java.time.*;
/** Cambios de hora, llegar tarde y día de la clase. Se ejecuta con java -ea. */
public class HorarioTest {
    static long ms(String s) { return LocalDateTime.parse(s).atZone(Horario.MADRID).toInstant().toEpochMilli(); }
    static void es(Object a, Object b) { if (!a.equals(b)) throw new AssertionError(a + " en lugar de " + b); }
    public static void main(String[] x) {
        LocalTime H = LocalTime.of(9, 15);
        es(Horario.siguiente(ms("2026-12-28T08:00"), 1, H, 7), ms("2026-12-28T09:15"));                 // lunes, hoy
        es(Horario.siguiente(ms("2026-12-28T09:16:30"), 1, H, 7), ms("2026-12-28T09:15"));              // un minuto y medio tarde: aún vale
        es(Horario.siguiente(ms("2026-12-28T09:17:01"), 1, H, 7), ms("2027-01-04T09:15"));              // ya no: la semana que viene
        es(Horario.fecha(ms("2026-12-28T09:15"), 7), "2027-01-04");
        es(Horario.siguiente(ms("2027-03-27T12:00"), 0, H, 7), ms("2027-03-28T09:15"));                 // cambio al horario de verano
        es(ms("2027-03-28T09:15") - ms("2027-03-27T09:15"), 23 * 3600000L);
        es(Horario.siguiente(ms("2027-10-30T12:00"), 0, H, 7), ms("2027-10-31T09:15"));                 // y al de invierno
        es(Horario.siguiente(ms("2026-12-28T08:00"), 3, H, 2), ms("2026-12-28T09:15"));                 // si se abriera dos días antes
        es(Horario.siguiente(ms("2026-12-29T00:01"), 1, LocalTime.of(0, 0), 7), ms("2027-01-04T00:00"));
        es(Horario.siguiente(ms("2026-12-29T00:01"), 2, LocalTime.of(0, 0), 7), ms("2026-12-29T00:00"));
        es(Horario.proxima(ms("2026-12-28T08:00"), 1, LocalTime.of(18, 0)), "2026-12-28");
        es(Horario.proxima(ms("2026-12-28T17:45"), 1, LocalTime.of(18, 0)), "2027-01-04");
        es(Horario.proxima(ms("2026-12-28T17:45"), 5, LocalTime.of(18, 0)), "2027-01-01");
        System.out.println("Horario: todo bien");
    }
}
