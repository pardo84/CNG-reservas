// Las pantallas con datos inventados: que se abran sin errores, no se salgan de ancho y hagan lo que dicen.
import assert from 'node:assert/strict'; import { pathToFileURL, fileURLToPath } from 'node:url'; import path from 'node:path';
const { chromium } = await import('playwright'), U = pathToFileURL(fileURLToPath(new URL('../index.html', import.meta.url))).href, dir = process.argv[2];
const n = await chromium.launch(), errores = [];
const abre = async (h = '', w = 360) => { const p = await n.newPage({ viewport: { width: w, height: 740 }, timezoneId: 'America/New_York' }); p.on('pageerror', e => errores.push(e.message)); await p.goto(U + h); return p; };
const foto = async (p, k) => { assert.ok(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth), k + ' se sale de ancho'); if (dir) await p.screenshot({ path: path.join(dir, k + '.png') }); };
try {
  const p = await abre(); await p.waitForSelector('.lista'); await p.click('.dia >> nth=2'); await p.waitForSelector('.lista .fila'); await foto(p, 'clases');
  await p.click('text=Pilates'); await foto(p, 'clase'); await p.click('#ya'); await p.waitForSelector('#hoja:not([open])', { state: 'attached' });
  await p.click('.dia >> nth=9'); await p.waitForSelector('.lista .fila'); await p.click('text=Hatha ioga'); await p.fill('#hr', '08:00'); assert.match(await p.innerText('#una'), /a las 08:00/); await p.fill('#hr', '09:10'); await foto(p, 'cerrada'); await p.click('#una'); assert.match(await p.innerText('#m'), /Una vez/); await foto(p, 'auto');
  // Cambiar la hora de una y eliminar: desde la lista y desde su hoja. «Volver» no borra
  assert.equal(await p.locator('text=/simulacro/i').count(), 0); await p.click('[data-ed] >> nth=0'); assert.equal(await p.inputValue('#hr'), '09:10'); await p.fill('#hr', '10:30'); await foto(p, 'cambiar'); await p.click('#g'); assert.match(await p.innerText('.regla >> nth=0'), /a las 10:30/); assert.match(await p.innerText('.regla >> nth=1'), /a las 09:10/);
  const nR = () => p.locator('.regla').count(), habia = await nR(); await p.click('[data-bo] >> nth=0'); await foto(p, 'eliminar'); await p.click('#hoja [data-x]'); await p.waitForTimeout(80); assert.equal(await nR(), habia);
  await p.click('[data-bo] >> nth=0'); await p.click('#si'); await p.waitForSelector('text=Reserva automática eliminada'); assert.equal(await nR(), habia - 1); await p.click('[data-ed] >> nth=0'); await p.click('#b'); await p.waitForTimeout(80); await p.click('#si'); await p.waitForFunction(n => document.querySelectorAll('.regla').length === n, habia - 2);

  assert.equal(await p.evaluate(() => window.__atras()), true); await p.click('nav >> text=Mis reservas'); await p.waitForSelector('[data-a]'); await foto(p, 'mias'); await p.click('[data-a] >> nth=0'); await foto(p, 'anular'); await p.click('#si'); await p.waitForSelector('text=Reserva anulada'); assert.equal(await p.locator('[data-a]').count(), 1);
  await p.click('nav >> text=Ajustes'); await foto(p, 'ajustes'); await p.click('#perm'); await foto(p, 'permisos'); await p.click('[data-p]'); assert.equal(await p.locator('[data-p]').count(), 0);
  const q = await abre('#nuevo', 320); await foto(q, 'nuevo'); await q.click('#n'); await q.fill('#no', '<b>Eva</b>'); await q.fill('#us', '1'); await q.fill('#cl', 'x'); await foto(q, 'socio'); await q.click('#g'); await q.waitForSelector('text=Batería sin'); assert.equal(await q.locator('b b').count(), 0);
  // Una consulta por semana: cambiar de día no pregunta; al abrir otra vez se ve lo guardado sin esperar
  const c = await abre('?'); await c.waitForSelector('.lista .fila, .vacio'); await c.evaluate(() => { const o = A.pide; window.ops = []; A.pide = (...a) => { window.ops.push(a[2]); o(...a); }; });
  const s8 = await c.evaluate(() => { const f = suma(lunes(suma(iso(Date.now()), 7)), 0); fecha = f; vClases(); return f; }); await c.waitForFunction(f => clases['a|' + f], s8); await c.evaluate(f => { [1, 2, 3].forEach(n => { fecha = suma(f, n); vClases(); if (!document.querySelector('.lista .fila')) throw new Error('día sin pintar'); }); }, s8);
  assert.deepEqual(await c.evaluate(() => window.ops.filter(o => o !== 'reservas')), ['clases']);
  await c.reload(); assert.ok(await c.locator('.lista .fila, .vacio').count(), 'no enseña lo guardado');
  await c.evaluate(() => { A.pide = (n, s, op) => setTimeout(() => window.__resp(n, { error: 'Sin conexión.' }), 5); window.vueltas = 0; const v = carga; viejo(); fecha = suma(lunes(suma(iso(Date.now()), 7)), 1); vClases(); }); await c.waitForSelector('text=No se ha podido actualizar'); assert.ok(await c.locator('.lista .fila').count(), 'al fallar se pierde lo guardado');
  await p.evaluate(() => { const v = A.estado; A.estado = () => { const e = JSON.parse(v()); e.ok.socios.forEach(s => { s.fallo = true; }); return JSON.stringify(e); }; const o = A.pide; window.nP = 0; A.pide = (...a) => { window.nP++; o(...a); }; cierra(); olvida(); lee(); ve('clases'); ve('mias'); ve('clases'); });
  assert.equal(await p.evaluate(() => window.nP), 0); await p.click('#arr'); await p.waitForSelector('#us');
  const t = await abre(); await t.click('nav >> text=Ajustes'); await t.click('[data-so] >> nth=1'); await t.click('#b'); await t.waitForTimeout(80); await t.click('#si'); await t.waitForFunction(() => document.querySelectorAll('[data-so]').length === 1);
  assert.deepEqual(errores, []); console.log('Pantallas: todo bien');
} finally { await n.close(); }
