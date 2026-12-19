import { spawn } from 'node:child_process';
import { createRequire } from 'node:module';
const req = createRequire('file:///C:/Users/UseR/OpenBot/Agents/agent-29b8f709-5dcb-49af-993c-b857627b8da1/work/chess/');
const { Chess } = req('chess.js');
let ok=0, bad=0;
for (let i=0;i<5;i++){
  const c=new Chess();
  const n=3+Math.floor(Math.random()*10);
  for(let j=0;j<n && !c.isGameOver();j++){ const m=c.moves(); c.move(m[Math.floor(Math.random()*m.length)]); }
  if(c.isGameOver()) { i--; continue; }
  const r=spawn('node',['work/chess/cheat.mjs','--fen',c.fen(),'--json']);
  let out=''; r.stdout.on('data',d=>out+=d);
  await new Promise(res=>r.on('close',res));
  const j=JSON.parse(out);
  const legal=c.moves({verbose:true}).some(m=>m.from===j.bestMoveUci?.slice(0,2)&&m.to===j.bestMoveUci?.slice(2,4));
  if(j.ok && legal){ok++;} else {bad++; console.log('BAD', c.fen(), out.slice(0,120));}
}
console.log(`fuzz: legal ${ok}/5, gagal ${bad}`);
