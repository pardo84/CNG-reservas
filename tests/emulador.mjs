// Prueba de verdad en un Android (emulador) contra la web simulada, con la pantalla apagada y el móvil en reposo.
// Antes: node tests/servidor.mjs 8123, y la APK compilada con GYM_BASE=http://10.0.2.2:8123.   node tests/emulador.mjs regla|horas|avisos|manual|perdida
import { execFileSync } from 'node:child_process'; import fs from 'node:fs'; import dgram from 'node:dgram'; import assert from 'node:assert/strict';
const ADB = process.env.ADB || 'adb', PK = 'app.reservasgym', adb = (...a) => execFileSync(ADB, a, { encoding: 'utf8', timeout: 30000 }).trim(), sh = (...a) => adb('shell', ...a), duerme = ms => new Promise(r => setTimeout(r, ms));
const web = async r => (await fetch(`http://127.0.0.1:${process.env.CONTROL || 8124}` + r)).json();
// La app usa la hora de Internet: para comparar hay que saber cuánto se desvía la de este PC
const desfase = async () => { let mejor = null, ida = 1e9; for (let i = 0; i < 4; i++) { const r = await new Promise(ok => { const s = dgram.createSocket('udp4'), b = Buffer.alloc(48); b[0] = 0x23; const t0 = Date.now(), fin = setTimeout(() => { s.close(); ok(null); }, 1500); s.on('message', m => { clearTimeout(fin); s.close(); const l = o => (m.readUInt32BE(o) - 2208988800) * 1000 + m.readUInt32BE(o + 4) / 2 ** 32 * 1000, t3 = Date.now(); ok([((l(32) - t0) + (l(40) - t3)) / 2, t3 - t0]); }); s.send(b, 123, 'time.google.com'); }); if (r && r[1] < ida) { ida = r[1]; mejor = r[0]; } } return mejor; };
let ws, n = 0; const cola = {};
async function pagina() {
  sh('am', 'start', '-n', PK + '/.MainActivity'); let l; for (let i = 0; i < 40; i++) { await duerme(500); try { const pid = sh('pidof', PK).split(' ')[0]; adb('forward', 'tcp:9333', 'localabstract:webview_devtools_remote_' + pid); l = await (await fetch('http://127.0.0.1:9333/json')).json(); if (l.length) break; } catch (e) { } }
  ws = new WebSocket(l.find(x => x.url.includes('appassets')).webSocketDebuggerUrl); ws.onmessage = m => { const j = JSON.parse(m.data); if (cola[j.id]) cola[j.id](j); }; await new Promise(r => { ws.onopen = r; });
}
const js = async e => { const r = await new Promise(ok => { cola[++n] = ok; ws.send(JSON.stringify({ id: n, method: 'Runtime.evaluate', params: { expression: e, awaitPromise: true, returnByValue: true } })); }); if (r.result.exceptionDetails) throw new Error(r.result.exceptionDetails.exception?.description || 'error'); return r.result.result.value; };
const socio = (u, c = 'clave-' + u) => js(`haz('guardaSocio',JSON.stringify({nombre:'${u}',usuario:'${u}',clave:'${c}'}))`), limpia = () => js(`lee();E.reglas.forEach(r=>haz('borraRegla',r.id));E.socios.forEach(s=>haz('borraSocio',s.id));lee();pinta()`);
const reposo = () => { sh('input', 'keyevent', 'KEYCODE_SLEEP'); sh('dumpsys', 'battery', 'unplug'); console.log(sh('dumpsys', 'deviceidle', 'force-idle')); console.log('reposo:', sh('dumpsys', 'deviceidle', 'get', 'deep'), '| pantalla:', /mWakefulness=(\w+)/.exec(sh('dumpsys', 'power'))[1]); };
const despierta = () => { sh('dumpsys', 'deviceidle', 'unforce'); sh('dumpsys', 'battery', 'reset'); sh('input', 'keyevent', 'KEYCODE_WAKEUP'); sh('wm', 'dismiss-keyguard'); };
const modo = process.argv[2];
const lista = async () => { for (let i = 0; i < 40; i++) { if (await js('document.readyState==="complete"&&typeof lee==="function"')) return; await duerme(250); } throw new Error('la página no carga: ' + await js('document.documentElement.outerHTML.slice(0,300)')); };
await pagina(); await lista(); await web('/limpia?abre=0&vacia=false&caida=false&' + (process.env.WEB || '')); await limpia();
if (modo === 'manual') {
  const a = await socio('ana'), b = await socio('bruno'), m = await socio('malo', 'nada');
  const r = await js(`(async()=>{const f=suma(iso(Date.now()),3),z={};const t=performance.now();z.clases=(await pide('${a}','clases',{fecha:f})).semana[f].length;z.ms=Math.round(performance.now()-t);
    z.mal=await pide('${m}','probar').then(()=>'entra',e=>e.message);const q={fecha:f,actividad:'PILATES',inicio:'09:15'};[z.ra,z.rb]=await Promise.all(['${a}','${b}'].map(s=>pide(s,'reservar',q)));z.otra=await pide('${a}','reservar',q);
    z.la=(await pide('${a}','reservas')).reservas;z.an=(await pide('${a}','anular',{id:z.la[0].id,titulo:'x'}));z.lb=(await pide('${b}','reservas')).reservas;return z})()`);
  console.log(JSON.stringify(r)); assert.equal(r.clases, 4); assert.match(r.mal, /no acepta/); assert.equal(r.ra.estado, 'reservada'); assert.equal(r.rb.estado, 'reservada'); assert.equal(r.otra.estado, 'ya_reservada'); assert.equal(r.la.length, 1); assert.equal(r.an.reservas.length, 0); assert.equal(r.lb.length, 1);
  await web('/?vacia=true'); assert.deepEqual((await js(`(f=>pide('${a}','clases',{fecha:f}).then(r=>r.semana[f]))(suma(iso(Date.now()),10))`)), []); await web('/?vacia=false&caida=true'); assert.match(await js(`pide('${a}','clases',{fecha:suma(iso(Date.now()),11)}).then(()=>'nada',e=>e.message)`), /no responde/); await web('/?caida=false');
  const w = await web('/'); assert.deepEqual(w.reservas.map(x => x.u), ['bruno']); assert.ok(!(await js(`A.estado()`)).includes('clave-')); 
  // La segunda vez ya se fía de la lectura directa, y si la web cambia de forma vuelve a abrir la página
  const x = await js(`(async()=>{const f=suma(iso(Date.now()),4),q={fecha:f,actividad:'FULL BODY',inicio:'06:15'},z={};await pide('${a}','prepara',{fecha:f});z.r=await pide('${a}','reservar',q);await pide('${a}','reservas');z.l=(await pide('${a}','reservas')).reservas.length;z.an=(await pide('${a}','anular',{id:z.r.reservas[0].id,titulo:'x'})).reservas.length;return z})()`); assert.deepEqual([x.r.estado, x.l, x.an], ['reservada', 1, 0]);
  await web('/caduca'); assert.equal(await js(`(f=>pide('${a}','clases',{fecha:f}).then(r=>r.semana[f].length))(suma(iso(Date.now()),5))`), 4);
  await web('/?sinDirecto=true'); assert.equal(await js(`(f=>pide('${a}','clases',{fecha:f}).then(r=>r.semana[f].length))(suma(iso(Date.now()),12))`), 4); await web('/?sinDirecto=false');
  console.log('manual: todo bien'); process.exit();
}
if (modo === 'mide') {
  const a = await socio('ana'); await web('/?latencia=250&cal=1500&salta=true');
  const r = await js(`(async()=>{const z={},f=suma(iso(Date.now()),7+(8-dow(iso(Date.now())))%7),q=f=>({fecha:f,actividad:'PILATES',inicio:'09:15'}),m=async(k,o,d)=>{const t=performance.now();const r=await pide('${a}',o,d);z[k]=Math.round(performance.now()-t);if(o==='reservar')z.dijo=r.estado+' '+(r.frase||'');return r};
    await m('entrar','probar');await m('ver una semana','clases',{fecha:f});await m('ver otro día','clases',{fecha:suma(f,1)});await m('ver la semana anterior','clases',{fecha:suma(f,-7)});await m('preparar (al abrir la hoja)','prepara',{fecha:f});await m('reservar','reservar',q(f));const l=await m('mis reservas','reservas');await m('anular','anular',{id:(l.reservas[0]||{id:'1'}).id,titulo:'x'});return z})()`);
  for (const [k, v] of Object.entries(r)) console.log(k.padEnd(24), v, 'ms'); await web('/?latencia=60&cal=0&salta=false'); console.log('medida: todo bien'); process.exit();
}
const ids = [await socio('ana'), await socio('bruno')], df = await desfase();
// Una apertura de verdad dentro de unos dos minutos, en el minuto exacto
const T = Math.ceil((Date.now() + df + (process.argv[3] === 'reinicio' ? 160000 : 100000)) / 60000) * 60000, hora = new Intl.DateTimeFormat('es-ES', { timeZone: 'Europe/Madrid', hour: '2-digit', minute: '2-digit' }).format(T);
await web('/?abre=' + Math.round(T - df + (process.argv[3] === 'reinicio' ? 700 : +process.env.TARDE || 0))); await js(`haz('ajustes','${hora}',7)`);
await js(`haz('guardaRegla',JSON.stringify({actividad:'FULL BODY',dia:dow(iso(${T})),inicio:'06:15',socios:${JSON.stringify(ids)},semanal:true,activa:true}))`);
// Lo que hace sola acaba en un aviso: revisión y resultado, una clase que está y otra que no. Y una reserva a mano si se sale de la app
if (modo === 'avisos') {
  try { sh('pm', 'grant', PK, 'android.permission.POST_NOTIFICATIONS'); } catch (e) { } const lee = () => [...sh('dumpsys', 'notification', '--noredact').matchAll(/android\.title=String \((.*?)\)|android\.bigText=String \(([\s\S]*?)\)\r?\n/g)].map(m => m[1] || m[2]).join('\n');
  await js(`haz('guardaRegla',JSON.stringify({actividad:'YOGA',dia:dow(iso(${T})),inicio:'20:00',socios:['${ids[1]}'],semanal:true,activa:true}))`); await web('/?abre=0');
  js(`pide('${ids[0]}','reservar',{fecha:suma(iso(Date.now()),2),actividad:'PILATES',inicio:'09:15'}).catch(()=>{});1`); await duerme(150); sh('input', 'keyevent', 'KEYCODE_HOME'); await duerme(9000); const uno = lee(); console.log(uno); assert.match(uno, /¡Reservada! PILATES/);
  await web('/?abre=' + Math.round(T - df)); ws.close(); await duerme(T - Date.now() - df - 7000); console.log('--- 7 s antes\n' + lee()); await duerme(26000); const fin = lee(); console.log('--- al acabar\n' + fin);
  assert.match(fin, /La revisión ha encontrado un problema/); assert.match(fin, /ana: todo listo, bruno: todo listo/); assert.match(fin, /YOGA 20:00 · bruno: la clase no aparece/); assert.match(fin, /¡Reservada! FULL BODY/); assert.match(fin, /Reserva sin completar: YOGA/);
  if (process.argv[3]) { sh('cmd', 'statusbar', 'expand-notifications'); await duerme(2500); fs.writeFileSync(process.argv[3], execFileSync(ADB, ['exec-out', 'screencap', '-p'], { maxBuffer: 5e7 })); } console.log('avisos: todo bien'); process.exit();
}
// Dos auto-reservas con hora propia, separadas un minuto: la segunda se prepara al acabar la primera. La general es otra
if (modo === 'horas') {
  const h = t => new Intl.DateTimeFormat('es-ES', { timeZone: 'Europe/Madrid', hour: '2-digit', minute: '2-digit' }).format(t); await js(`haz('ajustes','03:33',7)`);
  await js(`(lee(),E.reglas.forEach(r=>haz('borraRegla',r.id)))`); assert.equal(await js('(lee(),E.reglas.length)'), 0);
  for (const [t, act, ini, s] of [[T + 60000, 'PILATES', '09:15', ids[1]], [T, 'FULL BODY', '06:15', ids[0]]]) await js(`haz('guardaRegla',JSON.stringify({actividad:'${act}',dia:dow(iso(${T})),inicio:'${ini}',socios:['${s}'],semanal:true,activa:true,hora:'${h(t)}'}))`);
  ws.close(); sh('input', 'keyevent', 'KEYCODE_HOME'); reposo(); await duerme(T - Date.now() - df + 78000); const w = await web('/'); console.log(w.registro.filter(x => x.q === 'reserva').map(x => `${x.u} ${x.n} T+${Math.round(x.t + df - T)} ms`).join('\n'));
  despierta(); await pagina(); await lista(); console.log(await js(`(lee(),E.historial.slice(0,2).map(h=>h.titulo+' | '+h.texto+'\\n'+h.detalle.join('\\n')).join('\\n'))`)); assert.deepEqual(w.reservas.map(x => [x.u, x.n, x.a]), [['ana', 'FULL BODY', '06:15'], ['bruno', 'PILATES', '09:15']]);
  assert.deepEqual(await js(`E.reglas.map(r=>(r.prox-${T})/6e4)`), [10081, 10080]); console.log('horas: todo bien'); process.exit();
}
console.log('apertura', hora, 'desfase del PC', Math.round(df), 'ms;', 'próxima', await js(`(lee(),E.reglas[0].prox-${T})`)); ws.close();
sh('input', 'keyevent', 'KEYCODE_HOME');
if (modo === 'perdida') { sh('am', 'force-stop', PK); await duerme(T - Date.now() + 125000); await pagina(); await lista(); const h = JSON.parse(await js('JSON.stringify((lee(),E.historial[0]))')); console.log(h.texto); assert.equal(h.estado, 'mal'); process.exit(); }
if (process.argv[3] === 'cerrada') { sh('kill', '-9', ...sh('pidof', PK).split(' ')); await duerme(1500); let vivo = ''; try { vivo = sh('pidof', PK); } catch (e) { } console.log('app cerrada:', !vivo); }
if (process.argv[3] === 'reinicio') { sh('sync'); adb('reboot'); for (let i = 0; i < 60; i++) { await duerme(1500); try { if (sh('getprop', 'sys.boot_completed') === '1') break; } catch (e) { } } console.log('reiniciado a T', Math.round((Date.now() + df - T) / 1000), 's'); await duerme(5000); }
if (process.argv[3] === 'cortada') { await duerme(T - Date.now() - 30000); try { sh('kill', '-9', ...sh('pidof', PK).split(' ')); } catch (e) { } console.log('matada a T-30 s'); await duerme(T - Date.now() + 252000); const av = sh('dumpsys', 'notification', '--noredact'); assert.match(av, /No se pudo reservar FULL BODY/); console.log('avisó sola, sin abrir la app'); await pagina(); await lista(); const r = JSON.parse(await js('JSON.stringify((lee(),E.reglas[0]))')); console.log(r.ultimo.texto); assert.ok(r.prox > T + 6 * 864e5); console.log('cortada: todo bien'); process.exit(); }
if (process.argv[3] === 'caducada') { reposo(); await duerme(T - Date.now() - df - 3000); await web('/caduca'); console.log('sesión caducada a T-3 s'); }
else reposo();
await duerme(T - Date.now() - df + 14000);
const w = await web('/'); const de = w.registro.filter(x => x.q === 'abre' || x.q === 'reserva').map(x => `${x.u} ${x.q} T${x.t + df - T >= 0 ? '+' : ''}${Math.round(x.t + df - T)} ms ${x.abierta ? '' : '(cerrada)'}`); console.log(de.length > 8 ? [...de.slice(0, 3), `… ${de.length} en total`, ...de.slice(-4)].join('\n') : de.join('\n'));
console.log('reposo al acabar:', sh('dumpsys', 'deviceidle', 'get', 'deep')); despierta(); await pagina(); await lista(); const h = JSON.parse(await js('JSON.stringify((lee(),E.historial[0]))')); console.log(h.titulo, '|', h.texto, '\n' + h.detalle.join('\n'));
const r = JSON.parse(await js('JSON.stringify(E.reglas[0])')); console.log('siguiente dentro de', ((r.prox - T) / 864e5).toFixed(2), 'días'); assert.deepEqual(w.reservas.map(x => x.u).sort(), ['ana', 'bruno']); assert.equal(h.estado, 'bien'); assert.ok(r.prox > T + 6 * 864e5); console.log('regla: todo bien'); process.exit();
