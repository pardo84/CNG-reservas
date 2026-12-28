package app.reservasgym;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** Cuándo se abre cada clase. Sin nada de Android, para poder probarlo en el PC. */
final class Horario {
    static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    /** Cuánto tarde se puede llegar a una apertura (el móvil se estaba encendiendo, por ejemplo). */
    static final long TARDE = 120_000, ANTES = 90_000;

    private Horario() { }

    /** Siguiente apertura de una clase semanal. dia: 0 domingo … 6 sábado. Cuenta las de hace menos de TARDE. */
    static long siguiente(long ahora, int dia, LocalTime hora, int dias) {
        LocalDate hoy = Instant.ofEpochMilli(ahora).atZone(MADRID).toLocalDate();
        for (int i = -1; i <= 7; i++) {
            LocalDate d = hoy.plusDays(i);
            if (d.plusDays(dias).getDayOfWeek().getValue() % 7 != dia) continue;
            long t = d.atTime(hora).atZone(MADRID).toInstant().toEpochMilli();
            if (t >= ahora - TARDE) return t;
        }
        throw new IllegalStateException("dia " + dia);
    }

    /** Día de la clase que se abre en ese momento. */
    static String fecha(long apertura, int dias) { return Instant.ofEpochMilli(apertura).atZone(MADRID).toLocalDate().plusDays(dias).toString(); }

    /** Próximo día, desde hoy, que cae en ese día de la semana (para el simulacro: su plazo ya está abierto). */
    static String proxima(long ahora, int dia, LocalTime inicio) {
        java.time.ZonedDateTime z = Instant.ofEpochMilli(ahora).atZone(MADRID); LocalDate d = z.toLocalDate();
        if (d.getDayOfWeek().getValue() % 7 == dia && !z.toLocalTime().isBefore(inicio.minusMinutes(30))) d = d.plusDays(1);
        while (d.getDayOfWeek().getValue() % 7 != dia) d = d.plusDays(1);
        return d.toString();
    }
}
