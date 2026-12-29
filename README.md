# Reservas Gym

App de Android para reservar clases en la web del gimnasio. El propio móvil hace la reserva en cuanto se abre el plazo, aunque esté bloqueado. Sin servidor.

## Cómo se actualiza

1. Cada cambio que se sube a `main` pasa las pruebas y publica una APK firmada en **Releases** (`.github/workflows/version.yml`). El mensaje del commit son las notas de la versión.
2. La app lo mira al abrirse y ofrece actualizar. También en **Ajustes → Buscar actualización**.
3. No se ofrece entre 5 minutos antes y 2 después de una reserva, porque instalar cierra la app.

Necesita que el repositorio sea público y dos secretos en **Settings → Secrets and variables → Actions**: `ANDROID_KEYSTORE_BASE64` y `ANDROID_KEYSTORE_PASSWORD`. Guarda una copia de la clave: si se pierde, hay que desinstalar la app para instalar versiones nuevas.

## Cómo reserva

| Momento | Qué hace |
|---|---|
| T − 90 s | Android despierta la app con una alarma exacta y corrige el reloj con la hora de Internet |
| T − 80 s | Entra en la web con cada socio, cada uno en un navegador separado |
| T − 80 s | Mide el reloj del gimnasio, que es el que abre el plazo, y cuánto tarda el viaje hasta su web |
| T − 20 s | Vuelve a pedir el calendario y localiza la clase |
| T − 12 s | Ensaya: pulsa la clase sin reservar, y manda un aviso con cómo ha ido. Si la web ya enseña «Reservar», lo deja a la vista |
| T − 4 y − 1,5 s | Mantiene la conexión abierta |
| T | Suelta la reserva para que llegue justo cuando el reloj del gimnasio marca la hora. Es una sola petición, la misma que hace el botón «Reservar» de la web, sin abrir antes la clase. Si la web no la acepta así, abre la clase y pulsa «Reservar». Si dice que aún no es la hora, repite durante 8 s |
| Después | Comprueba en «Mis reservas» que está y avisa. Nunca dice «reservada» sin comprobarlo |

Las contraseñas se cifran con el almacén seguro de Android, no salen en las copias de seguridad y solo se escriben en la web del gimnasio.

## Partes

- `index.html`: las pantallas. Ábrelo en un navegador para verlas con datos inventados.
- `motor/reserva.js`: los pasos dentro de la web del gimnasio. Si cambia la web, se arregla aquí.
  Las clases y «Mis reservas» se leen con una petición suelta, sin abrir la página; reservar sí la abre. Si la lectura suelta no cuadra, se abre la página.
- `android/`: alarma, servicio, navegadores y actualizador, sin Gradle (`android/build.sh`).

## Pruebas

```
npm install --no-save playwright
node tests/motor.test.mjs
node tests/pantallas.test.mjs
```

En un emulador, con la pantalla apagada: `node tests/servidor.mjs 8123`, compilar con `GYM_BASE=http://10.0.2.2:8123` y `node tests/emulador.mjs regla|horas|avisos|manual|perdida`.
