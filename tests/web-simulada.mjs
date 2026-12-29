// Imita lo que la app usa de la web del gimnasio. Todos los datos son inventados.
import http from 'node:http';
export function crea({ abre = 0, latencia = 40, animada = true, plenas = false, conflicto = false, muda = false, ventana = 'condicions', resultado = false, salta = false, cal = 0, reloj = 0 } = {}) {
  const S = { abre, latencia, animada, plenas, conflicto, muda, ventana, resultado, salta, cal, reloj, sesiones: new Map(), reservas: [], registro: [], caduca() { this.sesiones.clear(); }, n: 100 };
  const pag = (cuerpo, js = '') => `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><style>.modal{display:none;position:fixed;top:0;background:#fff}.fade{transition:opacity .15s}.day{display:inline-block}.floating-box{display:none}</style></head><body><script>${js}</script>${cuerpo}</body></html>`;
  const entrada = err => pag(`<form method="post" class="form-signin" action="/cat"><input id="otro"></form><form method="post" action="" id="formEditar">${err ? `<div class="alert-danger">${err}</div>` : ''}<input id="myusername" name="myusername"><input type="password" id="mypassword" name="mypassword"><input type="checkbox" id="recordar" name="recordar"><input type="submit" value="Entrar"></form>`);
  const DIAS = ['DIUMENGE', 'DILLUNS', 'DIMARTS', 'DIMECRES', 'DIJOUS', 'DIVENDRES', 'DISSABTE'];
  const grilla = (iso, u) => { const d = new Date(iso + 'T12:00:00Z'), l = new Date(d - ((d.getUTCDay() + 6) % 7) * 864e5); let h = ''; if (S.vacia) return [0, 1, 2, 3, 4, 5, 6].map(i => `<div class="day ${new Date(+l + i * 864e5).toISOString().slice(0, 10)}"></div>`).join('');
    for (let i = 0; i < 7; i++) { const f = new Date(+l + i * 864e5).toISOString().slice(0, 10), k = f.replace(/-/g, '');
      h += `<div class="day ${f}">` + [['FULL BODY', '06:15', '07:00', 'SALA 2'], ['PILATES', '08:15', '09:15', 'SALA 3'], ['PILATES', '09:15', '10:00', 'SALA 3'], [S.latin ? 'PILATES SÈNIOR' : 'PILATES SUAU', '09:15', '10:00', 'SALA 1']].map(([n, a, b, s], j) => {
        const r = S.reservas.some(x => x.u === u && x.f === f && x.n === n && x.a === a);
        return `<div class="class${r ? ' booked' : ''}" id="${k}_${j}" onclick="${S.sinAccion ? '' : `jaxon_FerPrevisualitzacioReservaClasse(${j + 5}, ${+f.slice(8)}, ${+f.slice(5, 7)}, ${f.slice(0, 4)},'${a.replace(':', '')}'); return false;`}">	<div class="class-color">		<div class="name-activity">			${n}		</div>		<div class="time">			${a} - ${b}		</div>	</div>	<div class="content">		<div class="occupation">			${S.plenas ? '20/20' : '3/20'}		</div>		<div class="room">			${s}		</div>	</div>	<div class="floating-box"><div class="name-activity">${n}</div><p>Ocupació: <span class="occupation">3/20</span></p></div></div>`; }).join('') + '</div>'; }
    return h; };
  const dia = r => (/classes\/(\d{4}-\d\d-\d\d)\//.exec(r) || [])[1] || new Date().toISOString().slice(0, 10);
  const JS = `
    const llama=(p,f)=>{const x=new XMLHttpRequest(),y=new URL(p,location.href);x.open('POST',p);x.onload=()=>x.status===200&&f(JSON.parse(x.responseText));x.send(new URLSearchParams({jxncall:JSON.stringify({name:y.pathname,args:[...y.searchParams.values()]})}).toString())};
    let q=null; const m=(id,t,b)=>{const e=document.getElementById(id);if(t){e.querySelector('.t').innerText=t;const k=e.querySelector('.b');if(k)k.innerHTML=b?'<button onclick="'+b+'">Reservar</button><button>Cancel·lar</button>':'<button id="Tancar">Tancar</button>'}
      if(e.classList.contains('fade')){setTimeout(()=>{e.style.display='block';e.classList.add('show')},150)}else{e.style.display='block';e.classList.add('show')}};
    window.jaxon_cambiarFechaCalendario=iso=>llama('/x/semana?f='+iso,()=>{location.replace(location.pathname.replace(/groupclasses\\/.*$/,'groupclasses/'+iso+'/abc123'))});
    window.abreClase=(f,n,a)=>{q={f,n,a};llama('/x/abre?'+new URLSearchParams(q),r=>r.ir?location.href=r.ir:r.ok?(r.ventana==='condicions'?pregunta():m('ferreserva')):m('CondicionsModal',r.t))};
    const N={5:'FULL BODY',6:'PILATES',7:'PILATES',8:'${S.latin ? 'PILATES SÈNIOR' : 'PILATES SUAU'}'},F=(d,m,y)=>y+'-'+String(m).padStart(2,'0')+'-'+String(d).padStart(2,'0'),H=h=>h.slice(0,2)+':'+h.slice(2);
    window.jaxon_FerPrevisualitzacioReservaClasse=(n,d,m,y,h)=>window.abreClase(F(d,m,y),N[n],H(h));
    window.jaxon_FerReservaClasse=(n,d,m,y,h,fin)=>{q={f:F(d,m,y),n:N[n],a:H(h),fin};confirma()};
    // Como en la web de verdad: la pregunta sale en la misma ventana que los avisos
    const pregunta=()=>m('CondicionsModal','53300001: RESERVA Zona '+q.n+' - '+q.n+' Data '+q.f+' De les '+q.a,(k=>"jaxon_FerReservaClasse('"+[k,+q.f.slice(8),+q.f.slice(5,7),q.f.slice(0,4),q.a.replace(':',''),q.f&&{5:'0700',6:'0915',7:'1000',8:'1000'}[k]].join("', '")+"'); return false;")(+Object.keys(N).find(k=>N[k]===q.n&&(k!=='6'||q.a==='08:15'))));
    window.primero=()=>document.getElementById('ferreserva').dataset.doble?pregunta():confirma();
    window.confirma=()=>llama('/x/reserva?'+new URLSearchParams(q),r=>{if(r.ir){location.href=r.ir;return}if(!r.ok)return m('CondicionsModal',r.t);if(r.salta){location.href='/cat/poliwin/mevesreserves/';return}['ferreserva','CondicionsModal'].forEach(i=>{const e=document.getElementById(i);e.style.display='none';e.classList.remove('show')});if(r.resultado)return m('CondicionsModal',r.resultado);if(!r.muda)jaxon_cambiarFechaCalendario(q.f)});`;
  const MENU = '<nav><a href="/cat/poliwin/slogin-groupclasses/dataAct/fis999">Reserves fisioteràpia</a><a href="/cat/poliwin/slogin-groupclasses/dataAct/abc123">Reserves activitats dirigides</a></nav>';
  const fade = () => S.animada ? 'fade' : '';
  S.servidor = http.createServer((req, res) => {
    // Su reloj puede ir adelantado o atrasado, como el de verdad
    res.sendDate = false; res.setHeader('Date', new Date(Date.now() + S.reloj).toUTCString());
    if (req.method === 'HEAD') return setTimeout(() => res.end(), 20);
    const u = new URL(req.url, 'http://x'), sid = /(?:^|; )SID=(\w+)/.exec(req.headers.cookie || '')?.[1], quien = S.sesiones.get(sid), t = Date.now();
    let datos = ''; req.on('data', d => datos += d); req.on('end', () => setTimeout(() => {
      const html = (h, c = 200, cab = {}) => { res.writeHead(c, { 'Content-Type': S.latin ? 'text/html; charset=ISO-8859-1' : 'text/html; charset=utf-8', ...cab }); h = Buffer.from(S.latin ? h.replace('charset="utf-8"', 'charset="iso-8859-1"') : h, S.latin ? 'latin1' : 'utf8'); if (S.trozos && h.length > 3000) { res.write(h.subarray(0, S.trozos)); setTimeout(() => res.end(h.subarray(S.trozos)), 400); } else res.end(h); };
      const json = o => { res.writeHead(200, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
      if (u.pathname === '/favicon.ico') { S.registro.push({ q: 'icono', t }); return html('', 404); }
      if (u.pathname === '/cat') {
        if (req.method === 'POST') { const p = new URLSearchParams(datos), n = p.get('myusername'); S.registro.push({ q: 'entra', t, u: n });
          if (p.get('mypassword') !== 'clave-' + n) return html(entrada('Usuari o contrasenya incorrectes'));
          const s = 's' + Math.random().toString(36).slice(2); S.sesiones.set(s, n); return html('', 302, { 'Set-Cookie': `SID=${s}; Path=/`, Location: '/cat/poliwin/reserves' }); }
        return html(entrada()); }
      // El calendario público se ve igual, pero al pulsar una clase manda a otra página de entrada
      if (u.pathname.startsWith('/cat/poliwin/slogin-groupclasses')) return html(pag(MENU + `<div id="cal">${grilla(dia(u.pathname))}</div>`, JS + "window.abreClase=()=>{location.href='/cat/usuari/login_reserva'};"));
      if (u.pathname === '/cat/usuari/login_reserva') return html(entrada());
      if (!quien && (u.pathname === '/x/abre' || u.pathname === '/x/reserva')) return json({ ir: '/cat/usuari/login_reserva' });
      if (!quien) return html('', 302, { Location: '/cat' });
      if (u.pathname === '/cat/poliwin/reserves') return html(pag(MENU + '<a href="/cat/poliwin/groupclasses/dataAct/fis999">FISIOTERÀPIA</a>' + (S.sinEnlace ? '' : '<a href="/cat/poliwin/groupclasses/dataAct/abc123">ACTIVITATS DIRIGIDES</a>')));
      if (u.pathname.startsWith('/cat/poliwin/groupclasses')) { S.registro.push({ q: 'calendario', t, u: quien, ruta: u.pathname }); if (S.caida) return html('', 500); if (S.sinDirecto && /classes\/\d/.test(u.pathname) && !/groupclasses/.test(req.headers.referer || '')) return html('', 302, { Location: '/cat/poliwin/reserves' }); }
      if (u.pathname.startsWith('/cat/poliwin/groupclasses')) return html(pag(MENU + `<div id="cal">${grilla(dia(u.pathname), quien)}</div>
        <div id="CondicionsModal" class="modal ${fade()}"><div class="t"></div><div class="b"></div></div><div id="modal" class="modal ${fade()}"><div class="t"></div></div>
        <div id="ferreserva" class="modal ${fade()}" ${S.ventana === 'doble' ? 'data-doble="1"' : ''}><button id="boto_confirmar_reserva" onclick="primero()">Reservar</button></div>`, JS));
      if (u.pathname === '/x/semana' && S.caida) return html('', 500);
      if (u.pathname === '/x/semana') return json({});
      const f = u.searchParams.get('f'), n = u.searchParams.get('n'), a = u.searchParams.get('a');
      if (u.pathname === '/x/abre' || u.pathname === '/x/reserva') {
        const abierta = t + S.reloj >= S.abre; S.registro.push({ q: u.pathname.slice(3), t, u: quien, abierta, f, n, a });
        S.vistas = S.vistas || new Set(); const vista = quien + f + n + a, corto = u.pathname === '/x/reserva' && !S.vistas.delete(vista); if (corto) S.registro[S.registro.length - 1].corto = true;
        if (!abierta && !(S.previa && u.pathname === '/x/abre')) return json({ t: "Fora d'horari: encara no es pot reservar" });
        if (S.plenas) return json({ t: 'La classe és plena' });
        if (S.conflicto) return json({ t: 'Ja tens una altra reserva en aquesta franja' });
        if (corto && S.corto === 'rechaza') return json({ t: 'Acció no permesa' }); if (corto && S.corto === 'calla') return json({ ok: 1, muda: true });
        if (u.pathname === '/x/abre') S.vistas.add(vista); else S.reservas.push({ id: ++S.n, u: quien, f, n, a });
        return json({ ok: 1, muda: S.muda, ventana: S.ventana, salta: S.salta, resultado: S.resultado ? 'Localitzador 53300001. Imprimir' : '' }); }
      if (u.pathname.startsWith('/cat/poliwin/mevesreserves')) return html(pag(S.reservas.filter(r => r.u === quien).map(r => { const [y, mo, d] = r.f.split('-');
        return `<div><h3>${DIAS[new Date(r.f + 'T12:00:00Z').getUTCDay()]} ${d}/${mo}/${y}</h3><div><div>${r.n}</div><div>${r.a} - 10:00</div><div>SALA 3</div><a onclick="AnularReservaBootstrap('${r.id}')">Anul·lar</a></div></div>`; }).join('') || '<p>Sense reserves</p>'));
      const an = /anularreserva\/(\d+)\/s/.exec(u.pathname);
      if (an) { S.registro.push({ q: 'anula', t, u: quien }); if (!S.noAnula) S.reservas = S.reservas.filter(r => !(r.id === +an[1] && r.u === quien)); return html('', 302, { Location: '/cat/poliwin/mevesreserves/' }); }
      html('no', 404);
    }, S.latencia / 2 + (/classes\//.test(u.pathname) ? S.cal : 0))); });
  S.escucha = (p = 0) => new Promise(ok => S.servidor.listen(p, '0.0.0.0', () => ok(S.servidor.address().port)));
  return S;
}
