// Pasos dentro de la web del gimnasio. Se inyecta en su página y se maneja desde fuera con
// window.__rg. Nada espera con temporizadores propios: Android los frena con la pantalla apagada.
// Lo urgente reacciona a los cambios de la página (MutationObserver) y el resto lo empuja mira(),
// que Java llama cada pocos milisegundos.
(() => {
  if (window.__rg && window.__rg.v === 1) return;
  const limpia = s => (s || '').replace(/\s+/g, ' ').trim();
  const norma = s => limpia(s).normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[’`´]/g, "'").toLowerCase();
  const hora = t => { const m = String(t || '').match(/(\d{1,2}):(\d{2})/); return m ? m[1].padStart(2, '0') + ':' + m[2] : ''; };
  const TRAMO = /(\d{1,2}:\d{2})\s*-\s*(\d{1,2}:\d{2})/;
  const visible = el => { if (!el || !el.getClientRects().length) return false; const c = getComputedStyle(el); return c.visibility !== 'hidden' && c.display !== 'none'; };
  const abierto = el => !!el && (el.classList.contains('show') || el.style.display === 'block') && visible(el);
  const texto = el => limpia(el && el.innerText);
  const id = x => document.getElementById(x);
  // innerText necesita que la página esté dibujada. En una leída directamente se imita: cada bloque, en su línea
  const SEGUIDO = /^(A|SPAN|B|I|EM|STRONG|SMALL|FONT|U|LABEL|IMG|SUP|SUB|ABBR)$/;
  function lineas(el) {
    if (el.ownerDocument.defaultView) return el.innerText || '';
    let r = ''; const ve = n => n.childNodes.forEach(x => {
      if (x.nodeType === 3) { r += x.data.replace(/\s+/g, ' '); return; }
      if (x.nodeType !== 1 || /^(SCRIPT|STYLE|TEMPLATE)$/.test(x.tagName)) return;
      if (x.tagName === 'BR') { r += '\n'; return; }
      const b = !SEGUIDO.test(x.tagName); if (b) r += '\n'; ve(x); if (b) r += '\n';
    }); ve(el); return r;
  }

  // ----- Sesión -----
  const campoUsuario = (doc = document) => doc.querySelector('#myusername, input[name="myusername"]');
  function estado() {
    const u = campoUsuario(), err = [...document.querySelectorAll('#taula_login .error, form.form-signin .error, .alert-danger')].filter(visible).map(texto).filter(Boolean)[0] || '';
    return { listo: document.readyState !== 'loading', ruta: location.pathname, entrada: !!u, dentro: !u && /\/poliwin\//.test(location.pathname), error: err.slice(0, 200) };
  }
  function entra(usuario, clave) {
    const u = campoUsuario(), form = u && u.closest('form');
    const c = (form || document).querySelector('#mypassword, input[name="mypassword"]');
    const b = (form || document).querySelector('input[type="submit"], button[type="submit"]');
    if (!u || !c || !b) return false;
    u.value = usuario; c.value = clave;
    const r = (form || document).querySelector('#recordar, input[name="recordar"]'); if (r) r.checked = true;
    b.click(); return true;
  }
  // Hay dos calendarios: el público («slogin-groupclasses»), que solo deja mirar, y el de socios. Reservar solo se puede en el segundo
  function enlace(doc) {
    const as = [...doc.querySelectorAll('a')], suyo = x => norma(x.textContent).includes('activitats dirigides'), href = x => x.getAttribute('href') || '', publico = x => /slogin/.test(href(x));
    const deSocios = as.filter(x => /\/groupclasses\//.test(href(x))), menu = as.find(x => suyo(x) && publico(x)), cual = menu && (href(menu).match(/dataAct\/(\w+)/) || [])[1];
    const a = deSocios.find(suyo) || (cual && deSocios.find(x => href(x).includes(cual))) || as.find(x => suyo(x) && !publico(x)) || (!cual && deSocios.length === 1 ? deSocios[0] : null);
    return { a, ruta: a ? href(a) : cual ? href(menu).replace('slogin-groupclasses', 'groupclasses') : '' };
  }
  function irActividades() {
    const e = enlace(document);
    if (e.a) e.a.click(); else if (e.ruta) location.href = e.ruta; else return false;
    return true;
  }

  // ----- Calendario -----
  const deFecha = (c, iso) => { const d = c.closest('.day'); return (c.id || '').startsWith(iso.replace(/-/g, '')) || (!!d && d.className.includes(iso)); };
  const tarjetas = (iso, doc = document) => [...doc.querySelectorAll('.class')].filter(c => deFecha(c, iso) && limpia(c.textContent).length > 5);
  const reservada = c => c.classList.contains('booked') || c.classList.contains('reservada');
  // Pide la semana al servidor. Marca las tarjetas de ahora para distinguirlas de las que lleguen
  function pideFecha(iso) {
    if (typeof window.jaxon_cambiarFechaCalendario !== 'function') return false;
    document.querySelectorAll('.class').forEach(c => { c.dataset.rgViejo = '1'; });
    performance.clearResourceTimings(); window.jaxon_cambiarFechaCalendario(iso); return true;
  }
  // ¿Ha contestado el servidor a la última petición? Distingue una semana sin clases de una web caída
  const respondida = () => performance.getEntriesByType('resource').some(e => /^(xmlhttprequest|fetch)$/.test(e.initiatorType) && !/favicon/.test(e.name) && e.responseEnd > 0 && (e.responseStatus === undefined || e.responseStatus === 200));
  // Una página a medio dibujar no vale: le pueden faltar clases
  const tiene = (iso, doc = document) => tarjetas(iso, doc).length > 0 || [...doc.querySelectorAll('.day')].some(d => d.className.includes(iso));
  const calendario = iso => { const fin = document.readyState !== 'loading'; return { publico: /slogin/.test(location.pathname), listo: fin && typeof window.jaxon_cambiarFechaCalendario === 'function', hay: tarjetas(iso).length, tiene: fin && tiene(iso), nuevas: fin ? tarjetas(iso).filter(c => !c.dataset.rgViejo).length : 0,
    semana: fin ? [...document.querySelectorAll('.class')].filter(c => !c.dataset.rgViejo).length : 0 }; };
  function clases(iso, doc = document) {
    const vistos = new Set();
    return tarjetas(iso, doc).map((c, i) => {
      // Cada dato tiene su casilla. Si la web cambia y no están, se saca del texto
      const de = k => { const e = c.querySelector(k); return e ? limpia(e.textContent) : ''; }, suelto = !de('.name-activity') || !TRAMO.test(de('.time'));
      const t = suelto ? lineas(c) : '', l = t.split('\n').map(limpia).filter(Boolean), m = (suelto ? t : de('.time')).match(TRAMO), p = (suelto ? t.replace(TRAMO, ' ') : de('.occupation')).match(/(\d+)\s*\/\s*(\d+)/), k = c.id || iso + '_' + i;
      if (vistos.has(k)) return null; vistos.add(k);
      return { id: k, nombre: (suelto ? l[0] : de('.name-activity')) || 'Clase', inicio: m ? hora(m[1]) : '', fin: m ? hora(m[2]) : '', ocupadas: p ? +p[1] : null, plazas: p ? +p[2] : null,
        sala: suelto ? l.slice(1).find(x => /SALA|PISCINA|BOX|PISTA|EXTERIOR/i.test(x)) || '' : de('.room'), reservable: !c.classList.contains('booking_not_available') && !c.classList.contains('not-available'), reservada: reservada(c) };
    }).filter(Boolean).sort((a, b) => a.inicio.localeCompare(b.inicio));
  }
  // La web manda la semana entera: se aprovecha toda
  function semana(doc = document) {
    const r = {}; doc.querySelectorAll('.day').forEach(d => { const m = d.className.match(/\d{4}-\d\d-\d\d/); if (m && !r[m[0]]) r[m[0]] = clases(m[0], doc); }); return r;
  }
  // El nombre exacto manda; si no hay, vale el que lo contiene («PILATES» en «PILATES SALA 3»)
  function busca({ fecha, actividad, inicio }) {
    const q = norma(actividad), h = hora(inicio);
    const c = tarjetas(fecha).filter(x => { const m = (x.innerText || '').match(TRAMO); return m && hora(m[1]) === h; });
    return c.find(x => norma((x.innerText || '').split('\n').map(limpia).filter(Boolean)[0]) === q) || c.find(x => norma(x.innerText).includes(q)) || null;
  }
  const localiza = q => { const c = busca(q); return c ? { hay: true, texto: texto(c).slice(0, 160), reservada: reservada(c) } : { hay: false, delDia: tarjetas(q.fecha).length }; };

  // ----- Ventanas -----
  const condiciones = () => { const m = id('CondicionsModal'); return abierto(m) ? m : null; };
  const edad = () => { const m = id('modal'); return abierto(m) && /EDAT|El soci no .s dins/.test(m.innerText || '') ? m : null; };
  const botones = () => {
    const l = [...document.querySelectorAll('#boto_confirmar_reserva, button, input[type="button"], input[type="submit"], a')].filter(e => {
      if (e.id === 'boto_confirmar_reserva') return visible(e);
      const t = norma(e.innerText || e.value); return t.includes('reservar') && t.length < 25 && !e.closest('.class') && visible(e);
    });
    return l.sort((a, b) => (b.id === 'boto_confirmar_reserva') - (a.id === 'boto_confirmar_reserva'));
  };
  // Sin la animación de Bootstrap, las ventanas aparecen en el acto
  const sinAnimacion = () => { document.querySelectorAll('.modal.fade').forEach(m => m.classList.remove('fade')); if (window.jQuery && window.jQuery.fx) window.jQuery.fx.off = true; };
  function cierra() {
    document.querySelectorAll('.modal, #ferreserva').forEach(m => {
      if (!abierto(m)) return;
      try { if (window.jQuery && window.jQuery.fn.modal) window.jQuery(m).modal('hide'); } catch (e) {}
      m.classList.remove('show'); m.style.display = 'none';
    });
    document.querySelectorAll('.modal-backdrop').forEach(b => b.remove()); document.body.classList.remove('modal-open');
  }
  function clasifica(aviso, tarjeta) {
    const t = norma(aviso), p = (tarjeta || '').replace(TRAMO, ' ').match(/(\d+)\s*\/\s*(\d+)/), llena = !!p && +p[1] >= +p[2];
    if (t.includes('altra reserva en aquesta franja')) return 'conflicto';
    if (t.includes("fora d'horari")) return 'cerrada';
    if (/\bplena\b|aforament/.test(t) || llena) return 'llena';
    if (t.includes('no es reservable') || t.includes('hora no seleccionable')) return 'no_reservable';
    return 'aviso';
  }

  // La web usa la misma ventana para avisar y para preguntar: si trae «Reservar», es la pregunta
  const NEGATIVA = /altra reserva en aquesta franja|fora d'horari|no es reservable|hora no seleccionable/;
  const pregunta = m => NEGATIVA.test(norma(m.innerText)) ? null : [...m.querySelectorAll('button, input[type="button"], input[type="submit"], a, [onclick], .btn')].find(b => norma(b.innerText || b.value) === 'reservar' && visible(b)) || null;
  const HECHA = /reserva (realitzada|confirmada|correcta|feta)|s'ha reservat|reservad[ao] correctament/;

  // ----- Un intento: clic en la clase → «Reservar» → respuesta -----
  let it = null;
  // Lo que la web envía al abrir la clase y al confirmar, cuánto tarda y qué contesta: sirve para poder acortar pasos. No sale del móvil
  const guarda = l => { try { if (l) sessionStorage.setItem('rgEnvios', JSON.stringify(l.slice(-5))); else sessionStorage.removeItem('rgEnvios'); } catch (e) {} };
  const envio = () => { try { return JSON.parse(sessionStorage.getItem('rgEnvios') || '[]'); } catch (e) { return []; } };
  const envios = () => envio().map(x => x.q + (x.ms === undefined ? ' → sin respuesta' : ` → ${x.ms} ms`) + (x.r ? ` «${x.r}»` : ''));
  function escucha() {
    if (window.__rgOye) return; window.__rgOye = true;
    const sale = b => { try { const j = b && (typeof b === 'string' ? new URLSearchParams(b).get('jxncall') : b.get && b.get('jxncall')); if (!j) return null; const q = JSON.parse(j), x = { q: String(q.name) + ' ' + JSON.stringify(q.args || []).slice(0, 200), t: Date.now(), k: Math.random() }; guarda(envio().concat(x)); return x; } catch (e) { return null; } };
    const llega = (x, r) => { const l = envio(), y = l.find(z => z.k === x.k); if (y) { if (y.ms === undefined) y.ms = Date.now() - y.t; if (r) y.r = limpia(String(r).replace(/\\[nrt]/g, ' ').replace(/\\/g, '').replace(/<[^>]*>/g, ' ')).slice(0, 260); guarda(l); } if (it && it.t1 && x.t >= it.t1) it.contestada = it.contestada || Date.now(); };
    const f = window.fetch, s = XMLHttpRequest.prototype.send;
    window.fetch = function (u, o) { const x = sale(o && o.body), p = f.apply(this, arguments); if (x) p.then(r => { const c = r.clone(); llega(x); return c.text().then(t => llega(x, t)); }).catch(() => {}); return p; };
    XMLHttpRequest.prototype.send = function (b) { const x = sale(b); if (x) this.addEventListener('load', () => llega(x, this.responseText)); return s.apply(this, arguments); };
  }
  // ----- Reservar con una sola petición: lo que lleva el botón «Reservar» de la web ya está en la tarjeta de la clase -----
  function corta(c, q) {
    const m = c && /FerPrevisualitzacioReservaClasse\(\s*'?(\d+)'?\s*,\s*'?(\d+)'?\s*,\s*'?(\d+)'?\s*,\s*'?(\d+)'?\s*,\s*'?(\d{4})'?\s*\)/.exec(c.getAttribute('onclick') || ''), h = c && texto(c).match(TRAMO); if (!m || !h) return null;
    const hh = x => hora(x).replace(':', ''), f = `${m[4]}-${m[3].padStart(2, '0')}-${m[2].padStart(2, '0')}`;
    return f === q.fecha && hh(h[1]) === m[5] ? [...m.slice(1, 6), hh(h[2])] : null;
  }
  // Cada vez que la web enseña su botón se comprueba que lleva justo eso. Si una actividad es distinta, con ella no se acorta
  const clave = q => 'rgCorta:' + norma(q.actividad);
  function compara(b) { try { const m = /FerReservaClasse\(([^)]*)\)/.exec(b.getAttribute('onclick') || ''), a = corta(busca(it.q), it.q); if (a) localStorage.setItem(clave(it.q), m && m[1].replace(/['"\s]/g, '') === a.join() ? '1' : '0'); } catch (e) {} }
  const vale = q => { try { return localStorage.getItem(clave(q)) !== '0'; } catch (e) { return true; } };
  const boton = b => { compara(b); return limpia(b.outerHTML).slice(0, 400); };
  // La web puede saltar a otra página al confirmar: la nota de que ya se pulsó «Reservar» tiene que sobrevivir a ese salto
  const nota = v => { try { if (v === undefined) return +sessionStorage.getItem('rgClic') || 0; if (v) sessionStorage.setItem('rgClic', v); else sessionStorage.removeItem('rgClic'); } catch (e) {} return 0; };
  function acaba(estado, extra) { if (!it || it.fin) return; it.obs.disconnect(); it.fin = Object.assign({ estado, tarjeta: it.tarjeta, abre: it.abre, respuesta: it.respuesta, clic: it.t0, clicReservar: it.t1 || 0, boton: it.boton, directa: it.directa, envios: envios() }, extra); cierra(); }
  function paso() {
    if (!it || it.fin) return;
    const ahora = Date.now(), e = edad(), c = condiciones();
    const deEsta = m => { if (it.fase) it.respuesta = ahora - it.t1; else it.abre = ahora - it.t0; return { aviso: texto(m).slice(0, 300) }; };
    if (e) return acaba('edad', deEsta(e));
    if (c && !texto(c)) return;
    const si = c && pregunta(c);
    if (si) {
      // La misma pregunta, ya contestada, sigue a la vista hasta que la web responde. Como mucho se confirma dos veces, y solo si pregunta otra cosa
      const t = texto(c);
      if (it.pulsado === t || it.clics >= 2) { if (ahora - it.t1 > it.esperaRespuesta) acaba('enviada'); return; }
      if (!it.fase) it.abre = ahora - it.t0;
      it.boton = boton(si); if (it.arma) return espera(si); if (it.simulacro) return acaba('simulacro');
      it.fase = 1; it.pulsado = t; it.clics++; it.t1 = Date.now(); nota(it.t1); si.click(); return;
    }
    if (c && it.fase && HECHA.test(norma(c.innerText))) { deEsta(c); return acaba('reservada'); }
    if (c) { const x = deEsta(c); return acaba(clasifica(x.aviso, it.tarjeta), x); }
    if (it.fase === 0) {
      const b = botones().find(x => !it.previos.has(x));
      if (b) {
        it.abre = ahora - it.t0;
        it.boton = boton(b); if (it.arma) return espera(b); if (it.simulacro) return acaba('simulacro');
        it.fase = 1; it.clics++; it.t1 = Date.now(); nota(it.t1); b.click();
      } else if (ahora - it.t0 > it.esperaAbrir) acaba('sin_respuesta');
      return;
    }
    const v = busca(it.q);
    if (v && reservada(v) || [...document.querySelectorAll('.modal, #ferreserva')].some(m => abierto(m) && HECHA.test(norma(m.innerText)))) { it.respuesta = ahora - it.t1; return acaba('reservada'); }
    // Ya ha contestado y no enseña nada: no hay más que esperar
    if (ahora - it.t1 > it.esperaRespuesta || it.contestada && ahora - it.contestada > 1200) acaba('enviada');
  }
  // Ensayo antes de la hora: si la web ya enseña «Reservar», se deja a la vista sin pulsarlo y a la hora solo falta ese paso
  function espera(b) { it.obs.disconnect(); it.listo = b; it.fin = { estado: 'armada', abre: it.abre, tarjeta: it.tarjeta, boton: it.boton }; }
  function pulsa() {
    const b = it && it.listo; if (!b || !b.isConnected || !visible(b)) return { estado: 'desarmada' };
    const c = condiciones(); it.listo = null; it.arma = false; it.fin = null; it.fase = 1; it.clics = 1; it.pulsado = c && c.contains(b) ? texto(c) : null; mirando();
    it.t0 = it.t1 = Date.now(); nota(it.t1); b.click(); return it.fin;
  }
  const mirando = () => it.obs.observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'style'] });
  function intenta(q) {
    if (it && !it.fin) it.obs.disconnect();
    it = null; nota(0); sinAnimacion(); cierra(); escucha(); guarda();
    const c = busca(q);
    if (!c) return { estado: 'no_encontrada', delDia: tarjetas(q.fecha).length };
    if (reservada(c)) return { estado: 'ya_reservada', tarjeta: texto(c).slice(0, 160) };
    // La web le quita la acción a las clases que no se pueden reservar: pulsarla sería esperar para nada
    if (c.hasAttribute('onclick') && !c.getAttribute('onclick').trim()) { const p = texto(c).replace(TRAMO, ' ').match(/(\d+)\s*\/\s*(\d+)/); return { estado: p && +p[1] >= +p[2] ? 'llena' : 'no_reservable', tarjeta: texto(c).slice(0, 160) }; }
    it = { q, simulacro: !!q.simulacro, arma: !!q.arma, esperaAbrir: q.esperaAbrir || 2500, esperaRespuesta: q.esperaRespuesta || 4000, tarjeta: texto(c).slice(0, 160), previos: new Set(botones()), fase: 0, clics: 0, pulsado: null, t0: 0, fin: null, obs: new MutationObserver(paso) };
    mirando();
    it.t0 = Date.now();
    const a = q.directa && vale(q) && typeof window.jaxon_FerReservaClasse === 'function' && corta(c, q);
    if (a) { it.directa = true; it.fase = 1; it.clics = 1; it.t1 = it.t0; nota(it.t1); window.jaxon_FerReservaClasse(...a); } else c.click();
    paso();
    return it.fin;
  }
  // Sin intento y en una página de entrada: al pulsar la clase, la web ha pedido entrar otra vez
  const mira = () => { paso(); if (!it && nota() && campoUsuario()) { nota(0); return { estado: 'sesion', envios: envios() }; } if (!it && nota()) return { estado: 'enviada', clicReservar: nota(), envios: envios() }; return it ? it.fin : { estado: campoUsuario() ? 'sesion' : 'sin_intento' }; };

  // ----- Mis reservas -----
  const DIA = /(DILLUNS|DIMARTS|DIMECRES|DIJOUS|DIVENDRES|DISSABTE|DIUMENGE)\s*(\d{1,2})\/(\d{1,2})\/(\d{4})/i;
  function reservas(doc = document) {
    const vistos = new Set(), r = [];
    doc.querySelectorAll('a[onclick*="AnularReservaBootstrap"], button[onclick*="AnularReservaBootstrap"]').forEach(a => {
      const m = (a.getAttribute('onclick') || '').match(/AnularReservaBootstrap\('?(\d+)'?\)/); if (!m || vistos.has(m[1])) return;
      vistos.add(m[1]);
      let c = a.parentElement, bloque = '', fecha = '';
      for (let i = 0; c && i < 11; i++, c = c.parentElement) {
        const t = lineas(c);
        if (!bloque && TRAMO.test(t)) bloque = t;
        const d = t.match(DIA); if (d) { fecha = `${d[4]}-${d[3].padStart(2, '0')}-${d[2].padStart(2, '0')}`; break; }
      }
      const l = bloque.split('\n').map(limpia).filter(x => x && !/^anul/i.test(x) && !DIA.test(x)), h = bloque.match(TRAMO);
      r.push({ id: m[1], fecha, inicio: h ? hora(h[1]) : '', fin: h ? hora(h[2]) : '', actividad: l.find(x => !TRAMO.test(x) && !x.includes('/')) || 'Actividad', sala: l.find(x => /SALA|PISCINA|BOX|PISTA|EXTERIOR/i.test(x)) || '', texto: limpia(bloque).slice(0, 200) });
    });
    return r.sort((a, b) => (a.fecha + a.inicio).localeCompare(b.fecha + b.inicio));
  }

  // ----- Leer sin abrir la página: una sola petición, sin sus imágenes, estilos ni programas -----
  const RAIZ = '/cat/poliwin/', leidos = {};
  async function trae(ruta) {
    const c = new AbortController(), t = setTimeout(() => c.abort(), 15000);
    try {
      const r = await fetch(ruta, { credentials: 'same-origin', cache: 'no-store', signal: c.signal }); if (!r.ok) throw new Error('http ' + r.status);
      const b = await r.arrayBuffer(), cs = x => (/charset=["']?([\w-]+)/i.exec(x || '') || [])[1], j = cs(r.headers.get('content-type')) || cs(new TextDecoder('latin1').decode(b.slice(0, 4096))) || 'utf-8';
      const doc = new DOMParser().parseFromString(new TextDecoder(j).decode(b), 'text/html'); return { doc, ruta: new URL(r.url).pathname };
    } catch (e) { throw new Error('red'); } finally { clearTimeout(t); }
  }
  const LEE = {
    // Qué hora tiene el servidor. Solo dice los segundos: Java pregunta varias veces alrededor del cambio de segundo
    async hora() { const t = Date.now(), p = performance.now(), r = await fetch('/plantillas/base/carregant.gif', { method: 'HEAD', cache: 'no-store', credentials: 'omit' }); return { t, viaje: performance.now() - p, fecha: Date.parse(r.headers.get('date')) }; },
    // fuera: hay que entrar. forma: la web no contesta como se espera y toca abrir la página
    async semana({ fecha, cual }) {
      if (!cual) { const p = await trae(RAIZ + 'reserves'); if (campoUsuario(p.doc)) return { fuera: true }; cual = (enlace(p.doc).ruta.match(/groupclasses\/[\w-]+\/(\w+)/) || [])[1]; if (!cual) return { forma: true }; }
      const p = await trae(`${RAIZ}groupclasses/${fecha}/${cual}`); if (!/\/poliwin\/groupclasses\//.test(p.ruta)) return campoUsuario(p.doc) ? { fuera: true } : { forma: true };
      if (!tiene(fecha, p.doc)) return { forma: true };
      const s = semana(p.doc); if (Object.values(s).flat().some(c => !c.inicio || c.nombre === 'Clase')) return { forma: true };
      return { semana: s, cual };
    },
    async reservas() { const p = await trae(RAIZ + 'mevesreserves/'); return /mevesreserves/.test(p.ruta) ? { reservas: reservas(p.doc) } : campoUsuario(p.doc) ? { fuera: true } : { forma: true }; },
    async anula({ id }) { await trae(`${RAIZ}anularreserva/${id}/s`); return { hecho: true }; },
  };
  // Se pide con un número y se pregunta después por él: Android no sabe esperar a una promesa
  const lee = (n, que, q) => { delete leidos[n - 8]; if (!(n in leidos)) { leidos[n] = null; LEE[que](q || {}).then(r => { leidos[n] = r; }, e => { leidos[n] = { error: String(e.message || e) }; }); } return true; };
  const leido = n => n in leidos ? leidos[n] : { error: 'perdida' };

  // Petición mínima para que la conexión siga abierta
  const calienta = () => { try { fetch('/favicon.ico?_=' + Date.now(), { cache: 'no-store' }).catch(() => {}); } catch (e) {} return true; };
  window.__rg = { v: 1, estado, entra, irActividades, pideFecha, respondida, calendario, clases, semana, lee, leido, localiza, intenta, pulsa, mira, reservas, calienta, sinAnimacion };
})();
