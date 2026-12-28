// La web simulada en un puerto, con órdenes para prepararla desde las pruebas del emulador: node tests/servidor.mjs 8123
import http from 'node:http'; import { crea } from './web-simulada.mjs';
const S = crea({ abre: 0, latencia: 60 }), p = +(process.argv[2] || 8123); await S.escucha(p);
http.createServer((q, r) => { const u = new URL(q.url, 'http://x');
  for (const [k, v] of u.searchParams) S[k] = JSON.parse(v);
  if (u.pathname === '/limpia') { S.reservas = []; S.registro = []; } if (u.pathname === '/caduca') S.caduca();
  r.end(JSON.stringify({ reservas: S.reservas, registro: S.registro })); }).listen(p + 1, '127.0.0.1');
console.log('listo en ' + p);
