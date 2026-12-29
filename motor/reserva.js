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

  // ----- Sesión -----
  const campoUsuario = () => document.querySelector('#myusername, input[name="myusername"]');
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
  function irActividades() {
    // Hay dos calendarios: el público («slogin-groupclasses»), que solo deja mirar, y el de socios. Reservar solo se puede en el segundo
    const as = [...document.querySelectorAll('a')], suyo = x => norma(x.textContent).includes('activitats dirigides'), publico = x => /slogin/.test(x.getAttribute('href') || '');
    const deSocios = as.filter(x => /\/groupclasses\//.test(x.getAttribute('href') || '')), menu = as.find(x => suyo(x) && publico(x));
    const cual = menu && (menu.getAttribute('href').match(/dataAct\/(\w+)/) || [])[1];
    const a = deSocios.find(suyo) || (cual && deSocios.find(x => x.href.includes(cual))) || as.find(x => suyo(x) && !publico(x));
    if (a) { a.click(); return true; }
    if (cual) { location.href = menu.href.replace('slogin-groupclasses', 'groupclasses'); return true; }
    if (deSocios.length !== 1) return false;
    deSocios[0].click(); return true;
  }

  // ----- Calendario -----
  const deFecha = (c, iso) => { const d = c.closest('.day'); return (c.id || '').startsWith(iso.replace(/-/g, '')) || (!!d && d.className.includes(iso)); };
  const tarjetas = iso => [...document.querySelectorAll('.class')].filter(c => deFecha(c, iso) && texto(c).length > 5);
  const reservada = c => c.classList.contains('booked') || c.classList.contains('reservada');
  // Pide la semana al servidor. Marca las tarjetas de ahora para distinguirlas de las que lleguen
  function pideFecha(iso) {
    if (typeof window.jaxon_cambiarFechaCalendario !== 'function') return false;
    document.querySelectorAll('.class').forEach(c => { c.dataset.rgViejo = '1'; });
    performance.clearResourceTimings(); window.jaxon_cambiarFechaCalendario(iso); return true;
  }
  // ¿Ha contestado el servidor a la última petición? Distingue una semana sin clases de una web caída
  const respondida = () => performance.getEntriesByType('resource').some(e => /^(xmlhttprequest|fetch)$/.test(e.initiatorType) && !/favicon/.test(e.name) && e.responseEnd > 0 && (e.responseStatus === undefined || e.responseStatus === 200));
  const calendario = iso => ({ publico: /slogin/.test(location.pathname), listo: typeof window.jaxon_cambiarFechaCalendario === 'function', hay: tarjetas(iso).length, nuevas: tarjetas(iso).filter(c => !c.dataset.rgViejo).length,
    semana: [...document.querySelectorAll('.class')].filter(c => !c.dataset.rgViejo).length });
  function clases(iso) {
    const vistos = new Set();
    return tarjetas(iso).map((c, i) => {
      const t = c.innerText || '', l = t.split('\n').map(limpia).filter(Boolean), m = t.match(TRAMO), p = t.replace(TRAMO, ' ').match(/(\d+)\s*\/\s*(\d+)/), k = c.id || iso + '_' + i;
      if (vistos.has(k)) return null; vistos.add(k);
      return { id: k, nombre: l[0] || 'Clase', inicio: m ? hora(m[1]) : '', fin: m ? hora(m[2]) : '', ocupadas: p ? +p[1] : null, plazas: p ? +p[2] : null,
        sala: l.slice(1).find(x => /SALA|PISCINA|BOX|PISTA|EXTERIOR/i.test(x)) || '', reservable: !c.classList.contains('booking_not_available') && !c.classList.contains('not-available'), reservada: reservada(c) };
    }).filter(Boolean).sort((a, b) => a.inicio.localeCompare(b.inicio));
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
  // La web puede saltar a otra página al confirmar: la nota de que ya se pulsó «Reservar» tiene que sobrevivir a ese salto
  const nota = v => { try { if (v === undefined) return +sessionStorage.getItem('rgClic') || 0; if (v) sessionStorage.setItem('rgClic', v); else sessionStorage.removeItem('rgClic'); } catch (e) {} return 0; };
  function acaba(estado, extra) { if (!it || it.fin) return; it.obs.disconnect(); it.fin = Object.assign({ estado, tarjeta: it.tarjeta, abre: it.abre, respuesta: it.respuesta, clic: it.t0, clicReservar: it.t1 || 0 }, extra); cierra(); }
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
      if (it.simulacro) return acaba('simulacro');
      it.fase = 1; it.pulsado = t; it.clics++; it.t1 = Date.now(); nota(it.t1); si.click(); return;
    }
    if (c && it.fase && HECHA.test(norma(c.innerText))) { deEsta(c); return acaba('reservada'); }
    if (c) { const x = deEsta(c); return acaba(clasifica(x.aviso, it.tarjeta), x); }
    if (it.fase === 0) {
      const b = botones().find(x => !it.previos.has(x));
      if (b) {
        it.abre = ahora - it.t0;
        if (it.simulacro) return acaba('simulacro');
        it.fase = 1; it.clics++; it.t1 = Date.now(); nota(it.t1); b.click();
      } else if (ahora - it.t0 > it.esperaAbrir) acaba('sin_respuesta');
      return;
    }
    const v = busca(it.q);
    if (v && reservada(v) || [...document.querySelectorAll('.modal, #ferreserva')].some(m => abierto(m) && HECHA.test(norma(m.innerText)))) { it.respuesta = ahora - it.t1; return acaba('reservada'); }
    if (ahora - it.t1 > it.esperaRespuesta) acaba('enviada');
  }
  function intenta(q) {
    if (it && !it.fin) it.obs.disconnect();
    it = null; nota(0); sinAnimacion(); cierra();
    const c = busca(q);
    if (!c) return { estado: 'no_encontrada', delDia: tarjetas(q.fecha).length };
    if (reservada(c)) return { estado: 'ya_reservada', tarjeta: texto(c).slice(0, 160) };
    it = { q, simulacro: !!q.simulacro, esperaAbrir: q.esperaAbrir || 2500, esperaRespuesta: q.esperaRespuesta || 4000, tarjeta: texto(c).slice(0, 160), previos: new Set(botones()), fase: 0, clics: 0, pulsado: null, t0: 0, fin: null, obs: new MutationObserver(paso) };
    it.obs.observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'style'] });
    it.t0 = Date.now(); c.click(); paso();
    return it.fin;
  }
  // Sin intento y en una página de entrada: al pulsar la clase, la web ha pedido entrar otra vez
  const mira = () => { paso(); if (!it && nota()) return { estado: 'enviada', clicReservar: nota() }; return it ? it.fin : { estado: campoUsuario() ? 'sesion' : 'sin_intento' }; };

  // ----- Mis reservas -----
  const DIA = /(DILLUNS|DIMARTS|DIMECRES|DIJOUS|DIVENDRES|DISSABTE|DIUMENGE)\s*(\d{1,2})\/(\d{1,2})\/(\d{4})/i;
  function reservas() {
    const vistos = new Set(), r = [];
    document.querySelectorAll('a[onclick*="AnularReservaBootstrap"], button[onclick*="AnularReservaBootstrap"]').forEach(a => {
      const m = (a.getAttribute('onclick') || '').match(/AnularReservaBootstrap\('?(\d+)'?\)/); if (!m || vistos.has(m[1])) return;
      vistos.add(m[1]);
      let c = a.parentElement, bloque = '', fecha = '';
      for (let i = 0; c && i < 11; i++, c = c.parentElement) {
        const t = c.innerText || '';
        if (!bloque && TRAMO.test(t)) bloque = t;
        const d = t.match(DIA); if (d) { fecha = `${d[4]}-${d[3].padStart(2, '0')}-${d[2].padStart(2, '0')}`; break; }
      }
      const l = bloque.split('\n').map(limpia).filter(x => x && !/^anul/i.test(x) && !DIA.test(x)), h = bloque.match(TRAMO);
      r.push({ id: m[1], fecha, inicio: h ? hora(h[1]) : '', fin: h ? hora(h[2]) : '', actividad: l.find(x => !TRAMO.test(x) && !x.includes('/')) || 'Actividad', sala: l.find(x => /SALA|PISCINA|BOX|PISTA|EXTERIOR/i.test(x)) || '' });
    });
    return r.sort((a, b) => (a.fecha + a.inicio).localeCompare(b.fecha + b.inicio));
  }

  // Petición mínima para que la conexión siga abierta
  const calienta = () => { try { fetch('/favicon.ico?_=' + Date.now(), { cache: 'no-store' }).catch(() => {}); } catch (e) {} return true; };
  window.__rg = { v: 1, estado, entra, irActividades, pideFecha, respondida, calendario, clases, localiza, intenta, mira, reservas, calienta, sinAnimacion };
})();
