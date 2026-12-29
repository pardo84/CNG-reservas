// El motor contra la web simulada, en un Chromium de verdad. Necesita playwright (npm i --no-save playwright).
import fs from 'node:fs'; import assert from 'node:assert/strict'; import { crea } from './web-simulada.mjs';
const { chromium } = await import('playwright');
const MOTOR = fs.readFileSync(new URL('../motor/reserva.js', import.meta.url), 'utf8');
const nav = await chromium.launch(); let n = 0;
const en = d => new Date(Date.now() + d * 864e5).toISOString().slice(0, 10), ISO = en(7);
async function caso(nombre, opc, f) {
  const S = crea(opc), p = await S.escucha(), ctx = await nav.newContext({ viewport: { width: 1280, height: 900 } }), g = await ctx.newPage(), B = `http://127.0.0.1:${p}`;
  const rg = (m, ...a) => g.evaluate(([src, m, a]) => { (0, eval)(src); return window.__rg[m](...a); }, [MOTOR, m, a]);
  const hasta = async (fn, ms = 4000) => { const t = Date.now(); for (;;) { const r = await fn().catch(() => null); if (r) return r; if (Date.now() - t > ms) throw new Error('tiempo agotado: ' + nombre); await new Promise(r => setTimeout(r, 15)); } };
  const entra = async (u = 'ana', c = 'clave-' + u) => { await g.goto(B + '/cat/poliwin/reserves'); assert.equal((await rg('estado')).entrada, true); await rg('entra', u, c); };
  const calendario = async () => { await entra(); await hasta(async () => (await rg('estado')).dentro); await rg('irActividades'); await hasta(async () => (await rg('calendario', ISO)).listo); await rg('pideFecha', ISO); await hasta(async () => (await rg('calendario', ISO)).nuevas); };
  const intenta = async q => (await rg('intenta', { fecha: ISO, ...q })) || hasta(() => rg('mira'), 6000);
  const pulsa = async () => (await rg('pulsa')) || hasta(() => rg('mira'), 6000);
  try { await f({ S, g, B, rg, hasta, entra, calendario, intenta, pulsa }); console.log('bien ', nombre); n++; } finally { await ctx.close(); S.servidor.close(); S.servidor.closeAllConnections(); }
}
const FB = { actividad: 'Full Body', inicio: '06:15' };
try {
  await Promise.all([
    caso('contraseña incorrecta', {}, async c => { await c.entra('ana', 'mal'); const e = await c.hasta(async () => { const e = await c.rg('estado'); return e.error && e; }); assert.match(e.error, /incorrectes/); assert.equal(e.dentro, false); }),
    caso('lista y localiza la clase exacta', {}, async c => { await c.calendario(); const l = await c.rg('clases', ISO); assert.equal(l.length, 4); assert.deepEqual([l[0].nombre, l[0].inicio, l[0].ocupadas, l[0].plazas, l[0].sala], ['FULL BODY', '06:15', 3, 20, 'SALA 2']);
      const x = await c.rg('localiza', { fecha: ISO, actividad: 'pilates', inicio: '9:15' }); assert.match(x.texto, /^PILATES 09:15/); assert.equal((await c.rg('localiza', { fecha: ISO, actividad: 'Yoga', inicio: '09:15' })).hay, false); }),
    caso('cerrada, luego reserva en el día correcto', { abre: Infinity }, async c => { await c.calendario(); assert.equal((await c.intenta(FB)).estado, 'cerrada'); c.S.abre = 0; const r = await c.intenta(FB); assert.equal(r.estado, 'enviada'); assert.ok(r.clicReservar > 0); assert.equal(c.S.reservas.length, 1); assert.equal(c.S.reservas[0].f, ISO); await c.hasta(async () => (await c.rg('calendario', ISO)).nuevas); assert.equal((await c.intenta(FB)).estado, 'ya_reservada'); }),
    caso('llena', { plenas: true }, async c => { await c.calendario(); assert.equal((await c.intenta(FB)).estado, 'llena'); }),
    caso('conflicto de horario', { conflicto: true }, async c => { await c.calendario(); assert.equal((await c.intenta(FB)).estado, 'conflicto'); }),
    caso('el simulacro no reserva', {}, async c => { await c.calendario(); assert.equal((await c.intenta({ ...FB, simulacro: true })).estado, 'simulacro'); await new Promise(r => setTimeout(r, 200)); assert.equal(c.S.reservas.length, 0); }),
    caso('sin confirmación: se comprueba en Mis reservas y se anula', { muda: true }, async c => { await c.calendario(); assert.equal((await c.intenta(FB)).estado, 'enviada'); await c.g.goto(c.B + '/cat/poliwin/mevesreserves/'); const [r] = await c.rg('reservas'); assert.deepEqual([r.fecha, r.inicio, r.actividad, r.sala], [ISO, '06:15', 'FULL BODY', 'SALA 3']); await c.g.goto(`${c.B}/cat/poliwin/anularreserva/${r.id}/s`); assert.equal((await c.rg('reservas')).length, 0); }),
    ...[false, true].map(sin => caso('elige el calendario de socios, no el público' + (sin ? ' (sin enlace directo)' : ''), {}, async c => { c.S.sinEnlace = sin; await c.calendario(); assert.match(c.g.url(), /\/poliwin\/groupclasses\/[\w-]+\/abc123/); assert.equal((await c.intenta(FB)).estado, 'enviada'); })),
    caso('en el calendario público avisa de que falta entrar', {}, async c => { await c.entra(); await c.hasta(async () => (await c.rg('estado')).dentro); await c.g.goto(c.B + '/cat/poliwin/slogin-groupclasses/dataAct/abc123'); await c.rg('pideFecha', ISO); await c.hasta(async () => (await c.rg('calendario', ISO)).nuevas); assert.equal((await c.rg('calendario', ISO)).publico, true); assert.equal((await c.intenta(FB).catch(() => c.hasta(() => c.rg('mira')))).estado, 'sesion'); }),
    caso('la sesión caduca al pulsar la clase', {}, async c => { await c.calendario(); c.S.caduca(); await c.rg('intenta', { fecha: ISO, ...FB }).catch(() => 0); assert.equal(await c.hasta(async () => { const r = await c.rg('mira'); return r && r.estado; }), 'sesion'); }),
    ...['ferreserva', 'doble', 'condicions'].map(v => caso('confirma en la ventana ' + v, { ventana: v }, async c => { await c.calendario(); const r = await c.intenta(FB); assert.equal(r.estado, 'enviada', r.aviso); assert.equal(c.S.registro.filter(x => x.q === 'reserva').length, 1); })),
    caso('clase completa en la tarjeta pero con «Reservar»', {}, async c => { await c.calendario(); await c.g.evaluate(() => document.querySelectorAll('.class .occupation').forEach(d => { d.innerText = '20/20'; })); assert.equal((await c.intenta(FB)).estado, 'enviada'); }),
    caso('aviso desconocido tras confirmar: consta que se pulsó', { resultado: true }, async c => { await c.calendario(); const r = await c.intenta(FB); assert.equal(r.estado, 'aviso'); assert.ok(r.clicReservar > 0); assert.equal(c.S.reservas.length, 1); }),
    caso('no confirma dos veces si la web tarda', { latencia: 1200 }, async c => { await c.calendario(); assert.equal((await c.intenta(FB)).estado, 'enviada'); assert.equal(c.S.registro.filter(x => x.q === 'reserva').length, 1); }),
    ...[false, true].map(latin => caso('leer directamente da lo mismo que abrir la página' + (latin ? ' (con acentos en Latin-1)' : ''), {}, async c => {
      c.S.latin = latin; await c.calendario(); await c.intenta(FB); await c.hasta(async () => (await c.rg('calendario', ISO)).nuevas); const abierta = await c.rg('semana'); await c.g.goto(c.B + '/cat/poliwin/mevesreserves/'); const mis = await c.rg('reservas');
      await c.g.goto(c.B + '/favicon.ico'); const lee = async (n, que, q) => { await c.rg('lee', n, que, q); return c.hasta(() => c.rg('leido', n)); };
      const r = await lee(1, 'semana', { fecha: ISO }); assert.equal(r.cual, 'abc123'); assert.deepEqual(r.semana, abierta); assert.equal(Object.keys(r.semana).length, 7); assert.equal(r.semana[ISO].filter(x => x.reservada).length, 1); if (latin) assert.ok(r.semana[ISO].some(x => x.nombre === 'PILATES SÈNIOR'));
      assert.equal(mis.length, 1); assert.deepEqual((await lee(2, 'reservas')).reservas, mis);
      c.S.vacia = true; assert.deepEqual((await lee(3, 'semana', { fecha: ISO, cual: 'abc123' })).semana[ISO], []); c.S.vacia = false;
      c.S.caida = true; assert.equal((await lee(4, 'semana', { fecha: ISO, cual: 'abc123' })).error, 'red'); c.S.caida = false;
      await lee(5, 'anula', { id: mis[0].id }); assert.equal((await lee(6, 'reservas')).reservas.length, 0);
      c.S.caduca(); assert.equal((await lee(7, 'semana', { fecha: ISO, cual: 'abc123' })).fuera, true); assert.equal((await lee(8, 'reservas')).fuera, true); })),
    caso('apunta lo que envía la web, sin tocarlo', {}, async c => { await c.calendario(); const s = await c.intenta({ ...FB, simulacro: true }); assert.match(s.boton, /Reservar/); assert.deepEqual(s.envios, [`/x/abre ["${ISO}","FULL BODY","06:15"]`]); const r = await c.intenta(FB); assert.equal(r.estado, 'enviada'); assert.ok(r.envios.length >= 2); assert.match(r.envios[1], /^\/x\/reserva/); }),
    ...['condicions', 'ferreserva'].map(ventana => caso('ensayo: deja «Reservar» a la vista y luego solo lo pulsa (' + ventana + ')', { ventana }, async c => { const S = c.S; await c.calendario(); const s = await c.intenta({ ...FB, arma: true }); assert.equal(s.estado, 'armada'); assert.equal(S.reservas.length, 0); S.registro = []; const r = await c.pulsa(); assert.equal(r.estado, 'enviada'); assert.deepEqual(S.registro.filter(x => /abre|reserva/.test(x.q)).map(x => x.q), ['reserva']); assert.equal(S.reservas.length, 1); })),
    caso('ensayo con el plazo cerrado: no deja nada a medias', { abre: Date.now() + 36e5 }, async c => { const S = c.S; await c.calendario(); assert.equal((await c.intenta({ ...FB, arma: true })).estado, 'cerrada'); assert.equal((await c.pulsa()).estado, 'desarmada'); S.abre = 0; assert.equal((await c.intenta(FB)).estado, 'enviada'); assert.equal(S.reservas.length, 1); }),
    caso('una clase sin acción no hace esperar', { plenas: true }, async c => { c.S.sinAccion = true; await c.calendario(); assert.equal((await c.rg('intenta', { fecha: ISO, ...FB })).estado, 'llena'); }),
    caso('una página a medio cargar no se da por buena', {}, async c => { await c.calendario(); c.S.trozos = 2600; c.g.goto(`${c.B}/cat/poliwin/groupclasses/${ISO}/abc123`, { waitUntil: 'commit' }).catch(() => 0); const v = []; await c.hasta(async () => { const k = await c.rg('calendario', ISO), n = (await c.rg('semana'))[ISO]; if (k.semana) v.push(n && n.length); return v.length > 3; }); assert.ok(v.every(n => n === 4), v.join()); }),
    caso('la web cambia de página tras confirmar', { salta: true }, async c => { await c.calendario(); await c.rg('intenta', { fecha: ISO, ...FB }).catch(() => 0); await c.g.waitForURL('**/mevesreserves/'); const r = await c.hasta(() => c.rg('mira')); assert.equal(r.estado, 'enviada'); assert.ok(r.clicReservar > 0); assert.equal(c.S.reservas.length, 1);
      // Un intento nuevo no hereda la nota del anterior
      await c.g.goto(c.B + '/cat/poliwin/groupclasses/dataAct/abc123'); await c.rg('intenta', { fecha: ISO, actividad: 'Yoga', inicio: '06:15' }); assert.equal((await c.rg('mira')).estado, 'sin_intento'); }),
    caso('sesión caducada', {}, async c => { await c.calendario(); c.S.caduca(); await c.g.goto(c.B + '/cat/poliwin/reserves'); assert.equal((await c.rg('estado')).entrada, true); }),
  ]);
} finally { await nav.close(); }
console.log(n + ' pruebas del motor, todas bien');
